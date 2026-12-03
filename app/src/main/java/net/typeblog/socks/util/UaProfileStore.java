package net.typeblog.socks.util;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * Local storage for the browser's UA profiles (v1.3): a JSON array in
 * SharedPreferences — name, category, device (brand/name/model code),
 * Android version, build and locale. The UA string itself is never
 * stored; it is regenerated deterministically by {@link UaFactory}
 * from these fields, so "Match UA to IP" can re-fit the locale of the
 * active profile and rebuild the exact same string with only the
 * locale changed. One profile is marked active (applied to the
 * WebView); the active id is stored alongside.
 */
public final class UaProfileStore {
    private static final String PREFS = "ua_profiles";
    private static final String KEY_LIST = "list";
    private static final String KEY_ACTIVE = "active_id";

    public static final class UaProfile {
        public long id;
        public String name;
        public String category;
        public String deviceBrand;
        public String deviceName;
        public String deviceCode;
        public String osVer;
        public String build;
        public String locale;

        // v1.12 "My Device" snapshot fields (null/absent for pool
        // profiles): the phone's installed app versions at save time
        // and the Instagram descriptor values of a phone the catalog
        // does not carry, so the profile regenerates the exact same
        // UA string it previewed.
        public String appChrome, appIg, appIgCode, appFb, appFbBuild;
        public int devDpi;
        public String devRes, devCodename, devChipset;
        public boolean devTablet;

        /** The catalog device this profile was built from (matched by
         *  model code). A "My Device" profile whose phone is not in
         *  the catalog is rebuilt from its stored descriptor instead;
         *  null only when neither is available. */
        public UaData.ADevice device() {
            for (UaData.ADevice d : UaData.ANDROID_DEVICES) {
                if (d.code.equals(deviceCode)) {
                    return d;
                }
            }
            if (devCodename != null) {
                return UaData.myDevice(deviceBrand, deviceName, deviceCode,
                        devTablet, osVer, devDpi, devRes, devCodename, devChipset);
            }
            return null;
        }

        public String ua() {
            UaData.ADevice d = device();
            if (d == null || !UaFactory.supported(category, d)) {
                return null;
            }
            if (appChrome != null || appIg != null || appFb != null) {
                return UaFactory.build(category, d, osVer, build, locale,
                        appChrome, appIg, appIgCode, appFb, appFbBuild);
            }
            return UaFactory.build(category, d, osVer, build, locale);
        }

        JSONObject toJson() throws Exception {
            JSONObject o = new JSONObject();
            o.put("id", id);
            o.put("name", name);
            o.put("category", category);
            o.put("brand", deviceBrand);
            o.put("device", deviceName);
            o.put("code", deviceCode);
            o.put("os", osVer);
            o.put("build", build);
            o.put("locale", locale);
            if (appChrome != null) o.put("app_chrome", appChrome);
            if (appIg != null) o.put("app_ig", appIg);
            if (appIgCode != null) o.put("app_ig_code", appIgCode);
            if (appFb != null) o.put("app_fb", appFb);
            if (appFbBuild != null) o.put("app_fb_build", appFbBuild);
            if (devCodename != null) {
                o.put("dev_dpi", devDpi);
                o.put("dev_res", devRes);
                o.put("dev_codename", devCodename);
                o.put("dev_chipset", devChipset);
                o.put("dev_tablet", devTablet);
            }
            return o;
        }

        static UaProfile fromJson(JSONObject o) {
            UaProfile p = new UaProfile();
            p.id = o.optLong("id", 0);
            p.name = o.optString("name", "");
            p.category = o.optString("category", UaFactory.CAT_ANDROID);
            p.deviceBrand = o.optString("brand", "");
            p.deviceName = o.optString("device", "");
            p.deviceCode = o.optString("code", "");
            p.osVer = o.optString("os", "");
            p.build = o.optString("build", "");
            p.locale = o.optString("locale", "en_US");
            p.appChrome = o.optString("app_chrome", null);
            p.appIg = o.optString("app_ig", null);
            p.appIgCode = o.optString("app_ig_code", null);
            p.appFb = o.optString("app_fb", null);
            p.appFbBuild = o.optString("app_fb_build", null);
            p.devDpi = o.optInt("dev_dpi", 0);
            p.devRes = o.optString("dev_res", null);
            p.devCodename = o.optString("dev_codename", null);
            p.devChipset = o.optString("dev_chipset", null);
            p.devTablet = o.optBoolean("dev_tablet", false);
            return p;
        }
    }

    private final SharedPreferences mPrefs;

    public UaProfileStore(Context context) {
        mPrefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public List<UaProfile> list() {
        List<UaProfile> out = new ArrayList<>();
        String raw = mPrefs.getString(KEY_LIST, null);
        if (raw == null) {
            return out;
        }
        try {
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                out.add(UaProfile.fromJson(arr.getJSONObject(i)));
            }
        } catch (Exception ignored) {
            // Corrupt storage reads as an empty list, never a crash.
        }
        return out;
    }

    public UaProfile add(UaProfile p) {
        List<UaProfile> all = list();
        p.id = System.currentTimeMillis();
        all.add(p);
        save(all);
        return p;
    }

    public void update(UaProfile p) {
        List<UaProfile> all = list();
        for (int i = 0; i < all.size(); i++) {
            if (all.get(i).id == p.id) {
                all.set(i, p);
                break;
            }
        }
        save(all);
    }

    public void remove(long id) {
        List<UaProfile> all = list();
        for (int i = all.size() - 1; i >= 0; i--) {
            if (all.get(i).id == id) {
                all.remove(i);
            }
        }
        save(all);
        if (getActiveId() == id) {
            setActiveId(0);
        }
    }

    public long getActiveId() {
        return mPrefs.getLong(KEY_ACTIVE, 0);
    }

    public void setActiveId(long id) {
        mPrefs.edit().putLong(KEY_ACTIVE, id).apply();
    }

    public UaProfile active() {
        long id = getActiveId();
        if (id == 0) {
            return null;
        }
        for (UaProfile p : list()) {
            if (p.id == id) {
                return p;
            }
        }
        return null;
    }

    private void save(List<UaProfile> all) {
        try {
            JSONArray arr = new JSONArray();
            for (UaProfile p : all) {
                arr.put(p.toJson());
            }
            mPrefs.edit().putString(KEY_LIST, arr.toString()).apply();
        } catch (Exception ignored) {
            // Storage failure leaves the previous list in place.
        }
    }
}
