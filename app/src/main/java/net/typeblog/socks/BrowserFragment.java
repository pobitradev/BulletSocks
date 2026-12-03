package net.typeblog.socks;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.DownloadManager;
import android.app.Fragment;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ComponentName;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.pm.PackageInfo;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.net.Uri;
import android.net.http.SslError;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.provider.MediaStore;
import android.speech.tts.TextToSpeech;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.util.DisplayMetrics;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.webkit.CookieManager;
import android.webkit.SslErrorHandler;
import android.webkit.URLUtil;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import androidx.webkit.ProxyConfig;
import androidx.webkit.ProxyController;
import androidx.webkit.WebSettingsCompat;
import androidx.webkit.WebViewFeature;

import net.typeblog.socks.util.BrowserProxyBridge;
import net.typeblog.socks.util.BrowserStore;
import net.typeblog.socks.util.Profile;
import net.typeblog.socks.util.ProfileManager;
import net.typeblog.socks.util.UaData;
import net.typeblog.socks.util.UaFactory;
import net.typeblog.socks.util.UaProfileStore;

import org.json.JSONArray;
import org.json.JSONObject;
import org.json.JSONTokener;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.Executor;

/**
 * Browser tab (v1.3): a built-in WebView browser whose traffic rides
 * the current SOCKS proxy, with UA profiles in exactly three
 * categories (Android / Instagram / Facebook) generated from the
 * ProxyPulse UA pool ({@link UaData} / {@link UaFactory}).
 *
 * How the browser rides the proxy: BulletSocks always excludes
 * itself from its own VPN tunnel (SocksVpnService bypasses its own
 * package so tun2socks cannot loop), so an in-app WebView can never
 * inherit the tunnel. Up to v1.16 the WebView was pointed straight
 * at the profile's SOCKS5 server via ProxyController — a rule
 * Chromium parses as SOCKS4, with no way to send the proxy's
 * username/password, and a direct fallback that silently loaded
 * pages with the phone's real IP when the proxy path failed.
 * v1.17: an in-app HTTP->SOCKS5 bridge (BrowserProxyBridge, bound
 * to 127.0.0.1) performs the SOCKS5 handshake, auth and remote DNS
 * itself, and ProxyController points every WebView at the bridge
 * with an http:// rule while the VPN is connected — and clears the
 * override when it disconnects. No direct fallback is configured:
 * if the proxy path is down, pages fail instead of leaking the
 * real IP. When the device's WebView does not support proxy
 * override, the ☰ menu's connection line says so plainly and pages
 * load directly; nothing is faked. v1.6: that information lives in
 * the menu ONLY — it is never shown as a banner on the browser
 * screen (Pobitra: "অত ইনফরমেশন তো দরকার নাই" on the screen).
 * v1.22 (Pobitra's simplification order, 2026-12-01): (1) the
 * v1.21 timezone-from-IP override is REMOVED — dropped by him
 * ("দরকার নেই — বেশি করতে গেলে ঝামেলা"); util/TzOverride, its
 * wiring and its ☰-menu line are gone, pages see the phone's
 * own timezone again. (2) The UA system is simplified to three
 * keeps: the DEFAULT is the phone's own device UA, built
 * automatically (see buildMyDeviceProfile) with zero action
 * needed; the ONE User Agent screen carries the Current card,
 * a simple Category → Brand → Device picker with Apply (the
 * ProxyPulse website's UA Generator shape), the My Device
 * (default) reset row, and Match UA to IP. The Quick Random
 * trio, the saved-profile list/add/delete UI and the whole
 * setup screen are deleted; UaProfileStore remains as the
 * single-slot store underneath (an Apply updates the one
 * stored profile in place, keeping its locale), and Home's
 * Profiles section links here instead of rendering UA cards.
 * v1.7: the rule is now total — the last on-screen message line
 * (which still carried the proxy-auth note, SSL errors and Match
 * results) is REMOVED. Every notice goes to the menu's single
 * status line and nowhere else; see showStatus()/renderMenuStatus().
 * v1.7 also adds Via's "Scroll to hide/show": scrolling the page
 * down slides the address bar, the bottom toolbar and the app's
 * tab bar away; scrolling up or reaching the top brings them back.
 *
 * Sub-views live in fragment_browser.xml and are switched
 * locally: browser, the User Agent screen, bookmarks, history,
 * saved pages, browser settings.
 *
 * v1.5: the browser screen is Via-style minimal chrome — the page
 * is full-bleed edge-to-edge; the only furniture is a slim address
 * bar (tiny connection dot, URL field, page reload at its right
 * end) and a slim bottom toolbar (back / forward / ☰ Menu / Home).
 * Every other function lives in exactly one place, the ☰ menu
 * sheet: current UA profile (tap → profiles), Match UA to IP,
 * UA Profiles, Find in page, and a small honest
 * connection status line. Applying a profile still happens only
 * from the profile cards.
 *
 * "Match UA to IP" re-checks the exit IP exactly like the IP Details
 * tab (ProxyPulse POST /api/check with the current profile's proxy
 * string; the backend connects through the proxy and reports the
 * exit IP and its country), then re-fits the current UA's locale
 * to that country and rebuilds the string. On the My Device
 * default the device profile is stored first, so Match works in
 * every state; VPN off or a failed check produces an honest
 * message.
 *
 * v1.10: a REAL tab system (Pobitra: "browser tab system to korle
 * na"). Tabs are independent (own page, title, back/forward
 * history); the toolbar gains a Tabs button with an open-tab count
 * badge opening a full-screen switcher (cards + close buttons, one
 * New Tab button, Close all). Only the active and the previous
 * tab keep a live WebView — every other tab's history is saved
 * with WebView.saveState() and its WebView destroyed, and the tab
 * list (URLs + titles + active index, never incognito tabs) is
 * persisted in SharedPreferences so tabs survive an app restart.
 * v1.10 also fixes Back app-wide (see handleBack() and
 * MainActivity.onBackPressed) and adds the Via-study feature set —
 * everything except adblock — in our own code and design:
 * bookmarks, history, saved pages, downloads (system
 * DownloadManager), share / copy link, translate, view source,
 * reader mode, read aloud (TTS), desktop site per tab, incognito
 * tabs, full-page screenshot, night mode, fullscreen, text size,
 * volume-key scrolling and reassignable gestures, all living in
 * the ☰ menu / browser-settings sub-view, exactly one place each.
 * The default home is ip8.com from v1.10 (Pobitra dropped our own
 * lookup site as the default); v1.11 makes it a Browser Settings
 * choice — a preset list of lookup sites plus a custom URL — with
 * ip8.com staying the factory default (see homeUrl()).
 */
public class BrowserFragment extends Fragment {
    private static final String API_URL = "https://proxypulse-alpha.vercel.app/api/check";
    // The browser's home/start page. v1.8: our ProxyPulse lookup
    // page; v1.9: our standalone IP Lookup site. v1.10 (Pobitra's
    // call): our own checker is dropped as the default — it cannot
    // match the established checkers' detection depth — and the
    // established external checker ip8.com takes its place. v1.11:
    // the home is the user's Browser Settings choice (presets +
    // custom, stored in BrowserStore); this constant is only the
    // factory fallback when nothing is stored. Every home use goes
    // through homeUrl(). (The ProxyPulse /api/check backend above
    // is a data backend for Match UA to IP / IP Details — not a
    // home page — and stays.)
    private static final String DEFAULT_HOME_URL = "https://ip8.com";

    /** v1.11 home picker presets (Browser Settings → Default home
     *  page): established IP-lookup sites, exactly the list Pobitra
     *  approved. Two names in his voice message were garbled beyond
     *  identification and were NOT guessed — the picker's Custom
     *  row covers anything else. */
    private static final String[] HOME_PRESET_NAMES = {
            "IP8", "Whoer", "IPinfo", "IPLeak", "IP2Location",
            "WhatIsMyIPAddress", "WhatIsMyIP", "BrowserLeaks IP",
            "IP Chicken", "XMyIP"};
    private static final String[] HOME_PRESET_URLS = {
            "https://ip8.com", "https://whoer.net", "https://ipinfo.io",
            "https://ipleak.net", "https://www.ip2location.io",
            "https://whatismyipaddress.com", "https://www.whatismyip.com",
            "https://browserleaks.com/ip", "https://ipchicken.com",
            "https://xmyip.com"};

    /** The CURRENT home page: the user's stored choice (BrowserStore)
     *  when set, else the factory default ip8.com. Every home use —
     *  fresh tabs, the toolbar Home button, the Home gesture, the
     *  fresh tab replacing a closed last tab — goes through here, so
     *  a settings change takes effect immediately for new loads;
     *  already-open tabs keep their pages. */
    private String homeUrl() {
        try {
            if (mData != null) {
                String stored = mData.homeUrl();
                if (stored != null && !stored.isEmpty()) {
                    return stored;
                }
            }
        } catch (Throwable ignored) {
            // Fall through to the factory default.
        }
        return DEFAULT_HOME_URL;
    }

    /** Preset name for the current home, or null when it is custom. */
    private String homePresetName() {
        String url = homeUrl();
        for (int i = 0; i < HOME_PRESET_URLS.length; i++) {
            if (HOME_PRESET_URLS[i].equals(url)) {
                return HOME_PRESET_NAMES[i];
            }
        }
        return null;
    }

    private ProfileManager mManager;
    private UaProfileStore mStore;
    private BrowserStore mData;
    private final Handler mUi = new Handler(Looper.getMainLooper());
    private final Executor mDirect = Runnable::run;

    // Browser view
    private View mMainView;
    private View mBookmarksView, mHistoryView, mSavedView, mBSettingsView;
    private View mStatusDot;
    private EditText mAddress;
    private ProgressBar mProgress;
    /** The ACTIVE tab's WebView (== activeTab().web). Every legacy
     *  code path that says mWeb means "the page the user is looking
     *  at", which is exactly the active tab. */
    private BrowserWebView mWeb;
    private FrameLayout mWebContainer;
    private ImageButton mBack, mForward;

    // v1.10 tabs
    /** One browser tab: its own page, title and history. The
     *  WebView is alive only for the active and previous tabs;
     *  every other tab keeps its history in {@code state}
     *  (WebView.saveState) and is rebuilt lazily on activation. */
    private static class Tab {
        String url;
        String title;
        boolean incognito;
        boolean desktop;
        boolean reader;
        BrowserWebView web;
        Bundle state;
    }

    private final List<Tab> mTabs = new ArrayList<>();
    private int mActiveTab = -1;
    private int mPrevTab = -1;
    private View mTabsOverlay, mSourceOverlay;
    private LinearLayout mTabList;
    private TextView mTabsCount, mSourceText;
    private SharedPreferences mTabPrefs;
    // v1.15: the tab switcher is a bottom sheet — its list scroll
    // view (height capped in openTabs) — plus the reader overlay
    // and the pull-to-refresh indicator.
    private View mTabScroll;
    private View mReaderOverlay;
    private TextView mReaderTitle, mReaderBody;
    private ProgressBar mPull;
    // v1.15 pull-to-refresh gesture state (see GestureObserver).
    private float mPullStartY;
    private boolean mPullTracking, mPullFired;

