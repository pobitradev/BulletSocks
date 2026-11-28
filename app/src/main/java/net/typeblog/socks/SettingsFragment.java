package net.typeblog.socks;

import android.app.AlertDialog;
import android.app.Fragment;
import android.os.Bundle;
import android.text.InputType;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.Switch;
import android.widget.TextView;

import net.typeblog.socks.util.Profile;
import net.typeblog.socks.util.ProfileManager;

/**
 * Shadowrocket-style settings screen (mod5; mod6 split; mod7
 * de-duplication; mod10: Connect on Boot moved here from Home). This
 * screen holds the General group (Connect on Boot), the Advanced group
 * (Route, DNS server/port, UDP forwarding + gateway, IPv6) and About.
 * Connection fields (server / port / auth) are edited from the Home
 * proxy card, the per-app switch and the Apps-without-proxy entry live
 * on Home, connecting is owned by the Home connect button, QR scanning
 * lives on Home only (mod8: this screen's action bar carries no actions
 * at all), and profile management lives in {@link ProfilesFragment} —
 * every option in exactly one place.
 *
 * Pure front-end: every value is read from and written to the current
 * {@link Profile} (ProfileManager / SharedPreferences keys unchanged).
 * No storage keys or connect paths changed.
 */
public class SettingsFragment extends Fragment {
    private ProfileManager mManager;
    private Profile mProfile;

    private TextView mValRoute, mValDns, mValDnsPort, mValUdpGw, mValVersion;
    private Switch mSwAuto, mSwUdp, mSwIpv6;
    private View mRowUdpGw;

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        mManager = new ProfileManager(getActivity().getApplicationContext());
        mProfile = mManager.getDefault();
    }

    @Override
    public View onCreateView(LayoutInflater inflater, ViewGroup container,
                             Bundle savedInstanceState) {
        View root = inflater.inflate(R.layout.fragment_settings, container, false);

        mValRoute = root.findViewById(R.id.val_route);
        mValDns = root.findViewById(R.id.val_dns);
        mValDnsPort = root.findViewById(R.id.val_dnsport);
        mValUdpGw = root.findViewById(R.id.val_udpgw);
        mValVersion = root.findViewById(R.id.val_version);
        mSwAuto = root.findViewById(R.id.sw_auto);
        mSwUdp = root.findViewById(R.id.sw_udp);
        mSwIpv6 = root.findViewById(R.id.sw_ipv6);
        mRowUdpGw = root.findViewById(R.id.row_udpgw);

        root.findViewById(R.id.row_route).setOnClickListener(v -> editRoute());
        root.findViewById(R.id.row_dns).setOnClickListener(v -> editDns());
        root.findViewById(R.id.row_dnsport).setOnClickListener(v -> editDnsPort());
        mRowUdpGw.setOnClickListener(v -> editUdpGw());

        // Same Profile key Home's quick toggle used to write (mod10 move).
        mSwAuto.setOnCheckedChangeListener((b, checked) ->
                mProfile.setAutoConnect(checked));
        mSwUdp.setOnCheckedChangeListener((b, checked) -> {
            mProfile.setHasUDP(checked);
            applyDependencies();
        });
        mSwIpv6.setOnCheckedChangeListener((b, checked) -> mProfile.setHasIPv6(checked));

        mValVersion.setText(BuildConfig.VERSION_NAME);
        reload();
        return root;
    }

    @Override
    public void onResume() {
        super.onResume();
        // Home or the Profiles tab may have switched or edited the
        // profile while we were hidden.
        mProfile = mManager.getDefault();
        reload();
    }

    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        if (!hidden && mValRoute != null) {
            // Tab switches are hide/show, so onResume alone would miss a
            // profile switch made on the Profiles tab.
            mProfile = mManager.getDefault();
            reload();
        }
    }

    // ------------------------------------------------------------ binding

    private void reload() {
        if (mProfile == null) {
            mProfile = mManager.getDefault();
        }
        mValRoute.setText(routeLabel(mProfile.getRoute()));
        mValDns.setText(mProfile.getDns());
        mValDnsPort.setText(String.valueOf(mProfile.getDnsPort()));
        mValUdpGw.setText(mProfile.getUDPGW());

        // The switch listeners write the value straight back to the
        // profile; Profile setters are idempotent, so firing them while
        // reloading the same value is harmless.
        mSwAuto.setChecked(mProfile.autoConnect());
        mSwUdp.setChecked(mProfile.hasUDP());
        mSwIpv6.setChecked(mProfile.hasIPv6());
        applyDependencies();
    }

    private void applyDependencies() {
        boolean enabled = mProfile.hasUDP();
        mRowUdpGw.setEnabled(enabled);
        mRowUdpGw.setAlpha(enabled ? 1.0f : 0.45f);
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

    // ------------------------------------------------------------ editors

    private interface OnTextOk {
        void onOk(String text);
    }

    /** Shadowrocket-style edit sheet: one rounded input in a themed dialog. */
    private void editTextDialog(int titleRes, String initial, int inputType,
                                  final OnTextOk cb) {
        final EditText e = new EditText(getActivity());
        e.setSingleLine(true);
        e.setInputType(inputType);
        e.setText(initial);
        e.setSelection(e.getText().length());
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
                .setTitle(titleRes)
                .setView(wrap)
                .setPositiveButton(android.R.string.ok,
                        (d, which) -> cb.onOk(e.getText().toString()))
                .setNegativeButton(android.R.string.cancel, (d, which) -> {
                })
                .create().show();
    }

    private void editRoute() {
        final String[] labels = getResources().getStringArray(R.array.adv_routes);
        final String[] values = getResources().getStringArray(R.array.adv_routes_values);
        int checked = 0;
        for (int i = 0; i < values.length; i++) {
            if (values[i].equals(mProfile.getRoute())) {
                checked = i;
                break;
            }
        }
        new AlertDialog.Builder(getActivity())
                .setTitle(R.string.adv_route)
                .setSingleChoiceItems(labels, checked, (d, which) -> {
                    mProfile.setRoute(values[which]);
                    reload();
                    d.dismiss();
                })
                .setNegativeButton(android.R.string.cancel, (d, which) -> {
                })
                .create().show();
    }

    private void editDns() {
        editTextDialog(R.string.adv_dns, mProfile.getDns(),
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI,
                text -> {
                    mProfile.setDns(text);
                    reload();
                });
    }

    private void editDnsPort() {
        editTextDialog(R.string.adv_dns_port, String.valueOf(mProfile.getDnsPort()),
                InputType.TYPE_CLASS_NUMBER,
                text -> {
                    if (TextUtils.isEmpty(text)) {
                        return;
                    }
                    try {
                        mProfile.setDnsPort(Integer.parseInt(text));
                    } catch (NumberFormatException ignored) {
                        return;
                    }
                    reload();
                });
    }

    private void editUdpGw() {
        editTextDialog(R.string.udp_gw, mProfile.getUDPGW(),
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI,
                text -> {
                    mProfile.setUDPGW(text);
                    reload();
                });
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
