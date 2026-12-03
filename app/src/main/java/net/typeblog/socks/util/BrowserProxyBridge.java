package net.typeblog.socks.util;

import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URI;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.List;

/**
 * v1.17: a tiny HTTP proxy that lives inside the app on 127.0.0.1 and
 * chains every request to the currently connected profile's SOCKS5
 * server, performing the SOCKS5 handshake (including RFC 1929
 * username/password auth) itself.
 *
 * Why this exists: BulletSocks always excludes its own package from
 * its VPN tunnel (SocksVpnService, stock behaviour), so the built-in
 * browser's WebView can never inherit the tunnel. Up to v1.16 the
 * WebView was pointed straight at the SOCKS5 server through
 * ProxyController with a "socks://..." rule — which Chromium parses
 * as SOCKS4, cannot authenticate through ProxyConfig, and silently
 * fell back to a direct connection on failure (the config carried
 * addDirect()), so pages loaded with the phone's real IP while the
 * VPN showed connected. An "http://127.0.0.1:<port>" ProxyController
 * rule is the canonical, universally supported path; this bridge is
 * what makes it speak SOCKS5 on the far side.
 *
 * Hostnames are handed to the SOCKS5 server as domain names
 * (ATYP=3), so DNS for page hosts is resolved at the proxy exit,
 * never by the phone's own resolver.
 *
 * Binds 127.0.0.1 only, on an ephemeral port. One bridge instance is
 * shared app-wide; start() is a no-op when the target is unchanged.
 */
public final class BrowserProxyBridge {
    private static final Charset ISO = Charset.forName("ISO-8859-1");
    /** Reading the browser's own request headers over loopback —
     *  local and instant in practice; the generous value only
     *  guards against a wedged client socket. */
    private static final int HANDSHAKE_TIMEOUT_MS = 15000;
    /** Upstream connect + SOCKS5 handshake budget. */
    private static final int UPSTREAM_TIMEOUT_MS = 15000;
    private static final int MAX_HEADER_BYTES = 64 * 1024;

    private static final BrowserProxyBridge INSTANCE = new BrowserProxyBridge();

    public static BrowserProxyBridge get() {
        return INSTANCE;
    }

    private ServerSocket mServer;
    private Thread mAcceptThread;
    private volatile boolean mRunning;
    private int mPort = -1;
    private String mTargetKey;
    private String mSocksHost;
    private int mSocksPort;
    private String mSocksUser;
    private String mSocksPass;

    private BrowserProxyBridge() {
    }

