package net.typeblog.socks.util;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;

/**
 * Theme choice (v1.11 Day/Night; v1.13 three modes; v1.16 back to
 * TWO). Like the ProxyPulse site, the app ships both Astryx
 * themes. Exactly two modes:
 *
 *   MODE_DARK  — Night surfaces. The factory default, as before.
 *   MODE_LIGHT — Day surfaces.
 *
 * v1.16 (Pobitra's order): MODE_SYSTEM is GONE — he wants one tap
 * to flip Dark ↔ Light, no menu, no follow-the-phone option. A
 * stored SYSTEM value migrates on first read under v1.16 to the
 * mode the system setting resolves to AT THAT MOMENT (system
 * night → DARK, system day → LIGHT), is persisted as that plain
 * mode, and never follows the system again.
 *
 * The single value lives here; its two faces are the Home
 * header's theme button (one-tap toggle) and Settings →
 * Appearance's Dark/Light segmented control, both switching
 * through {@link ThemeTransition} (animated spread). Every
 * activity wraps its base context with {@link #wrap(Context)} in
 * attachBaseContext, forcing the night/day configuration so the
 * values-night (dark) or values (light) colour tokens resolve
 * accordingly. Persisted across restarts in its own
 * SharedPreferences file.
 *
 * Older migration: v1.11/v1.12 stored a boolean (K_DAY: true =
 * Day). When no mode is stored yet, that boolean maps to LIGHT
 * (true) or DARK (false/absent), so an upgrader keeps exactly the
 * theme they had.
 */
public class ThemeStore {
    private static final String PREFS = "app_theme";
    private static final String K_MODE = "theme_mode";
    private static final String K_DAY = "day_mode";

    public static final int MODE_DARK = 0;
    public static final int MODE_LIGHT = 1;
    /** v1.13–v1.15's follow-the-system value. No longer a mode —
     *  kept ONLY so a stored 2 can be recognised and migrated. */
    private static final int LEGACY_MODE_SYSTEM = 2;

    private ThemeStore() {
    }

    /** The stored mode: DARK (default) or LIGHT. A legacy SYSTEM
     *  value is migrated (resolved against this context's current
     *  system uiMode, then persisted) the first time it is read. */
    public static int getMode(Context context) {
        try {
            SharedPreferences p = context.getSharedPreferences(
                    PREFS, Context.MODE_PRIVATE);
            if (p.contains(K_MODE)) {
                int m = p.getInt(K_MODE, MODE_DARK);
                if (m == MODE_LIGHT) {
                    return MODE_LIGHT;
                }
                if (m == LEGACY_MODE_SYSTEM) {
                    int resolved = systemIsNight(context)
                            ? MODE_DARK : MODE_LIGHT;
                    setMode(context, resolved);
                    return resolved;
                }
                return MODE_DARK;
            }
            // v1.11 boolean migration: Day was opt-in, Night default.
            return p.getBoolean(K_DAY, false) ? MODE_LIGHT : MODE_DARK;
        } catch (Throwable t) {
            return MODE_DARK;
        }
    }

    public static void setMode(Context context, int mode) {
        try {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                    .edit().putInt(K_MODE,
                            mode == MODE_LIGHT ? MODE_LIGHT : MODE_DARK)
                    .apply();
        } catch (Throwable ignored) {
            // A failed write just keeps the current theme.
        }
    }

    /** Whether the current mode is Day (LIGHT). */
    public static boolean isDay(Context context) {
        return getMode(context) == MODE_LIGHT;
    }

    /** Read the SYSTEM's own night state from a context's raw
     *  configuration (used only for the legacy-SYSTEM migration).
     *  Anything unreadable counts as night (the app default). */
    private static boolean systemIsNight(Context context) {
        try {
            int night = context.getResources().getConfiguration().uiMode
                    & Configuration.UI_MODE_NIGHT_MASK;
            return night != Configuration.UI_MODE_NIGHT_NO;
        } catch (Throwable t) {
            return true;
        }
    }

    /** Return a context whose configuration forces Night or Day
     *  for the stored mode, so resource resolution picks the
     *  matching colour tokens. Never throws. */
    public static Context wrap(Context base) {
        try {
            int mode = getMode(base);
            Configuration config = new Configuration(
                    base.getResources().getConfiguration());
            int mask = config.uiMode & ~Configuration.UI_MODE_NIGHT_MASK;
            config.uiMode = mask | (mode == MODE_LIGHT
                    ? Configuration.UI_MODE_NIGHT_NO
                    : Configuration.UI_MODE_NIGHT_YES);
            return base.createConfigurationContext(config);
        } catch (Throwable t) {
            return base;
        }
    }
}
