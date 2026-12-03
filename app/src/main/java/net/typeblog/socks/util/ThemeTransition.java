package net.typeblog.socks.util;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.PathInterpolator;
import android.widget.FrameLayout;

/**
 * Theme-switch transition (v1.15, Pobitra's order): when the theme
 * mode changes, the new theme must visibly SPREAD across the screen
 * instead of cutting instantly.
 *
 * Technique (the standard one for a Views app):
 *   1. {@link #switchMode} captures the CURRENT decor view into a
 *      downscaled bitmap (0.7x — plenty for a 550ms wash, kinder to
 *      weak phones) and remembers the tap origin (the theme
 *      button's centre in screen coordinates; -1 = screen centre).
 *   2. The new ThemeStore mode is written and the activity is
 *      recreated, so the new theme renders UNDERNEATH.
 *   3. {@link #maybeAnimate}, called by MainActivity right after
 *      setContentView, overlays the OLD bitmap on the fresh decor
 *      view and punches an expanding circular hole in it (a
 *      saveLayer + PorterDuff CLEAR circle), so the new theme
 *      appears to spread out from the origin over ~550ms on the
 *      Material fast-out-slow-in curve.
 *
 * Hard requirements honoured:
 *   - The overlay never consumes touches (clickable/focusable off)
 *     and removes itself on animation end, plus a safety timeout,
 *     so no leftover layer can block the UI.
 *   - ANY failure (capture throws, OOM, zero size) falls back
 *     silently to the plain instant switch — the switch itself
 *     never breaks.
 *   - Statics are cleared on consume and on MainActivity.onDestroy
 *     ({@link #cleanup}), so nothing leaks across tab switches or
 *     recreates; a second switch mid-animation simply replaces the
 *     pending snapshot.
 *
 * v1.16: callers are the Home header's one-tap Dark ↔ Light toggle
 * and Settings → Appearance's two-segment control (the v1.15
 * ThemePicker dialog and MODE_SYSTEM are gone); this class is
 * unchanged apart from this note — a switch is a switch.
 */
public final class ThemeTransition {

    private static final long DURATION_MS = 550;
    private static final float CAPTURE_SCALE = 0.7f;

    private static Bitmap sPendingBitmap;
    private static float sOriginX = -1f;
    private static float sOriginY = -1f;
    private static View sOverlay;

    private ThemeTransition() {
    }

    /**
     * Switch to {@code mode} with the spread animation. Called from
     * the Home header toggle and the Settings segmented control;
     * {@code origin} is the tapped view (its centre becomes the
     * reveal origin) or null for the screen centre. Same-mode picks
     * are a no-op.
     */
    public static void switchMode(Activity activity, int mode, View origin) {
        if (activity == null) {
            return;
        }
        if (ThemeStore.getMode(activity) == mode) {
            return;
        }
        Bitmap snapshot = null;
        float ox = -1f;
        float oy = -1f;
        try {
            View decor = activity.getWindow() != null
                    ? activity.getWindow().getDecorView() : null;
            if (decor != null && decor.getWidth() > 0 && decor.getHeight() > 0) {
                int w = Math.max(1, Math.round(decor.getWidth() * CAPTURE_SCALE));
                int h = Math.max(1, Math.round(decor.getHeight() * CAPTURE_SCALE));
                snapshot = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
                Canvas canvas = new Canvas(snapshot);
                canvas.scale(CAPTURE_SCALE, CAPTURE_SCALE);
                decor.draw(canvas);
                if (origin != null) {
                    int[] loc = new int[2];
                    origin.getLocationOnScreen(loc);
                    ox = loc[0] + origin.getWidth() / 2f;
                    oy = loc[1] + origin.getHeight() / 2f;
                }
            }
        } catch (Throwable t) {
            // Capture failed (weak device / OOM): plain switch.
            if (snapshot != null) {
                try {
                    snapshot.recycle();
                } catch (Throwable ignored) {
                }
                snapshot = null;
            }
        }
        clearPending();
        sPendingBitmap = snapshot;
        sOriginX = ox;
        sOriginY = oy;
        ThemeStore.setMode(activity, mode);
        try {
            activity.recreate();
        } catch (Throwable t) {
            // If recreate itself ever failed, drop the snapshot —
            // the stored mode still applies on next launch.
            clearPending();
        }
    }