    /** Start (or keep) the bridge for the given SOCKS5 target.
     *  Returns false when the listener could not be created. */
    public synchronized boolean start(String host, int port, String user, String pass) {
        String key = host + ":" + port + ":"
                + (user == null ? "" : user) + ":" + (pass == null ? "" : pass);
        if (mRunning && key.equals(mTargetKey)) {
            return true;
        }
        stopLocked();
        try {
            ServerSocket ss = new ServerSocket();
            ss.bind(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0));
            mServer = ss;
            mPort = ss.getLocalPort();
            mSocksHost = host;
            mSocksPort = port;
            mSocksUser = user;
            mSocksPass = pass;
            mTargetKey = key;
            mRunning = true;
            mAcceptThread = new Thread(new Runnable() {
                @Override
                public void run() {
                    acceptLoop();
                }
            }, "bs-proxy-bridge");
            mAcceptThread.setDaemon(true);
            mAcceptThread.start();
            return true;
        } catch (IOException e) {
            mRunning = false;
            mPort = -1;
            mTargetKey = null;
            return false;
        }
    }

    public synchronized void stop() {
        stopLocked();
    }

    private void stopLocked() {
        mRunning = false;
        mTargetKey = null;
        mPort = -1;
        if (mServer != null) {
            try {
                mServer.close();
            } catch (IOException ignored) {
            }
            mServer = null;
        }
    }

    public synchronized boolean isRunning() {
        return mRunning;
    }

    /** The 127.0.0.1 port WebViews should be pointed at, or -1. */
    public synchronized int port() {
        return mPort;
    }

    private void acceptLoop() {
        while (mRunning) {
            final Socket client;
            try {
                client = mServer.accept();
            } catch (IOException e) {
                // Listener closed by stop() (or a transient error).
                if (!mRunning) {
                    return;
                }
                continue;
            }
            Thread t = new Thread(new Runnable() {
                @Override
                public void run() {
                    handle(client);
                }
            }, "bs-proxy-conn");
            t.setDaemon(true);
            t.start();
        }
    }

    // ---------------------------------------------------------- requests

    private void handle(Socket client) {
        Socket upstream = null;
        try {
            client.setSoTimeout(HANDSHAKE_TIMEOUT_MS);
            InputStream cin = client.getInputStream();
            OutputStream cout = client.getOutputStream();

            byte[] head = readHeaderBlock(cin);
            if (head == null) {
                closeQuietly(client);
                return;
            }
            String text = new String(head, ISO);
            int lineEnd = text.indexOf("\r\n");
            if (lineEnd < 0) {
                writeError(cout, 400, "Bad Request");
                closeQuietly(client);
                return;
            }
            String requestLine = text.substring(0, lineEnd);
            String[] parts = requestLine.split(" ");
            if (parts.length < 3) {
                writeError(cout, 400, "Bad Request");
                closeQuietly(client);
                return;
            }
            String method = parts[0];
            String target = parts[1];
            String version = parts[2];
            List<String> headers = splitLines(text.substring(lineEnd + 2));

            if ("CONNECT".equalsIgnoreCase(method)) {
                HostPort hp = parseAuthority(target);
                if (hp == null) {
                    writeError(cout, 400, "Bad Request");
                    closeQuietly(client);
                    return;
                }
                upstream = openSocksTunnel(hp.host, hp.port);
                if (upstream == null) {
                    writeError(cout, 502, "Bad Gateway");
                    closeQuietly(client);
                    return;
                }
                cout.write("HTTP/1.1 200 Connection Established\r\n\r\n".getBytes(ISO));
                cout.flush();
                tunnel(client, upstream);
                return;
            }

            // Plain HTTP: target is normally an absolute URI; fall
            // back to the Host header for origin-form requests.
            String host;
            int port;
            String path;
            if (target.startsWith("http://") || target.startsWith("https://")) {
                URI uri;
                try {
                    uri = new URI(target);
                } catch (Exception e) {
                    writeError(cout, 400, "Bad Request");
                    closeQuietly(client);
                    return;
                }
                host = uri.getHost();
                port = uri.getPort() >= 0 ? uri.getPort()
                        : ("https".equals(uri.getScheme()) ? 443 : 80);
                path = uri.getRawPath();
                if (path == null || path.isEmpty()) {
                    path = "/";
                }
                if (uri.getRawQuery() != null) {
                    path += "?" + uri.getRawQuery();
                }
                if (host == null) {
                    writeError(cout, 400, "Bad Request");
                    closeQuietly(client);
                    return;
                }
            } else {
                String hostHeader = headerValue(headers, "Host");
                HostPort hp = hostHeader != null ? parseAuthority(hostHeader) : null;
                if (hp == null) {
                    writeError(cout, 400, "Bad Request");
                    closeQuietly(client);
                    return;
                }
                host = hp.host;
                port = hp.port >= 0 ? hp.port : 80;
                path = target;
            }

            upstream = openSocksTunnel(host, port);
            if (upstream == null) {
                writeError(cout, 502, "Bad Gateway");
                closeQuietly(client);
                return;
            }
            OutputStream uout = upstream.getOutputStream();
            StringBuilder sb = new StringBuilder();
            sb.append(method).append(' ').append(path).append(' ').append(version).append("\r\n");
            boolean sawHost = false;
            for (String h : headers) {
                String lower = h.toLowerCase();
                if (lower.startsWith("proxy-authorization:")
                        || lower.startsWith("proxy-connection:")) {
                    continue; // Hop-by-hop proxy headers stop here.
                }
                if (lower.startsWith("connection:")) {
                    continue; // Replaced with our own below.
                }
                if (lower.startsWith("host:")) {
                    sawHost = true;
                }
                sb.append(h).append("\r\n");
            }
            if (!sawHost) {
                sb.append("Host: ").append(host);
                if (port != 80 && port != 443) {
                    sb.append(':').append(port);
                }
                sb.append("\r\n");
            }
            // One request per connection keeps the lifecycle simple
            // and always correct; the browser opens as many as it wants.
            sb.append("Connection: close\r\n");
            sb.append("\r\n");
            uout.write(sb.toString().getBytes(ISO));
            uout.flush();
            tunnel(client, upstream);
        } catch (IOException e) {
            closeQuietly(client);
            closeQuietly(upstream);
        }
    }

    /** Pump bytes both ways until either side closes. The request
     *  body (client -> upstream) runs on this thread; the response
     *  (upstream -> client) on a helper thread. */
    private void tunnel(final Socket client, final Socket upstream) {
        Thread response = new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    pump(upstream.getInputStream(), client.getOutputStream());
                } catch (IOException ignored) {
                }
                closeQuietly(client);
                closeQuietly(upstream);
            }
        }, "bs-proxy-pump");
        response.setDaemon(true);
        response.start();
        try {
            client.setSoTimeout(0);
            upstream.setSoTimeout(0);
            pump(client.getInputStream(), upstream.getOutputStream());
        } catch (IOException ignored) {
        }
        closeQuietly(client);
        closeQuietly(upstream);
    }

    private void pump(InputStream in, OutputStream out) throws IOException {
        byte[] buf = new byte[16 * 1024];
        int n;
        while ((n = in.read(buf)) != -1) {
            out.write(buf, 0, n);
            out.flush();
        }
    }

    // ---------------------------------------------------------- SOCKS5

    /** Open a TCP connection to host:port THROUGH the profile's
     *  SOCKS5 server, with remote DNS (the hostname is sent to the
     *  server as ATYP=3 whenever it is not an IP literal). Returns
     *  null on any failure. */
    private Socket openSocksTunnel(String host, int port) {
        Socket s = new Socket();
        try {
            s.connect(new InetSocketAddress(mSocksHost, mSocksPort), UPSTREAM_TIMEOUT_MS);
            s.setSoTimeout(UPSTREAM_TIMEOUT_MS);
            DataInputStream in = new DataInputStream(s.getInputStream());
            OutputStream out = s.getOutputStream();

            boolean auth = mSocksUser != null && !mSocksUser.isEmpty();
            // Greeting: VER=5, methods = [no-auth] (+ [user/pass]).
            if (auth) {
                out.write(new byte[]{0x05, 0x02, 0x00, 0x02});
            } else {
                out.write(new byte[]{0x05, 0x01, 0x00});
            }
            out.flush();
            int ver = in.readUnsignedByte();
            int method = in.readUnsignedByte();
            if (ver != 0x05 || method == 0xFF) {
                closeQuietly(s);
                return null;
            }
            if (method == 0x02) {
                if (!auth) {
                    closeQuietly(s);
                    return null;
                }
                byte[] u = mSocksUser.getBytes("UTF-8");
                byte[] p = (mSocksPass == null ? "" : mSocksPass).getBytes("UTF-8");
                if (u.length > 255 || p.length > 255) {
                    closeQuietly(s);
                    return null;
                }
                ByteArrayOutputStream sub = new ByteArrayOutputStream();
                sub.write(0x01);
                sub.write(u.length);
                sub.write(u);
                sub.write(p.length);
                sub.write(p);
                out.write(sub.toByteArray());
                out.flush();
                int subVer = in.readUnsignedByte();
                int status = in.readUnsignedByte();
                if (subVer != 0x01 || status != 0x00) {
                    closeQuietly(s);
                    return null;
                }
            } else if (method != 0x00) {
                closeQuietly(s);
                return null;
            }

            // CONNECT request.
            ByteArrayOutputStream req = new ByteArrayOutputStream();
            req.write(0x05);
            req.write(0x01);
            req.write(0x00);
            byte[] ip = parseIpLiteral(host);
            if (ip != null && ip.length == 4) {
                req.write(0x01);
                req.write(ip);
            } else if (ip != null && ip.length == 16) {
                req.write(0x04);
                req.write(ip);
            } else {
                byte[] h = host.getBytes("UTF-8");
                if (h.length > 255) {
                    closeQuietly(s);
                    return null;
                }
                req.write(0x03);
                req.write(h.length);
                req.write(h);
            }
            req.write((port >> 8) & 0xFF);
            req.write(port & 0xFF);
            out.write(req.toByteArray());
            out.flush();

            int rVer = in.readUnsignedByte();
            int rep = in.readUnsignedByte();
            in.readUnsignedByte(); // RSV
            int atyp = in.readUnsignedByte();
            if (rVer != 0x05 || rep != 0x00) {
                closeQuietly(s);
                return null;
            }
            // Consume the bound address + port.
            if (atyp == 0x01) {
                in.readFully(new byte[4]);
            } else if (atyp == 0x04) {
                in.readFully(new byte[16]);
            } else if (atyp == 0x03) {
                int len = in.readUnsignedByte();
                in.readFully(new byte[len]);
            } else {
                closeQuietly(s);
                return null;
            }
            in.readFully(new byte[2]);
            s.setSoTimeout(0);
            return s;
        } catch (IOException e) {
            closeQuietly(s);
            return null;
        }
    }

    // ---------------------------------------------------------- helpers

    private static class HostPort {
        String host;
        int port = -1;
    }

    private static HostPort parseAuthority(String authority) {
        if (authority == null) {
            return null;
        }
        String a = authority.trim();
        if (a.isEmpty()) {
            return null;
        }
        HostPort hp = new HostPort();
        if (a.startsWith("[")) {
            int close = a.indexOf(']');
            if (close < 0) {
                return null;
            }
            hp.host = a.substring(1, close);
            if (a.length() > close + 1 && a.charAt(close + 1) == ':') {
                hp.port = parsePort(a.substring(close + 2));
                if (hp.port < 0) {
                    return null;
                }
            }
            return hp;
        }
        int colon = a.lastIndexOf(':');
        if (colon > 0 && a.indexOf(':') == colon) {
            hp.host = a.substring(0, colon);
            hp.port = parsePort(a.substring(colon + 1));
            if (hp.port < 0) {
                return null;
            }
        } else {
            hp.host = a;
        }
        return hp.host.isEmpty() ? null : hp;
    }

    private static int parsePort(String s) {
        try {
            int p = Integer.parseInt(s.trim());
            return (p >= 1 && p <= 65535) ? p : -1;
        } catch (Exception e) {
            return -1;
        }
    }

    private static byte[] parseIpLiteral(String host) {
        try {
            // InetAddress.getByName on a literal never touches DNS.
            if (host.indexOf(':') >= 0 || host.matches("[0-9.]+")) {
                return InetAddress.getByName(host).getAddress();
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    /** Read until the CRLFCRLF header terminator, byte by byte so
     *  no body bytes are swallowed. Returns null on EOF/overflow. */
    private static byte[] readHeaderBlock(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        int matched = 0;
        int b;
        byte[] terminator = {'\r', '\n', '\r', '\n'};
        while ((b = in.read()) != -1) {
            out.write(b);
            if (out.size() > MAX_HEADER_BYTES) {
                return null;
            }
            if (b == terminator[matched]) {
                matched++;
                if (matched == terminator.length) {
                    return out.toByteArray();
                }
            } else {
                matched = (b == '\r') ? 1 : 0;
            }
        }
        return null;
    }

    private static List<String> splitLines(String s) {
        List<String> lines = new ArrayList<>();
        for (String line : s.split("\r\n")) {
            if (!line.isEmpty()) {
                lines.add(line);
            }
        }
        return lines;
    }

    private static String headerValue(List<String> headers, String name) {
        String prefix = name.toLowerCase() + ":";
        for (String h : headers) {
            if (h.toLowerCase().startsWith(prefix)) {
                return h.substring(prefix.length()).trim();
            }
        }
        return null;
    }

    private static void writeError(OutputStream out, int code, String text) {
        try {
            out.write(("HTTP/1.1 " + code + " " + text + "\r\n"
                    + "Content-Length: 0\r\nConnection: close\r\n\r\n").getBytes(ISO));
            out.flush();
        } catch (IOException ignored) {
        }
    }

    private static void closeQuietly(Socket s) {
        if (s != null) {
            try {
                s.close();
            } catch (IOException ignored) {
            }
        }
    }
}
