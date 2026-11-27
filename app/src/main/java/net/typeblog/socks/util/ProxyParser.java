package net.typeblog.socks.util;

import java.io.UnsupportedEncodingException;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Parses a proxy string into server / port / username / password.
 *
 * Two passes per line, mirroring ProxyPulse's extraction approach:
 *  1. a clean pass, where the whole line must be one of the known formats;
 *  2. an extraction pass, where a proxy pattern is searched inside
 *     surrounding text (forwarded messages, sentences, ...). Extraction is
 *     stricter about the host (must look like a real host name) so random
 *     "word:1234" fragments in prose do not count.
 *
 * Supported formats:
 *   host:port
 *   host:port:user:pass
 *   user:pass@host:port
 *   scheme://host:port
 *   scheme://user:pass@host:port   (scheme: socks5, socks4, socks, http, https)
 *
 * Multi-line input: the first line that parses wins.
 */
public final class ProxyParser {

    public static final class Result {
        public final String host;
        public final int port;
        public final String username;
        public final String password;

        Result(String host, int port, String username, String password) {
            this.host = host;
            this.port = port;
            this.username = username;
            this.password = password;
        }

        public boolean hasAuth() {
            return username != null && !username.isEmpty();
        }
    }

    // scheme://[user:pass@]host:port
    private static final Pattern SCHEME = Pattern.compile(
            "(?i)(?:socks5|socks4|socks|https?)://(?:([^:\\s/@]+):([^\\s/@]+)@)?([^:\\s/@]+):(\\d{1,5})(?!\\d)");
    // user:pass@host:port
    private static final Pattern USERPASS_AT = Pattern.compile(
            "([^:\\s/@]+):([^\\s/@]+)@([^:\\s/@]+):(\\d{1,5})(?!\\d)");
    // host:port or host:port:user:pass
    private static final Pattern HOST_FIRST = Pattern.compile(
            "([^:\\s/@]+):(\\d{1,5})(?!\\d)(?::([^:\\s/]+):([^\\s/]+))?");

    private ProxyParser() {
    }

    /** Returns the parsed proxy, or null if nothing usable is found. */
    public static Result parse(String text) {
        if (text == null) {
            return null;
        }

        for (String rawLine : text.split("\n")) {
            String line = rawLine.trim();
            if (line.isEmpty()) {
                continue;
            }

            Result r = parseLine(line);
            if (r != null) {
                return r;
            }
        }

        return null;
    }

    /**
     * Parses the text of a scanned QR code. On top of everything
     * {@link #parse(String)} accepts, QR codes (Shadowrocket-style) may be:
     *   socks://<base64 of user:pass@host:port>          (optional #remark)
     *   socks://<base64 of host:port>                    (optional #remark)
     *   socks5://<base64 of user:pass>@host:port
     * Anything that is not a usable SOCKS/HTTP proxy (ss://, vmess://,
     * web links, plain text) returns null.
     */
    public static Result parseQr(String text) {
        if (text == null) {
            return null;
        }

        String s = text.trim();
        if (s.isEmpty()) {
            return null;
        }

        // A "#remark" suffix is decoration, never part of the proxy.
        int hash = s.indexOf('#');
        if (hash >= 0) {
            s = s.substring(0, hash).trim();
        }
        if (s.isEmpty()) {
            return null;
        }

        String lower = s.toLowerCase(Locale.US);
        if (lower.startsWith("ss://") || lower.startsWith("vmess://")
                || lower.startsWith("vless://") || lower.startsWith("trojan://")
                || lower.startsWith("hysteria")) {
            return null;
        }

        // Shadowrocket full-payload form: socks://<base64>
        if (lower.startsWith("socks://")) {
            String payload = s.substring("socks://".length()).trim();
            String decoded = decodeBase64(payload);
            if (decoded != null) {
                Result r = parse(decoded);
                if (r != null) {
                    return r;
                }
            }
            // Maybe it was a literal socks://host:port after all.
            return parse(s);
        }

        int schemeEnd = lower.indexOf("://");
        if (schemeEnd > 0) {
            String rest = s.substring(schemeEnd + 3);

            // Base64 userinfo: scheme://<base64 of user:pass>@host:port
            int at = rest.lastIndexOf('@');
            if (at > 0) {
                String userinfo = rest.substring(0, at);
                String hostport = rest.substring(at + 1);
                if (userinfo.indexOf(':') < 0) {
                    String decoded = decodeBase64(userinfo);
                    if (decoded != null && decoded.indexOf(':') >= 0) {
                        Result r = parse(decoded + "@" + hostport);
                        if (r != null) {
                            return r;
                        }
                    }
                }
            }

            // A web link with a path/query is not a proxy string, even
            // though it happens to contain a host:port fragment.
            if (lower.startsWith("http://") || lower.startsWith("https://")) {
                if (rest.indexOf('/') >= 0 || rest.indexOf('?') >= 0) {
                    return null;
                }
            }
        }

        return parse(s);
    }

