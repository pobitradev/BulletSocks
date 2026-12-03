package net.typeblog.socks;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.Fragment;
import android.app.FragmentManager;
import android.content.Context;
import android.graphics.PorterDuff;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.PathInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

/**
 * Shell activity: a floating glass tab bar switching between four
 * dedicated screens (mod6 split; mod8 adds IP Details; v1.3 adds the
 * Browser; v1.15 removes the Profiles tab — profile management now
 * lives in the collapsible Profiles section at the bottom of Home)
 * — HomeFragment (connect + quick switcher + profiles section),
 * BrowserFragment (built-in browser with UA profiles),
 * IpDetailsFragment
 * (native ProxyPulse-backed IP lookup) and SettingsFragment
 * (settings groups for the current profile).
 * Tab order (v1.15): Home, Browser, IP Details, Settings.
 * All wiring below uses the TAB_* constants, never raw positions.
 * Fragments are added once and hide/shown so their state survives —
 * except the Browser, which since v1.4 is added lazily on first use
 * so its WebView/webkit work can never run during app startup.
 * v1.11 (tray smoothness): the tray gains a gliding selection pill,
 * tab switches use a short custom crossfade instead of the
 * framework's long fades, and Browser creation is posted a frame
 * past the switch so it cannot hitch the animation.
 */
