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
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.net.VpnService;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Process;
import android.text.InputType;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import net.typeblog.socks.util.Profile;
import net.typeblog.socks.util.ProfileManager;
import net.typeblog.socks.util.ProxyParser;
import net.typeblog.socks.util.ThemeStore;
import net.typeblog.socks.util.ThemeTransition;
import net.typeblog.socks.util.Utility;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Shadowrocket-style home screen (mod4; mod7 de-duplication; mod10:
 * Connect on Boot moved to Settings -> General; mod12: connection
 * state reads in red/green — status text, status dot and the filled
 * connect button — inside the blue brand palette). The front owns the
 * connect control, the current-proxy card (rich live details; tapping
 * it opens the proxy editor for server / port / auth), Paste, Scan QR,
 * the profile quick-switch list and the Apps-without-proxy entry
 * (v1.21: the Per-app Proxy ON/OFF switch is removed — the bypass
 * list is always live and is the single control). Every option lives
 * in exactly one place: what is here is NOT repeated in
 * SettingsFragment.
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
    private LinearLayout mAppsStrip;
    private ImageButton mConnect;
    // v1.13: connection-state polish — the glow layer behind the
    // connect button, the header logo and the "Socks" wordmark
    // half all follow the same selected state as the button.
    private View mGlow;
    private ImageView mLogo;
    private TextView mWordSocks;
    private LinearLayout mProfileList;
    // v1.21: the sticky premium header + the scroll view under it
    // (the header's soft shadow appears only while content is
    // scrolled beneath it — see onCreateView).
    private View mHeader;
    private ScrollView mHomeScroll;
    private boolean mHeaderElevated;
    // v1.15: the header's second glass button is the THEME button
    // (the v1.14 segmented row is removed at Pobitra's order; the
    // header QR button is gone too — Scan QR lives in the big
    // button below, de-dup). v1.16: its icon reflects the current
    // ThemeStore mode and ONE tap toggles Dark ↔ Light (the
    // picker menu is gone).
    private ImageButton mHeaderTheme;
    // v1.15: the collapsible Profiles section at the bottom of
    // Home — everything the removed Profiles tab held (proxy
    // profile management), reading the same ProfileManager.
    // v1.22: the UA profile list that also lived here is gone —
    // the section's User Agent part is ONE row opening the
    // browser's User Agent screen (UA picking lives in exactly
    // one place).
    private View mProfilesBody;
    private ImageView mProfilesChev;
    private LinearLayout mHomeProfList;
    private boolean mProfilesExpanded;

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
        mAppsStrip = root.findViewById(R.id.home_apps_strip);
        mDot = root.findViewById(R.id.status_dot);
        mConnect = root.findViewById(R.id.btn_connect);
        mGlow = root.findViewById(R.id.home_glow);
        mLogo = root.findViewById(R.id.home_logo);
        mWordSocks = root.findViewById(R.id.home_word_socks);
        mProfileList = root.findViewById(R.id.profile_list);
        mHeaderTheme = root.findViewById(R.id.btn_header_theme);
        // v1.21: sticky header shadow — flat while the screen is
        // at rest at the top, a soft elevation as soon as content
        // scrolls beneath the pinned header.
        mHeader = root.findViewById(R.id.home_header);
        mHomeScroll = root.findViewById(R.id.home_scroll);
        if (mHeader != null && mHomeScroll != null) {
            mHomeScroll.getViewTreeObserver()
                    .addOnScrollChangedListener(() -> {
                        boolean scrolled = mHomeScroll.getScrollY() > 0;
                        if (scrolled != mHeaderElevated) {
                            mHeaderElevated = scrolled;
                            mHeader.animate()
                                    .translationZ(scrolled ? dp(8) : 0f)
                                    .setDuration(150)
                                    .start();
                        }
                    });
        }
        // v1.16: ONE tap flips Dark ↔ Light — no picker menu, no
        // System mode (Pobitra's order). The spread animation
        // (ThemeTransition) fires from this button.
        mHeaderTheme.setOnClickListener(v -> {
            if (getActivity() == null) {
                return;
            }
            int next = ThemeStore.getMode(getActivity())
                    == ThemeStore.MODE_LIGHT
                    ? ThemeStore.MODE_DARK : ThemeStore.MODE_LIGHT;
            ThemeTransition.switchMode(getActivity(), next, v);
        });
        refreshHeaderThemeIcon();

        // v1.15: the collapsible Profiles section (bottom of Home).
        mProfilesBody = root.findViewById(R.id.home_profiles_body);
        mProfilesChev = root.findViewById(R.id.home_profiles_chev);
        mHomeProfList = root.findViewById(R.id.home_prof_list);
        root.findViewById(R.id.home_profiles_header).setOnClickListener(v -> {
            mProfilesExpanded = !mProfilesExpanded;
            mProfilesBody.setVisibility(mProfilesExpanded
                    ? View.VISIBLE : View.GONE);
            mProfilesChev.setRotation(mProfilesExpanded ? 90f : 0f);
            if (mProfilesExpanded) {
                refreshHomeProfiles();
            }
        });
        root.findViewById(R.id.home_prof_add).setOnClickListener(v -> addProfile());
        root.findViewById(R.id.home_prof_del).setOnClickListener(v -> chooseDeleteProfile());
        root.findViewById(R.id.home_ua_open).setOnClickListener(v -> {
            if (getActivity() instanceof MainActivity) {
                ((MainActivity) getActivity()).openBrowserUaPicker();
            }
        });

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
        root.findViewById(R.id.btn_scan).setOnClickListener(v -> launchScanner());
        root.findViewById(R.id.btn_paste).setOnClickListener(v -> pasteProxy());
        root.findViewById(R.id.hero_card).setOnClickListener(v -> editProxy());
        mRowApps.setOnClickListener(v -> {
            Intent i = new Intent(getActivity(), AppPickerActivity.class);
            i.putExtra(AppPickerActivity.EXTRA_PROFILE, mProfile.getName());
            startActivity(i);
        });
        // v1.21: the Per-app Proxy ON/OFF switch is GONE (Pobitra's
        // order) — the bypass list is always live: no apps picked
        // means everything rides the tunnel, picked apps bypass.
        // Utility.startVpn forces the engine into bypass mode with
        // the current list, so there is no flag left to toggle.

        refreshProfileUi();
        return root;
    }

    @Override
    public void onResume() {
        super.onResume();
        // The settings screen may have edited the profile meanwhile.
        mProfile = mManager.getDefault();
        refreshProfileUi();
        refreshHeaderThemeIcon();
        if (mProfilesExpanded) {
            refreshHomeProfiles();
        }
        checkState();
        mHandler.post(mPoll);
    }

    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        if (!hidden && mManager != null && mProfileList != null) {
            // Tab switches are hide/show: another screen may have
            // switched the current profile while Home was hidden.
            mProfile = mManager.getDefault();
            refreshProfileUi();
            refreshHeaderThemeIcon();
            if (mProfilesExpanded) {
                refreshHomeProfiles();
            }
            checkState();
        }
    }

    // ------------------------------------------------------------ theme

    /** The header theme button's face reflects the CURRENT mode:
     *  sun for Light, moon for Dark (the v1.13 drawables; the auto
     *  glyph went with MODE_SYSTEM in v1.16). One tap on the button
     *  toggles to the other mode via ThemeTransition. */
    private void refreshHeaderThemeIcon() {
        if (mHeaderTheme == null || getActivity() == null) {
            return;
        }
        int mode = ThemeStore.getMode(getActivity());
        mHeaderTheme.setImageResource(mode == ThemeStore.MODE_LIGHT
                ? R.drawable.ic_v_sun
                : R.drawable.ic_v_moon);
    }

    // ------------------------------------- profiles section (v1.15)

    /** Render the proxy profile list of the collapsible Profiles
     *  section (the removed Profiles tab's list, same
     *  home_profile_row presentation). Called when the section is
     *  expanded and whenever Home resurfaces with it open. The
     *  section's User Agent row is static (v1.22) and needs no
     *  rendering. */
    private void refreshHomeProfiles() {
        if (getActivity() == null || mManager == null) {
            return;
        }
        // --- proxy profiles ---
        if (mHomeProfList != null) {
            mHomeProfList.removeAllViews();
            LayoutInflater inflater = LayoutInflater.from(getActivity());
            String current = mManager.getDefault().getName();
            String[] names = mManager.getProfiles();
            for (int i = 0; i < names.length; i++) {
                final String name = names[i];
                Profile p = mManager.getProfile(name);
                if (p == null) {
                    continue;
                }
                View row = inflater.inflate(R.layout.home_profile_row, mHomeProfList, false);
                TextView badge = row.findViewById(R.id.row_badge);
                TextView title = row.findViewById(R.id.row_name);
                TextView sub = row.findViewById(R.id.row_sub);
                View check = row.findViewById(R.id.row_check);
                View chev = row.findViewById(R.id.row_chev);
                badge.setText(initials(name));
                title.setText(name);
                sub.setText(String.format(Locale.US, "%s:%d", p.getServer(), p.getPort()));
                boolean isCurrent = name.equals(current);
                check.setVisibility(isCurrent ? View.VISIBLE : View.GONE);
                chev.setVisibility(isCurrent ? View.GONE : View.VISIBLE);
                row.setOnClickListener(v -> {
                    if (!name.equals(mManager.getDefault().getName())) {
                        mManager.switchDefault(name);
                        mProfile = mManager.getDefault();
                        refreshProfileUi();
                        refreshHomeProfiles();
                    }
                });
                mHomeProfList.addView(row);
                if (i < names.length - 1) {
                    View divider = new View(getActivity());
                    LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, 1);
                    dlp.setMargins(dp(68), 0, 0, 0);
                    divider.setLayoutParams(dlp);
                    divider.setBackgroundColor(
                            getResources().getColor(R.color.pp_line_soft));
                    mHomeProfList.addView(divider);
                }
            }
        }
    }

    // Proxy profile add/delete — the removed Profiles tab's flows,
    // unchanged (same dialogs, same ProfileManager calls).
    private void addProfile() {
        final EditText e = new EditText(getActivity());
        e.setSingleLine(true);
        e.setInputType(InputType.TYPE_CLASS_TEXT);
        e.setBackgroundResource(R.drawable.pp_input_bg);
        int pad = dp(12);
        e.setPadding(pad, pad, pad, pad);
        e.setTextColor(getResources().getColor(R.color.pp_text));
        e.setTextSize(16);

        FrameLayout wrap = new FrameLayout(getActivity());
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        int side = dp(20);
        lp.setMargins(side, dp(8), side, dp(4));
        e.setLayoutParams(lp);
        wrap.addView(e);

        new AlertDialog.Builder(getActivity())
                .setTitle(R.string.prof_add)
                .setView(wrap)
                .setPositiveButton(android.R.string.ok, (d, which) -> {
                    String name = e.getText().toString().trim();
                    if (!TextUtils.isEmpty(name)) {
                        Profile p = mManager.addProfile(name);
                        if (p != null) {
                            refreshHomeProfiles();
                            return;
                        }
                    }
                    Toast.makeText(getActivity(),
                            String.format(getString(R.string.err_add_prof), name),
                            Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton(android.R.string.cancel, (d, which) -> {
                })
                .create().show();
    }

    private void chooseDeleteProfile() {
        final String[] names = mManager.getProfiles();
        new AlertDialog.Builder(getActivity())
                .setTitle(R.string.prof_del)
                .setItems(names, (d, which) -> confirmDeleteProfile(names[which]))
                .setNegativeButton(android.R.string.cancel, (d, which) -> {
                })
                .create().show();
    }

    private void confirmDeleteProfile(final String name) {
        new AlertDialog.Builder(getActivity())
                .setTitle(R.string.prof_del)
                .setMessage(String.format(getString(R.string.prof_del_confirm), name))
                .setPositiveButton(android.R.string.ok, (d, which) -> {
                    if (!mManager.removeProfile(name)) {
                        Toast.makeText(getActivity(),
                                getString(R.string.err_del_prof, name),
                                Toast.LENGTH_SHORT).show();
                    } else {
                        mProfile = mManager.getDefault();
                        refreshProfileUi();
                        refreshHomeProfiles();
                    }
                })
                .setNegativeButton(android.R.string.cancel, (d, which) -> {
                })
                .create().show();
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

        rebuildProfileRows();
        refreshAppsStrip();
    }

    /** v1.17: the "Apps without proxy" row shows WHICH apps are
     *  bypassed — up to 3 launcher icons + names, then a "+N"
     *  count for the rest. Runs from refreshProfileUi(), so it is
     *  current on first show, on return from the picker (onResume)
     *  and on profile switches. Apps uninstalled since they were
     *  picked are skipped. With none selected the strip hides and
     *  the row keeps its plain subtitle, exactly as before. */
    private void refreshAppsStrip() {
        if (mAppsStrip == null || mProfile == null || getActivity() == null) {
            return;
        }
        mAppsStrip.removeAllViews();
        List<String> pkgs = new ArrayList<>();
        String list = mProfile.getAppList();
        if (list != null) {
            for (String s : list.split("\n")) {
                if (!s.trim().isEmpty()) {
                    pkgs.add(s.trim());
                }
            }
        }
        if (pkgs.isEmpty()) {
            mAppsStrip.setVisibility(View.GONE);
            return;
        }
        PackageManager pm = getActivity().getPackageManager();
        LayoutInflater inflater = LayoutInflater.from(getActivity());
        int shown = 0;
        int resolved = 0;
        for (String pkg : pkgs) {
            ApplicationInfo info;
            try {
                info = pm.getApplicationInfo(pkg, 0);
            } catch (Exception e) {
                continue; // Uninstalled since it was picked.
            }
            resolved++;
            if (shown >= 3) {
                continue;
            }
            View chip = inflater.inflate(R.layout.home_app_chip, mAppsStrip, false);
            ImageView icon = chip.findViewById(R.id.chip_icon);
            TextView label = chip.findViewById(R.id.chip_label);
            try {
                icon.setImageDrawable(pm.getApplicationIcon(info));
            } catch (Exception ignored) {
                // Label still identifies the app.
            }
            CharSequence name = pm.getApplicationLabel(info);
            label.setText(name != null ? name : pkg);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            if (shown > 0) {
                lp.setMarginStart(dp(10));
            }
            chip.setLayoutParams(lp);
            mAppsStrip.addView(chip);
            shown++;
        }
        if (resolved > shown) {
            TextView more = new TextView(getActivity());
            more.setText("+" + (resolved - shown));
            more.setTextColor(getResources().getColor(R.color.pp_text_secondary));
            more.setTextSize(12);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMarginStart(dp(8));
            more.setLayoutParams(lp);
            mAppsStrip.addView(more);
        }
        mAppsStrip.setVisibility(resolved > 0 ? View.VISIBLE : View.GONE);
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
        // Show/hide eye pinned to the end of the password field (v2.0).
        // The field keeps its own background, text style and behaviour;
        // the wrapper only takes over the field's layout params so the
        // toggle can overlay the field's end. Toggle state is a local:
        // nothing persists, every dialog open starts hidden.
        FrameLayout passWrap = new FrameLayout(getActivity());
        passWrap.setLayoutParams((LinearLayout.LayoutParams) fPass.getLayoutParams());
        fPass.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        fPass.setPadding(dp(12), dp(12), dp(46), dp(12));
        passWrap.addView(fPass);
        final ImageButton eyeBtn = new ImageButton(getActivity());
        eyeBtn.setImageResource(R.drawable.ic_v_eye);
        eyeBtn.setBackgroundColor(Color.TRANSPARENT);
        eyeBtn.setContentDescription(getString(R.string.auth_password_show));
        FrameLayout.LayoutParams eyeLp = new FrameLayout.LayoutParams(dp(40), dp(40),
                android.view.Gravity.END | android.view.Gravity.CENTER_VERTICAL);
        eyeLp.setMarginEnd(dp(4));
        eyeBtn.setLayoutParams(eyeLp);
        eyeBtn.setPadding(dp(8), dp(8), dp(8), dp(8));
        passWrap.addView(eyeBtn);
        box.addView(passWrap);

        final boolean[] passShown = {false};
        eyeBtn.setOnClickListener(v -> {
            passShown[0] = !passShown[0];
            int selStart = fPass.getSelectionStart();
            int selEnd = fPass.getSelectionEnd();
            fPass.setInputType(passShown[0]
                    ? InputType.TYPE_CLASS_TEXT
                            | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
                    : InputType.TYPE_CLASS_TEXT
                            | InputType.TYPE_TEXT_VARIATION_PASSWORD);
            eyeBtn.setImageResource(passShown[0]
                    ? R.drawable.ic_v_eye_off : R.drawable.ic_v_eye);
            eyeBtn.setContentDescription(getString(passShown[0]
                    ? R.string.auth_password_hide : R.string.auth_password_show));
            if (selStart >= 0) {
                fPass.setSelection(selStart, selEnd);
            }
        });

        Runnable applyAuth = () -> {
            boolean on = swAuth.isChecked();
            fUser.setEnabled(on);
            fPass.setEnabled(on);
            eyeBtn.setEnabled(on);
            fUser.setAlpha(on ? 1.0f : 0.45f);
            fPass.setAlpha(on ? 1.0f : 0.45f);
            eyeBtn.setAlpha(on ? 1.0f : 0.45f);
        };
        swAuth.setOnCheckedChangeListener((b, checked) -> applyAuth.run());
        applyAuth.run();

        // v1.9: Paste button at the very TOP of the dialog (above
        // the auth row). One tap reads the clipboard and runs the
        // same ProxyParser as Home's Paste button and the settings
        // screen's, then fills THIS dialog's fields — nothing is
        // written to the profile until OK. A failed parse shows
        // the usual toast and leaves every field untouched.
        LinearLayout pasteBtn = new LinearLayout(getActivity());
        pasteBtn.setOrientation(LinearLayout.HORIZONTAL);
        pasteBtn.setGravity(android.view.Gravity.CENTER);
        pasteBtn.setBackgroundResource(R.drawable.glass_btn);
        pasteBtn.setPadding(dp(12), dp(12), dp(12), dp(12));
        LinearLayout.LayoutParams pasteLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        pasteLp.setMargins(0, 0, 0, dp(14));
        pasteBtn.setLayoutParams(pasteLp);
        ImageView pasteIcon = new ImageView(getActivity());
        pasteIcon.setImageResource(R.drawable.ic_v_paste);
        pasteIcon.setContentDescription(getString(R.string.home_paste));
        pasteIcon.setLayoutParams(new LinearLayout.LayoutParams(dp(22), dp(22)));
        pasteBtn.addView(pasteIcon);
        TextView pasteLabel = new TextView(getActivity());
        pasteLabel.setText(R.string.home_paste);
        pasteLabel.setTextColor(getResources().getColor(R.color.pp_text));
        pasteLabel.setTextSize(14);
        pasteLabel.setTypeface(null, android.graphics.Typeface.BOLD);
        LinearLayout.LayoutParams pasteLabelLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        pasteLabelLp.setMarginStart(dp(8));
        pasteLabel.setLayoutParams(pasteLabelLp);
        pasteBtn.addView(pasteLabel);
        pasteBtn.setOnClickListener(v -> {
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
                Toast.makeText(getActivity(), R.string.paste_fail,
                        Toast.LENGTH_LONG).show();
                return;
            }
            fServer.setText(r.host);
            fServer.setSelection(fServer.getText().length());
            fPort.setText(String.valueOf(r.port));
            if (r.hasAuth()) {
                fUser.setText(r.username != null ? r.username : "");
                fPass.setText(r.password != null ? r.password : "");
            }
            // Fires applyAuth, enabling/disabling the auth fields.
            swAuth.setChecked(r.hasAuth());
            Toast.makeText(getActivity(),
                    getString(R.string.paste_ok, r.host, r.port),
                    Toast.LENGTH_SHORT).show();
        });
        box.addView(pasteBtn, 0);

        ScrollView scroll = new ScrollView(getActivity());
        scroll.addView(box);

        new AlertDialog.Builder(getActivity())
                .setTitle(R.string.home_edit_proxy)
                .setView(scroll)
                .setPositiveButton(android.R.string.ok, (d, which) -> {
                    mProfile.setServer(fServer.getText().toString());
                    // Same rejection as the old port editor: an empty,
                    // unparseable or out-of-range port simply keeps the
                    // previous value.
                    String portText = fPort.getText().toString().trim();
                    if (!portText.isEmpty()) {
                        try {
                            int port = Integer.parseInt(portText);
                            if (port >= 1 && port <= 65535) {
                                mProfile.setPort(port);
                            }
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
                divider.setBackgroundColor(
                        getResources().getColor(R.color.pp_line_soft));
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
        // v1.13: the glow halo, the header logo and the "Socks"
        // wordmark half take the SAME selected state, so the
        // whole Home state language flips at once — green glow +
        // green mark + green "Socks" when connected, red when
        // not. The selectors (connect_glow / logo_state /
        // wordmark_state) do the colour work.
        if (mGlow != null) {
            mGlow.setSelected(mRunning);
        }
        if (mLogo != null) {
            mLogo.setSelected(mRunning);
        }
        if (mWordSocks != null) {
            mWordSocks.setSelected(mRunning);
        }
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
