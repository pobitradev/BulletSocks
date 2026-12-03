package net.typeblog.socks.util;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * Browser data store (v1.10): bookmarks, history, saved pages and
 * the browser's own preferences (night mode, text size, volume-key
 * scrolling, auto-hide, gesture master switch + assignments) in one
 * SharedPreferences file — the same pattern as UaProfileStore.
 *
 * History is capped (most recent {@link #HISTORY_CAP} visits) and
 * incognito tabs are never recorded here by the caller. Saved pages
 * are WebView web archives on disk (see BrowserFragment); this store
 * keeps only their title/URL/file metadata.
 */
public class BrowserStore {
    private static final String PREFS = "browser_data";
    private static final int HISTORY_CAP = 200;

    private static final String K_BOOKMARKS = "bookmarks";
    private static final String K_HISTORY = "history";
    private static final String K_SAVED = "saved_pages";
    private static final String K_NIGHT = "night_mode";
    private static final String K_TEXT_ZOOM = "text_zoom";
    private static final String K_VOLUME = "volume_scroll";
    private static final String K_AUTOHIDE = "autohide";
    private static final String K_GESTURES = "gestures_on";
    private static final String K_GESTURE_PREFIX = "gesture_";
    private static final String K_HOME = "home_url";

    /** One stored entry: a bookmark, a history visit or a saved page. */
    public static class Entry {
        public String title;
        public String url;
        /** Saved pages only: absolute path of the web archive file. */
        public String file;
        /** History only: visit time, epoch millis. */
        public long time;
    }

    private final SharedPreferences mPrefs;

    public BrowserStore(Context context) {
        mPrefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    // ------------------------------------------------------------ lists

    private List<Entry> readList(String key) {
        List<Entry> out = new ArrayList<>();
        String raw = mPrefs.getString(key, null);
        if (raw == null) {
            return out;
        }
        try {
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) {
                    continue;
                }
                Entry e = new Entry();
                e.title = o.optString("t", "");
                e.url = o.optString("u", "");
                e.file = o.optString("f", "");
                e.time = o.optLong("ts", 0);
                if (!e.url.isEmpty()) {
                    out.add(e);
                }
            }
        } catch (Exception ignored) {
            // Corrupt store reads as empty; the next write heals it.
        }
        return out;
    }

    private void writeList(String key, List<Entry> list) {
        try {
            JSONArray arr = new JSONArray();
            for (Entry e : list) {
                JSONObject o = new JSONObject();
                o.put("t", e.title == null ? "" : e.title);
                o.put("u", e.url == null ? "" : e.url);
                if (e.file != null && !e.file.isEmpty()) {
                    o.put("f", e.file);
                }
                if (e.time > 0) {
                    o.put("ts", e.time);
                }
                arr.put(o);
            }
            mPrefs.edit().putString(key, arr.toString()).apply();
        } catch (Exception ignored) {
            // Persistence is best-effort; browsing never depends on it.
        }
    }

    // --------------------------------------------------------- bookmarks

    public List<Entry> bookmarks() {
        return readList(K_BOOKMARKS);
    }

    public void addBookmark(String title, String url) {
        List<Entry> list = readList(K_BOOKMARKS);
        for (Entry e : list) {
            if (e.url.equals(url)) {
                e.title = title;
                writeList(K_BOOKMARKS, list);
                return;
            }
        }
        Entry e = new Entry();
        e.title = title;
        e.url = url;
        list.add(0, e);
        writeList(K_BOOKMARKS, list);
    }

    public void removeBookmark(String url) {
        List<Entry> list = readList(K_BOOKMARKS);
        for (int i = list.size() - 1; i >= 0; i--) {
            if (list.get(i).url.equals(url)) {
                list.remove(i);
            }
        }
        writeList(K_BOOKMARKS, list);
    }

    // ----------------------------------------------------------- history

    public List<Entry> history() {
        return readList(K_HISTORY);
    }

    /** Record a visit. Consecutive repeats of the same URL (reloads,
     *  redirect hops) collapse into the latest entry. */
    public void recordVisit(String title, String url) {
        if (url == null || url.isEmpty() || url.startsWith("about:")
                || url.startsWith("data:") || url.startsWith("file:")) {
            return;
        }
        List<Entry> list = readList(K_HISTORY);
        if (!list.isEmpty() && list.get(0).url.equals(url)) {
            if (title != null && !title.isEmpty()) {
                list.get(0).title = title;
            }
            list.get(0).time = java.lang.System.currentTimeMillis();
            writeList(K_HISTORY, list);
            return;
        }
        Entry e = new Entry();
        e.title = title == null ? "" : title;
        e.url = url;
        e.time = java.lang.System.currentTimeMillis();
        list.add(0, e);
        while (list.size() > HISTORY_CAP) {
            list.remove(list.size() - 1);
        }
        writeList(K_HISTORY, list);
    }

    public void clearHistory() {
        mPrefs.edit().remove(K_HISTORY).apply();
    }

    // ------------------------------------------------------- saved pages

    public List<Entry> savedPages() {
        return readList(K_SAVED);
    }

    public void addSavedPage(String title, String url, String file) {
        Entry e = new Entry();
        e.title = title;
        e.url = url;
        e.file = file;
        List<Entry> list = readList(K_SAVED);
        list.add(0, e);
        writeList(K_SAVED, list);
    }

    public void removeSavedPage(String file) {
        List<Entry> list = readList(K_SAVED);
        for (int i = list.size() - 1; i >= 0; i--) {
            if (file != null && file.equals(list.get(i).file)) {
                list.remove(i);
            }
        }
        writeList(K_SAVED, list);
    }

    // ------------------------------------------------------------- prefs

    public boolean nightMode() {
        return mPrefs.getBoolean(K_NIGHT, false);
    }

    public void setNightMode(boolean on) {
        mPrefs.edit().putBoolean(K_NIGHT, on).apply();
    }

    public int textZoom() {
        return mPrefs.getInt(K_TEXT_ZOOM, 100);
    }

    public void setTextZoom(int zoom) {
        mPrefs.edit().putInt(K_TEXT_ZOOM, zoom).apply();
    }

    public boolean volumeScroll() {
        return mPrefs.getBoolean(K_VOLUME, false);
    }

    public void setVolumeScroll(boolean on) {
        mPrefs.edit().putBoolean(K_VOLUME, on).apply();
    }

    public boolean autoHide() {
        return mPrefs.getBoolean(K_AUTOHIDE, true);
    }

    public void setAutoHide(boolean on) {
        mPrefs.edit().putBoolean(K_AUTOHIDE, on).apply();
    }

    public boolean gesturesOn() {
        return mPrefs.getBoolean(K_GESTURES, true);
    }

    public void setGesturesOn(boolean on) {
        mPrefs.edit().putBoolean(K_GESTURES, on).apply();
    }

    /** The user's chosen browser home page URL (v1.11), or null
     *  when never set — the caller then uses its factory default
     *  (ip8.com). Set from Browser Settings' home picker only. */
    public String homeUrl() {
        return mPrefs.getString(K_HOME, null);
    }

    public void setHomeUrl(String url) {
        mPrefs.edit().putString(K_HOME, url).apply();
    }

    /** Gesture action id for a gesture key, or the supplied default
     *  when the user has never reassigned it. */
    public int gestureAction(String gestureKey, int defaultAction) {
        return mPrefs.getInt(K_GESTURE_PREFIX + gestureKey, defaultAction);
    }

    public void setGestureAction(String gestureKey, int action) {
        mPrefs.edit().putInt(K_GESTURE_PREFIX + gestureKey, action).apply();
    }
}