public class MainActivity extends Activity {
    // v1.11: force the stored Day/Night configuration (ThemeStore)
    // so the Astryx colour tokens resolve for the chosen theme.
    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(net.typeblog.socks.util.ThemeStore.wrap(base));
    }

    // Tab indices, in bar order. Named so a future reorder touches
    // only these values and the array initialisers below.
    private static final int TAB_HOME = 0;
    private static final int TAB_BROWSER = 1;
    private static final int TAB_IPD = 2;
    private static final int TAB_SETTINGS = 3;

    private static final String TAG_HOME = "home";
    private static final String TAG_IPD = "ipdetails";
    private static final String TAG_BROWSER = "browser";
    private static final String TAG_SETTINGS = "settings";

    private Fragment mHome, mIpDetails, mBrowser, mSettings;
    private View[] mTabs;
    private ImageView[] mTabIcons;
    private TextView[] mTabLabels;
    private int mTab = 0;

    // v1.7 auto-hide: while the Browser tab's chrome is hidden,
    // the floating tab bar slides off-screen and the content
    // container's bottom margin (84dp in the layout) animates to
    // 0 so the page is truly full-screen. Only BrowserFragment
    // drives this; every other tab forces the bar back.
    private View mTabBar;
    private View mContent;
    private boolean mTabBarHidden;

    // v1.11 tray glide: the selection pill inside the tray, its
    // running animator, and whether it has been placed yet (the
    // first placement is instant, later ones glide).
    private View mTabPill;
    private ValueAnimator mPillAnim;
    private boolean mPillPlaced;
    // v1.11: a Browser lazy-creation post is outstanding.
    private boolean mBrowserCreating;
    // v1.15: Home's "＋ Add New Profile" (UA) asks the browser to
    // open its setup flow; when the browser does not exist yet the
    // request waits here and is consumed when creation completes.
    private boolean mPendingUaPicker;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        // v1.15: if a theme switch just recreated us, run the
        // spread reveal over the new theme (no-op otherwise).
        net.typeblog.socks.util.ThemeTransition.maybeAnimate(this);
        mTabBar = findViewById(R.id.tab_bar);
        mContent = findViewById(R.id.content_container);
        mTabPill = findViewById(R.id.tab_pill);
        // Rotation / resize: re-place the pill on the current tab
        // without animation — the tray itself never re-measures
        // during a switch, only on real geometry changes.
        mTabBar.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, orr, ob) -> {
            if ((r - l) != (orr - ol)) {
                movePill(mTab, false);
            }
        });

        FragmentManager fm = getFragmentManager();
        if (savedInstanceState == null) {
            mHome = new HomeFragment();
            mIpDetails = new IpDetailsFragment();
            // v1.4: the Browser fragment is NOT created here. v1.3
            // added it in this startup transaction, and an added
            // fragment's view is created even while hidden — so the
            // browser's first-frame work (WebView inflation,
            // androidx.webkit proxy setup) ran at every app launch and
            // a failure there force-closed the whole app before Home
            // appeared. It is now created lazily in selectTab(), on
            // first tap of the Browser tab only.
            mSettings = new SettingsFragment();
            fm.beginTransaction()
                    .add(R.id.content_container, mSettings, TAG_SETTINGS)
                    .add(R.id.content_container, mIpDetails, TAG_IPD)
                    .add(R.id.content_container, mHome, TAG_HOME)
                    .hide(mSettings)
                    .hide(mIpDetails)
                    .commit();
            mIpDetails.setMenuVisibility(false);
            mSettings.setMenuVisibility(false);
        } else {
            mHome = fm.findFragmentByTag(TAG_HOME);
            mIpDetails = fm.findFragmentByTag(TAG_IPD);
            mBrowser = fm.findFragmentByTag(TAG_BROWSER);
            mSettings = fm.findFragmentByTag(TAG_SETTINGS);
            mTab = savedInstanceState.getInt("tab", 0);
            // v1.15: the tray shrank from 5 tabs to 4 — a state
            // bundle saved by v1.14 can carry index 4 (the old
            // Settings slot), which is now out of range. Clamp it
            // to Home so a restore can never land on a blank
            // screen. In-range values now name a different tab
            // than they did in v1.14, but every one is a real tab.
            if (mTab < 0 || mTab >= 4) {
                mTab = TAB_HOME;
            }
        }

        mTabs = new View[]{
                findViewById(R.id.tab_home),
                findViewById(R.id.tab_browser),
                findViewById(R.id.tab_ipdetails),
                findViewById(R.id.tab_settings)};
        mTabIcons = new ImageView[]{
                findViewById(R.id.tab_home_icon),
                findViewById(R.id.tab_browser_icon),
                findViewById(R.id.tab_ipdetails_icon),
                findViewById(R.id.tab_settings_icon)};
        mTabLabels = new TextView[]{
                findViewById(R.id.tab_home_label),
                findViewById(R.id.tab_browser_label),
                findViewById(R.id.tab_ipdetails_label),
                findViewById(R.id.tab_settings_label)};

        for (int i = 0; i < mTabs.length; i++) {
            final int idx = i;
            mTabs[i].setOnClickListener(v -> selectTab(idx));
        }

        selectTab(mTab);
    }

    @Override
    protected void onDestroy() {
        // v1.15: no theme-transition snapshot/overlay may outlive
        // the activity.
        net.typeblog.socks.util.ThemeTransition.cleanup(this);
        super.onDestroy();
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt("tab", mTab);
    }

    /**
     * v1.10 Back fix. Until now this activity never overrode
     * onBackPressed at all: the shell's fragments are hide/show
     * with no back stack, so the platform default — finish the
     * activity — fired from EVERY screen, and in the Browser tab
     * Back exited the app instead of closing the browser's open
     * layer or going back a page (Pobitra's bug report). Now,
     * while the Browser tab is current, the press is offered to
     * BrowserFragment.handleBack() first (tab switcher → menu →
     * find bar → source overlay → sub-views → active tab's
     * WebView history). When it declines — and on every other main
     * tab, whose only layers are real dialogs that consume Back
     * themselves — the normal default below applies unchanged.
     */
    @Override
    public void onBackPressed() {
        try {
            if (mTab == TAB_BROWSER && mBrowser instanceof BrowserFragment
                    && ((BrowserFragment) mBrowser).handleBack()) {
                return;
            }
        } catch (Throwable ignored) {
            // Back routing must never crash the shell.
        }
        super.onBackPressed();
    }

    /**
     * v1.10: volume-key scrolling (a browser setting, off by
     * default). While the Browser tab is current and the option is
     * on, BrowserFragment consumes volume keys to scroll the page;
     * everywhere else the keys keep their normal volume behaviour.
     */
    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_VOLUME_UP
                || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) {
            try {
                if (mTab == TAB_BROWSER && mBrowser instanceof BrowserFragment
                        && ((BrowserFragment) mBrowser).handleVolumeKey(
                                keyCode == KeyEvent.KEYCODE_VOLUME_UP)) {
                    return true;
                }
            } catch (Throwable ignored) {
                // Fall through to normal volume behaviour.
            }
        }
        return super.onKeyDown(keyCode, event);
    }

    /** Kept for callers that jump straight to the settings tab. */
    public void showSettings() {
        selectTab(TAB_SETTINGS);
    }

    /**
     * v1.22: Home's Profiles-section "User Agent" row — jump to
     * the Browser tab and open its User Agent screen (the one
     * simple picker). Browser creation is lazy and posted, so
     * when the fragment does not exist yet the request is parked
     * in mPendingUaPicker and consumed by
     * scheduleBrowserCreation() when creation completes.
     */
    public void openBrowserUaPicker() {
        if (mBrowser instanceof BrowserFragment) {
            selectTab(TAB_BROWSER);
            ((BrowserFragment) mBrowser).openUaPickerFromHome();
        } else {
            mPendingUaPicker = true;
            selectTab(TAB_BROWSER);
        }
    }

    private void selectTab(int idx) {
        mTab = idx;
        // v1.7: auto-hide belongs to the Browser tab only — any
        // other tab gets the tab bar back immediately, no matter
        // what state the browser left it in.
        if (idx != TAB_BROWSER) {
            setTabBarHidden(false, false);
        }
        // v1.4: lazy Browser creation (see onCreate). v1.11 tray
        // smoothness: creation used to run executePendingTransactions()
        // synchronously on the tap, so WebView inflation hitched the
        // switch itself. It is now POSTED — this switch (pill glide +
        // crossfade) runs first and the browser is added a frame
        // later by scheduleBrowserCreation(), which re-runs this
        // method to show it. Until then the content area simply
        // shows the window background (pp_bg — never a white flash).
        if (idx == TAB_BROWSER && mBrowser == null) {
            scheduleBrowserCreation();
        }
        Fragment[] frags = {mHome, mBrowser, mIpDetails, mSettings};

        android.app.FragmentTransaction ft = getFragmentManager().beginTransaction()
                .setCustomAnimations(R.animator.tab_fade_in, R.animator.tab_fade_out);
        for (int i = 0; i < frags.length; i++) {
            if (frags[i] == null) {
                continue;
            }
            if (i == idx) {
                ft.show(frags[i]);
            } else {
                ft.hide(frags[i]);
            }
            frags[i].setMenuVisibility(i == idx);
        }
        ft.commit();
        invalidateOptionsMenu();
        if (idx == TAB_HOME || idx == TAB_BROWSER) {
            // Home carries its own in-screen brand header (logo +
            // wordmark), so the action bar is hidden entirely there —
            // an emptied title still left a tall blank strip (mod10).
            // v1.6: the Browser tab hides it too — a real browser has
            // no app title over the page; the tab starts directly
            // with its slim address bar. The other tabs (IP Details,
            // Settings) keep their titled bars.
            getActionBar().hide();
        } else {
            getActionBar().show();
            getActionBar().setTitle(idx == TAB_IPD ? R.string.tab_ip_details
                    : R.string.tab_settings);
        }

        // v1.11 Astryx: selection reads from the gliding pill +
        // primary text — monochrome, like the site's tab bar. The
        // info blue (pp_brand_text) is for links only.
        int active = getResources().getColor(R.color.pp_text);
        int inactive = getResources().getColor(R.color.pp_muted);
        for (int i = 0; i < mTabs.length; i++) {
            boolean sel = i == idx;
            mTabLabels[i].setTextColor(sel ? active : inactive);
            // Tab icons are single-colour vectors: tint by state.
            mTabIcons[i].setColorFilter(sel ? active : inactive, PorterDuff.Mode.SRC_IN);
            mTabIcons[i].setAlpha(1.0f);
        }
        movePill(idx, true);
    }

    /**
     * v1.11: create the Browser fragment a frame AFTER the tab
     * switch that asked for it, so WebView creation can never
     * stutter the switch animation (see selectTab). Still lazy
     * (v1.4), still fully contained: on failure the fragment is
     * removed and — if the user is still waiting on the Browser
     * tab — the shell lands back on Home (v1.8 ease) instead of a
     * blank screen. If the user has already moved to another tab,
     * the browser is simply added hidden, ready for next time.
     */
    private void scheduleBrowserCreation() {
        if (mBrowserCreating || mBrowser != null || mTabBar == null) {
            return;
        }
        mBrowserCreating = true;
        mTabBar.post(() -> {
            mBrowserCreating = false;
            if (mBrowser != null) {
                return;
            }
            Fragment bf = new BrowserFragment();
            try {
                android.app.FragmentTransaction t = getFragmentManager()
                        .beginTransaction()
                        .add(R.id.content_container, bf, TAG_BROWSER);
                if (mTab != TAB_BROWSER) {
                    t.hide(bf);
                }
                t.commit();
                getFragmentManager().executePendingTransactions();
                mBrowser = bf;
                if (mTab == TAB_BROWSER) {
                    selectTab(TAB_BROWSER);
                } else {
                    bf.setMenuVisibility(false);
                }
                // v1.22: consume a parked UA-picker request from
                // Home's Profiles section (see openBrowserUaPicker).
                if (mPendingUaPicker) {
                    mPendingUaPicker = false;
                    if (bf instanceof BrowserFragment) {
                        ((BrowserFragment) bf).openUaPickerFromHome();
                    }
                }
            } catch (Throwable th) {
                try {
                    getFragmentManager().beginTransaction().remove(bf).commit();
                } catch (Throwable ignored) {
                    // Nothing more to do — browser stays unavailable.
                }
                mBrowser = null;
                if (mTab == TAB_BROWSER) {
                    selectTab(TAB_HOME);
                }
            }
        });
    }

    /**
     * v1.11 tray glide: position the selection pill under tab
     * {@code idx}. The pill's slot is the tray's inner width split
     * by the tab count (four since v1.15) — exactly the tab row's own geometry (6dp tray
     * padding on both sides) — so the pill tracks the tapped tab
     * without the tray re-measuring or redrawing anything. The
     * first placement (and geometry changes) are instant; switches
     * glide over 250ms on the Material fast-out-slow-in curve.
     */
    private void movePill(final int idx, boolean animate) {
        if (mTabPill == null || mTabBar == null || mTabs == null) {
            return;
        }
        final int barW = mTabBar.getWidth();
        if (barW <= 0) {
            // Not laid out yet (first selectTab from onCreate):
            // place it as soon as the tray has a width.
            mTabBar.post(() -> movePill(idx, false));
            return;
        }
        int pad = dpToPx(6);
        int slot = (barW - pad * 2) / mTabs.length;
        ViewGroup.LayoutParams lp = mTabPill.getLayoutParams();
        if (lp.width != slot) {
            lp.width = slot;
            mTabPill.setLayoutParams(lp);
        }
        final float target = idx * slot;
        if (mPillAnim != null) {
            mPillAnim.cancel();
            mPillAnim = null;
        }
        if (!animate || !mPillPlaced) {
            mTabPill.setTranslationX(target);
            mPillPlaced = true;
            return;
        }
        final float from = mTabPill.getTranslationX();
        if (from == target) {
            return;
        }
        ValueAnimator anim = ValueAnimator.ofFloat(from, target);
        anim.setDuration(250);
        anim.setInterpolator(new PathInterpolator(0.4f, 0f, 0.2f, 1f));
        anim.addUpdateListener(a2 ->
                mTabPill.setTranslationX((Float) a2.getAnimatedValue()));
        anim.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(android.animation.Animator a2) {
                if (mPillAnim == a2) {
                    mPillAnim = null;
                }
            }

            @Override
            public void onAnimationCancel(android.animation.Animator a2) {
                if (mPillAnim == a2) {
                    mPillAnim = null;
                }
            }
        });
        mPillAnim = anim;
        anim.start();
    }

    /**
     * v1.7: slide the floating tab bar away / back, together with
     * the content container's bottom margin, driven ONLY by the
     * Browser tab's auto-hide (Via's "Scroll to hide/show").
     * Guarded throughout: the shell must survive any failure here.
     */
    public void setTabBarHidden(boolean hidden, boolean animate) {
        if (mTabBar == null || mContent == null || mTabBarHidden == hidden) {
            // Still honour an instant restore even if the flag
            // somehow already agrees (cheap, idempotent).
            if (!animate && !hidden) {
                applyTabBarState(false);
            }
            return;
        }
        mTabBarHidden = hidden;
        if (!animate) {
            applyTabBarState(hidden);
            return;
        }
        try {
            final int fullMargin = dpToPx(84);
            final FrameLayout.LayoutParams clp =
                    (FrameLayout.LayoutParams) mContent.getLayoutParams();
            final int marginFrom = clp.bottomMargin;
            final int marginTo = hidden ? 0 : fullMargin;
            final float transFrom = mTabBar.getTranslationY();
            final float transTo = hidden ? tabBarTravel() : 0f;
            if (!hidden) {
                mTabBar.setVisibility(View.VISIBLE);
            }
            Object tag = mTabBar.getTag();
            if (tag instanceof ValueAnimator) {
                ((ValueAnimator) tag).cancel();
            }
            ValueAnimator anim = ValueAnimator.ofFloat(0f, 1f);
            anim.setDuration(180);
            anim.setInterpolator(new DecelerateInterpolator());
            anim.addUpdateListener(a -> {
                float f = (Float) a.getAnimatedValue();
                mTabBar.setTranslationY(transFrom + (transTo - transFrom) * f);
                clp.bottomMargin = Math.round(marginFrom + (marginTo - marginFrom) * f);
                mContent.setLayoutParams(clp);
            });
            anim.addListener(new android.animation.AnimatorListenerAdapter() {
                @Override
                public void onAnimationEnd(android.animation.Animator a) {
                    if (hidden) {
                        mTabBar.setVisibility(View.GONE);
                    }
                    mTabBar.setTag(null);
                }

                @Override
                public void onAnimationCancel(android.animation.Animator a) {
                    mTabBar.setTag(null);
                }
            });
            mTabBar.setTag(anim);
            anim.start();
        } catch (Throwable ignored) {
            applyTabBarState(hidden);
        }
    }

    /** Instant, animation-free application of the tab bar state. */
    private void applyTabBarState(boolean hidden) {
        try {
            Object tag = mTabBar.getTag();
            if (tag instanceof ValueAnimator) {
                ((ValueAnimator) tag).cancel();
                mTabBar.setTag(null);
            }
            mTabBarHidden = hidden;
            mTabBar.setTranslationY(hidden ? tabBarTravel() : 0f);
            mTabBar.setVisibility(hidden ? View.GONE : View.VISIBLE);
            ViewGroup.LayoutParams lp = mContent.getLayoutParams();
            if (lp instanceof FrameLayout.LayoutParams) {
                FrameLayout.LayoutParams flp = (FrameLayout.LayoutParams) lp;
                flp.bottomMargin = hidden ? 0 : dpToPx(84);
                mContent.setLayoutParams(flp);
            }
        } catch (Throwable ignored) {
            // The shell carries on with whatever state resulted.
        }
    }

    /** How far the tab bar must travel to leave the screen:
     *  its height plus its bottom margin (12dp in the layout). */
    private float tabBarTravel() {
        int h = mTabBar.getHeight();
        if (h <= 0) {
            h = dpToPx(64);
        }
        int margin = 0;
        ViewGroup.LayoutParams lp = mTabBar.getLayoutParams();
        if (lp instanceof FrameLayout.LayoutParams) {
            margin = ((FrameLayout.LayoutParams) lp).bottomMargin;
        }
        return h + margin + dpToPx(4);
    }

    private int dpToPx(int dp) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, dp,
                getResources().getDisplayMetrics()));
    }
}