    /**
     * Called by MainActivity.onCreate after setContentView: if a
     * switch snapshot is pending, run the reveal over the new UI.
     * The animation starts on the next frame so the new theme has
     * laid out underneath first.
     */
    public static void maybeAnimate(final Activity activity) {
        final Bitmap snapshot = sPendingBitmap;
        if (snapshot == null || activity == null) {
            return;
        }
        final float ox = sOriginX;
        final float oy = sOriginY;
        sPendingBitmap = null;
        sOriginX = -1f;
        sOriginY = -1f;
        try {
            final View decor = activity.getWindow().getDecorView();
            if (!(decor instanceof ViewGroup)) {
                snapshot.recycle();
                return;
            }
            final ViewGroup parent = (ViewGroup) decor;
            final RevealView overlay = new RevealView(activity, snapshot, ox, oy);
            overlay.setClickable(false);
            overlay.setFocusable(false);
            parent.addView(overlay, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT));
            sOverlay = overlay;
            final Handler ui = new Handler(Looper.getMainLooper());
            overlay.post(() -> overlay.start(parent));
            // Safety net: whatever happens, the overlay is gone
            // shortly after the animation should have finished.
            ui.postDelayed(() -> removeOverlay(parent, overlay), DURATION_MS + 600);
        } catch (Throwable t) {
            try {
                snapshot.recycle();
            } catch (Throwable ignored) {
            }
        }
    }

    /** MainActivity.onDestroy: drop any pending snapshot/overlay. */
    public static void cleanup(Activity activity) {
        clearPending();
        if (sOverlay != null) {
            try {
                if (sOverlay.getParent() instanceof ViewGroup) {
                    ((ViewGroup) sOverlay.getParent()).removeView(sOverlay);
                }
            } catch (Throwable ignored) {
            }
            sOverlay = null;
        }
    }

    private static void clearPending() {
        if (sPendingBitmap != null) {
            try {
                sPendingBitmap.recycle();
            } catch (Throwable ignored) {
            }
            sPendingBitmap = null;
        }
        sOriginX = -1f;
        sOriginY = -1f;
    }

    private static void removeOverlay(ViewGroup parent, RevealView overlay) {
        try {
            if (overlay.getParent() != null) {
                parent.removeView(overlay);
            }
        } catch (Throwable ignored) {
        }
        if (sOverlay == overlay) {
            sOverlay = null;
        }
        overlay.recycle();
    }

    /** Draws the OLD theme's bitmap with a growing circular hole
     *  punched through it; the NEW theme shows through the hole. */
    private static final class RevealView extends View {
        private final Bitmap mBitmap;
        private final float mOx;
        private final float mOy;
        private final android.graphics.Paint mPaint = new android.graphics.Paint();
        private final android.graphics.Paint mClear = new android.graphics.Paint();
        private float mRadius;
        private float mMaxRadius;
        private boolean mRecycled;

        RevealView(Activity activity, Bitmap bitmap, float ox, float oy) {
            super(activity);
            mBitmap = bitmap;
            mOx = ox;
            mOy = oy;
            mClear.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.CLEAR));
            mClear.setAntiAlias(true);
        }

        void start(final ViewGroup parent) {
            int w = getWidth();
            int h = getHeight();
            if (w <= 0 || h <= 0) {
                removeOverlay(parent, this);
                return;
            }
            float cx = mOx >= 0 ? mOx : w / 2f;
            float cy = mOy >= 0 ? mOy : h / 2f;
            // Convert the stored screen-space origin into this
            // view's coordinates (the decor view sits at 0,0, but
            // never assume).
            int[] loc = new int[2];
            getLocationOnScreen(loc);
            cx -= loc[0];
            cy -= loc[1];
            final float fx = cx;
            final float fy = cy;
            float dx = Math.max(fx, w - fx);
            float dy = Math.max(fy, h - fy);
            mMaxRadius = (float) Math.hypot(dx, dy) + 2f;
            android.animation.ValueAnimator anim =
                    android.animation.ValueAnimator.ofFloat(0f, mMaxRadius);
            anim.setDuration(DURATION_MS);
            anim.setInterpolator(new PathInterpolator(0.4f, 0f, 0.2f, 1f));
            anim.addUpdateListener(a -> {
                mRadius = (Float) a.getAnimatedValue();
                invalidate();
            });
            anim.addListener(new android.animation.AnimatorListenerAdapter() {
                @Override
                public void onAnimationEnd(android.animation.Animator a) {
                    removeOverlay(parent, RevealView.this);
                }

                @Override
                public void onAnimationCancel(android.animation.Animator a) {
                    removeOverlay(parent, RevealView.this);
                }
            });
            anim.start();
        }

        void recycle() {
            if (!mRecycled) {
                mRecycled = true;
                try {
                    mBitmap.recycle();
                } catch (Throwable ignored) {
                }
            }
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            if (mRecycled || mBitmap.isRecycled()) {
                return;
            }
            int w = getWidth();
            int h = getHeight();
            if (w <= 0 || h <= 0) {
                return;
            }
            int layer = canvas.saveLayer(0, 0, w, h, null);
            // The old theme, stretched back to full size (it was
            // captured at CAPTURE_SCALE).
            canvas.drawBitmap(mBitmap, null,
                    new android.graphics.Rect(0, 0, w, h), mPaint);
            if (mRadius > 0) {
                int[] loc = new int[2];
                getLocationOnScreen(loc);
                float cx = (mOx >= 0 ? mOx : w / 2f) - loc[0];
                float cy = (mOy >= 0 ? mOy : h / 2f) - loc[1];
                Path hole = new Path();
                hole.addCircle(cx, cy, mRadius, Path.Direction.CW);
                canvas.drawPath(hole, mClear);
            }
            canvas.restoreToCount(layer);
        }
    }
}
