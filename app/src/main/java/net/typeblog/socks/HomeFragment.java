package net.typeblog.socks;

import android.app.Activity;
import android.app.AlarmManager;
import android.app.AlertDialog;
import android.app.Fragment;
import android.app.PendingIntent;
import android.content.ClipboardManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.net.VpnService;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Process;
import android.text.InputType;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import net.typeblog.socks.util.Profile;
import net.typeblog.socks.util.ProfileManager;
import net.typeblog.socks.util.ProxyParser;
import net.typeblog.socks.util.Utility;

import java.util.Locale;

/**
 * Shadowrocket-style home screen (mod4; mod7 de-duplication; mod10:
 * Connect on Boot moved to Settings -> General; mod12: connection
 * state reads in red/green — status text, status dot and the filled
 * connect button — inside the blue brand palette). The front owns the
 * connect control, the current-proxy card (rich live details; tapping
 * it opens the proxy editor for server / port / auth), Paste, Scan QR,
 * the profile quick-switch list, the Apps-without-proxy entry and the
 * Per-app Proxy switch. Every option lives in exactly one place: what
 * is here is NOT repeated in SettingsFragment.
 *
 * This is a pure front-end over the existing machinery — profiles live
 * in ProfileManager/Profile exactly as before, connecting goes through
 * VpnService.prepare() + Utility.startVpn(), stopping through the
 * IVpnService binder, and state comes from IVpnService.isRunning().
 * Nothing about the VPN itself changes.
 */
public class HomeFragment extends Fragment {
    private static final int REQ_PREPARE = 100;
    private static final int REQ_SCAN_QR = 101;

    private ProfileManager mManager;
    private Profile mProfile;

    private TextView mServer, mProfileName, mDetAuth, mDetUdp, mDetRoute,
            mDetApps, mStatus, mStatusSub, mTimer;
    private View mDot, mRowApps;
    private ImageButton mConnect;
    private LinearLayout mProfileList;
    private Switch mSwPerApp;

    private IVpnService mBinder;
    private boolean mBound = false;
    private boolean mRunning = false;
    private boolean mStarting = false, mStopping = false;
    /** Wall-clock moment the user connected from this screen; -1 = unknown. */
    private long mConnectStartMs = -1;

    private final Handler mHandler = new Handler();
    private final Runnable mPoll = new Runnable() {
        @Override
        public void run() {
            updateState();
            mHandler.postDelayed(this, 1000);
        }
    };