    /**
     * Small hand-rolled Base64 decoder (standard + URL-safe alphabets,
     * padding optional). java.util.Base64 needs API 26 and
     * android.util.Base64 is unavailable to the JVM tests, so this keeps
     * ProxyParser pure Java on every API level. Returns null on garbage.
     */
    private static String decodeBase64(String in) {
        if (in == null) {
            return null;
        }

        StringBuilder clean = new StringBuilder(in.length());
        for (int i = 0; i < in.length(); i++) {
            char c = in.charAt(i);
            if (c == ' ' || c == '\n' || c == '\r' || c == '\t') {
                continue;
            }
            if (c == '=') {
                break;
            }
            if (base64Value(c) < 0) {
                return null;
            }
            clean.append(c);
        }
        if (clean.length() == 0 || clean.length() % 4 == 1) {
            return null;
        }

        byte[] out = new byte[clean.length() * 3 / 4 + 3];
        int outLen = 0;
        int buf = 0, bits = 0;
        for (int i = 0; i < clean.length(); i++) {
            buf = (buf << 6) | base64Value(clean.charAt(i));
            bits += 6;
            if (bits >= 8) {
                bits -= 8;
                out[outLen++] = (byte) (buf >> bits);
            }
        }

        try {
            return new String(out, 0, outLen, "UTF-8");
        } catch (UnsupportedEncodingException e) {
            return null;
        }
    }

    private static int base64Value(char c) {
        if (c >= 'A' && c <= 'Z') return c - 'A';
        if (c >= 'a' && c <= 'z') return c - 'a' + 26;
        if (c >= '0' && c <= '9') return c - '0' + 52;
        if (c == '+' || c == '-') return 62;
        if (c == '/' || c == '_') return 63;
        return -1;
    }

    private static Result parseLine(String line) {
        // Pass 1: the whole line is a proxy string (lenient host rules).
        Result r;
        if ((r = tryMatch(SCHEME, line, true, false, 3, 4, 1, 2)) != null) return r;
        if ((r = tryMatch(USERPASS_AT, line, true, false, 3, 4, 1, 2)) != null) return r;
        if ((r = tryMatch(HOST_FIRST, line, true, false, 1, 2, 3, 4)) != null) return r;

        // Pass 2: find a proxy pattern inside surrounding text (strict host).
        if ((r = tryMatch(SCHEME, line, false, true, 3, 4, 1, 2)) != null) return r;
        if ((r = tryMatch(USERPASS_AT, line, false, true, 3, 4, 1, 2)) != null) return r;
        if ((r = tryMatch(HOST_FIRST, line, false, true, 1, 2, 3, 4)) != null) return r;

        return null;
    }

    private static Result tryMatch(Pattern pattern, String line, boolean wholeLine,
                                   boolean strictHost, int hostGroup, int portGroup,
                                   int userGroup, int passGroup) {
        Matcher m = pattern.matcher(line);
        boolean ok = wholeLine ? m.matches() : m.find();
        if (!ok) {
            return null;
        }

        String user = userGroup > 0 ? m.group(userGroup) : null;
        String pass = passGroup > 0 ? m.group(passGroup) : null;
        return make(m.group(hostGroup), m.group(portGroup), user, pass, strictHost);
    }

    private static Result make(String host, String portStr, String user, String pass,
                               boolean strictHost) {
        if (host == null || host.isEmpty() || portStr == null) {
            return null;
        }

        if (strictHost && !looksLikeHost(host)) {
            return null;
        }

        int port;
        try {
            port = Integer.parseInt(portStr);
        } catch (NumberFormatException e) {
            return null;
        }
        if (port < 1 || port > 65535) {
            return null;
        }

        // Half an auth pair is not usable auth.
        if ((user == null) != (pass == null)) {
            user = null;
            pass = null;
        }

        return new Result(host, port, user, pass);
    }

    private static boolean looksLikeHost(String host) {
        // A dotted name (example.com, 1.2.3.4) or localhost.
        return host.indexOf('.') >= 0 || host.equalsIgnoreCase("localhost");
    }
}
