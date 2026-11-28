package net.typeblog.socks;

import android.app.Activity;
import android.app.Fragment;
import android.app.FragmentManager;
import android.graphics.PorterDuff;
import android.os.Bundle;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;

/**
 * Shell activity: a floating glass tab bar switching between four
 * dedicated screens (mod6 split; mod8 adds IP Details) — HomeFragment
 * (connect + quick switcher), ProfilesFragment (profile management
 * only), IpDetailsFragment (native ProxyPulse-backed IP lookup) and
 * SettingsFragment (settings groups for the current profile).
 * Fragments are added once and hide/shown so their state survives.
 */
public class MainActivity extends Activity {
    private static final String TAG_HOME = "home";
    private static final String TAG_PROFILES = "profiles";
    private static final String TAG_IPD = "ipdetails";
    private static final String TAG_SETTINGS = "settings";

    private Fragment mHome, mProfiles, mIpDetails, mSettings;
    private View[] mTabs;
    private ImageView[] mTabIcons;
    private TextView[] mTabLabels;
    private int mTab = 0;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        FragmentManager fm = getFragmentManager();
        if (savedInstanceState == null) {
            mHome = new HomeFragment();
            mProfiles = new ProfilesFragment();
            mIpDetails = new IpDetailsFragment();
            mSettings = new SettingsFragment();
            fm.beginTransaction()
                    .add(R.id.content_container, mSettings, TAG_SETTINGS)
                    .add(R.id.content_container, mIpDetails, TAG_IPD)
                    .add(R.id.content_container, mProfiles, TAG_PROFILES)
                    .add(R.id.content_container, mHome, TAG_HOME)
                    .hide(mSettings)
                    .hide(mIpDetails)
                    .hide(mProfiles)
                    .commit();
            mProfiles.setMenuVisibility(false);
            mIpDetails.setMenuVisibility(false);
            mSettings.setMenuVisibility(false);
        } else {
            mHome = fm.findFragmentByTag(TAG_HOME);
            mProfiles = fm.findFragmentByTag(TAG_PROFILES);
            mIpDetails = fm.findFragmentByTag(TAG_IPD);
            mSettings = fm.findFragmentByTag(TAG_SETTINGS);
            mTab = savedInstanceState.getInt("tab", 0);
        }

        mTabs = new View[]{
                findViewById(R.id.tab_home),
                findViewById(R.id.tab_profiles),
                findViewById(R.id.tab_ipdetails),
                findViewById(R.id.tab_settings)};
        mTabIcons = new ImageView[]{
                findViewById(R.id.tab_home_icon),
                findViewById(R.id.tab_profiles_icon),
                findViewById(R.id.tab_ipdetails_icon),
                findViewById(R.id.tab_settings_icon)};
        mTabLabels = new TextView[]{
                findViewById(R.id.tab_home_label),
                findViewById(R.id.tab_profiles_label),
                findViewById(R.id.tab_ipdetails_label),
                findViewById(R.id.tab_settings_label)};

        for (int i = 0; i < mTabs.length; i++) {
            final int idx = i;
            mTabs[i].setOnClickListener(v -> selectTab(idx));
        }

        selectTab(mTab);
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt("tab", mTab);
    }

    /** Kept for callers that jump straight to the settings tab. */
    public void showSettings() {
        selectTab(3);
    }

    /** Used by the settings screen's current-profile row. */
    public void showProfiles() {
        selectTab(1);
    }

    private void selectTab(int idx) {
        mTab = idx;
        Fragment[] frags = {mHome, mProfiles, mIpDetails, mSettings};

        android.app.FragmentTransaction ft = getFragmentManager().beginTransaction()
                .setCustomAnimations(android.R.animator.fade_in, android.R.animator.fade_out);
        for (int i = 0; i < frags.length; i++) {
            if (i == idx) {
                ft.show(frags[i]);
            } else {
                ft.hide(frags[i]);
            }
            frags[i].setMenuVisibility(i == idx);
        }
        ft.commit();
        invalidateOptionsMenu();
        if (idx == 0) {
            // Home carries its own in-screen brand header (logo +
            // wordmark), so the action bar is hidden entirely there —
            // an emptied title still left a tall blank strip (mod10).
            // The other tabs keep their titled bars.
            getActionBar().hide();
        } else {
            getActionBar().show();
            getActionBar().setTitle(idx == 1 ? R.string.tab_profiles
                    : idx == 2 ? R.string.tab_ip_details : R.string.tab_settings);
        }

        int active = getResources().getColor(R.color.pp_brand_text);
        int inactive = getResources().getColor(R.color.pp_muted);
        for (int i = 0; i < mTabs.length; i++) {
            boolean sel = i == idx;
            mTabLabels[i].setTextColor(sel ? active : inactive);
            // Tab icons are single-colour vectors: tint by state.
            mTabIcons[i].setColorFilter(sel ? active : inactive, PorterDuff.Mode.SRC_IN);
            mTabIcons[i].setAlpha(1.0f);
        }
    }
}