    private final ServiceConnection mConnection = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName name, IBinder binder) {
            mBinder = IVpnService.Stub.asInterface(binder);
            updateState();
        }

        @Override
        public void onServiceDisconnected(ComponentName name) {
            mBinder = null;
        }
    };

    @Override
    public View onCreateView(LayoutInflater inflater, ViewGroup container,
                             Bundle savedInstanceState) {
        mManager = new ProfileManager(getActivity().getApplicationContext());
        mProfile = mManager.getDefault();

        View root = inflater.inflate(R.layout.home, container, false);
        mServer = root.findViewById(R.id.home_server);
        mProfileName = root.findViewById(R.id.home_profile_name);
        mDetAuth = root.findViewById(R.id.det_auth);
        mDetUdp = root.findViewById(R.id.det_udp);
        mDetRoute = root.findViewById(R.id.det_route);
        mDetApps = root.findViewById(R.id.det_apps);
        mStatus = root.findViewById(R.id.home_status);
        mStatusSub = root.findViewById(R.id.home_status_sub);
        mTimer = root.findViewById(R.id.home_timer);
        mRowApps = root.findViewById(R.id.row_apps);
        mDot = root.findViewById(R.id.status_dot);
        mConnect = root.findViewById(R.id.btn_connect);
        mProfileList = root.findViewById(R.id.profile_list);
        mSwPerApp = root.findViewById(R.id.sw_perapp_home);

        mConnect.setOnClickListener(v -> {
            if (mStarting || mStopping) {
                return;
            }
            if (mRunning) {
                stopVpn();
            } else {
                startVpn();
            }
        });
        root.findViewById(R.id.btn_header_restart).setOnClickListener(v -> restartApp());
        root.findViewById(R.id.btn_header_qr).setOnClickListener(v -> launchScanner());
        root.findViewById(R.id.btn_scan).setOnClickListener(v -> launchScanner());
        root.findViewById(R.id.btn_paste).setOnClickListener(v -> pasteProxy());
        root.findViewById(R.id.hero_card).setOnClickListener(v -> editProxy());
        mRowApps.setOnClickListener(v -> {
            Intent i = new Intent(getActivity(), AppPickerActivity.class);
            i.putExtra(AppPickerActivity.EXTRA_PROFILE, mProfile.getName());
            startActivity(i);
        });
        // The quick toggle writes the same Profile key directly.
        // Profile setters are idempotent, so the programmatic setChecked
        // in refreshProfileUi() firing this is harmless.
        mSwPerApp.setOnCheckedChangeListener((b, checked) -> {
            mProfile.setIsPerApp(checked);
            applyAppsRowState();
        });

        refreshProfileUi();
        return root;
    }

    @Override
    public void onResume() {
        super.onResume();
        // The settings screen may have edited the profile meanwhile.
        mProfile = mManager.getDefault();
        refreshProfileUi();
        checkState();
        mHandler.post(mPoll);
    }

    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        if (!hidden && mManager != null && mProfileList != null) {
            // Tab switches are hide/show: the Profiles tab may have
            // switched the current profile while Home was hidden.
            mProfile = mManager.getDefault();
            refreshProfileUi();
            checkState();
        }
    }

    @Override
    public void onPause() {
        super.onPause();
        mHandler.removeCallbacks(mPoll);
        if (mBound) {
            try {
                getActivity().unbindService(mConnection);
            } catch (Exception ignored) {
            }
            mBound = false;
            mBinder = null;
        }
    }

    @Override
    public void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);

        if (requestCode == REQ_SCAN_QR) {
            if (resultCode == Activity.RESULT_OK && data != null) {
                String host = data.getStringExtra(QrScanActivity.EXTRA_HOST);
                int port = data.getIntExtra(QrScanActivity.EXTRA_PORT, 0);
                if (host != null && port > 0) {
                    applyProxyFields(host, port,
                            data.getStringExtra(QrScanActivity.EXTRA_USERNAME),
                            data.getStringExtra(QrScanActivity.EXTRA_PASSWORD));
                }
            }
            return;
        }

        if (requestCode == REQ_PREPARE) {
            if (resultCode == Activity.RESULT_OK) {
                doStart();
            } else {
                mStarting = false;
                updateState();
            }
        }
    }

    // ------------------------------------------------------------ UI build

    private void refreshProfileUi() {
        if (mProfile == null) {
            return;
        }
        mProfileName.setText(mProfile.getName());
        mServer.setText(String.format(Locale.US, "%s : %d",
                mProfile.getServer(), mProfile.getPort()));

        // Rich details, all read live from the current Profile.
        mDetAuth.setText(mProfile.isUserPw() ? R.string.home_on : R.string.home_off);
        mDetUdp.setText(mProfile.hasUDP() ? R.string.home_on : R.string.home_off);
        mDetRoute.setText(routeLabel(mProfile.getRoute()));
        mDetApps.setText(String.valueOf(countApps(mProfile)));

        mSwPerApp.setChecked(mProfile.isPerApp());
        applyAppsRowState();
        rebuildProfileRows();
    }

    /** The picker entry only makes sense while per-app proxy is on —
     *  same dependency the old Settings Apps group enforced. */
    private void applyAppsRowState() {
        if (mRowApps == null || mProfile == null) {
            return;
        }
        boolean enabled = mProfile.isPerApp();
        mRowApps.setEnabled(enabled);
        mRowApps.setAlpha(enabled ? 1.0f : 0.45f);
    }

    private String routeLabel(String value) {
        String[] labels = getResources().getStringArray(R.array.adv_routes);
        String[] values = getResources().getStringArray(R.array.adv_routes_values);
        for (int i = 0; i < values.length; i++) {
            if (values[i].equals(value)) {
                return labels[i];
            }
        }
        return value;
    }

    // ------------------------------------------------------- proxy editor
    // Tapping the hero card edits the current proxy right here on the
    // front: server, port and the auth block (switch + username +
    // password), in the same themed-dialog style Settings used, writing
    // the same Profile keys.

    private EditText editorField(String initial, int inputType) {
        EditText e = new EditText(getActivity());
        e.setSingleLine(true);
        e.setInputType(inputType);
        e.setText(initial);
        e.setSelection(e.getText().length());
        e.setBackgroundResource(R.drawable.pp_input_bg);
        int pad = dp(12);
        e.setPadding(pad, pad, pad, pad);
        e.setTextColor(getResources().getColor(R.color.pp_text));
        e.setTextSize(16);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(6), 0, dp(12));
        e.setLayoutParams(lp);
        return e;
    }

    private TextView editorLabel(int textRes) {
        TextView t = new TextView(getActivity());
        t.setText(textRes);
        t.setTextColor(getResources().getColor(R.color.pp_text_secondary));
        t.setTextSize(13);
        return t;
    }

    private void editProxy() {
        LinearLayout box = new LinearLayout(getActivity());
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(10), dp(20), dp(4));

        // Auth row: label + switch, same grammar as the settings rows.
        LinearLayout authRow = new LinearLayout(getActivity());
        authRow.setOrientation(LinearLayout.HORIZONTAL);
        authRow.setGravity(android.view.Gravity.CENTER_VERTICAL);
        TextView authLabel = new TextView(getActivity());
        authLabel.setLayoutParams(new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        authLabel.setText(R.string.auth_userpw);
        authLabel.setTextColor(getResources().getColor(R.color.pp_text));
        authLabel.setTextSize(15);
        authRow.addView(authLabel);
        final Switch swAuth = new Switch(getActivity());
        swAuth.setShowText(false);
        swAuth.setSwitchMinWidth(dp(52));
        swAuth.setThumbResource(R.drawable.pp_switch_thumb);
        swAuth.setTrackResource(R.drawable.pp_switch_track);
        swAuth.setChecked(mProfile.isUserPw());
        authRow.addView(swAuth);
        box.addView(authRow);

        box.addView(editorLabel(R.string.server_ip));
        final EditText fServer = editorField(mProfile.getServer(),
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        box.addView(fServer);

        box.addView(editorLabel(R.string.server_port));
        final EditText fPort = editorField(String.valueOf(mProfile.getPort()),
                InputType.TYPE_CLASS_NUMBER);
        box.addView(fPort);

        box.addView(editorLabel(R.string.auth_username));
        final EditText fUser = editorField(mProfile.getUsername(),
                InputType.TYPE_CLASS_TEXT);
        box.addView(fUser);

        box.addView(editorLabel(R.string.auth_password));
        final EditText fPass = editorField(mProfile.getPassword(),
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        box.addView(fPass);

        Runnable applyAuth = () -> {
            boolean on = swAuth.isChecked();
            fUser.setEnabled(on);
            fPass.setEnabled(on);
            fUser.setAlpha(on ? 1.0f : 0.45f);
            fPass.setAlpha(on ? 1.0f : 0.45f);
        };
        swAuth.setOnCheckedChangeListener((b, checked) -> applyAuth.run());
        applyAuth.run();

        ScrollView scroll = new ScrollView(getActivity());
        scroll.addView(box);

        new AlertDialog.Builder(getActivity())
                .setTitle(R.string.home_edit_proxy)
                .setView(scroll)
                .setPositiveButton(android.R.string.ok, (d, which) -> {
                    mProfile.setServer(fServer.getText().toString());
                    // Same rejection as the old port editor: an empty or
                    // unparseable port simply keeps the previous value.
                    String portText = fPort.getText().toString().trim();
                    if (!portText.isEmpty()) {
                        try {
                            mProfile.setPort(Integer.parseInt(portText));
                        } catch (NumberFormatException ignored) {
                        }
                    }
                    mProfile.setIsUserpw(swAuth.isChecked());
                    mProfile.setUsername(fUser.getText().toString());
                    mProfile.setPassword(fPass.getText().toString());
                    refreshProfileUi();
                })
                .setNegativeButton(android.R.string.cancel, (d, which) -> {
                })
                .create().show();
    }

    private void rebuildProfileRows() {
        mProfileList.removeAllViews();
        LayoutInflater inflater = LayoutInflater.from(getActivity());
        String[] names = mManager.getProfiles();

        for (int i = 0; i < names.length; i++) {
            final String name = names[i];
            Profile p = mManager.getProfile(name);
            if (p == null) {
                continue;
            }
            View row = inflater.inflate(R.layout.home_profile_row, mProfileList, false);
            TextView badge = row.findViewById(R.id.row_badge);
            TextView title = row.findViewById(R.id.row_name);
            TextView sub = row.findViewById(R.id.row_sub);
            View check = row.findViewById(R.id.row_check);
            View chev = row.findViewById(R.id.row_chev);

            badge.setText(initials(name));
            title.setText(name);
            sub.setText(String.format(Locale.US, "%s:%d", p.getServer(), p.getPort()));

            boolean current = name.equals(mProfile.getName());
            check.setVisibility(current ? View.VISIBLE : View.GONE);
            chev.setVisibility(current ? View.GONE : View.VISIBLE);

            row.setOnClickListener(v -> {
                if (!name.equals(mProfile.getName())) {
                    mManager.switchDefault(name);
                    mProfile = mManager.getProfile(name);
                    refreshProfileUi();
                }
            });
            mProfileList.addView(row);

            if (i < names.length - 1) {
                View divider = new View(getActivity());
                LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, 1);
                dlp.setMargins(dp(68), 0, 0, 0);
                divider.setLayoutParams(dlp);
                divider.setBackgroundColor(0x14EAF2FF);
                mProfileList.addView(divider);
            }
        }
    }

    private static String initials(String name) {
        String trimmed = name.trim();
        if (trimmed.isEmpty()) {
            return "?";
        }
        String[] parts = trimmed.split("\\s+");
        if (parts.length >= 2) {
            return (parts[0].substring(0, 1) + parts[1].substring(0, 1)).toUpperCase(Locale.US);
        }
        return trimmed.substring(0, Math.min(2, trimmed.length())).toUpperCase(Locale.US);
    }

    private static int countApps(Profile p) {
        int n = 0;
        String list = p.getAppList();
        if (list != null) {
            for (String s : list.split("\n")) {
                if (!s.trim().isEmpty()) {
                    n++;
                }
            }
        }
        return n;
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private void launchScanner() {
        startActivityForResult(new Intent(getActivity(), QrScanActivity.class), REQ_SCAN_QR);
    }

    // ------------------------------------------------------- paste & scan

    /** Same clipboard flow as the settings screen's Paste button. */
    private void pasteProxy() {
        String text = null;
        ClipboardManager cm = (ClipboardManager) getActivity()
                .getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null && cm.hasPrimaryClip() && cm.getPrimaryClip() != null
                && cm.getPrimaryClip().getItemCount() > 0) {
            CharSequence cs = cm.getPrimaryClip().getItemAt(0).getText();
            if (cs != null) {
                text = cs.toString();
            }
        }

        ProxyParser.Result r = ProxyParser.parse(text);
        if (r == null) {
            Toast.makeText(getActivity(), R.string.paste_fail, Toast.LENGTH_LONG).show();
            return;
        }

        applyProxyFields(r.host, r.port,
                r.hasAuth() ? r.username : null,
                r.hasAuth() ? r.password : null);
    }

    /** Identical semantics to SettingsFragment.applyProxyFields(). */
    private void applyProxyFields(String host, int port, String username, String password) {
        mProfile.setServer(host);
        mProfile.setPort(port);
        if (username != null && !username.isEmpty()) {
            mProfile.setIsUserpw(true);
            mProfile.setUsername(username);
            mProfile.setPassword(password != null ? password : "");
        } else {
            mProfile.setIsUserpw(false);
        }
        refreshProfileUi();

        Toast.makeText(getActivity(),
                getString(R.string.paste_ok, host, port),
                Toast.LENGTH_SHORT).show();
    }

    // ------------------------------------------------------------ VPN flow
    // Mirrors SettingsFragment exactly: VpnService.prepare() gate, then
    // Utility.startVpn(); stop + state via the IVpnService binder.

    private void checkState() {
        if (!mBound && getActivity() != null) {
            // Flag 0 like SettingsFragment: only binds when the service
            // is already running; a failed bind simply means "not running".
            mBound = getActivity().bindService(
                    new Intent(getActivity(), SocksVpnService.class), mConnection, 0);
            if (!mBound) {
                mBinder = null;
            }
        }
        updateState();
    }

    private void updateState() {
        boolean was = mRunning;
        if (mBinder == null) {
            mRunning = false;
        } else {
            try {
                mRunning = mBinder.isRunning();
            } catch (Exception e) {
                mRunning = false;
            }
        }

        if (mStarting && mRunning) {
            mStarting = false;
        }
        if (mStopping && !mRunning) {
            mStopping = false;
        }
        if (!mRunning) {
            mConnectStartMs = -1;
        }

        mConnect.setSelected(mRunning);
        mDot.setBackgroundResource(mRunning ? R.drawable.dot_on : R.drawable.dot_off);

        if (mRunning) {
            mStatus.setText(R.string.home_connected);
            // mod12: state colours are meaning — connected reads green
            // (status text + the timer, whose colour lives in home.xml),
            // not connected reads red, transitions stay neutral.
            mStatus.setTextColor(getResources().getColor(R.color.pp_state_on));
            mStatusSub.setText("");
            if (mConnectStartMs > 0) {
                long secs = (java.lang.System.currentTimeMillis() - mConnectStartMs) / 1000;
                mTimer.setText(String.format(Locale.US, "%02d:%02d:%02d",
                        secs / 3600, (secs % 3600) / 60, secs % 60));
                mTimer.setVisibility(View.VISIBLE);
            } else {
                // Connected before this screen existed (e.g. auto-connect
                // on boot): no honest start time, so no timer.
                mTimer.setVisibility(View.GONE);
            }
        } else if (mStarting) {
            mStatus.setText(R.string.home_connecting);
            mStatus.setTextColor(getResources().getColor(R.color.pp_text));
            mStatusSub.setText("");
            mTimer.setVisibility(View.GONE);
        } else if (mStopping) {
            mStatus.setText(R.string.home_disconnecting);
            mStatus.setTextColor(getResources().getColor(R.color.pp_text));
            mStatusSub.setText("");
            mTimer.setVisibility(View.GONE);
        } else {
            mStatus.setText(R.string.home_not_connected);
            mStatus.setTextColor(getResources().getColor(R.color.pp_red));
            mStatusSub.setText(R.string.home_tap_connect);
            mTimer.setVisibility(View.GONE);
        }
    }

    private void startVpn() {
        mStarting = true;
        updateState();
        Intent i = VpnService.prepare(getActivity());

        if (i != null) {
            startActivityForResult(i, REQ_PREPARE);
        } else {
            doStart();
        }
    }

    private void doStart() {
        Utility.startVpn(getActivity(), mProfile);
        mConnectStartMs = java.lang.System.currentTimeMillis();
        checkState();
    }

    private void stopVpn() {
        if (mBinder == null) {
            return;
        }
        mStopping = true;
        updateState();

        try {
            mBinder.stop();
        } catch (Exception e) {
            e.printStackTrace();
        }

        mBinder = null;
        if (mBound) {
            try {
                getActivity().unbindService(mConnection);
            } catch (Exception ignored) {
            }
            mBound = false;
        }
        checkState();
    }

    // ------------------------------------------------------------ App restart
    // Header power button (mod9), Home header only — one tap, no
    // confirmation: (1) stop the VPN if running, through the same
    // IVpnService binder stop() as the connect button; (2) schedule an
    // immediate relaunch of the launcher activity via AlarmManager;
    // (3) kill this process so the app fully exits and comes back fresh
    // and disconnected. A literal system Force Stop is not available to
    // apps; stop + relaunch alarm + process kill is the standard
    // equivalent. SocksVpnService itself is not modified.
    private void restartApp() {
        Activity act = getActivity();
        if (act == null) {
            return;
        }

        if (mBinder != null) {
            try {
                if (mBinder.isRunning()) {
                    mBinder.stop();
                }
            } catch (Exception e) {
                e.printStackTrace();
            }
            mBinder = null;
        }
        if (mBound) {
            try {
                act.unbindService(mConnection);
            } catch (Exception ignored) {
            }
            mBound = false;
        }

        Intent launch = act.getPackageManager()
                .getLaunchIntentForPackage(act.getPackageName());
        if (launch != null) {
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                    | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            PendingIntent pending = PendingIntent.getActivity(act, 0, launch,
                    PendingIntent.FLAG_CANCEL_CURRENT
                            | PendingIntent.FLAG_IMMUTABLE);
            AlarmManager am = (AlarmManager) act.getSystemService(
                    Context.ALARM_SERVICE);
            if (am != null) {
                am.set(AlarmManager.RTC,
                        java.lang.System.currentTimeMillis() + 200, pending);
            }
        }

        Process.killProcess(Process.myPid());
    }
}