    // v1.10 features
    private static final String DESKTOP_UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) "
                    + "AppleWebKit/537.36 (KHTML, like Gecko) "
                    + "Chrome/131.0.0.0 Safari/537.36";
    private LinearLayout mBookmarkList, mHistoryList, mSavedList;
    private TextView mBookmarksEmpty, mHistoryEmpty, mSavedEmpty;
    private TextToSpeech mTts;
    private boolean mReading;
    private boolean mFullscreen;
    private View mFsExit;
    private Switch mSetGesturesSw, mSetNightSw, mSetAutohideSw, mSetVolumeSw;
    private TextView mSetTextZoomVal;
    private TextView mSetHomeVal;
    private LinearLayout mGestureList;

    // Menu sheet + find bar (v1.5)
    private View mScrim, mMenuPanel, mFindBar;
    private View mMenuDot;
    private TextView mMenuConn, mFindCount;
    private EditText mFindText;

    // v1.13: the dedicated UA button (toolbar) + UA manager
    // sub-view. UA control lives ONLY in the manager now; the
    // badge on the UA button shows the active category
    // (FB / IG / A, hidden for Default).
    // v1.14: the v1.13 top-bar theme button is REMOVED (theme
    // lives on Home + Settings now); in its place the address
    // bar gains the Chrome-style site icon + site-info sheet,
    // which shares the menu's scrim and Back chain.
    private View mUaMgrView;
    private TextView mUaBadge;
    private TextView mUaStatusName, mUaStatusSub, mUaMyDeviceLabel;
    private View mUaMyDeviceActive;
    // v1.22: the simple picker — three select rows + Apply.
    private TextView mPickCategoryView, mPickBrandView, mPickDeviceView;
    private String mPickCategory = UaFactory.CAT_ANDROID;
    private UaData.ADevice mPickDevice;
    private ImageButton mSiteIcon;
    private View mSiteInfoPanel;
    private ImageView mSiIcon;
    private TextView mSiHost, mSiSecure, mSiUrl, mSiDesktopState;

    // v1.7: notices + auto-hide chrome. There is NO on-screen
    // message line any more — showStatus() stores the latest notice
    // in mNotice and renderMenuStatus() shows it in the menu's one
    // status line, in place of the connection text mConnText.
    private String mNotice;
    private String mConnText;
    private View mTopBar, mBottomBar;
    private boolean mChromeHidden;

    /** v1.12: request code for the address-bar QR scan (text mode). */
    private static final int REQ_QR_SCAN = 77;

    private IVpnService mBinder;
    private boolean mBound;
    private boolean mMatching;
    private boolean mProxyUnsupported;
    private boolean mBridgeFailed;
    /** v1.4: set when any part of browser setup failed; the fragment
     *  then degrades to an in-tab message and every entry point
     *  no-ops, so a browser failure can never crash the app. */
    private boolean mBroken;

    private final ServiceConnection mConnection = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName name, IBinder binder) {
            mBinder = IVpnService.Stub.asInterface(binder);
            // v1.17: the binder is the first moment vpnRunning() is
            // meaningful — (re)point the browser at the bridge for
            // the connected profile right away.
            try {
                applyProxyOverride();
                refreshHeader();
            } catch (Throwable ignored) {
                // Best-effort, as everywhere in this fragment (v1.4).
            }
            refreshHeader();
        }

        @Override
        public void onServiceDisconnected(ComponentName name) {
            mBinder = null;
            refreshHeader();
        }
    };

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        try {
            Context app = getActivity().getApplicationContext();
            mManager = new ProfileManager(app);
            mStore = new UaProfileStore(app);
            mData = new BrowserStore(app);
            mTabPrefs = app.getSharedPreferences("browser_tabs", Context.MODE_PRIVATE);
        } catch (Throwable t) {
            // v1.4: browser storage setup must never take the app down.
            mBroken = true;
        }
    }

    @Override
    public View onCreateView(LayoutInflater inflater, ViewGroup container,
                             Bundle savedInstanceState) {
        try {
            return buildView(inflater, container, savedInstanceState);
        } catch (Throwable t) {
            // v1.4: v1.3 ran this code during MainActivity's startup
            // transaction (the fragment was added, hidden, at launch),
            // so any throw here — WebView inflation on a device whose
            // WebView provider misbehaves, the androidx.webkit proxy
            // calls, profile loading — force-closed the whole app
            // before Home appeared. Now the failure degrades to an
            // in-tab message and the VPN screens are unaffected.
            mBroken = true;
            TextView tv = new TextView(getActivity());
            tv.setText(R.string.br_broken);
            tv.setPadding(48, 48, 48, 48);
            return tv;
        }
    }

    private View buildView(LayoutInflater inflater, ViewGroup container,
                           Bundle savedInstanceState) {
        View root = inflater.inflate(R.layout.fragment_browser, container, false);
        mMainView = root.findViewById(R.id.br_main);
        mUaMgrView = root.findViewById(R.id.br_uamgr);
        mBookmarksView = root.findViewById(R.id.br_bookmarks);
        mHistoryView = root.findViewById(R.id.br_history);
        mSavedView = root.findViewById(R.id.br_saved);
        mBSettingsView = root.findViewById(R.id.br_bsettings);
        mStatusDot = root.findViewById(R.id.br_status_dot);
        mAddress = root.findViewById(R.id.br_address);
        mProgress = root.findViewById(R.id.br_progress);
        mWebContainer = root.findViewById(R.id.br_web_container);
        mBack = root.findViewById(R.id.br_back);
        mForward = root.findViewById(R.id.br_forward);
        mTabsOverlay = root.findViewById(R.id.br_tabs_overlay);
        mTabList = root.findViewById(R.id.br_tab_list);
        mTabScroll = root.findViewById(R.id.br_tab_scroll);
        mReaderOverlay = root.findViewById(R.id.br_reader_overlay);
        mReaderTitle = root.findViewById(R.id.br_reader_title);
        mReaderBody = root.findViewById(R.id.br_reader_body);
        mPull = root.findViewById(R.id.br_pull);
        mTabsCount = root.findViewById(R.id.br_tabs_count);
        mSourceOverlay = root.findViewById(R.id.br_source_overlay);
        mSourceText = root.findViewById(R.id.br_source_text);
        mFsExit = root.findViewById(R.id.br_fs_exit);
        mBookmarkList = root.findViewById(R.id.br_bookmark_list);
        mHistoryList = root.findViewById(R.id.br_history_list);
        mSavedList = root.findViewById(R.id.br_saved_list);
        mBookmarksEmpty = root.findViewById(R.id.br_bookmarks_empty);
        mHistoryEmpty = root.findViewById(R.id.br_history_empty);
        mSavedEmpty = root.findViewById(R.id.br_saved_empty);
        mSetGesturesSw = root.findViewById(R.id.br_set_gestures_sw);
        mSetNightSw = root.findViewById(R.id.br_set_night_sw);
        mSetAutohideSw = root.findViewById(R.id.br_set_autohide_sw);
        mSetVolumeSw = root.findViewById(R.id.br_set_volume_sw);
        mSetTextZoomVal = root.findViewById(R.id.br_set_textsize_val);
        mSetHomeVal = root.findViewById(R.id.br_set_home_val);
        mGestureList = root.findViewById(R.id.br_gesture_list);
        mTopBar = root.findViewById(R.id.br_topbar);
        mBottomBar = root.findViewById(R.id.br_bottombar);
        mScrim = root.findViewById(R.id.br_scrim);
        mMenuPanel = root.findViewById(R.id.br_menu_panel);
        mMenuDot = root.findViewById(R.id.br_menu_dot);
        mMenuConn = root.findViewById(R.id.br_menu_conn);
        // v1.13 bindings: UA badge, UA manager.
        // v1.14 bindings: the site icon + site-info sheet.
        mUaBadge = root.findViewById(R.id.br_ua_badge);
        mSiteIcon = root.findViewById(R.id.br_site_icon);
        mSiteInfoPanel = root.findViewById(R.id.br_siteinfo_panel);
        mSiIcon = root.findViewById(R.id.br_si_icon);
        mSiHost = root.findViewById(R.id.br_si_host);
        mSiSecure = root.findViewById(R.id.br_si_secure);
        mSiUrl = root.findViewById(R.id.br_si_url);
        mSiDesktopState = root.findViewById(R.id.br_si_desktop_state);
        mUaStatusName = root.findViewById(R.id.br_ua_status_name);
        mUaStatusSub = root.findViewById(R.id.br_ua_status_sub);
        mUaMyDeviceLabel = root.findViewById(R.id.br_ua_mydevice_label);
        mUaMyDeviceActive = root.findViewById(R.id.br_ua_mydevice_active);
        mPickCategoryView = root.findViewById(R.id.br_ua_pick_category);
        mPickBrandView = root.findViewById(R.id.br_ua_pick_brand);
        mPickDeviceView = root.findViewById(R.id.br_ua_pick_device);
        mFindBar = root.findViewById(R.id.br_findbar);
        mFindText = root.findViewById(R.id.br_find_text);
        mFindCount = root.findViewById(R.id.br_find_count);

        // v1.10: tabs are restored (or one home tab is created) and
        // the active tab's WebView is built by activateTab() below,
        // after all chrome wiring — WebViews are per-tab now, each
        // configured by configureWebView().
        root.findViewById(R.id.br_reload).setOnClickListener(v -> {
            if (mWeb != null) {
                mWeb.reload();
            }
        });
        // v1.12: QR button in the address box — opens the existing
        // QrScanActivity in text mode; the result comes back through
        // onActivityResult and is treated exactly like typed input.
        root.findViewById(R.id.br_qr_scan).setOnClickListener(v -> {
            try {
                startActivityForResult(new Intent(getActivity(), QrScanActivity.class)
                        .putExtra(QrScanActivity.EXTRA_MODE, QrScanActivity.MODE_TEXT),
                        REQ_QR_SCAN);
            } catch (Throwable ignored) {
                // Scanner unavailable (no camera app side) — the
                // address box still works by typing (v1.4 discipline).
            }
        });
        mBack.setOnClickListener(v -> {
            if (mWeb != null && mWeb.canGoBack()) mWeb.goBack();
        });
        mForward.setOnClickListener(v -> {
            if (mWeb != null && mWeb.canGoForward()) mWeb.goForward();
        });
        mAddress.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_GO
                    || (event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER)) {
                loadAddress();
                return true;
            }
            return false;
        });
        // Bottom toolbar: Home loads the browser home page in the
        // ACTIVE tab (v1.10).
        root.findViewById(R.id.br_home_btn).setOnClickListener(v -> {
            try {
                if (mWeb != null) {
                    mWeb.loadUrl(homeUrl());
                }
            } catch (Throwable ignored) {
                // Best-effort (v1.4 guard discipline).
            }
        });
        // v1.10: Tabs button opens the tab switcher.
        root.findViewById(R.id.br_tabs_btn).setOnClickListener(v -> openTabs());
        // ☰ menu sheet wiring (v1.5): every non-chrome function
        // lives here, exactly once.
        root.findViewById(R.id.br_menu_btn).setOnClickListener(v -> openMenu());
        // v1.14: the scrim is shared by the ☰ menu and the
        // site-info sheet — a tap dismisses whichever is open.
        // v1.15: the tab sheet shares it too.
        mScrim.setOnClickListener(v -> {
            closeMenu();
            closeSiteInfo();
            closeTabs();
        });
        root.findViewById(R.id.br_menu_close).setOnClickListener(v -> closeMenu());
        // v1.13: the ☰ menu carries NO UA entries any more. The
        // dedicated UA button (bottom toolbar, between Tabs and
        // ☰) opens the UA manager.
        root.findViewById(R.id.br_ua_btn).setOnClickListener(v -> showUaManager());
        // v1.14: the site icon (left end of the address field)
        // opens the site-info sheet; its three rows wire the
        // EXISTING actions — Copy link, Desktop site (this tab),
        // Add bookmark — and close the sheet first, exactly like
        // the ☰ menu's tiles do.
        mSiteIcon.setOnClickListener(v -> openSiteInfo());
        root.findViewById(R.id.br_si_close).setOnClickListener(v -> closeSiteInfo());
        root.findViewById(R.id.br_si_copy).setOnClickListener(v -> {
            closeSiteInfo();
            copyLink();
        });
        root.findViewById(R.id.br_si_desktop).setOnClickListener(v -> {
            closeSiteInfo();
            toggleDesktop();
        });
        root.findViewById(R.id.br_si_bookmark).setOnClickListener(v -> {
            closeSiteInfo();
            addBookmark();
        });
        // User Agent screen wiring (v1.22): back, the three picker
        // rows, Apply, the My Device (default) reset row and
        // Match UA to IP. That is the whole screen.
        root.findViewById(R.id.br_uamgr_back).setOnClickListener(v -> showBrowser());
        mPickCategoryView.setOnClickListener(v -> pickUaCategory());
        mPickBrandView.setOnClickListener(v -> pickUaBrand());
        mPickDeviceView.setOnClickListener(v -> pickUaDevice());
        root.findViewById(R.id.br_ua_apply_btn).setOnClickListener(
                v -> applyUaPicker());
        root.findViewById(R.id.br_ua_mydevice).setOnClickListener(
                v -> resetToMyDevice());
        root.findViewById(R.id.br_ua_match).setOnClickListener(v -> matchUaToIp());
        root.findViewById(R.id.br_menu_find).setOnClickListener(v -> {
            closeMenu();
            openFind();
        });
        // Find bar wiring.
        root.findViewById(R.id.br_find_close).setOnClickListener(v -> closeFind());
        root.findViewById(R.id.br_find_next).setOnClickListener(v -> findStep(true));
        root.findViewById(R.id.br_find_prev).setOnClickListener(v -> findStep(false));
        mFindText.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int a, int b, int c) { }

            @Override
            public void onTextChanged(CharSequence s, int a, int b, int c) {
                runFind();
            }

            @Override
            public void afterTextChanged(Editable s) { }
        });
        mFindText.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEARCH
                    || (event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER)) {
                findStep(true);
                return true;
            }
            return false;
        });
        // v1.10 tab switcher wiring.
        root.findViewById(R.id.br_tabs_close).setOnClickListener(v -> closeTabs());
        root.findViewById(R.id.br_tabs_close_all).setOnClickListener(v -> closeAllTabs());
        root.findViewById(R.id.br_tabs_new).setOnClickListener(v -> {
            newTab(homeUrl(), false);
            closeTabs();
        });
        root.findViewById(R.id.br_source_close).setOnClickListener(v -> closeSource());
        root.findViewById(R.id.br_reader_close).setOnClickListener(v -> closeReader());
        mFsExit.setOnClickListener(v -> setFullscreen(false));

        // v1.10 ☰ menu tiles: every Via-study feature lives here,
        // exactly once. Each tile closes the sheet, then acts.
        root.findViewById(R.id.br_menu_bookmark_add).setOnClickListener(v -> {
            closeMenu();
            addBookmark();
        });
        root.findViewById(R.id.br_menu_bookmarks).setOnClickListener(v -> {
            closeMenu();
            showBookmarks();
        });
        root.findViewById(R.id.br_menu_history).setOnClickListener(v -> {
            closeMenu();
            showHistory();
        });
        root.findViewById(R.id.br_menu_downloads).setOnClickListener(v -> {
            closeMenu();
            openDownloads();
        });
        root.findViewById(R.id.br_menu_save).setOnClickListener(v -> {
            closeMenu();
            savePage();
        });
        root.findViewById(R.id.br_menu_saved).setOnClickListener(v -> {
            closeMenu();
            showSaved();
        });
        root.findViewById(R.id.br_menu_reader).setOnClickListener(v -> {
            closeMenu();
            toggleReader();
        });
        root.findViewById(R.id.br_menu_readaloud).setOnClickListener(v -> {
            closeMenu();
            toggleReadAloud();
        });
        root.findViewById(R.id.br_menu_translate).setOnClickListener(v -> {
            closeMenu();
            translatePage();
        });
        root.findViewById(R.id.br_menu_source).setOnClickListener(v -> {
            closeMenu();
            viewSource();
        });
        root.findViewById(R.id.br_menu_shot).setOnClickListener(v -> {
            closeMenu();
            fullPageScreenshot();
        });
        root.findViewById(R.id.br_menu_desktop).setOnClickListener(v -> {
            closeMenu();
            toggleDesktop();
        });
        root.findViewById(R.id.br_menu_incognito).setOnClickListener(v -> {
            closeMenu();
            newTab(homeUrl(), true);
        });
        root.findViewById(R.id.br_menu_share).setOnClickListener(v -> {
            closeMenu();
            sharePage();
        });
        root.findViewById(R.id.br_menu_copy).setOnClickListener(v -> {
            closeMenu();
            copyLink();
        });
        root.findViewById(R.id.br_menu_night).setOnClickListener(v -> {
            closeMenu();
            toggleNight();
        });
        root.findViewById(R.id.br_menu_fullscreen).setOnClickListener(v -> {
            closeMenu();
            setFullscreen(true);
        });
        root.findViewById(R.id.br_menu_settings).setOnClickListener(v -> {
            closeMenu();
            showBSettings();
        });

        // v1.10 sub-view backs + history clear.
        root.findViewById(R.id.br_bookmarks_back).setOnClickListener(v -> showBrowser());
        root.findViewById(R.id.br_history_back).setOnClickListener(v -> showBrowser());
        root.findViewById(R.id.br_saved_back).setOnClickListener(v -> showBrowser());
        root.findViewById(R.id.br_bsettings_back).setOnClickListener(v -> showBrowser());
        root.findViewById(R.id.br_set_home_row).setOnClickListener(v -> pickHomePage());
        root.findViewById(R.id.br_history_clear).setOnClickListener(v -> {
            if (mData != null) {
                mData.clearHistory();
            }
            refreshHistoryList();
            Toast.makeText(getActivity(), R.string.br_history_cleared,
                    Toast.LENGTH_SHORT).show();
        });

        // v1.10 browser-settings switches: each writes its pref and
        // applies immediately where a live WebView is affected.
        mSetGesturesSw.setOnCheckedChangeListener((b, on) -> {
            if (mData != null) {
                mData.setGesturesOn(on);
            }
            refreshGestureRowsVisibility();
        });
        mSetNightSw.setOnCheckedChangeListener((b, on) -> {
            // v1.15: on a WebView with no darkening route the
            // switch must not pretend — refuse and flip back.
            if (on && !nightSupported()) {
                b.setChecked(false);
                showStatus(getString(R.string.br_night_unsupported));
                return;
            }
            if (mData != null) {
                mData.setNightMode(on);
            }
            applyNightToLiveTabs();
        });
        mSetAutohideSw.setOnCheckedChangeListener((b, on) -> {
            if (mData != null) {
                mData.setAutoHide(on);
            }
            if (!on) {
                setChromeHidden(false);
            }
        });
        mSetVolumeSw.setOnCheckedChangeListener((b, on) -> {
            if (mData != null) {
                mData.setVolumeScroll(on);
            }
        });
        root.findViewById(R.id.br_set_textsize_row).setOnClickListener(v -> pickTextSize());

        // v1.10 gestures on the bars themselves (our own views —
        // no fight with the system edge gestures or the page):
        // horizontal swipes on the bottom toolbar, a downward
        // swipe on the address bar. Observe-and-act: the listeners
        // consume only a completed gesture, never plain taps.
        attachBarGestures(mBottomBar, true);
        // The toolbar's buttons fill it edge to edge and consume
        // their own touches, so the swipe observer sits on each of
        // them too (it only ever eats a completed swipe, never a
        // tap — see attachBarGestures).
        attachBarGestures(mBack, true);
        attachBarGestures(mForward, true);
        attachBarGestures(root.findViewById(R.id.br_home_btn), true);
        attachBarGestures(root.findViewById(R.id.br_tabs_btn), true);
        attachBarGestures(root.findViewById(R.id.br_ua_btn), true);
        attachBarGestures(root.findViewById(R.id.br_menu_btn), true);
        attachBarGestures(mTopBar, false);
        // The address field covers most of the top bar and consumes
        // its own touches, so the swipe observer sits on it too
        // (observe-only — it never eats a tap or a text selection).
        attachBarGestures(mAddress, false);

        // v1.22: seed the UA picker from the active profile (or
        // the Galaxy S24 default) so the screen opens coherent.
        seedUaPicker();

        applyProxyOverride();
        refreshHeader();
        refreshUaText();
        // v1.10: restore the persisted tab list (or start with one
        // home tab) and bring up the active tab's WebView.
        restoreTabs();
        activateTab(mActiveTab, true);
        return root;
    }

    @Override
    public void onStart() {
        super.onStart();
        try {
            mBound = getActivity().bindService(
                    new Intent(getActivity(), SocksVpnService.class), mConnection, 0);
        } catch (Exception ignored) {
            mBound = false;
        }
        refreshHeader();
    }

    @Override
    public void onStop() {
        if (mBound) {
            try {
                getActivity().unbindService(mConnection);
            } catch (Exception ignored) {
                // Already unbound.
            }
            mBound = false;
        }
        super.onStop();
    }

    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        if (hidden) {
            // Never leave the menu sheet or find bar floating over
            // another tab's return (v1.5).
            closeMenu();
            closeFind();
            // v1.10: same discipline for the tab switcher, the
            // source overlay, fullscreen and read-aloud.
            closeTabs();
            closeSource();
            // v1.15: same for the reader view.
            closeReader();
            if (mFullscreen) {
                setFullscreen(false);
            }
            stopReading();
            // v1.7: never leave the bars (or the app's tab bar)
            // hidden for another tab — restore instantly.
            setChromeHidden(false, false);
            persistTabs();
            return;
        }
        // The proxy profile may have been switched on Home.
        try {
            applyProxyOverride();
            refreshHeader();
            refreshUaText();
        } catch (Throwable ignored) {
            // Refresh on tab return is best-effort (v1.4 guard).
        }
    }

    @Override
    public void onDestroyView() {
        // v1.10: every live tab WebView goes down with the view;
        // the tab list itself is already persisted (URLs + titles),
        // so a recreated view restores the same tabs.
        persistTabs();
        stopReading();
        if (mTts != null) {
            try {
                mTts.shutdown();
            } catch (Throwable ignored) {
                // TTS teardown is best-effort.
            }
            mTts = null;
        }
        for (Tab t : mTabs) {
            if (t.web != null) {
                try {
                    t.web.destroy();
                } catch (Throwable ignored) {
                    // Best-effort teardown.
                }
                t.web = null;
            }
        }
        mWeb = null;
        super.onDestroyView();
    }

    // ------------------------------------------------------------ web

    /** Configure one tab's WebView (v1.10: WebViews are per-tab,
     *  created on demand by ensureWebView). The clients capture
     *  their Tab: they always keep the tab's url/title current, but
     *  they only drive the shared chrome (address bar, progress,
     *  nav buttons) while their tab is the active one. */
    private void configureWebView(BrowserWebView web, final Tab tab) {
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        // v1.15: wide viewport stays available, but overview mode
        // (zoom-out-to-fit) now follows the tab's DESKTOP flag via
        // applyUaTo/applyViewport — before, overview was forced ON
        // for every tab, which fought mobile rendering while the
        // desktop toggle only changed the UA string.
        s.setUseWideViewPort(true);
        s.setLoadWithOverviewMode(false);
        s.setBuiltInZoomControls(true);
        s.setDisplayZoomControls(false);
        if (tab.incognito) {
            // Incognito tabs keep nothing: no form data, no cache
            // writes beyond the session, no history recording
            // (enforced in onPageFinished) and no persistence.
            s.setSaveFormData(false);
            s.setCacheMode(WebSettings.LOAD_NO_CACHE);
        }
        if (mData != null) {
            s.setTextZoom(mData.textZoom());
        }
        applyNight(web);
        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                Uri uri = request.getUrl();
                String scheme = uri.getScheme();
                if ("http".equals(scheme) || "https".equals(scheme)
                        || "about".equals(scheme) || "data".equals(scheme)) {
                    return false;
                }
                // tel:/mailto:/intent: etc. go to the system, as in any browser.
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW, uri));
                } catch (Exception ignored) {
                    // No handler — stay on the page.
                }
                return true;
            }

            @Override
            public void onPageStarted(WebView view, String url, Bitmap favicon) {
                tab.url = url;
                // Reader mode shows one page's extraction; any new
                // navigation leaves it behind.
                tab.reader = false;
                if (isActive(tab)) {
                    if (mReaderOverlay != null) {
                        mReaderOverlay.setVisibility(View.GONE);
                    }
                    mAddress.setText(url);
                    refreshSiteIcon(url);
                    // v1.7: a new page always starts with the chrome
                    // visible, and any notice belonged to the old page.
                    mNotice = null;
                    if (!mFullscreen) {
                        setChromeHidden(false);
                    }
                    refreshNav();
                }
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                tab.url = url;
                if (view.getTitle() != null && !view.getTitle().isEmpty()) {
                    tab.title = view.getTitle();
                }
                if (!tab.incognito && mData != null) {
                    mData.recordVisit(tab.title, url);
                }
                persistTabs();
                if (isActive(tab)) {
                    refreshSiteIcon(url);
                    refreshNav();
                }
            }

            @Override
            public void onReceivedSslError(WebView view, SslErrorHandler handler, SslError error) {
                // Never bypass a certificate error silently.
                handler.cancel();
                Uri uri = error.getUrl() != null ? Uri.parse(error.getUrl()) : null;
                showStatus(getString(R.string.br_ssl_error,
                        uri != null && uri.getHost() != null ? uri.getHost() : "site"));
            }

        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onProgressChanged(WebView view, int progress) {
                if (!isActive(tab) || mProgress == null) {
                    return;
                }
                if (progress >= 100) {
                    mProgress.setVisibility(View.GONE);
                } else {
                    mProgress.setVisibility(View.VISIBLE);
                    mProgress.setProgress(progress);
                }
            }

            @Override
            public void onReceivedTitle(WebView view, String title) {
                if (title != null && !title.isEmpty()) {
                    tab.title = title;
                    persistTabs();
                }
            }
        });
        try {
            web.setFindListener((activeOrdinal, matchCount, isDoneCounting) -> {
                if (mFindCount == null || !isActive(tab)) {
                    return;
                }
                if (matchCount <= 0) {
                    mFindCount.setText("0/0");
                } else {
                    mFindCount.setText((activeOrdinal + 1) + "/" + matchCount);
                }
            });
        } catch (Throwable ignored) {
            // Find counting is cosmetic; find itself still works.
        }
        // v1.7 auto-hide: the page reports its own scrolling.
        web.setScrollListener((l, t, oldl, oldt) -> {
            if (isActive(tab)) {
                onWebScroll(t, oldt);
            }
        });
        // v1.10: the view-source bridge (token-guarded, see
        // SourceBridge) must exist before any page loads.
        web.addJavascriptInterface(new SourceBridge(), "__bs");
        // v1.10: downloads go to the system DownloadManager.
        web.setDownloadListener((url, userAgent, contentDisposition, mimeType, contentLength) ->
                startDownload(url, userAgent, contentDisposition, mimeType));
        // v1.10: two-finger swipe gestures, observed on the page
        // without ever consuming its touches (see GestureObserver).
        web.setOnTouchListener(new GestureObserver());
    }

    private boolean isActive(Tab tab) {
        return tab != null && mActiveTab >= 0 && mActiveTab < mTabs.size()
                && mTabs.get(mActiveTab) == tab;
    }

    private void refreshNav() {
        if (mBack == null || mForward == null) {
            return;
        }
        // v1.10: the toolbar Back/Forward act on the ACTIVE tab's
        // history (mWeb always points at it) and grey out when that
        // tab has nowhere to go.
        boolean back = mWeb != null && mWeb.canGoBack();
        boolean fwd = mWeb != null && mWeb.canGoForward();
        mBack.setEnabled(back);
        mBack.setAlpha(back ? 1f : 0.35f);
        mForward.setEnabled(fwd);
        mForward.setAlpha(fwd ? 1f : 0.35f);
    }

    private void loadAddress() {
        if (mWeb == null || mAddress == null) {
            return;
        }
        String raw = mAddress.getText().toString().trim();
        if (raw.isEmpty()) {
            return;
        }
        String url;
        if (raw.startsWith("http://") || raw.startsWith("https://")) {
            url = raw;
        } else if (raw.contains(".") && !raw.contains(" ")) {
            url = "https://" + raw;
        } else {
            try {
                url = "https://duckduckgo.com/?q=" + URLEncoder.encode(raw, "UTF-8");
            } catch (Exception e) {
                url = "https://" + raw;
            }
        }
        InputMethodManager imm = (InputMethodManager) getActivity()
                .getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) {
            imm.hideSoftInputFromWindow(mAddress.getWindowToken(), 0);
        }
        mWeb.loadUrl(url);
    }

    // ------------------------------------------------- proxy override

    /** v1.17: sync the browser's proxy routing with the VPN state.
     *  Connected + a configured profile -> every WebView rides the
     *  in-app bridge to that profile's SOCKS5 server. Disconnected
     *  -> override cleared, bridge stopped, pages load directly.
     *  Guarded with catch (Throwable) exactly as before (v1.4): the
     *  androidx.webkit calls reach into the device's WebView provider
     *  through reflection and must never take the app down.
     *
     *  v1.4: the whole entry point is guarded with catch (Throwable):
     *  the androidx.webkit calls below are the one place where v1.3
     *  reaches into the device's WebView provider through reflection
     *  (NoClassDefFoundError / RuntimeException on some WebView
     *  builds), and in v1.3 this ran unguarded during app startup.
     *  A failure now just marks the override unsupported and pages
     *  load directly, exactly like the no-feature path. */
    private void applyProxyOverride() {
        if (mBroken || mManager == null) {
            return;
        }
        try {
            applyProxyOverrideInner();
        } catch (Throwable t) {
            // v1.6: the failure is only recorded — refreshMenuConn()
            // surfaces it in the ☰ menu's connection line. It is
            // never pushed onto the browser screen as a banner.
            mProxyUnsupported = true;
        }
    }

    private void applyProxyOverrideInner() {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.PROXY_OVERRIDE)) {
            // v1.6: recorded only — the ☰ menu's connection line
            // carries this information; nothing goes on the screen.
            mProxyUnsupported = true;
            BrowserProxyBridge.get().stop();
            return;
        }
        Profile p = mManager.getDefault();
        if (p == null || p.getServer() == null || p.getServer().isEmpty()
                || !vpnRunning()) {
            // VPN off (or no proxy configured): no override, no
            // bridge — pages load directly, and the ☰ status line
            // says exactly that.
            ProxyController.getInstance().clearProxyOverride(mDirect, () -> { });
            BrowserProxyBridge.get().stop();
            mBridgeFailed = false;
            return;
        }
        // v1.17: point the WebViews at the in-app bridge with an
        // http:// rule (the ProxyController path every WebView
        // supports); the bridge performs the SOCKS5 handshake,
        // RFC 1929 auth and remote DNS. NO addDirect(): a dead
        // proxy path must fail the page, never silently fall back
        // to the phone's real IP (the v1.3–v1.16 bug).
        String user = p.isUserPw() ? p.getUsername() : null;
        String pass = p.isUserPw() ? p.getPassword() : null;
        BrowserProxyBridge bridge = BrowserProxyBridge.get();
        if (!bridge.start(p.getServer(), p.getPort(), user, pass)) {
            mBridgeFailed = true;
            // Fail closed: a dead-end override, so pages pause
            // instead of leaking the real IP while the VPN is up.
            ProxyConfig dead = new ProxyConfig.Builder()
                    .addProxyRule("http://127.0.0.1:9")
                    .build();
            ProxyController.getInstance().setProxyOverride(dead, mDirect, () -> { });
            return;
        }
        mBridgeFailed = false;
        ProxyConfig config = new ProxyConfig.Builder()
                .addProxyRule("http://127.0.0.1:" + bridge.port())
                .build();
        ProxyController.getInstance().setProxyOverride(config, mDirect, () -> { });
    }


    /** Whether the VPN engine is up, via the service binder —
     *  false whenever the binder is absent or the call fails. */
    private boolean vpnRunning() {
        try {
            return mBinder != null && mBinder.isRunning();
        } catch (Throwable ignored) {
            return false;
        }
    }

    private void refreshHeader() {
        // v1.17: every header refresh first re-syncs the browser's
        // proxy routing with the VPN state (connect / disconnect /
        // profile switch are all observed through here and through
        // onServiceConnected below).
        applyProxyOverride();
        boolean on = vpnRunning();
        if (mStatusDot != null) {
            mStatusDot.setBackgroundResource(on ? R.drawable.dot_on : R.drawable.dot_off);
        }
        refreshMenuConn(on);
    }

    /** The menu's connection line: small and honest. When the
     *  proxy override is unsupported the browser loads directly
     *  even with the VPN up, and the line says so. v1.7: the text
     *  is computed into mConnText and rendered by renderMenuStatus(),
     *  so a pending notice can take the line over without the two
     *  writers fighting. */
    private void refreshMenuConn(boolean vpnOn) {
        if (mMenuConn == null || mMenuDot == null) {
            return;
        }
        try {
            if (mProxyUnsupported) {
                mMenuDot.setBackgroundResource(R.drawable.dot_off);
                mConnText = getString(R.string.br_proxy_unsupported);
            } else if (vpnOn && mBridgeFailed) {
                mMenuDot.setBackgroundResource(R.drawable.dot_off);
                mConnText = getString(R.string.br_proxy_down);
            } else if (vpnOn) {
                mMenuDot.setBackgroundResource(R.drawable.dot_on);
                Profile p = mManager != null ? mManager.getDefault() : null;
                String server = p != null ? p.getServer() : null;
                if (server != null && !server.isEmpty()) {
                    mConnText = getString(R.string.br_menu_connected_to,
                            server + ":" + p.getPort());
                } else {
                    mConnText = getString(R.string.br_connected);
                }
            } else {
                mMenuDot.setBackgroundResource(R.drawable.dot_off);
                mConnText = getString(R.string.br_menu_direct);
            }
            renderMenuStatus();
        } catch (Throwable ignored) {
            // Status line is informational only (v1.4 guard).
        }
    }

    /** v1.7: the ONE status line in the ☰ menu is the only place
     *  any browser information is ever written. It shows the latest
     *  notice (proxy auth, SSL error, Match progress/result…) when
     *  one exists, and the connection state otherwise. */
    private void renderMenuStatus() {
        if (mMenuConn == null) {
            return;
        }
        try {
            mMenuConn.setText(mNotice != null ? mNotice
                    : mConnText != null ? mConnText
                    : getString(R.string.br_menu_direct));
        } catch (Throwable ignored) {
            // Status line is informational only (v1.4 guard).
        }
    }

    // -------------------------------------------------- UA applying

    private void applyActiveProfile(boolean reload) {
        if (mWeb == null || mStore == null) {
            return;
        }
        try {
            Tab t = activeTab();
            applyUaTo(mWeb, t);
            if (reload) {
                mWeb.reload();
            }
        } catch (Throwable ignored) {
            // UA application is best-effort; the default UA still works.
        }
    }

    /** The UA a tab's WebView carries: the desktop UA while the
     *  tab's Desktop site mode is on (v1.10, per tab), otherwise the
     *  active UA profile's string — which is also how a NEW tab
     *  inherits the currently active profile. */
    private void applyUaTo(WebView web, Tab tab) {
        if (web == null || mStore == null) {
            return;
        }
        try {
            // v1.15: the viewport half of desktop mode rides the
            // same path (see applyViewport), so tab creation,
            // restore, profile apply and the desktop toggle all
            // set UA + viewport together.
            applyViewport(web, tab);
            if (tab != null && tab.desktop) {
                web.getSettings().setUserAgentString(DESKTOP_UA);
                return;
            }
            UaProfileStore.UaProfile active = mStore.active();
            // v1.22: with no profile chosen, the UA is the phone's
            // OWN device UA (built from its real data — the My
            // Device default), never the WebView's built-in string.
            String ua = active != null ? active.ua() : myDeviceUa();
            web.getSettings().setUserAgentString(ua);
        } catch (Throwable ignored) {
            // Best-effort (v1.4 guard discipline).
        }
    }

    /** v1.15 (options audit — Desktop site): a desktop UA alone
     *  does not make pages render as desktop; the WebView must
     *  also lay the page out on a wide viewport and zoom out to
     *  fit it, Chrome-style. While the tab's desktop flag is ON:
     *  UseWideViewPort + LoadWithOverviewMode both ON. While OFF:
     *  overview OFF (the page's own mobile viewport rules), wide
     *  viewport kept available. Per tab; toggle-off restores
     *  through this same path. */
    private void applyViewport(WebView web, Tab tab) {
        try {
            WebSettings s = web.getSettings();
            boolean desktop = tab != null && tab.desktop;
            s.setUseWideViewPort(true);
            s.setLoadWithOverviewMode(desktop);
        } catch (Throwable ignored) {
            // Best-effort (v1.4 guard).
        }
    }

    /** v1.5: the active-UA display moved from the floating chip
     *  into the menu sheet's "User Agent" row. v1.13: that row is
     *  GONE with the rest of the menu's UA section — the active-UA
     *  display now lives on the toolbar UA button's category badge
     *  and in the UA manager's status card. Every existing caller
     *  ("the active profile changed") keeps calling this; it
     *  refreshes both. */
    private void refreshUaText() {
        refreshUaBadge();
        refreshUaMgrStatus();
    }

    /** v1.13: the UA button's corner badge — FB / IG / A for the
     *  active profile's category, hidden for Default (no profile),
     *  the Tabs count badge's twin. Called on every apply path:
     *  profile apply, quick random, My Device save, Match UA to
     *  IP, clear-to-Default and startup. */
    private void refreshUaBadge() {
        if (mUaBadge == null || mStore == null) {
            return;
        }
        try {
            UaProfileStore.UaProfile active = mStore.active();
            if (active == null) {
                mUaBadge.setVisibility(View.GONE);
                return;
            }
            String badge;
            if (UaFactory.CAT_FACEBOOK.equals(active.category)) {
                badge = "FB";
            } else if (UaFactory.CAT_INSTAGRAM.equals(active.category)) {
                badge = "IG";
            } else {
                badge = "A";
            }
            mUaBadge.setText(badge);
            mUaBadge.setVisibility(View.VISIBLE);
        } catch (Throwable ignored) {
            // Badge is informational only (v1.4 guard).
        }
    }

    /** v1.13: the UA manager's status card + Default-row marker +
     *  My Device row label. Safe to call when the manager was
     *  never opened (views are bound at buildView). */
    private void refreshUaMgrStatus() {
        if (mStore == null || mUaStatusName == null) {
            return;
        }
        try {
            UaProfileStore.UaProfile active = mStore.active();
            if (active == null) {
                // v1.22: the default is a real thing now — the
                // phone's own device, shown by name.
                UaProfileStore.UaProfile mine = buildMyDeviceProfile();
                mUaStatusName.setText(R.string.br_ua_my_default);
                mUaStatusSub.setText(getString(R.string.br_ua_value,
                        mine.category, mine.deviceName,
                        UaFactory.displayLocale(mine.locale)));
            } else {
                mUaStatusName.setText(active.name);
                mUaStatusSub.setText(getString(R.string.br_ua_value,
                        active.category, active.deviceName,
                        UaFactory.displayLocale(active.locale)));
            }
            if (mUaMyDeviceActive != null) {
                mUaMyDeviceActive.setVisibility(active == null
                        ? View.VISIBLE : View.GONE);
            }
            if (mUaMyDeviceLabel != null) {
                mUaMyDeviceLabel.setText(myDeviceLabel());
            }
        } catch (Throwable ignored) {
            // Status card is informational only (v1.4 guard).
        }
    }

    // --------------------------------------------- site info (v1.14)

    /** The site icon's glyph for a URL: the lock on HTTPS, the
     *  info glyph on everything else (plain HTTP, local and
     *  internal pages) — Chrome's model, in this app's one icon
     *  family and theme tint. */
    private static int siteIconRes(String url) {
        return url != null && url.startsWith("https://")
                ? R.drawable.ic_v_lock : R.drawable.ic_v_info;
    }

    /** Keep the address bar's site icon in step with the page
     *  being shown — called from the same places that set the
     *  address text (page start/finish, tab activation). */
    private void refreshSiteIcon(String url) {
        if (mSiteIcon == null) {
            return;
        }
        try {
            mSiteIcon.setImageResource(siteIconRes(url));
        } catch (Throwable ignored) {
            // Icon is cosmetic only (v1.4 guard).
        }
    }

    /** Open the site-info sheet, populated from the ACTIVE tab:
     *  icon + host, the plain secure / not-secure line, the full
     *  URL, and the Desktop-site row's current per-tab state.
     *  The sheet shares the ☰ menu's scrim and sits in the same
     *  Back chain (see handleBack). */
    private void openSiteInfo() {
        if (mBroken || mSiteInfoPanel == null || mScrim == null) {
            return;
        }
        try {
            // Like the menu: opening the sheet always brings the
            // bars back first, and the two sheets never stack.
            setChromeHidden(false);
            closeMenu();
            String url = currentUrl();
            Uri uri = url != null ? Uri.parse(url) : null;
            String host = uri != null && uri.getHost() != null
                    && !uri.getHost().isEmpty() ? uri.getHost()
                    : (url != null ? url : "");
            boolean secure = url != null && url.startsWith("https://");
            boolean web = secure || (url != null && url.startsWith("http://"));
            if (mSiIcon != null) {
                mSiIcon.setImageResource(siteIconRes(url));
            }
            if (mSiHost != null) {
                mSiHost.setText(host);
            }
            if (mSiSecure != null) {
                mSiSecure.setText(secure ? R.string.br_site_secure
                        : web ? R.string.br_site_insecure
                        : R.string.br_site_local);
            }
            if (mSiUrl != null) {
                mSiUrl.setText(url != null ? url : "");
            }
            Tab t = activeTab();
            if (mSiDesktopState != null) {
                mSiDesktopState.setText(t != null && t.desktop
                        ? R.string.br_state_on : R.string.br_state_off);
            }
            mScrim.setVisibility(View.VISIBLE);
            mSiteInfoPanel.setVisibility(View.VISIBLE);
        } catch (Throwable ignored) {
            // Sheet is chrome; its failure must not hurt the page.
        }
    }

    private void closeSiteInfo() {
        try {
            if (mSiteInfoPanel != null) {
                mSiteInfoPanel.setVisibility(View.GONE);
            }
            // The scrim is shared with the ☰ menu: drop it only
            // when that sheet is closed too.
            if (mScrim != null && (mMenuPanel == null
                    || mMenuPanel.getVisibility() != View.VISIBLE)) {
                mScrim.setVisibility(View.GONE);
            }
        } catch (Throwable ignored) {
            // Best-effort (v1.4 guard).
        }
    }

    /** v1.7: formerly the on-screen message line. That line is
     *  GONE — no text of any kind is displayed on the browser
     *  screen. Every notice is stored here and rendered only into
     *  the ☰ menu's single status line (renderMenuStatus), where
     *  it stays until the menu is closed, a new notice replaces
     *  it, or a new page starts loading. Call sites are unchanged:
     *  proxy auth, SSL errors, Match UA to IP progress/results. */
    private void showStatus(String msg) {
        mNotice = msg;
        renderMenuStatus();
    }

    // ------------------------------------------------- menu + find

    private void openMenu() {
        if (mBroken || mMenuPanel == null || mScrim == null) {
            return;
        }
        try {
            // v1.7: opening the menu always brings the bars back
            // first — auto-hide can never trap the user without
            // the ☰ button that opens this sheet.
            setChromeHidden(false);
            // v1.14: the two sheets never stack.
            closeSiteInfo();
            refreshUaText();
            refreshHeader();
            refreshMenuTiles();
            mScrim.setVisibility(View.VISIBLE);
            mMenuPanel.setVisibility(View.VISIBLE);
        } catch (Throwable ignored) {
            // Menu is chrome; its failure must not hurt the page.
        }
    }

    private void closeMenu() {
        try {
            if (mScrim != null) {
                mScrim.setVisibility(View.GONE);
            }
            if (mMenuPanel != null) {
                mMenuPanel.setVisibility(View.GONE);
            }
            // v1.7: a notice has been on display while the menu
            // was open; once read, the status line falls back to
            // the connection state.
            if (mNotice != null) {
                mNotice = null;
                renderMenuStatus();
            }
        } catch (Throwable ignored) {
            // Best-effort (v1.4 guard).
        }
    }

    private void openFind() {
        if (mBroken || mFindBar == null || mFindText == null) {
            return;
        }
        try {
            mFindBar.setVisibility(View.VISIBLE);
            mFindText.requestFocus();
            InputMethodManager imm = (InputMethodManager) getActivity()
                    .getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) {
                imm.showSoftInput(mFindText, InputMethodManager.SHOW_IMPLICIT);
            }
        } catch (Throwable ignored) {
            // Best-effort (v1.4 guard).
        }
    }

    private void closeFind() {
        try {
            if (mWeb != null) {
                mWeb.clearMatches();
            }
            if (mFindBar != null) {
                mFindBar.setVisibility(View.GONE);
            }
            if (mFindCount != null) {
                mFindCount.setText("");
            }
        } catch (Throwable ignored) {
            // Best-effort (v1.4 guard).
        }
    }

    private void runFind() {
        if (mWeb == null || mFindText == null) {
            return;
        }
        try {
            String q = mFindText.getText().toString();
            if (q.isEmpty()) {
                mWeb.clearMatches();
                if (mFindCount != null) {
                    mFindCount.setText("");
                }
            } else {
                mWeb.findAllAsync(q);
            }
        } catch (Throwable ignored) {
            // Find is best-effort (v1.4 guard).
        }
    }

    private void findStep(boolean forward) {
        if (mWeb == null) {
            return;
        }
        try {
            mWeb.findNext(forward);
        } catch (Throwable ignored) {
            // Best-effort (v1.4 guard).
        }
    }

    // ------------------------------------------- auto-hide (v1.7)

    /** Via's "Scroll to hide/show": scrolling DOWN slides the
     *  address bar and bottom toolbar away (and the activity's tab
     *  bar with them, via MainActivity.setTabBarHidden), so the
     *  page becomes truly full-screen; scrolling UP, or reaching
     *  the top of the page, brings everything back. Only ever
     *  active on the browser sub-view with no menu/find open. */
    private void onWebScroll(int t, int oldt) {
        if (mBroken || mTopBar == null || mBottomBar == null) {
            return;
        }
        try {
            // v1.10: fullscreen pins the chrome away; the Auto-hide
            // setting (browser settings) turns this whole behaviour
            // off — "Always show" in Via's terms.
            if (mFullscreen) {
                return;
            }
            if (mData != null && !mData.autoHide()) {
                setChromeHidden(false);
                return;
            }
            if (mMainView == null || mMainView.getVisibility() != View.VISIBLE
                    || (mMenuPanel != null && mMenuPanel.getVisibility() == View.VISIBLE)
                    || (mFindBar != null && mFindBar.getVisibility() == View.VISIBLE)
                    || (mTabsOverlay != null && mTabsOverlay.getVisibility() == View.VISIBLE)
                    || (mSourceOverlay != null && mSourceOverlay.getVisibility() == View.VISIBLE)) {
                setChromeHidden(false);
                return;
            }
            if (t <= 0) {
                setChromeHidden(false);
                return;
            }
            int dy = t - oldt;
            if (dy > 10 && t > 80) {
                setChromeHidden(true);
            } else if (dy < -10) {
                setChromeHidden(false);
            }
        } catch (Throwable ignored) {
            // Auto-hide is cosmetic (v1.4 guard discipline).
        }
    }

    private void setChromeHidden(boolean hidden) {
        setChromeHidden(hidden, true);
    }

    private void setChromeHidden(boolean hidden, boolean animate) {
        if (mChromeHidden == hidden && animate) {
            return;
        }
        mChromeHidden = hidden;
        try {
            animateBarHeight(mTopBar, hidden, animate);
            animateBarHeight(mBottomBar, hidden, animate);
        } catch (Throwable ignored) {
            // Bars fall back to their layout state (v1.4 guard).
        }
        try {
            Activity a = getActivity();
            if (a instanceof MainActivity) {
                ((MainActivity) a).setTabBarHidden(hidden, animate);
            }
        } catch (Throwable ignored) {
            // The tab bar is the activity's business (v1.4 guard).
        }
    }

    /** Animate a bar's layout height to 0 (hide) or back to its
     *  natural height (show), so the WebView smoothly gains/loses
     *  the space instead of jumping. Falls back to an instant
     *  visibility flip on any failure. */
    private void animateBarHeight(final View bar, final boolean hide,
                                  boolean animate) {
        if (bar == null) {
            return;
        }
        Object tag = bar.getTag();
        if (tag instanceof ValueAnimator) {
            ((ValueAnimator) tag).cancel();
            bar.setTag(null);
        }
        if (!animate) {
            ViewGroup.LayoutParams lp0 = bar.getLayoutParams();
            if (lp0 != null && lp0.height != ViewGroup.LayoutParams.WRAP_CONTENT) {
                lp0.height = ViewGroup.LayoutParams.WRAP_CONTENT;
                bar.setLayoutParams(lp0);
            }
            bar.setVisibility(hide ? View.GONE : View.VISIBLE);
            return;
        }
        try {
            bar.measure(
                    View.MeasureSpec.makeMeasureSpec(bar.getWidth(),
                            View.MeasureSpec.AT_MOST),
                    View.MeasureSpec.makeMeasureSpec(0,
                            View.MeasureSpec.UNSPECIFIED));
            final int natural = bar.getMeasuredHeight();
            final int from = hide
                    ? (bar.getVisibility() == View.VISIBLE && bar.getHeight() > 0
                            ? bar.getHeight() : natural)
                    : 0;
            if (hide && bar.getVisibility() != View.VISIBLE) {
                return;
            }
            if (!hide) {
                bar.setVisibility(View.VISIBLE);
            }
            ValueAnimator anim = ValueAnimator.ofInt(from, hide ? 0 : natural);
            anim.setDuration(180);
            anim.setInterpolator(new DecelerateInterpolator());
            anim.addUpdateListener(a -> {
                ViewGroup.LayoutParams lp = bar.getLayoutParams();
                if (lp != null) {
                    lp.height = (Integer) a.getAnimatedValue();
                    bar.setLayoutParams(lp);
                }
            });
            anim.addListener(new AnimatorListenerAdapter() {
                @Override
                public void onAnimationEnd(Animator a) {
                    ViewGroup.LayoutParams lp = bar.getLayoutParams();
                    if (lp != null) {
                        lp.height = ViewGroup.LayoutParams.WRAP_CONTENT;
                        bar.setLayoutParams(lp);
                    }
                    if (hide) {
                        bar.setVisibility(View.GONE);
                    }
                    bar.setTag(null);
                }

                @Override
                public void onAnimationCancel(Animator a) {
                    bar.setTag(null);
                }
            });
            bar.setTag(anim);
            anim.start();
        } catch (Throwable ignored) {
            bar.setVisibility(hide ? View.GONE : View.VISIBLE);
        }
    }

    // -------------------------------------------------- match to IP

    private void matchUaToIp() {
        if (mMatching || mBroken || mStore == null) {
            return;
        }
        UaProfileStore.UaProfile active = mStore.active();
        if (active == null) {
            // v1.22: on the My Device default there is no stored
            // profile for Match to re-fit — store the device
            // profile first, so Match works from every state.
            try {
                UaProfileStore.UaProfile mine = buildMyDeviceProfile();
                mine.name = getString(R.string.br_my_name, mine.deviceName);
                mStore.add(mine);
                mStore.setActiveId(mine.id);
                active = mine;
                refreshUaText();
            } catch (Throwable ignored) {
                // Best-effort (v1.4 guard).
            }
            if (active == null) {
                uaMatchNotice(getString(R.string.br_match_failed));
                return;
            }
        }
        if (!vpnRunning()) {
            uaMatchNotice(getString(R.string.br_match_vpn_off));
            return;
        }
        String proxy = profileProxyString();
        if (proxy == null) {
            uaMatchNotice(getString(R.string.br_match_failed));
            return;
        }
        mMatching = true;
        showStatus(getString(R.string.br_matching));
        final long activeId = active.id;
        new Thread(() -> {
            JSONObject result = null;
            try {
                result = checkViaBackend(proxy);
            } catch (Exception ignored) {
                // Handled below as a failed check.
            }
            final JSONObject res = result;
            mUi.post(() -> onMatchResult(activeId, res));
        }).start();
    }

    /** Same call the IP Details tab makes: the backend connects
     *  THROUGH the proxy and reports its exit IP + country. */
    private JSONObject checkViaBackend(String proxy) throws Exception {
        JSONObject req = new JSONObject();
        req.put("proxy", proxy);
        req.put("mode", "single");
        HttpURLConnection conn = (HttpURLConnection) new URL(API_URL).openConnection();
        try {
            conn.setRequestMethod("POST");
            conn.setConnectTimeout(15000);
            conn.setReadTimeout(60000);
            conn.setDoOutput(true);
            conn.setRequestProperty("Content-Type", "application/json");
            OutputStream os = conn.getOutputStream();
            os.write(req.toString().getBytes(StandardCharsets.UTF_8));
            os.close();
            int code = conn.getResponseCode();
            InputStream is = code >= 200 && code < 300
                    ? conn.getInputStream() : conn.getErrorStream();
            if (is == null) {
                throw new java.io.IOException("HTTP " + code);
            }
            BufferedReader br = new BufferedReader(
                    new InputStreamReader(is, StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = br.readLine()) != null) {
                sb.append(line);
            }
            br.close();
            if (code < 200 || code >= 300) {
                throw new java.io.IOException("HTTP " + code);
            }
            return new JSONObject(sb.toString());
        } finally {
            conn.disconnect();
        }
    }

    private void onMatchResult(long activeId, JSONObject res) {
        mMatching = false;
        if (getActivity() == null) {
            return;
        }
        String countryCode = null;
        String country = null;
        if (res != null && res.optBoolean("ok", false)) {
            countryCode = optStr(res, "countryCode");
            country = optStr(res, "country");
        }
        if (countryCode == null) {
            uaMatchNotice(getString(R.string.br_match_failed));
            return;
        }
        UaProfileStore.UaProfile active = mStore.active();
        if (active == null || active.id != activeId) {
            uaMatchNotice(getString(R.string.br_match_failed));
            return;
        }
        active.locale = UaData.localeForCountry(countryCode);
        mStore.update(active);
        applyActiveProfile(true);
        refreshUaText();
        refreshUaManager();
        uaMatchNotice(getString(R.string.br_match_ok,
                country != null ? country : countryCode,
                UaFactory.displayLocale(active.locale)));
    }

    /** v1.13: Match UA to IP outcomes. The notice still lands on
     *  the ☰ menu's status line (showStatus, unchanged), but
     *  Match now lives in the UA manager — a surface Pobitra may
     *  never pair with the menu — so terminal outcomes ALSO toast,
     *  where he actually is. Progress ("Checking exit IP…") stays
     *  status-line only. */
    private void uaMatchNotice(String msg) {
        showStatus(msg);
        if (getActivity() != null) {
            Toast.makeText(getActivity(), msg, Toast.LENGTH_LONG).show();
        }
    }

    private static String optStr(JSONObject o, String key) {
        if (!o.has(key) || o.isNull(key)) {
            return null;
        }
        String v = o.optString(key, "");
        return v.isEmpty() ? null : v;
    }

    /** The current proxy profile as host:port[:user:pass] — the plain
     *  format the ProxyPulse backend checks (same as IP Details). */
    private String profileProxyString() {
        if (mManager == null) {
            return null;
        }
        Profile p = mManager.getDefault();
        if (p == null) {
            return null;
        }
        String server = p.getServer();
        if (server == null || server.isEmpty()) {
            return null;
        }
        StringBuilder sb = new StringBuilder(server).append(':').append(p.getPort());
        if (p.isUserPw()) {
            String user = p.getUsername();
            String pass = p.getPassword();
            sb.append(':').append(user == null ? "" : user)
                    .append(':').append(pass == null ? "" : pass);
        }
        return sb.toString();
    }

    // ------------------------------------------------------ subviews

    /** v1.10: one switcher for all the browser's sub-views (the
     *  browser itself, the User Agent screen, bookmarks, history,
     *  saved pages, browser settings) — exactly one is visible
     *  at a time, which is also what handleBack() walks. */
    private void showOnly(View which) {
        View[] all = {mMainView, mUaMgrView, mBookmarksView,
                mHistoryView, mSavedView, mBSettingsView};
        for (View v : all) {
            if (v != null) {
                v.setVisibility(v == which ? View.VISIBLE : View.GONE);
            }
        }
    }

    private boolean isShown(View v) {
        return v != null && v.getVisibility() == View.VISIBLE;
    }

    private void showBrowser() {
        showOnly(mMainView);
        refreshUaText();
    }

    /** v1.22: the ONE User Agent screen — the only UA control
     *  surface in the app, behind the toolbar's UA button and
     *  Home's Profiles-section row. Opens with the picker seeded
     *  from what's current. */
    private void showUaManager() {
        setChromeHidden(false);
        showOnly(mUaMgrView);
        seedUaPicker();
        refreshUaManager();
    }

    /** v1.22: Home's Profiles-section "User Agent" row — the
     *  browser is on screen by the time this runs (MainActivity
     *  switches first / parks the request until creation), so
     *  open the same simple screen the toolbar button opens. */
    public void openUaPickerFromHome() {
        try {
            showUaManager();
        } catch (Throwable ignored) {
            // Forwarder is best-effort (v1.4 guard).
        }
    }

    /** v1.22: re-render the User Agent screen: the Current card,
     *  the My Device row's label + active marker, and the three
     *  picker rows. */
    private void refreshUaManager() {
        refreshUaMgrStatus();
        refreshUaPicker();
    }

    private void showBookmarks() {
        setChromeHidden(false);
        showOnly(mBookmarksView);
        refreshBookmarkList();
    }

    private void showHistory() {
        setChromeHidden(false);
        showOnly(mHistoryView);
        refreshHistoryList();
    }

    private void showSaved() {
        setChromeHidden(false);
        showOnly(mSavedView);
        refreshSavedList();
    }

    private void showBSettings() {
        setChromeHidden(false);
        showOnly(mBSettingsView);
        refreshBSettings();
    }

    // ------------------------------------------- UA picker (v1.22)

    /** Display label for a picker category — the website's names:
     *  "Android", "Instagram (Android)", "Facebook (Android)". */
    private String categoryLabel(String category) {
        if (UaFactory.CAT_INSTAGRAM.equals(category)) {
            return getString(R.string.br_cat_instagram_full);
        }
        if (UaFactory.CAT_FACEBOOK.equals(category)) {
            return getString(R.string.br_cat_facebook_full);
        }
        return getString(R.string.br_cat_android);
    }

    /** Seed the picker from the active profile when there is one
     *  (its category + its catalog device — a saved profile stays
     *  the current selection until he picks something else), else
     *  the sensible default: Android on the design's Galaxy S24. */
    private void seedUaPicker() {
        try {
            UaProfileStore.UaProfile active = mStore != null ? mStore.active() : null;
            if (active != null) {
                mPickCategory = active.category;
                UaData.ADevice dev = active.device();
                if (dev != null) {
                    mPickDevice = dev;
                    return;
                }
            }
            mPickCategory = UaFactory.CAT_ANDROID;
            mPickDevice = deviceByCode("SM-S921B");
            if (mPickDevice == null) {
                mPickDevice = UaData.ANDROID_DEVICES[0];
            }
        } catch (Throwable ignored) {
            // Best-effort (v1.4 guard).
        }
    }

    private void refreshUaPicker() {
        try {
            if (mPickCategoryView != null) {
                mPickCategoryView.setText(categoryLabel(mPickCategory));
            }
            if (mPickBrandView != null) {
                mPickBrandView.setText(mPickDevice != null ? mPickDevice.brand : "");
            }
            if (mPickDeviceView != null) {
                mPickDeviceView.setText(mPickDevice != null
                        ? mPickDevice.name + " · " + mPickDevice.code : "");
            }
        } catch (Throwable ignored) {
            // Picker rows are informational until tapped (v1.4 guard).
        }
    }

    /** The pool's brands, in first-appearance order. */
    private List<String> pickerBrands() {
        List<String> brands = new ArrayList<>();
        for (UaData.ADevice d : UaData.ANDROID_DEVICES) {
            if (!brands.contains(d.brand)) {
                brands.add(d.brand);
            }
        }
        return brands;
    }

    private void pickUaCategory() {
        final String[] cats = UaFactory.CATEGORIES;
        String[] labels = new String[cats.length];
        int checked = 0;
        for (int i = 0; i < cats.length; i++) {
            labels[i] = categoryLabel(cats[i]);
            if (cats[i].equals(mPickCategory)) {
                checked = i;
            }
        }
        new AlertDialog.Builder(getActivity())
                .setTitle(R.string.br_pick_category)
                .setSingleChoiceItems(labels, checked, (d, which) -> {
                    mPickCategory = cats[which];
                    refreshUaPicker();
                    d.dismiss();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void pickUaBrand() {
        final List<String> brands = pickerBrands();
        String[] labels = brands.toArray(new String[0]);
        int checked = mPickDevice != null ? brands.indexOf(mPickDevice.brand) : 0;
        if (checked < 0) {
            checked = 0;
        }
        new AlertDialog.Builder(getActivity())
                .setTitle(R.string.br_pick_brand)
                .setSingleChoiceItems(labels, checked, (d, which) -> {
                    String brand = brands.get(which);
                    if (mPickDevice == null || !brand.equals(mPickDevice.brand)) {
                        // Brand changed: land on its first device,
                        // like the website's cascading selects.
                        for (UaData.ADevice dev : UaData.ANDROID_DEVICES) {
                            if (dev.brand.equals(brand)) {
                                mPickDevice = dev;
                                break;
                            }
                        }
                    }
                    refreshUaPicker();
                    d.dismiss();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void pickUaDevice() {
        if (mPickDevice == null) {
            return;
        }
        final List<UaData.ADevice> devices = new ArrayList<>();
        for (UaData.ADevice d : UaData.ANDROID_DEVICES) {
            if (d.brand.equals(mPickDevice.brand)) {
                devices.add(d);
            }
        }
        String[] labels = new String[devices.size()];
        int checked = 0;
        for (int i = 0; i < devices.size(); i++) {
            labels[i] = devices.get(i).name + " · " + devices.get(i).code;
            if (devices.get(i).code.equals(mPickDevice.code)) {
                checked = i;
            }
        }
        new AlertDialog.Builder(getActivity())
                .setTitle(R.string.br_pick_device)
                .setSingleChoiceItems(labels, checked, (d, which) -> {
                    mPickDevice = devices.get(which);
                    refreshUaPicker();
                    d.dismiss();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    /** Apply the picker's selection. The store stays single-slot:
     *  with a profile already stored, it is updated IN PLACE (its
     *  id and its locale — possibly IP-matched — survive); with
     *  none, one is created. The browser then uses the picked UA
     *  immediately, exactly like the old profile apply did. */
    private void applyUaPicker() {
        if (mStore == null || mPickDevice == null) {
            return;
        }
        if (!UaFactory.supported(mPickCategory, mPickDevice)) {
            Toast.makeText(getActivity(),
                    getString(R.string.br_ua_unavailable, categoryLabel(mPickCategory)),
                    Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            String os = mPickDevice.versions[mPickDevice.versions.length - 1];
            UaProfileStore.UaProfile active = mStore.active();
            UaProfileStore.UaProfile p = active != null ? active
                    : new UaProfileStore.UaProfile();
            p.category = mPickCategory;
            p.deviceName = mPickDevice.name;
            p.deviceCode = mPickDevice.code;
            p.osVer = os;
            p.build = UaData.buildFor(mPickDevice, os);
            if (active == null) {
                p.locale = "en_US";
            }
            p.name = mPickDevice.brand + " " + mPickDevice.name
                    + " – " + mPickCategory;
            p.deviceBrand = mPickDevice.brand;
            p.devDpi = mPickDevice.dpi;
            p.devRes = mPickDevice.res;
            p.devCodename = mPickDevice.codename;
            p.devChipset = mPickDevice.chipset;
            p.devTablet = mPickDevice.tablet;
            p.appChrome = null;
            p.appIg = null;
            p.appIgCode = null;
            p.appFb = null;
            p.appFbBuild = null;
            if (active != null) {
                mStore.update(p);
            } else {
                mStore.add(p);
                mStore.setActiveId(p.id);
            }
            applyActiveProfile(true);
            refreshUaText();
            Toast.makeText(getActivity(),
                    getString(R.string.br_applied, p.name), Toast.LENGTH_SHORT).show();
        } catch (Throwable ignored) {
            // Best-effort (v1.4 guard).
        }
    }

    /** The My Device row: back to the default — no stored profile,
     *  the browser uses the phone's own device UA (applyUaTo
     *  builds it on the fly). The stored profile row itself is
     *  kept in the store, just no longer active. */
    private void resetToMyDevice() {
        if (mStore == null) {
            return;
        }
        try {
            mStore.setActiveId(0);
            applyActiveProfile(true);
            refreshUaText();
            seedUaPicker();
            Toast.makeText(getActivity(), R.string.br_ua_reset_ok,
                    Toast.LENGTH_SHORT).show();
        } catch (Throwable ignored) {
            // Best-effort (v1.4 guard).
        }
    }

    /** v1.22: the DEFAULT UA profile — the phone's own device,
     *  built from its real data with zero action needed: the pool
     *  entry when the model code is catalogued (its verified
     *  dpi/res/codename/chipset), otherwise a synthetic entry from
     *  Build + the real display metrics. The Android version is
     *  always the phone's own release and the app versions are
     *  read from the installed packages (pool versions when a
     *  package is absent). Transient — never stored by itself;
     *  Match UA to IP stores it when it needs a profile to re-fit. */
    private UaProfileStore.UaProfile buildMyDeviceProfile() {
        String model = Build.MODEL != null ? Build.MODEL : "";
        UaData.ADevice dev = deviceByCode(model);
        if (dev == null) {
            String brand = Build.BRAND != null && !Build.BRAND.isEmpty()
                    ? Character.toUpperCase(Build.BRAND.charAt(0)) + Build.BRAND.substring(1)
                    : "Android";
            DisplayMetrics dm = getResources().getDisplayMetrics();
            int w = Math.min(dm.widthPixels, dm.heightPixels);
            int h = Math.max(dm.widthPixels, dm.heightPixels);
            boolean tablet = getResources().getConfiguration()
                    .smallestScreenWidthDp >= 600;
            dev = UaData.myDevice(brand, model, model, tablet,
                    Build.VERSION.RELEASE, dm.densityDpi, w + "x" + h,
                    Build.DEVICE, Build.HARDWARE);
        }
        String os = Build.VERSION.RELEASE != null ? Build.VERSION.RELEASE : "15";
        UaProfileStore.UaProfile p = new UaProfileStore.UaProfile();
        p.category = UaFactory.CAT_ANDROID;
        p.deviceName = dev.name;
        p.deviceCode = dev.code;
        p.osVer = os;
        p.build = UaData.buildFor(dev, os);
        Locale sys = Locale.getDefault();
        String lang = sys.getLanguage();
        String country = sys.getCountry();
        p.locale = lang != null && !lang.isEmpty()
                ? lang + "_" + (country != null && !country.isEmpty() ? country : "US")
                : "en_US";
        p.deviceBrand = dev.brand;
        p.devDpi = dev.dpi;
        p.devRes = dev.res;
        p.devCodename = dev.codename;
        p.devChipset = dev.chipset;
        p.devTablet = dev.tablet;
        String[] v = packageVersion("com.android.chrome");
        p.appChrome = v != null ? v[0] : null;
        v = packageVersion("com.instagram.android");
        p.appIg = v != null ? v[0] : null;
        p.appIgCode = v != null ? v[1] : null;
        v = packageVersion("com.facebook.katana");
        if (v != null) {
            p.appFb = v[0];
            p.appFbBuild = v[1];
        }
        return p;
    }

    /** The UA string for the My Device default. */
    private String myDeviceUa() {
        try {
            return buildMyDeviceProfile().ua();
        } catch (Throwable ignored) {
            return null;
        }
    }

    /** Installed {versionName, versionCode} for a package, or null
     *  when the package is absent or unreadable — the caller then
     *  silently keeps the pool version (no error UI, by design). */
    private String[] packageVersion(String pkg) {
        try {
            PackageInfo info = getActivity().getPackageManager().getPackageInfo(pkg, 0);
            if (info == null || info.versionName == null) {
                return null;
            }
            return new String[]{info.versionName, String.valueOf(info.versionCode)};
        } catch (Throwable ignored) {
            return null;
        }
    }

    private UaData.ADevice deviceByCode(String code) {
        for (UaData.ADevice d : UaData.ANDROID_DEVICES) {
            if (d.code.equals(code)) {
                return d;
            }
        }
        return null;
    }

    /** The picker label for the My Device row: "📱 My Device ·
     *  Samsung Galaxy S23 Ultra" (marketing name when catalogued,
     *  the bare model code otherwise). */
    private String myDeviceLabel() {
        String model = Build.MODEL != null ? Build.MODEL : "";
        UaData.ADevice match = deviceByCode(model);
        String display = match != null
                ? match.brand + " " + match.name : model;
        return getString(R.string.br_my_device_row, display);
    }
    /** v1.12: the address-bar QR scan (text mode) returns here.
     *  The scanned text goes through the exact path typed input
     *  takes — a URL or bare domain loads in the active tab, any
     *  other text becomes a search — so nothing scanned is lost. */
    @Override
    public void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQ_QR_SCAN || resultCode != Activity.RESULT_OK
                || data == null || mAddress == null) {
            return;
        }
        String text = data.getStringExtra(QrScanActivity.EXTRA_TEXT);
        if (text == null || text.trim().isEmpty()) {
            return;
        }
        mAddress.setText(text.trim());
        loadAddress();
    }

    // ------------------------------------------------------------ tabs

    private Tab activeTab() {
        return mActiveTab >= 0 && mActiveTab < mTabs.size()
                ? mTabs.get(mActiveTab) : null;
    }

    /** Create the tab's WebView if it has none: settings/clients
     *  from configureWebView, the UA from the active profile (or
     *  the tab's desktop mode), then either the saved history
     *  (restoreState) or the tab's URL. */
    private BrowserWebView ensureWebView(Tab tab) {
        if (tab.web != null) {
            return tab.web;
        }
        BrowserWebView web = new BrowserWebView(getActivity());
        web.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        tab.web = web;
        configureWebView(web, tab);
        applyUaTo(web, tab);
        if (tab.state != null) {
            web.restoreState(tab.state);
            tab.state = null;
            if (web.getUrl() == null && tab.url != null) {
                web.loadUrl(tab.url);
            }
        } else if (tab.url != null) {
            web.loadUrl(tab.url);
        }
        return web;
    }

    /** Park a tab's WebView: save its history, destroy it, free
     *  the renderer. The tab keeps url/title/state and rebuilds
     *  lazily when next activated. */
    private void parkWebView(Tab tab) {
        if (tab == null || tab.web == null) {
            return;
        }
        try {
            Bundle b = new Bundle();
            tab.web.saveState(b);
            tab.state = b;
            if (tab.web.getUrl() != null) {
                tab.url = tab.web.getUrl();
            }
            if (tab.web.getTitle() != null && !tab.web.getTitle().isEmpty()) {
                tab.title = tab.web.getTitle();
            }
        } catch (Throwable ignored) {
            tab.state = null;
        }
        try {
            if (tab.web.getParent() != null) {
                ((ViewGroup) tab.web.getParent()).removeView(tab.web);
            }
            tab.web.destroy();
        } catch (Throwable ignored) {
            // Best-effort teardown.
        }
        tab.web = null;
    }

    /** Switch to the tab at {@code index}: its WebView (built or
     *  restored) goes into the container, the address bar and nav
     *  buttons follow it, and every OTHER tab except the one just
     *  left is parked — at most two WebViews stay alive. */
    private void activateTab(int index, boolean force) {
        if (mTabs.isEmpty() || mWebContainer == null) {
            return;
        }
        int idx = Math.max(0, Math.min(index, mTabs.size() - 1));
        if (idx == mActiveTab && !force && mWeb != null) {
            return;
        }
        stopReading();
        closeFind();
        int old = mActiveTab;
        mPrevTab = old;
        mActiveTab = idx;
        Tab tab = mTabs.get(idx);
        BrowserWebView web = ensureWebView(tab);
        mWebContainer.removeAllViews();
        if (web.getParent() != null) {
            ((ViewGroup) web.getParent()).removeView(web);
        }
        mWebContainer.addView(web);
        mWeb = web;
        for (int i = 0; i < mTabs.size(); i++) {
            if (i != idx && i != old) {
                parkWebView(mTabs.get(i));
            }
        }
        String url = web.getUrl() != null ? web.getUrl() : tab.url;
        if (mAddress != null && url != null) {
            mAddress.setText(url);
        }
        refreshSiteIcon(url);
        if (mProgress != null) {
            mProgress.setVisibility(View.GONE);
        }
        refreshNav();
        updateTabsBadge();
        persistTabs();
    }

    private void activateTab(int index) {
        activateTab(index, false);
    }

    /** A brand-new tab at the end, activated. New tabs open the
     *  default home (homeUrl()); the currently active UA profile
     *  applies to them via ensureWebView/applyUaTo. */
    private void newTab(String url, boolean incognito) {
        Tab t = new Tab();
        t.url = url;
        t.incognito = incognito;
        mTabs.add(t);
        activateTab(mTabs.size() - 1);
        updateTabsBadge();
        persistTabs();
    }

    private void closeTab(int index) {
        if (index < 0 || index >= mTabs.size()) {
            return;
        }
        if (index == mActiveTab) {
            stopReading();
        }
        Tab removed = mTabs.remove(index);
        parkWebView(removed);
        removed.state = null;
        if (mTabs.isEmpty()) {
            // Closing the LAST tab opens a fresh home tab — never
            // a blank or dead screen.
            mActiveTab = -1;
            mPrevTab = -1;
            Tab t = new Tab();
            t.url = homeUrl();
            mTabs.add(t);
            activateTab(0, true);
        } else if (index == mActiveTab) {
            // Neighbour: the tab that slid into this slot, or the
            // new last tab when the closed one was last.
            mActiveTab = -1;
            activateTab(Math.min(index, mTabs.size() - 1), true);
        } else if (index < mActiveTab) {
            mActiveTab--;
        }
        if (mPrevTab >= mTabs.size()) {
            mPrevTab = -1;
        }
        updateTabsBadge();
        persistTabs();
    }

    private void closeAllTabs() {
        stopReading();
        for (Tab t : mTabs) {
            parkWebView(t);
            t.state = null;
        }
        mTabs.clear();
        mActiveTab = -1;
        mPrevTab = -1;
        Tab t = new Tab();
        t.url = homeUrl();
        mTabs.add(t);
        activateTab(0, true);
        closeTabs();
    }

    private void updateTabsBadge() {
        if (mTabsCount != null) {
            mTabsCount.setText(String.valueOf(Math.max(1, mTabs.size())));
        }
    }

    // ------------------------------------------------------ tab store

    /** Persist the tab list (URLs + titles + active index) so the
     *  tabs survive an app restart. Incognito tabs are excluded —
     *  when the active tab is incognito the stored active index
     *  stays on the nearest stored tab. WebView histories are NOT
     *  persisted (they live in the in-memory saveState bundles);
     *  after a restart each tab reloads its URL. */
    private void persistTabs() {
        if (mTabPrefs == null) {
            return;
        }
        try {
            JSONArray arr = new JSONArray();
            int storedActive = 0;
            int storedIdx = -1;
            for (int i = 0; i < mTabs.size(); i++) {
                Tab t = mTabs.get(i);
                if (t.incognito) {
                    continue;
                }
                JSONObject o = new JSONObject();
                String url = t.web != null && t.web.getUrl() != null
                        ? t.web.getUrl() : t.url;
                o.put("u", url == null ? homeUrl() : url);
                o.put("t", t.title == null ? "" : t.title);
                if (t.desktop) {
                    o.put("d", 1);
                }
                arr.put(o);
                storedIdx++;
                if (i == mActiveTab) {
                    storedActive = storedIdx;
                }
            }
            mTabPrefs.edit()
                    .putString("tabs", arr.toString())
                    .putInt("active", storedActive)
                    .apply();
        } catch (Throwable ignored) {
            // Persistence is best-effort.
        }
    }

    private void restoreTabs() {
        mTabs.clear();
        mActiveTab = 0;
        mPrevTab = -1;
        try {
            String raw = mTabPrefs != null ? mTabPrefs.getString("tabs", null) : null;
            if (raw != null) {
                JSONArray arr = new JSONArray(raw);
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject o = arr.optJSONObject(i);
                    if (o == null) {
                        continue;
                    }
                    Tab t = new Tab();
                    t.url = o.optString("u", homeUrl());
                    t.title = o.optString("t", "");
                    t.desktop = o.optInt("d", 0) == 1;
                    mTabs.add(t);
                }
                int a = mTabPrefs.getInt("active", 0);
                mActiveTab = Math.max(0, Math.min(a, mTabs.size() - 1));
            }
        } catch (Throwable ignored) {
            mTabs.clear();
        }
        if (mTabs.isEmpty()) {
            Tab t = new Tab();
            t.url = homeUrl();
            mTabs.add(t);
            mActiveTab = 0;
        }
        updateTabsBadge();
    }

    // --------------------------------------------------- tab switcher

    private void openTabs() {
        if (mBroken || mTabsOverlay == null) {
            return;
        }
        try {
            setChromeHidden(false);
            refreshTabList();
            // v1.15: the switcher is a bottom sheet over the shared
            // scrim (the other sheets' grammar), and its list is
            // capped at ~55% of the screen height so the sheet
            // stays partial — content-sized below the cap.
            if (mScrim != null) {
                mScrim.setVisibility(View.VISIBLE);
            }
            mTabsOverlay.setVisibility(View.VISIBLE);
            if (mTabScroll != null && mTabList != null) {
                mTabList.measure(
                        View.MeasureSpec.makeMeasureSpec(
                                getResources().getDisplayMetrics().widthPixels,
                                View.MeasureSpec.AT_MOST),
                        View.MeasureSpec.makeMeasureSpec(0,
                                View.MeasureSpec.UNSPECIFIED));
                int cap = (int) (getResources().getDisplayMetrics().heightPixels * 0.55f);
                ViewGroup.LayoutParams lp = mTabScroll.getLayoutParams();
                lp.height = Math.min(mTabList.getMeasuredHeight(), cap);
                mTabScroll.setLayoutParams(lp);
            }
        } catch (Throwable ignored) {
            // Switcher is chrome; failure must not hurt the page.
        }
    }

    private void closeTabs() {
        try {
            if (mTabsOverlay != null) {
                mTabsOverlay.setVisibility(View.GONE);
            }
            // The scrim is shared with the ☰ menu and the
            // site-info sheet: drop it only when neither is open.
            if (mScrim != null
                    && (mMenuPanel == null
                            || mMenuPanel.getVisibility() != View.VISIBLE)
                    && (mSiteInfoPanel == null
                            || mSiteInfoPanel.getVisibility() != View.VISIBLE)) {
                mScrim.setVisibility(View.GONE);
            }
        } catch (Throwable ignored) {
            // Best-effort (v1.4 guard).
        }
    }

    private boolean tabsOpen() {
        return mTabsOverlay != null && mTabsOverlay.getVisibility() == View.VISIBLE;
    }

    private void refreshTabList() {
        if (mTabList == null || getActivity() == null) {
            return;
        }
        mTabList.removeAllViews();
        LayoutInflater inflater = LayoutInflater.from(getActivity());
        for (int i = 0; i < mTabs.size(); i++) {
            final int idx = i;
            final Tab t = mTabs.get(i);
            View card = inflater.inflate(R.layout.br_tab_card, mTabList, false);
            boolean isActive = idx == mActiveTab;
            card.setBackgroundResource(isActive
                    ? R.drawable.glass_card_active : R.drawable.glass_card);
            TextView title = card.findViewById(R.id.br_tab_title);
            TextView urlV = card.findViewById(R.id.br_tab_url);
            final String liveTitle = t.web != null && t.web.getTitle() != null
                    && !t.web.getTitle().isEmpty() ? t.web.getTitle() : t.title;
            title.setText(liveTitle != null && !liveTitle.isEmpty()
                    ? liveTitle : getString(R.string.br_tab_untitled));
            final String url = t.web != null && t.web.getUrl() != null
                    ? t.web.getUrl() : t.url;
            String host = url != null ? Uri.parse(url).getHost() : null;
            String line = host != null ? host : (url == null ? "" : url);
            if (t.incognito) {
                line = getString(R.string.br_tab_incognito)
                        + (line.isEmpty() ? "" : " · " + line);
            }
            urlV.setText(line);
            card.setOnClickListener(v -> {
                closeTabs();
                activateTab(idx);
            });
            card.setOnLongClickListener(v -> {
                // Duplicate tab (Via's action vocabulary): the copy
                // opens right after the original and becomes active.
                Tab copy = new Tab();
                copy.url = url;
                copy.title = liveTitle;
                copy.incognito = t.incognito;
                copy.desktop = t.desktop;
                mTabs.add(idx + 1, copy);
                closeTabs();
                activateTab(idx + 1);
                updateTabsBadge();
                persistTabs();
                return true;
            });
            card.findViewById(R.id.br_tab_close).setOnClickListener(v -> {
                closeTab(idx);
                if (tabsOpen()) {
                    refreshTabList();
                }
            });
            mTabList.addView(card);
        }
    }

    // ------------------------------------------------------------ back

    /**
     * v1.10 app-wide Back fix. Diagnosis: MainActivity never
     * overrode onBackPressed and the shell's fragments are
     * hide/show with NO back stack, so the platform default —
     * finish the activity — fired from every screen; nothing ever
     * consulted the browser's layers or the WebView's history, so
     * Back in the browser exited the app instead of going back a
     * page. MainActivity.onBackPressed now routes here first while
     * the Browser tab is current. Layer order (topmost first):
     * tab switcher → site-info sheet → ☰ menu sheet → find bar → view-source overlay
     * → profile-setup sub-view (back to profiles) → any other
     * sub-view (back to the browser) → the ACTIVE tab's WebView
     * history → not consumed, and the activity applies its normal
     * default, exactly like every other main tab.
     * v1.14: the site-info sheet joins the chain alongside the
     * ☰ menu sheet (the two never stack, so their relative order
     * here is only a formality).
     */
    public boolean handleBack() {
        if (mBroken) {
            return false;
        }
        try {
            if (tabsOpen()) {
                closeTabs();
                return true;
            }
            if (mReaderOverlay != null
                    && mReaderOverlay.getVisibility() == View.VISIBLE) {
                closeReader();
                return true;
            }
            if (mSiteInfoPanel != null
                    && mSiteInfoPanel.getVisibility() == View.VISIBLE) {
                closeSiteInfo();
                return true;
            }
            if (mMenuPanel != null && mMenuPanel.getVisibility() == View.VISIBLE) {
                closeMenu();
                return true;
            }
            if (mFindBar != null && mFindBar.getVisibility() == View.VISIBLE) {
                closeFind();
                return true;
            }
            if (mSourceOverlay != null
                    && mSourceOverlay.getVisibility() == View.VISIBLE) {
                closeSource();
                return true;
            }
            if (isShown(mUaMgrView) || isShown(mBookmarksView)
                    || isShown(mHistoryView) || isShown(mSavedView)
                    || isShown(mBSettingsView)) {
                showBrowser();
                return true;
            }
            if (mWeb != null && mWeb.canGoBack()) {
                mWeb.goBack();
                return true;
            }
        } catch (Throwable ignored) {
            // Back handling must never crash the shell.
        }
        return false;
    }

    /** Volume-key scrolling (a browser setting): MainActivity
     *  routes volume keys here while the Browser tab is current;
     *  returns true when the key was consumed for scrolling. */
    public boolean handleVolumeKey(boolean up) {
        if (mBroken || mWeb == null || mData == null || !mData.volumeScroll()) {
            return false;
        }
        try {
            if (!isShown(mMainView) || tabsOpen()) {
                return false;
            }
            int step = Math.max(1, (int) (mWeb.getHeight() * 0.85f));
            mWeb.scrollBy(0, up ? -step : step);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    // --------------------------------------------------------- library

    private interface EntryAction {
        void open(BrowserStore.Entry e);

        void delete(BrowserStore.Entry e);
    }

    private void fillItemList(LinearLayout list, TextView empty,
                              List<BrowserStore.Entry> entries,
                              boolean showDelete, final EntryAction action) {
        if (list == null || getActivity() == null) {
            return;
        }
        list.removeAllViews();
        if (empty != null) {
            empty.setVisibility(entries.isEmpty() ? View.VISIBLE : View.GONE);
        }
        LayoutInflater inflater = LayoutInflater.from(getActivity());
        for (final BrowserStore.Entry e : entries) {
            View row = inflater.inflate(R.layout.br_item_row, list, false);
            TextView title = row.findViewById(R.id.br_item_title);
            TextView sub = row.findViewById(R.id.br_item_sub);
            View del = row.findViewById(R.id.br_item_delete);
            title.setText(e.title != null && !e.title.isEmpty() ? e.title : e.url);
            sub.setText(e.url);
            row.setOnClickListener(v -> action.open(e));
            if (showDelete) {
                del.setVisibility(View.VISIBLE);
                del.setOnClickListener(v -> action.delete(e));
            }
            list.addView(row);
        }
    }

    private String currentTitle() {
        if (mWeb != null && mWeb.getTitle() != null && !mWeb.getTitle().isEmpty()) {
            return mWeb.getTitle();
        }
        Tab t = activeTab();
        return t != null && t.title != null ? t.title : "";
    }

    private String currentUrl() {
        if (mWeb != null && mWeb.getUrl() != null) {
            return mWeb.getUrl();
        }
        Tab t = activeTab();
        return t != null ? t.url : null;
    }

    private void openInActiveTab(String url) {
        showBrowser();
        if (mWeb != null && url != null) {
            mWeb.loadUrl(url);
        }
    }

    private void addBookmark() {
        String url = currentUrl();
        if (url == null || mData == null) {
            return;
        }
        String title = currentTitle();
        mData.addBookmark(title.isEmpty() ? url : title, url);
        Toast.makeText(getActivity(), R.string.br_bookmark_added,
                Toast.LENGTH_SHORT).show();
    }

    private void refreshBookmarkList() {
        if (mData == null) {
            return;
        }
        fillItemList(mBookmarkList, mBookmarksEmpty, mData.bookmarks(), true,
                new EntryAction() {
                    @Override
                    public void open(BrowserStore.Entry e) {
                        openInActiveTab(e.url);
                    }

                    @Override
                    public void delete(BrowserStore.Entry e) {
                        mData.removeBookmark(e.url);
                        refreshBookmarkList();
                    }
                });
    }

    private void refreshHistoryList() {
        if (mData == null) {
            return;
        }
        fillItemList(mHistoryList, mHistoryEmpty, mData.history(), false,
                new EntryAction() {
                    @Override
                    public void open(BrowserStore.Entry e) {
                        openInActiveTab(e.url);
                    }

                    @Override
                    public void delete(BrowserStore.Entry e) {
                        // History deletes as a whole (Clear button).
                    }
                });
    }

    private void refreshSavedList() {
        if (mData == null) {
            return;
        }
        fillItemList(mSavedList, mSavedEmpty, mData.savedPages(), true,
                new EntryAction() {
                    @Override
                    public void open(BrowserStore.Entry e) {
                        if (e.file != null && !e.file.isEmpty()) {
                            openInActiveTab("file://" + e.file);
                        }
                    }

                    @Override
                    public void delete(BrowserStore.Entry e) {
                        try {
                            if (e.file != null) {
                                new File(e.file).delete();
                            }
                        } catch (Throwable ignored) {
                            // A missing file deletes just as well.
                        }
                        mData.removeSavedPage(e.file);
                        refreshSavedList();
                    }
                });
    }

    // -------------------------------------------------------- downloads

    /** Downloads ride the system DownloadManager: the file lands
     *  in the public Downloads folder with a system notification.
     *  DownloadManager is a separate system component, so while
     *  the VPN is up its traffic rides the tunnel like any other
     *  app's — only this app's own WebView needed the in-app proxy
     *  override. blob:/data: URLs cannot be fetched by
     *  DownloadManager and are refused honestly. */
    private void startDownload(String url, String userAgent,
                               String contentDisposition, String mimeType) {
        try {
            if (url == null || url.startsWith("blob:") || url.startsWith("data:")) {
                showStatus(getString(R.string.br_download_unsupported));
                return;
            }
            DownloadManager.Request req =
                    new DownloadManager.Request(Uri.parse(url));
            String fileName = URLUtil.guessFileName(url, contentDisposition, mimeType);
            req.setTitle(fileName);
            if (mimeType != null) {
                req.setMimeType(mimeType);
            }
            String cookies = CookieManager.getInstance().getCookie(url);
            if (cookies != null) {
                req.addRequestHeader("Cookie", cookies);
            }
            if (userAgent != null) {
                req.addRequestHeader("User-Agent", userAgent);
            }
            req.setNotificationVisibility(
                    DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
            req.setDestinationInExternalPublicDir(
                    Environment.DIRECTORY_DOWNLOADS, fileName);
            DownloadManager dm = (DownloadManager) getActivity()
                    .getSystemService(Context.DOWNLOAD_SERVICE);
            if (dm == null) {
                showStatus(getString(R.string.br_download_unsupported));
                return;
            }
            dm.enqueue(req);
            showStatus(getString(R.string.br_download_started));
        } catch (Throwable t) {
            showStatus(getString(R.string.br_download_unsupported));
        }
    }

    private void openDownloads() {
        try {
            startActivity(new Intent(DownloadManager.ACTION_VIEW_DOWNLOADS));
        } catch (Throwable t) {
            showStatus(getString(R.string.br_download_unsupported));
        }
    }

    // ----------------------------------------------------- page actions

    private void sharePage() {
        String url = currentUrl();
        if (url == null) {
            return;
        }
        try {
            Intent i = new Intent(Intent.ACTION_SEND);
            i.setType("text/plain");
            i.putExtra(Intent.EXTRA_SUBJECT, currentTitle());
            i.putExtra(Intent.EXTRA_TEXT, url);
            startActivity(Intent.createChooser(i, getString(R.string.br_share)));
        } catch (Throwable ignored) {
            // No share targets — nothing to do.
        }
    }

    private void copyLink() {
        String url = currentUrl();
        if (url == null) {
            return;
        }
        try {
            ClipboardManager cm = (ClipboardManager) getActivity()
                    .getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) {
                cm.setPrimaryClip(ClipData.newPlainText("link", url));
                showStatus(getString(R.string.br_link_copied));
            }
        } catch (Throwable ignored) {
            // Clipboard is best-effort.
        }
    }

    /** Translate via Google Translate's page service, in this tab:
     *  the current URL is handed over and the translated page is
     *  served back through the same WebView (and the same proxy
     *  path). The target language follows the device locale. */
    private void translatePage() {
        String url = currentUrl();
        if (mWeb == null || url == null
                || !(url.startsWith("http://") || url.startsWith("https://"))) {
            return;
        }
        try {
            String tl = Locale.getDefault().getLanguage();
            if (tl == null || tl.isEmpty()) {
                tl = "en";
            }
            mWeb.loadUrl("https://translate.google.com/translate?sl=auto&tl="
                    + URLEncoder.encode(tl, "UTF-8")
                    + "&u=" + URLEncoder.encode(url, "UTF-8"));
        } catch (Throwable ignored) {
            // Best-effort (v1.4 guard).
        }
    }

    /** One-shot token guarding the source bridge: a page could
     *  call the bridge itself, so a delivery only counts while a
     *  View-source request with this exact token is outstanding. */
    private String mSourceToken;

    private class SourceBridge {
        @android.webkit.JavascriptInterface
        public void deliver(String token, String html) {
            if (token == null || !token.equals(mSourceToken)) {
                return;
            }
            mSourceToken = null;
            final String text = html == null ? "" : html;
            mUi.post(() -> {
                if (mSourceText == null) {
                    return;
                }
                if (text.isEmpty()) {
                    showStatus(getString(R.string.br_source_failed));
                    return;
                }
                mSourceText.setText(text.length() > 400000
                        ? text.substring(0, 400000) : text);
                setChromeHidden(false);
                if (mSourceOverlay != null) {
                    mSourceOverlay.setVisibility(View.VISIBLE);
                }
            });
        }
    }

    /** View source, fetched from INSIDE the page (a fetch of the
     *  page's own URL), so the source comes through the same
     *  network path — proxy override included — as the page
     *  itself. Shown in the source overlay. */
    private void viewSource() {
        if (mWeb == null || currentUrl() == null) {
            return;
        }
        try {
            mSourceToken = String.valueOf(java.lang.System.nanoTime());
            String js = "fetch(location.href).then(function(r){return r.text()})"
                    + ".then(function(t){window.__bs.deliver('"
                    + mSourceToken + "', t)})"
                    + ".catch(function(e){window.__bs.deliver('"
                    + mSourceToken + "', '')})";
            mWeb.evaluateJavascript(js, null);
        } catch (Throwable ignored) {
            showStatus(getString(R.string.br_source_failed));
        }
    }

    private void closeSource() {
        try {
            if (mSourceOverlay != null) {
                mSourceOverlay.setVisibility(View.GONE);
            }
        } catch (Throwable ignored) {
            // Best-effort (v1.4 guard).
        }
    }

    /** Reader mode (v1.15, rewritten — options audit): a REAL
     *  reader. The old implementation rewrote the page in place
     *  and painted it with hardcoded white (#ffffff / #111111)
     *  styling — blinding in Dark mode, hostile to the page's own
     *  scripts, and one-way (exit = full reload). Now: a
     *  readability-style extraction runs in the page (densest
     *  article block, chrome subtrees stripped, headings /
     *  paragraphs / list items kept in order) and returns
     *  {title, text} as JSON; the article is presented in the
     *  app's OWN reading view (br_reader_overlay — Astryx
     *  typography on pp_bg, correct in both themes). The page
     *  itself is never modified, so exiting is instant and exact.
     *  Pages with no extractable article get the honest
     *  br_reader_failed notice, as before. */
    private static final String READER_JS =
            "(function(){try{"
                    + "var best=null,bestScore=0;"
                    + "var nodes=document.querySelectorAll('article,main,section,div');"
                    + "for(var i=0;i<nodes.length;i++){var el=nodes[i];"
                    + "var ps=el.querySelectorAll('p');"
                    + "var score=0;for(var j=0;j<ps.length;j++){score+=ps[j].innerText.length;}"
                    + "if(score>bestScore){bestScore=score;best=el;}}"
                    + "if(!best||bestScore<200){return '';}"
                    + "var clone=best.cloneNode(true);"
                    + "var junk=clone.querySelectorAll('script,style,nav,header,footer,aside,form,button,iframe,noscript,svg');"
                    + "for(var k=0;k<junk.length;k++){junk[k].remove();}"
                    + "var parts=[];"
                    + "var blocks=clone.querySelectorAll('h1,h2,h3,h4,p,li,blockquote');"
                    + "for(var m=0;m<blocks.length;m++){var tx=(blocks[m].innerText||'').trim();"
                    + "if(tx.length>1){parts.push(tx);}}"
                    + "var text=parts.join('\\n\\n');"
                    + "if(text.length<200){return '';}"
                    + "var h1=document.querySelector('h1');"
                    + "var title=h1&&h1.innerText.trim()?h1.innerText.trim():(document.title||'');"
                    + "return JSON.stringify({title:title,text:text});"
                    + "}catch(e){return '';}})()";

    private void toggleReader() {
        final Tab t = activeTab();
        if (t == null || mWeb == null) {
            return;
        }
        if (mReaderOverlay != null
                && mReaderOverlay.getVisibility() == View.VISIBLE) {
            closeReader();
            return;
        }
        try {
            mWeb.evaluateJavascript(READER_JS, value -> {
                String raw = decodeJsString(value);
                String title = null;
                String text = null;
                if (raw != null && !raw.isEmpty()) {
                    try {
                        JSONObject o = new JSONObject(raw);
                        title = o.optString("title", "");
                        text = o.optString("text", "");
                    } catch (Throwable ignored) {
                        // Malformed extraction = no article.
                    }
                }
                if (text == null || text.trim().length() < 200
                        || mReaderOverlay == null || getActivity() == null) {
                    showStatus(getString(R.string.br_reader_failed));
                    return;
                }
                if (title == null || title.trim().isEmpty()) {
                    title = currentTitle();
                }
                mReaderTitle.setText(title);
                mReaderBody.setText(text.trim());
                setChromeHidden(false);
                mReaderOverlay.setVisibility(View.VISIBLE);
                t.reader = true;
                refreshMenuTiles();
            });
        } catch (Throwable ignored) {
            // Best-effort (v1.4 guard).
        }
    }

    /** Exit the reader view: the page underneath was never
     *  modified, so this is just the overlay going away. */
    private void closeReader() {
        try {
            if (mReaderOverlay != null) {
                mReaderOverlay.setVisibility(View.GONE);
            }
            Tab t = activeTab();
            if (t != null) {
                t.reader = false;
            }
        } catch (Throwable ignored) {
            // Best-effort (v1.4 guard).
        }
    }

    // ------------------------------------------------------- read aloud

    private void toggleReadAloud() {
        if (mReading) {
            stopReading();
            return;
        }
        if (mWeb == null) {
            return;
        }
        try {
            mWeb.evaluateJavascript(
                    "(function(){var t=document.body?document.body.innerText:'';"
                            + "return t?t.substring(0,6000):'';})()",
                    value -> {
                        String text = decodeJsString(value);
                        if (text != null && !text.trim().isEmpty()) {
                            speakText(text);
                        }
                    });
        } catch (Throwable ignored) {
            // Best-effort (v1.4 guard).
        }
    }

    /** evaluateJavascript hands back a JSON-encoded string;
     *  org.json decodes the quoting. */
    private static String decodeJsString(String value) {
        if (value == null || value.equals("null")) {
            return null;
        }
        try {
            Object o = new JSONTokener(value).nextValue();
            return o instanceof String ? (String) o : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private void speakText(final String text) {
        if (getActivity() == null) {
            return;
        }
        if (mTts == null) {
            mTts = new TextToSpeech(getActivity().getApplicationContext(),
                    status -> {
                        if (status == TextToSpeech.SUCCESS) {
                            speakText(text);
                        }
                    });
            return;
        }
        try {
            mTts.setLanguage(Locale.getDefault());
            mReading = true;
            mTts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "bulletsocks-read");
        } catch (Throwable ignored) {
            mReading = false;
        }
    }

    private void stopReading() {
        mReading = false;
        if (mTts != null) {
            try {
                mTts.stop();
            } catch (Throwable ignored) {
                // Best-effort.
            }
        }
    }

    // ---------------------------------------------- desktop / incognito

    /** Desktop site is per tab (v1.10): the tab's WebView switches
     *  to a desktop Chrome UA and reloads; switching off restores
     *  the active UA profile's string. */
    private void toggleDesktop() {
        Tab t = activeTab();
        if (t == null || mWeb == null) {
            return;
        }
        t.desktop = !t.desktop;
        applyUaTo(mWeb, t);
        mWeb.reload();
        persistTabs();
    }

    // --------------------------------------------------------- save page

    /** Save page = a WebView web archive (.mht) in the app's
     *  private saved_pages folder, listed under Saved pages and
     *  reopened from disk — readable fully offline. */
    private void savePage() {
        if (mWeb == null || currentUrl() == null || getActivity() == null) {
            return;
        }
        try {
            File dir = new File(getActivity().getFilesDir(), "saved_pages");
            if (!dir.exists()) {
                dir.mkdirs();
            }
            final String url = currentUrl();
            final String title = currentTitle();
            File out = new File(dir,
                    "page-" + java.lang.System.currentTimeMillis() + ".mht");
            mWeb.saveWebArchive(out.getAbsolutePath(), false, value -> {
                if (value != null && mData != null) {
                    mData.addSavedPage(title.isEmpty() ? url : title, url, value);
                    showStatus(getString(R.string.br_page_saved));
                } else {
                    showStatus(getString(R.string.br_page_save_failed));
                }
            });
        } catch (Throwable ignored) {
            showStatus(getString(R.string.br_page_save_failed));
        }
    }

    // --------------------------------------------------------- screenshot

    /** Full-page screenshot: the active WebView is laid out at its
     *  full content height (capped at 12000px — a modest phone
     *  cannot hold an unbounded bitmap), drawn to a bitmap,
     *  restored, and the PNG lands in Pictures/BulletSocks. */
    private void fullPageScreenshot() {
        if (mWeb == null || getActivity() == null) {
            return;
        }
        final BrowserWebView web = mWeb;
        try {
            int width = web.getWidth();
            if (width <= 0) {
                showStatus(getString(R.string.br_screenshot_failed));
                return;
            }
            int contentH = (int) (web.getContentHeight() * web.getScale());
            final int height = Math.max(web.getHeight(), Math.min(contentH, 12000));
            web.measure(View.MeasureSpec.makeMeasureSpec(width,
                            View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(height,
                            View.MeasureSpec.EXACTLY));
            web.layout(0, 0, width, height);
            Bitmap bmp = Bitmap.createBitmap(width, height,
                    Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(bmp);
            web.draw(canvas);
            web.requestLayout();
            new Thread(() -> {
                boolean ok = saveBitmapToPictures(bmp);
                bmp.recycle();
                mUi.post(() -> showStatus(getString(ok
                        ? R.string.br_screenshot_saved
                        : R.string.br_screenshot_failed)));
            }).start();
        } catch (Throwable t) {
            showStatus(getString(R.string.br_screenshot_failed));
        }
    }

    private boolean saveBitmapToPictures(Bitmap bmp) {
        OutputStream os = null;
        try {
            String name = "bulletsocks-"
                    + java.lang.System.currentTimeMillis() + ".png";
            Context app = getActivity().getApplicationContext();
            if (Build.VERSION.SDK_INT >= 29) {
                ContentValues cv = new ContentValues();
                cv.put(MediaStore.Images.Media.DISPLAY_NAME, name);
                cv.put(MediaStore.Images.Media.MIME_TYPE, "image/png");
                cv.put(MediaStore.Images.Media.RELATIVE_PATH,
                        Environment.DIRECTORY_PICTURES + "/BulletSocks");
                Uri uri = app.getContentResolver().insert(
                        MediaStore.Images.Media.EXTERNAL_CONTENT_URI, cv);
                if (uri == null) {
                    return false;
                }
                os = app.getContentResolver().openOutputStream(uri);
                if (os == null) {
                    return false;
                }
                bmp.compress(Bitmap.CompressFormat.PNG, 100, os);
                os.close();
                return true;
            }
            File dir = new File(Environment.getExternalStoragePublicDirectory(
                    Environment.DIRECTORY_PICTURES), "BulletSocks");
            if (!dir.exists()) {
                dir.mkdirs();
            }
            File f = new File(dir, name);
            os = new FileOutputStream(f);
            bmp.compress(Bitmap.CompressFormat.PNG, 100, os);
            os.close();
            android.media.MediaScannerConnection.scanFile(app,
                    new String[]{f.getAbsolutePath()}, null, null);
            return true;
        } catch (Throwable t) {
            try {
                if (os != null) {
                    os.close();
                }
            } catch (Throwable ignored) {
                // Nothing more to do.
            }
            return false;
        }
    }

    // ------------------------------------------------------ night mode

    /** Night mode (v1.15, rewritten — options audit): the old
     *  code used ONLY the framework's WebSettings.setForceDark,
     *  which exists on API 29–32 and is a no-op on API 33+, where
     *  Android replaced it with algorithmic darkening — so on a
     *  modern phone the toggle flipped a setting the WebView
     *  ignores (Pobitra: confirmed not working). Now the
     *  supported route per API level, via androidx.webkit:
     *  ALGORITHMIC_DARKENING where the WebView offers it
     *  (API 33+), otherwise FORCE_DARK with the
     *  prefer-web-theme strategy (API 29–32). Honest limit: a
     *  page that ships its own dark theme or hard-painted canvas
     *  colours can still resist — that is the WebView platform's
     *  behaviour, not something an app-side toggle can override. */
    private void applyNight(WebView web) {
        try {
            if (mData == null) {
                return;
            }
            boolean on = mData.nightMode();
            WebSettings s = web.getSettings();
            if (WebViewFeature.isFeatureSupported(
                    WebViewFeature.ALGORITHMIC_DARKENING)) {
                WebSettingsCompat.setAlgorithmicDarkeningAllowed(s, on);
            } else if (WebViewFeature.isFeatureSupported(
                    WebViewFeature.FORCE_DARK)) {
                WebSettingsCompat.setForceDark(s, on
                        ? WebSettingsCompat.FORCE_DARK_ON
                        : WebSettingsCompat.FORCE_DARK_OFF);
                if (on && WebViewFeature.isFeatureSupported(
                        WebViewFeature.FORCE_DARK_STRATEGY)) {
                    WebSettingsCompat.setForceDarkStrategy(s,
                            WebSettingsCompat
                                    .DARK_STRATEGY_PREFER_WEB_THEME_OVER_USER_AGENT_DARKENING);
                }
            }
        } catch (Throwable ignored) {
            // Renderer-dependent; absence changes nothing else.
        }
    }

    /** Whether this device's WebView offers ANY supported
     *  darkening route (used by toggleNight's honest refusal). */
    private static boolean nightSupported() {
        try {
            return WebViewFeature.isFeatureSupported(
                    WebViewFeature.ALGORITHMIC_DARKENING)
                    || WebViewFeature.isFeatureSupported(
                            WebViewFeature.FORCE_DARK);
        } catch (Throwable ignored) {
            return false;
        }
    }

    private void applyNightToLiveTabs() {
        for (Tab t : mTabs) {
            if (t.web != null) {
                applyNight(t.web);
            }
        }
    }

    private void toggleNight() {
        if (mData == null) {
            return;
        }
        // v1.15: the honest refusal is now keyed to the WebView's
        // actual feature support, not the Android version — an
        // API 33+ WebView WITH algorithmic darkening works, an old
        // WebView without any darkening route says so.
        if (!nightSupported()) {
            showStatus(getString(R.string.br_night_unsupported));
            return;
        }
        mData.setNightMode(!mData.nightMode());
        applyNightToLiveTabs();
    }

    // -------------------------------------------------------- fullscreen

    /** Fullscreen: both browser bars (and the app tab bar with
     *  them) stay hidden, scroll no longer brings them back, the
     *  system bars go immersive, and the small floating exit
     *  button is the way out. */
    private void setFullscreen(boolean on) {
        mFullscreen = on;
        try {
            if (mFsExit != null) {
                mFsExit.setVisibility(on ? View.VISIBLE : View.GONE);
            }
            Activity a = getActivity();
            if (a != null) {
                View decor = a.getWindow().getDecorView();
                decor.setSystemUiVisibility(on
                        ? View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                                | View.SYSTEM_UI_FLAG_FULLSCREEN
                                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                                | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                        : View.SYSTEM_UI_FLAG_VISIBLE);
            }
            if (on) {
                setChromeHidden(true);
            } else {
                setChromeHidden(false);
            }
        } catch (Throwable ignored) {
            // Best-effort (v1.4 guard).
        }
    }

    // ------------------------------------------------------- menu tiles

    /** Toggle tiles in the ☰ grid show their state on the label:
     *  state-green text while on. Desktop / Reader are per active
     *  tab; Night is global; Read aloud swaps its label while it
     *  is speaking. */
    private void refreshMenuTiles() {
        try {
            Tab t = activeTab();
            setTileState(R.id.br_menu_desktop, t != null && t.desktop);
            setTileState(R.id.br_menu_reader, t != null && t.reader);
            setTileState(R.id.br_menu_night, mData != null && mData.nightMode());
            View root = getView();
            if (root != null) {
                View ra = root.findViewById(R.id.br_menu_readaloud);
                if (ra instanceof LinearLayout
                        && ((LinearLayout) ra).getChildCount() > 1) {
                    TextView label = (TextView) ((LinearLayout) ra).getChildAt(1);
                    label.setText(mReading
                            ? R.string.br_read_aloud_stop : R.string.br_read_aloud);
                    label.setTextColor(getResources().getColor(mReading
                            ? R.color.pp_state_on : R.color.pp_text));
                }
            }
        } catch (Throwable ignored) {
            // Tile cosmetics only.
        }
    }

    private void setTileState(int tileId, boolean on) {
        View root = getView();
        if (root == null) {
            return;
        }
        View tile = root.findViewById(tileId);
        if (tile instanceof LinearLayout
                && ((LinearLayout) tile).getChildCount() > 1) {
            TextView label = (TextView) ((LinearLayout) tile).getChildAt(1);
            label.setTextColor(getResources().getColor(
                    on ? R.color.pp_state_on : R.color.pp_text));
        }
    }

    // ---------------------------------------------------------- gestures

    // Gesture actions: the swipe-relevant subset of Via's unified
    // action vocabulary (study §5), in our own numbering.
    private static final int ACT_NONE = 0;
    private static final int ACT_BACK = 1;
    private static final int ACT_FORWARD = 2;
    private static final int ACT_RELOAD = 3;
    private static final int ACT_TOP = 4;
    private static final int ACT_BOTTOM = 5;
    private static final int ACT_PAGE_UP = 6;
    private static final int ACT_PAGE_DOWN = 7;
    private static final int ACT_NEW_TAB = 8;
    private static final int ACT_CLOSE_TAB = 9;
    private static final int ACT_NEXT_TAB = 10;
    private static final int ACT_PREV_TAB = 11;
    private static final int ACT_SHOW_TABS = 12;
    private static final int ACT_HOME = 13;
    private static final int ACT_FIND = 14;

    private static final int[] ACTION_IDS = {ACT_NONE, ACT_BACK, ACT_FORWARD,
            ACT_RELOAD, ACT_TOP, ACT_BOTTOM, ACT_PAGE_UP, ACT_PAGE_DOWN,
            ACT_NEW_TAB, ACT_CLOSE_TAB, ACT_NEXT_TAB, ACT_PREV_TAB,
            ACT_SHOW_TABS, ACT_HOME, ACT_FIND};
    private static final int[] ACTION_LABELS = {R.string.br_act_none,
            R.string.br_act_back, R.string.br_act_forward, R.string.br_act_reload,
            R.string.br_act_top, R.string.br_act_bottom, R.string.br_act_page_up,
            R.string.br_act_page_down, R.string.br_act_new_tab,
            R.string.br_act_close_tab, R.string.br_act_next_tab,
            R.string.br_act_prev_tab, R.string.br_act_show_tabs,
            R.string.br_act_home, R.string.br_act_find};

    private static class GestureDef {
        final String key;
        final int labelRes;
        final int defaultAction;

        GestureDef(String key, int labelRes, int defaultAction) {
            this.key = key;
            this.labelRes = labelRes;
            this.defaultAction = defaultAction;
        }
    }

    private static final GestureDef[] GESTURES = {
            new GestureDef("two_left", R.string.br_gesture_two_finger_left, ACT_NEXT_TAB),
            new GestureDef("two_right", R.string.br_gesture_two_finger_right, ACT_PREV_TAB),
            new GestureDef("bar_right", R.string.br_gesture_toolbar_right, ACT_BACK),
            new GestureDef("bar_left", R.string.br_gesture_toolbar_left, ACT_FORWARD),
            new GestureDef("bar_up", R.string.br_gesture_toolbar_up, ACT_SHOW_TABS),
            new GestureDef("addr_down", R.string.br_gesture_address_down, ACT_RELOAD),
    };

    private void fireGesture(String key) {
        if (mData == null || !mData.gesturesOn()) {
            return;
        }
        for (GestureDef g : GESTURES) {
            if (g.key.equals(key)) {
                runGestureAction(mData.gestureAction(g.key, g.defaultAction));
                return;
            }
        }
    }

    private void runGestureAction(int action) {
        if (mBroken) {
            return;
        }
        try {
            switch (action) {
                case ACT_BACK:
                    if (mWeb != null && mWeb.canGoBack()) {
                        mWeb.goBack();
                    }
                    break;
                case ACT_FORWARD:
                    if (mWeb != null && mWeb.canGoForward()) {
                        mWeb.goForward();
                    }
                    break;
                case ACT_RELOAD:
                    if (mWeb != null) {
                        mWeb.reload();
                    }
                    break;
                case ACT_TOP:
                    if (mWeb != null) {
                        mWeb.scrollTo(0, 0);
                    }
                    break;
                case ACT_BOTTOM:
                    if (mWeb != null) {
                        mWeb.scrollTo(0,
                                (int) (mWeb.getContentHeight() * mWeb.getScale()));
                    }
                    break;
                case ACT_PAGE_UP:
                    if (mWeb != null) {
                        mWeb.pageUp(false);
                    }
                    break;
                case ACT_PAGE_DOWN:
                    if (mWeb != null) {
                        mWeb.pageDown(false);
                    }
                    break;
                case ACT_NEW_TAB:
                    newTab(homeUrl(), false);
                    break;
                case ACT_CLOSE_TAB:
                    if (mActiveTab >= 0) {
                        closeTab(mActiveTab);
                    }
                    break;
                case ACT_NEXT_TAB:
                    if (mTabs.size() > 1) {
                        activateTab((mActiveTab + 1) % mTabs.size());
                    }
                    break;
                case ACT_PREV_TAB:
                    if (mTabs.size() > 1) {
                        activateTab((mActiveTab + mTabs.size() - 1) % mTabs.size());
                    }
                    break;
                case ACT_SHOW_TABS:
                    openTabs();
                    break;
                case ACT_HOME:
                    if (mWeb != null) {
                        mWeb.loadUrl(homeUrl());
                    }
                    break;
                case ACT_FIND:
                    openFind();
                    break;
                default:
                    break;
            }
        } catch (Throwable ignored) {
            // A gesture must never crash the browser.
        }
    }

    /** Observe-only touch listener on each tab's WebView: it NEVER
     *  consumes an event (the page keeps every touch, pinch zoom
     *  included); it only watches for a two-finger horizontal
     *  swipe — both pointers travelling together in one direction
     *  with a roughly constant gap, a pattern pages essentially
     *  never use — and fires the mapped gesture. Sitting on the
     *  page and on our own bars, gestures never touch the screen
     *  edges, so they cannot fight the system's back gesture. */
    private class GestureObserver implements View.OnTouchListener {
        private float mStartX1, mStartX2, mStartGap;
        private boolean mTracking, mFired;

        @Override
        public boolean onTouch(View v, MotionEvent e) {
            try {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        // v1.15 pull-to-refresh: arm only when the
                        // page is already at its very top.
                        mPullStartY = e.getY();
                        mPullTracking = v instanceof WebView
                                && ((WebView) v).getScrollY() == 0;
                        mPullFired = false;
                        break;
                    case MotionEvent.ACTION_POINTER_DOWN:
                        // A second finger means pinch/two-finger
                        // territory — pull is off the table.
                        mPullTracking = false;
                        if (e.getPointerCount() == 2) {
                            mStartX1 = e.getX(0);
                            mStartX2 = e.getX(1);
                            mStartGap = Math.abs(mStartX1 - mStartX2);
                            mTracking = true;
                            mFired = false;
                        }
                        break;
                    case MotionEvent.ACTION_MOVE:
                        // v1.15 pull-to-refresh: a single-finger
                        // pull DOWN past ~72dp while still at
                        // scroll-top reloads the active tab. It
                        // never consumes the event (the page keeps
                        // its own overscroll), never fires mid-page,
                        // and the auto-hide chrome is untouched —
                        // at scroll-top onWebScroll already forces
                        // the bars visible.
                        if (mPullTracking && !mPullFired
                                && e.getPointerCount() == 1
                                && v instanceof WebView) {
                            WebView w = (WebView) v;
                            if (w.getScrollY() > 0) {
                                mPullTracking = false;
                            } else if (e.getY() - mPullStartY > dp(72)) {
                                mPullFired = true;
                                mPullTracking = false;
                                triggerPullRefresh(w);
                            }
                        }
                        if (mTracking && !mFired && e.getPointerCount() == 2) {
                            float dx1 = e.getX(0) - mStartX1;
                            float dx2 = e.getX(1) - mStartX2;
                            float gap = Math.abs(e.getX(0) - e.getX(1));
                            if (Math.abs(gap - mStartGap) < dp(36)
                                    && dx1 * dx2 > 0
                                    && Math.abs(dx1) > dp(52)
                                    && Math.abs(dx2) > dp(52)) {
                                mFired = true;
                                fireGesture(dx1 < 0 ? "two_left" : "two_right");
                            }
                        }
                        break;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        mTracking = false;
                        mPullTracking = false;
                        break;
                    default:
                        break;
                }
            } catch (Throwable ignored) {
                // Observation only — a failure just loses a gesture.
            }
            return false;
        }
    }

    /** v1.15 pull-to-refresh: reload the tab that was pulled (the
     *  active tab — only its WebView is on screen to be touched)
     *  and show the pull indicator until the reload settles. */
    private void triggerPullRefresh(WebView web) {
        try {
            if (mPull != null) {
                mPull.setVisibility(View.VISIBLE);
            }
            web.reload();
            mUi.postDelayed(() -> {
                if (mPull != null) {
                    mPull.setVisibility(View.GONE);
                }
            }, 1200);
        } catch (Throwable ignored) {
            // Best-effort (v1.4 guard).
        }
    }

    /** Swipe gestures on the browser's own bars and buttons:
     *  horizontal swipes (and an upward swipe) on the bottom
     *  toolbar's views, a downward swipe on the address bar. The
     *  listener consumes an event stream ONLY once a swipe is
     *  clearly underway, so plain taps keep working untouched. */
    private void attachBarGestures(final View view, final boolean toolbar) {
        if (view == null) {
            return;
        }
        view.setOnTouchListener(new View.OnTouchListener() {
            private float mDownX, mDownY;
            private boolean mFired;

            @Override
            public boolean onTouch(View v, MotionEvent e) {
                try {
                    switch (e.getActionMasked()) {
                        case MotionEvent.ACTION_DOWN:
                            mDownX = e.getX();
                            mDownY = e.getY();
                            mFired = false;
                            return false;
                        case MotionEvent.ACTION_MOVE: {
                            if (mFired) {
                                return true;
                            }
                            float dx = e.getX() - mDownX;
                            float dy = e.getY() - mDownY;
                            float th = dp(44);
                            if (toolbar) {
                                if (Math.abs(dx) > th
                                        && Math.abs(dx) > Math.abs(dy) * 1.6f) {
                                    mFired = true;
                                    fireGesture(dx > 0 ? "bar_right" : "bar_left");
                                    return true;
                                }
                                if (dy < -th && Math.abs(dy) > Math.abs(dx) * 1.6f) {
                                    mFired = true;
                                    fireGesture("bar_up");
                                    return true;
                                }
                            } else if (dy > th
                                    && Math.abs(dy) > Math.abs(dx) * 1.6f) {
                                mFired = true;
                                fireGesture("addr_down");
                                return true;
                            }
                            return false;
                        }
                        case MotionEvent.ACTION_UP:
                        case MotionEvent.ACTION_CANCEL:
                            return mFired;
                        default:
                            return false;
                    }
                } catch (Throwable ignored) {
                    return false;
                }
            }
        });
    }

    // --------------------------------------------------- browser settings

    private void refreshBSettings() {
        if (mData == null) {
            return;
        }
        if (mSetHomeVal != null) {
            String preset = homePresetName();
            mSetHomeVal.setText(preset != null
                    ? preset + " · " + homeUrl()
                    : getString(R.string.br_home_custom) + " · " + homeUrl());
        }
        if (mSetGesturesSw != null) {
            mSetGesturesSw.setChecked(mData.gesturesOn());
        }
        if (mSetNightSw != null) {
            mSetNightSw.setChecked(mData.nightMode());
        }
        if (mSetAutohideSw != null) {
            mSetAutohideSw.setChecked(mData.autoHide());
        }
        if (mSetVolumeSw != null) {
            mSetVolumeSw.setChecked(mData.volumeScroll());
        }
        if (mSetTextZoomVal != null) {
            mSetTextZoomVal.setText(mData.textZoom() + "%");
        }
        refreshGestureRowsVisibility();
        buildGestureRows();
    }

    private void refreshGestureRowsVisibility() {
        if (mGestureList != null && mData != null) {
            mGestureList.setVisibility(
                    mData.gesturesOn() ? View.VISIBLE : View.GONE);
        }
    }

    private void buildGestureRows() {
        if (mGestureList == null || getActivity() == null || mData == null) {
            return;
        }
        mGestureList.removeAllViews();
        LayoutInflater inflater = LayoutInflater.from(getActivity());
        for (final GestureDef g : GESTURES) {
            View row = inflater.inflate(R.layout.br_item_row, mGestureList, false);
            TextView title = row.findViewById(R.id.br_item_title);
            TextView sub = row.findViewById(R.id.br_item_sub);
            title.setText(g.labelRes);
            sub.setText(actionLabel(mData.gestureAction(g.key, g.defaultAction)));
            row.setOnClickListener(v -> pickGestureAction(g));
            mGestureList.addView(row);
        }
    }

    private String actionLabel(int action) {
        for (int i = 0; i < ACTION_IDS.length; i++) {
            if (ACTION_IDS[i] == action) {
                return getString(ACTION_LABELS[i]);
            }
        }
        return getString(R.string.br_act_none);
    }

    private void pickGestureAction(final GestureDef g) {
        if (mData == null || getActivity() == null) {
            return;
        }
        String[] labels = new String[ACTION_IDS.length];
        int checked = 0;
        int current = mData.gestureAction(g.key, g.defaultAction);
        for (int i = 0; i < ACTION_IDS.length; i++) {
            labels[i] = getString(ACTION_LABELS[i]);
            if (ACTION_IDS[i] == current) {
                checked = i;
            }
        }
        new AlertDialog.Builder(getActivity())
                .setTitle(R.string.br_gesture_pick_action)
                .setSingleChoiceItems(labels, checked, (d, which) -> {
                    mData.setGestureAction(g.key, ACTION_IDS[which]);
                    buildGestureRows();
                    d.dismiss();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    /** Home picker (v1.11): a single-choice list of the preset
     *  lookup sites (name + URL per row, current one checked) plus
     *  a Custom row that opens an address editor. Choosing a preset
     *  applies immediately; the choice is stored in BrowserStore
     *  and read back through homeUrl() by every home use. */
    private void pickHomePage() {
        if (mData == null || getActivity() == null) {
            return;
        }
        String current = homeUrl();
        String[] labels = new String[HOME_PRESET_NAMES.length + 1];
        int checked = HOME_PRESET_NAMES.length;
        for (int i = 0; i < HOME_PRESET_NAMES.length; i++) {
            labels[i] = HOME_PRESET_NAMES[i] + " — " + HOME_PRESET_URLS[i];
            if (HOME_PRESET_URLS[i].equals(current)) {
                checked = i;
            }
        }
        labels[HOME_PRESET_NAMES.length] = getString(R.string.br_home_custom)
                + " — " + getString(R.string.br_home_custom_hint);
        new AlertDialog.Builder(getActivity())
                .setTitle(R.string.br_home_pick_title)
                .setSingleChoiceItems(labels, checked, (d, which) -> {
                    if (which < HOME_PRESET_URLS.length) {
                        mData.setHomeUrl(HOME_PRESET_URLS[which]);
                        refreshBSettings();
                        d.dismiss();
                    } else {
                        d.dismiss();
                        editCustomHome();
                    }
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    /** Custom home editor: one address field, pre-filled with the
     *  current custom value when the home is custom. A missing
     *  scheme gets https:// prepended; an empty or invalid address
     *  is rejected with a message and the previous home is kept. */
    private void editCustomHome() {
        if (mData == null || getActivity() == null) {
            return;
        }
        final EditText input = new EditText(getActivity());
        input.setInputType(InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_VARIATION_URI
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        input.setSingleLine(true);
        input.setHint(R.string.br_home_custom_hint);
        if (homePresetName() == null) {
            input.setText(homeUrl());
            input.setSelection(input.getText().length());
        }
        FrameLayout wrap = new FrameLayout(getActivity());
        int pad = (int) (16 * getResources().getDisplayMetrics().density);
        wrap.setPadding(pad, pad / 2, pad, 0);
        wrap.addView(input);
        new AlertDialog.Builder(getActivity())
                .setTitle(R.string.br_home_custom_title)
                .setView(wrap)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(android.R.string.ok, (d, w) -> {
                    String url = input.getText().toString().trim();
                    if (!url.isEmpty() && !url.contains("://")) {
                        url = "https://" + url;
                    }
                    Uri uri = url.isEmpty() ? null : Uri.parse(url);
                    if (uri == null || !URLUtil.isValidUrl(url)
                            || uri.getHost() == null || uri.getHost().isEmpty()) {
                        Toast.makeText(getActivity(),
                                R.string.br_home_invalid,
                                Toast.LENGTH_LONG).show();
                        return;
                    }
                    mData.setHomeUrl(url);
                    refreshBSettings();
                })
                .show();
    }

    private void pickTextSize() {
        if (mData == null || getActivity() == null) {
            return;
        }
        final int[] zooms = {75, 100, 125, 150, 200};
        String[] labels = new String[zooms.length];
        int checked = 1;
        for (int i = 0; i < zooms.length; i++) {
            labels[i] = zooms[i] + "%";
            if (zooms[i] == mData.textZoom()) {
                checked = i;
            }
        }
        new AlertDialog.Builder(getActivity())
                .setTitle(R.string.br_set_textsize)
                .setSingleChoiceItems(labels, checked, (d, which) -> {
                    mData.setTextZoom(zooms[which]);
                    for (Tab t : mTabs) {
                        if (t.web != null) {
                            try {
                                t.web.getSettings().setTextZoom(zooms[which]);
                            } catch (Throwable ignored) {
                                // Best-effort per tab.
                            }
                        }
                    }
                    if (mSetTextZoomVal != null) {
                        mSetTextZoomVal.setText(zooms[which] + "%");
                    }
                    d.dismiss();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
