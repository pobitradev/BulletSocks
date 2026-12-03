package net.typeblog.socks.util;

/**
 * Builds the actual UA strings for the browser's three profile
 * categories (v1.3) from {@link UaData} — the same formats the
 * ProxyPulse pool emits, so a BulletSocks browser profile reads
 * identically to our other tools' output:
 *
 *   Android   — mobile Chrome UA for the device.
 *   Instagram — the pool's in-app-browser UA: Chrome WebView head +
 *               "Instagram <ver> Android (api/os; dpi; res; maker;
 *               model; codename; chipset; locale; code)".
 *   Facebook  — the native-app FBAN string:
 *               Dalvik head + [FBAN/FB4A;FBAV/…;FBBV/…;FBDM/{…};
 *               FBLC/…;FBRV/0;FBCR/;FBMF/…;FBBD/…;FBPN/
 *               com.facebook.katana;FBDV/…;FBSV/…;FBOP/1;
 *               FBCA/arm64-v8a:;] with the pool's verified
 *               FBAV/FBBV pair.
 *
 * Locale is always the underscore form (en_US) inside the strings;
 * the UI shows the hyphen form (en-US).
 */
public final class UaFactory {
    private UaFactory() {}

    public static final String CAT_ANDROID = "Android";
    public static final String CAT_INSTAGRAM = "Instagram";
    public static final String CAT_FACEBOOK = "Facebook";
    public static final String[] CATEGORIES = {CAT_ANDROID, CAT_INSTAGRAM, CAT_FACEBOOK};

    /** True when the category can be built for this device (every
     *  catalog device carries Instagram descriptors, but never emit a
     *  fabricated "0dpi" string if one ever lacks them). */
    public static boolean supported(String category, UaData.ADevice dev) {
        if (CAT_INSTAGRAM.equals(category)) {
            return dev.dpi > 0 && dev.res != null && dev.codename != null;
        }
        return true;
    }

    public static String build(String category, UaData.ADevice dev, String osVer,
                               String build, String locale) {
        return build(category, dev, osVer, build, locale, null, null, null, null, null);
    }

    /** v1.12: the same formats, but the app-version slots may be
     *  overridden — the "My Device" preset passes the phone's
     *  installed Chrome / Instagram / Facebook versions. Any null
     *  argument keeps the pool value for that slot. */
    public static String build(String category, UaData.ADevice dev, String osVer,
                               String build, String locale,
                               String chromeVer, String igVer, String igCode,
                               String fbVer, String fbBuild) {
        String chrome = chromeVer != null ? chromeVer : UaData.CHROME_FULL;
        String head = "Mozilla/5.0 (Linux; Android " + osVer + "; " + dev.code
                + " Build/" + build;
        String mobile = dev.tablet ? "" : " Mobile";
        if (CAT_ANDROID.equals(category)) {
            return head + ") AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/"
                    + chrome + mobile + " Safari/537.36";
        }
        String baseWv = head + "; wv) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/"
                + chrome + mobile + " Safari/537.36";
        if (CAT_INSTAGRAM.equals(category)) {
            Integer api = UaData.AOS_API.get(osVer);
            return baseWv + " Instagram " + (igVer != null ? igVer : UaData.IG_VERSION)
                    + " Android ("
                    + (api == null ? 35 : api) + "/" + osVer + "; " + dev.dpi + "dpi; "
                    + dev.res + "; " + UaData.igMaker(dev) + "; " + dev.code + "; "
                    + dev.codename + "; " + dev.chipset + "; " + locale + "; "
                    + (igCode != null ? igCode : UaData.IG_CODE) + ")";
        }
        if (CAT_FACEBOOK.equals(category)) {
            return "Dalvik/2.1.0 (Linux; U; Android " + osVer + "; " + dev.code
                    + " Build/" + build + ") [FBAN/FB4A;FBAV/"
                    + (fbVer != null ? fbVer : UaData.FB_VERSION)
                    + ";FBBV/" + (fbBuild != null ? fbBuild : UaData.FB_BUILD)
                    + ";FBDM/{density=" + density(dev.dpi)
                    + ",width=" + resW(dev.res) + ",height=" + resH(dev.res) + "}"
                    + ";FBLC/" + locale
                    + ";FBRV/0;FBCR/"
                    + ";FBMF/" + UaData.igMaker(dev)
                    + ";FBBD/" + dev.brand
                    + ";FBPN/com.facebook.katana"
                    + ";FBDV/" + dev.code
                    + ";FBSV/" + osVer
                    + ";FBOP/1;FBCA/arm64-v8a:;]";
        }
        return null;
    }

    /** 480dpi -> "3.0", 432dpi -> "2.7" (one decimal, locale-free). */
    private static String density(int dpi) {
        int tenths = Math.round(dpi * 10f / 160f);
        return (tenths / 10) + "." + (tenths % 10);
    }

    private static int resW(String res) {
        if (res == null) return 0;
        int x = res.indexOf('x');
        try {
            return Integer.parseInt(res.substring(0, x).trim());
        } catch (Exception e) {
            return 0;
        }
    }

    private static int resH(String res) {
        if (res == null) return 0;
        int x = res.indexOf('x');
        try {
            return Integer.parseInt(res.substring(x + 1).trim());
        } catch (Exception e) {
            return 0;
        }
    }

    /** en_US -> en-US (display form used by the chips and sub-lines). */
    public static String displayLocale(String locale) {
        return locale == null ? "" : locale.replace('_', '-');
    }
}
