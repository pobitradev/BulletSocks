package net.typeblog.socks;

import android.app.Activity;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.ListView;
import android.widget.TextView;

import java.util.Locale;

import net.typeblog.socks.util.Profile;
import net.typeblog.socks.util.ProfileManager;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Lets the user pick installed apps that should NOT use the proxy
 * (they connect directly). Selections are stored in the profile's
 * existing newline-separated app list, so the VPN service keeps
 * working exactly as before (bypass / disallowed semantics).
 */
public class AppPickerActivity extends Activity {
    public static final String EXTRA_PROFILE = "profile_name";

    private Profile mProfile;
    private final Set<String> mSelected = new HashSet<>();
    private final List<AppItem> mAllApps = new ArrayList<>();
    private final List<AppItem> mVisibleApps = new ArrayList<>();
    private AppAdapter mAdapter;
    private String mQuery = "";

    private static class AppItem {
        String pkg;
        String label;
        Drawable icon;
    }

    private class AppAdapter extends ArrayAdapter<AppItem> {
        AppAdapter(Context context, List<AppItem> apps) {
            super(context, 0, apps);
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            View v = convertView;
            if (v == null) {
                v = LayoutInflater.from(getContext()).inflate(R.layout.app_picker_item, parent, false);
            }

            AppItem item = getItem(position);
            ImageView icon = v.findViewById(R.id.app_icon);
            TextView label = v.findViewById(R.id.app_label);
            TextView pkg = v.findViewById(R.id.app_pkg);
            CheckBox check = v.findViewById(R.id.app_check);

            icon.setImageDrawable(item.icon);
            label.setText(item.label);
            pkg.setText(item.pkg);
            check.setChecked(mSelected.contains(item.pkg));
            return v;
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.app_picker);
        setTitle(R.string.adv_app_picker);

        String name = getIntent().getStringExtra(EXTRA_PROFILE);
        ProfileManager manager = new ProfileManager(getApplicationContext());
        mProfile = name != null ? manager.getProfile(name) : manager.getDefault();

        for (String p : mProfile.getAppList().split("\n")) {
            if (!TextUtils.isEmpty(p.trim())) {
                mSelected.add(p.trim());
            }
        }

        ListView list = findViewById(R.id.app_list);
        mAdapter = new AppAdapter(this, mVisibleApps);
        list.setAdapter(mAdapter);
        list.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override
            public void onItemClick(AdapterView<?> parent, View view, int position, long id) {
                // Checkbox state always comes from mSelected (keyed by
                // package name), never from row positions, so toggling
                // while a search filter is active stays correct.
                AppItem item = mAdapter.getItem(position);
                if (item == null) {
                    return;
                }
                if (mSelected.contains(item.pkg)) {
                    mSelected.remove(item.pkg);
                } else {
                    mSelected.add(item.pkg);
                }
                saveSelection();
                mAdapter.notifyDataSetChanged();
            }
        });

        EditText search = findViewById(R.id.app_search);
        search.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                mQuery = s == null ? "" : s.toString().trim().toLowerCase(Locale.US);
                applyFilter();
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });

        loadApps();
    }

    private void applyFilter() {
        mVisibleApps.clear();
        for (AppItem item : mAllApps) {
            if (mQuery.isEmpty()
                    || item.label.toLowerCase(Locale.US).contains(mQuery)
                    || item.pkg.toLowerCase(Locale.US).contains(mQuery)) {
                mVisibleApps.add(item);
            }
        }
        if (mAdapter != null) {
            mAdapter.notifyDataSetChanged();
        }
    }

    private void saveSelection() {
        List<String> sorted = new ArrayList<>(mSelected);
        Collections.sort(sorted);
        mProfile.setAppList(TextUtils.join("\n", sorted));
    }

    private void loadApps() {
        new Thread(new Runnable() {
            @Override
            public void run() {
                PackageManager pm = getPackageManager();
                List<ApplicationInfo> installed = pm.getInstalledApplications(0);
                final List<AppItem> loaded = new ArrayList<>();

                for (ApplicationInfo info : installed) {
                    if (info.packageName.equals(getPackageName())) {
                        // SocksDroid itself is always excluded from the VPN anyway.
                        continue;
                    }

                    AppItem item = new AppItem();
                    item.pkg = info.packageName;
                    CharSequence label = pm.getApplicationLabel(info);
                    item.label = label != null ? label.toString() : info.packageName;
                    try {
                        item.icon = pm.getApplicationIcon(info);
                    } catch (Exception e) {
                        item.icon = null;
                    }
                    loaded.add(item);
                }

                Collections.sort(loaded, new Comparator<AppItem>() {
                    @Override
                    public int compare(AppItem a, AppItem b) {
                        return a.label.compareToIgnoreCase(b.label);
                    }
                });

                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        mAllApps.clear();
                        mAllApps.addAll(loaded);
                        applyFilter();
                    }
                });
            }
        }).start();
    }
}
