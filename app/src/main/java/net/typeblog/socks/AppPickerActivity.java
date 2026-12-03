package net.typeblog.socks;

import android.app.Activity;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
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
    // v1.11: force the stored Day/Night configuration (ThemeStore)
    // so the Astryx colour tokens resolve for the chosen theme.
    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(net.typeblog.socks.util.ThemeStore.wrap(base));
    }

    public static final String EXTRA_PROFILE = "profile_name";

    private Profile mProfile;
    private final Set<String> mSelected = new HashSet<>();
    private final List<AppItem> mAllApps = new ArrayList<>();
    private final List<AppItem> mVisibleApps = new ArrayList<>();
    private AppAdapter mAdapter;
    private String mQuery = "";
    /** v1.14: the loading overlay in the list card — visible
     *  until loadApps() delivers the real list. */
    private View mLoading;

    /** v1.18: bypassed (selected) apps are pinned to the top of
     *  the list. A toggle updates the row's check disc at once,
     *  but the re-sort itself is deferred until the interaction
     *  settles (RESORT_DELAY_MS after the last toggle), so the
     *  list never jumps under the user's finger mid-scroll. */
    private static final long RESORT_DELAY_MS = 900;
    private final Handler mHandler = new Handler(Looper.getMainLooper());
    private final Runnable mResortRunnable = new Runnable() {
        @Override
        public void run() {
            sortAllApps();
            applyFilter();
        }
    };

    /** Selected first, alphabetical (by label) within each group. */
    private static Comparator<AppItem> selectedFirst(final Set<String> selected) {
        return new Comparator<AppItem>() {
            @Override
            public int compare(AppItem a, AppItem b) {
                boolean aSel = selected.contains(a.pkg);
                boolean bSel = selected.contains(b.pkg);
                if (aSel != bSel) {
                    return aSel ? -1 : 1;
                }
                return a.label.compareToIgnoreCase(b.label);
            }
        };
    }

    private void sortAllApps() {
        Collections.sort(mAllApps, selectedFirst(mSelected));
    }

    private void scheduleResort() {
        mHandler.removeCallbacks(mResortRunnable);
        mHandler.postDelayed(mResortRunnable, RESORT_DELAY_MS);
    }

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

            // v1.17: never leave a row icon-less — fall back to the
            // system default app icon when this app's launcher icon
            // could not be loaded.
            icon.setImageDrawable(item.icon != null ? item.icon
                    : getContext().getResources()
                            .getDrawable(android.R.drawable.sym_def_app_icon));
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

        mLoading = findViewById(R.id.app_loading);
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
                // Check disc flips immediately; the row joins its
                // new group once the interaction settles (v1.18).
                mAdapter.notifyDataSetChanged();
                scheduleResort();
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

    @Override
    protected void onResume() {
        super.onResume();
        // v1.18: returning to the picker always shows the current
        // selection pinned on top, even if a deferred re-sort from
        // a toggle has not fired yet.
        if (!mAllApps.isEmpty()) {
            mHandler.removeCallbacks(mResortRunnable);
            sortAllApps();
            applyFilter();
        }
    }

    @Override
    protected void onDestroy() {
        mHandler.removeCallbacks(mResortRunnable);
        super.onDestroy();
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
        // Snapshot the selection on the UI thread: the sort below
        // runs on the loader thread, mSelected is UI-thread state.
        final Set<String> selectedSnapshot = new HashSet<>(mSelected);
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

                // v1.18: bypassed apps first, alphabetical within
                // each group — opening the picker shows at a
                // glance what is bypassed. With nothing selected
                // this is exactly the old alphabetical list.
                Collections.sort(loaded, selectedFirst(selectedSnapshot));

                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        // v1.14: the real list is here — the
                        // loading state leaves in the same frame
                        // the rows land.
                        if (mLoading != null) {
                            mLoading.setVisibility(View.GONE);
                        }
                        mAllApps.clear();
                        mAllApps.addAll(loaded);
                        applyFilter();
                    }
                });
            }
        }).start();
    }
}
