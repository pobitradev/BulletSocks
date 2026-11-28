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
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import net.typeblog.socks.util.Profile;
import net.typeblog.socks.util.ProfileManager;

import java.util.Locale;

/**
 * Profiles tab (mod6): Shadowrocket-style config list. ONLY profile
 * management lives here — the profile list (tap to make current),
 * Add Profile and Delete Profile. Connection / advanced settings for
 * the current profile live on the Settings tab; Home keeps its own
 * quick-switcher list. Everything reads and writes the same
 * {@link Profile} / {@link ProfileManager} storage as before.
 */
public class ProfilesFragment extends Fragment {

    private ProfileManager mManager;
    private LinearLayout mList;

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        mManager = new ProfileManager(getActivity().getApplicationContext());
    }

    @Override
    public View onCreateView(LayoutInflater inflater, ViewGroup container,
                             Bundle savedInstanceState) {
        View root = inflater.inflate(R.layout.fragment_profiles, container, false);
        mList = root.findViewById(R.id.profile_list);
        root.findViewById(R.id.row_add_profile).setOnClickListener(v -> addProfile());
        root.findViewById(R.id.row_del_profile).setOnClickListener(v -> chooseDeleteProfile());
        refresh();
        return root;
    }

    @Override
    public void onResume() {
        super.onResume();
        refresh();
    }

    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        if (!hidden) {
            // Another tab may have switched the current profile.
            refresh();
        }
    }

    // ------------------------------------------------------------ list

    /** Same row presentation as Home's quick switcher (home_profile_row). */
    private void refresh() {
        if (mList == null || mManager == null || getActivity() == null) {
            return;
        }
        mList.removeAllViews();
        LayoutInflater inflater = LayoutInflater.from(getActivity());
        String current = mManager.getDefault().getName();
        String[] names = mManager.getProfiles();

        for (int i = 0; i < names.length; i++) {
            final String name = names[i];
            Profile p = mManager.getProfile(name);
            if (p == null) {
                continue;
            }
            View row = inflater.inflate(R.layout.home_profile_row, mList, false);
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
                    refresh();
                }
            });
            mList.addView(row);

            if (i < names.length - 1) {
                View divider = new View(getActivity());
                LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, 1);
                dlp.setMargins(dp(68), 0, 0, 0);
                divider.setLayoutParams(dlp);
                divider.setBackgroundColor(0x14EAF2FF);
                mList.addView(divider);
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

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    // ------------------------------------------------------------ add/del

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
                            refresh();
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
                        refresh();
                    }
                })
                .setNegativeButton(android.R.string.cancel, (d, which) -> {
                })
                .create().show();
    }
}
