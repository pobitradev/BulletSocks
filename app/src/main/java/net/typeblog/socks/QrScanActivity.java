package net.typeblog.socks;

import android.Manifest;
import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.hardware.Camera;
import android.os.Bundle;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.view.animation.AccelerateDecelerateInterpolator;
import android.widget.TextView;
import android.widget.Toast;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.BinaryBitmap;
import com.google.zxing.DecodeHintType;
import com.google.zxing.MultiFormatReader;
import com.google.zxing.NotFoundException;
import com.google.zxing.PlanarYUVLuminanceSource;
import com.google.zxing.Result;
import com.google.zxing.common.HybridBinarizer;

import net.typeblog.socks.util.ProxyParser;

import java.util.EnumMap;
import java.util.Map;

/**
 * Minimal QR scanner (framework Camera API + ZXing core, no other deps).
 * A decoded code is fed through ProxyParser.parseQr(); only codes that
 * resolve to a usable SOCKS/HTTP proxy are accepted. The parsed fields
 * are returned to SettingsFragment, which applies them through exactly
 * the same path as the clipboard paste button.
 *
 * v1.12: one scanner, two modes. Launched with EXTRA_MODE=MODE_TEXT
 * (the browser address bar's QR button), it returns the RAW decoded
 * text in EXTRA_TEXT for any QR code instead of proxy-parsing it.
 * The default mode (no extra) is the original proxy behaviour,
 * unchanged.
 */
public class QrScanActivity extends Activity implements SurfaceHolder.Callback {
    // v1.11: force the stored Day/Night configuration (ThemeStore)
    // so the Astryx colour tokens resolve for the chosen theme.
    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(net.typeblog.socks.util.ThemeStore.wrap(base));
    }

    public static final String EXTRA_HOST = "qr_host";
    public static final String EXTRA_PORT = "qr_port";
    public static final String EXTRA_USERNAME = "qr_username";
    public static final String EXTRA_PASSWORD = "qr_password";

    /** v1.12 text mode: launch with EXTRA_MODE=MODE_TEXT and read the
     *  decoded QR contents back from EXTRA_TEXT. */
    public static final String EXTRA_MODE = "qr_mode";
    public static final String MODE_TEXT = "text";
    public static final String EXTRA_TEXT = "qr_text";

    private static final int REQ_CAMERA = 42;
    private static final long DECODE_INTERVAL_MS = 150;
    private static final long REJECT_SUPPRESS_MS = 3000;

    private SurfaceView mPreview;
    private View mSweep;
    private ObjectAnimator mSweepAnim;
    private Camera mCamera;
    private MultiFormatReader mReader;
    private boolean mPermissionGranted;
    private boolean mTextMode;
    private boolean mFinished;
    private long mLastAttempt;
    private String mLastRejected;
    private long mLastRejectedAt;

    private final Camera.PreviewCallback mPreviewCallback = new Camera.PreviewCallback() {
        @Override
        public void onPreviewFrame(byte[] data, Camera camera) {
            if (mFinished || data == null) {
                return;
            }
            long now = android.os.SystemClock.uptimeMillis();
            if (now - mLastAttempt < DECODE_INTERVAL_MS) {
                return;
            }
            mLastAttempt = now;

            Camera.Size size = camera.getParameters().getPreviewSize();
            String text = decode(data, size.width, size.height);
            if (text == null) {
                return;
            }

            if (mTextMode) {
                // v1.12: any decoded text is a successful scan here;
                // the caller (browser address bar) decides what it is.
                mFinished = true;
                Intent out = new Intent();
                out.putExtra(EXTRA_TEXT, text);
                setResult(RESULT_OK, out);
                finish();
                return;
            }

            ProxyParser.Result r = ProxyParser.parseQr(text);
            if (r == null) {
                if (!text.equals(mLastRejected) || now - mLastRejectedAt > REJECT_SUPPRESS_MS) {
                    mLastRejected = text;
                    mLastRejectedAt = now;
                    Toast.makeText(QrScanActivity.this, R.string.qr_not_proxy,
                            Toast.LENGTH_SHORT).show();
                }
                return;
            }

            mFinished = true;
            Intent out = new Intent();
            out.putExtra(EXTRA_HOST, r.host);
            out.putExtra(EXTRA_PORT, r.port);
            if (r.hasAuth()) {
                out.putExtra(EXTRA_USERNAME, r.username);
                out.putExtra(EXTRA_PASSWORD, r.password);
            }
            setResult(RESULT_OK, out);
            finish();
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.qr_scan);
        setTitle(R.string.scan_qr);
        mTextMode = MODE_TEXT.equals(getIntent().getStringExtra(EXTRA_MODE));
        if (mTextMode) {
            // v1.14 (visuals only): the browser's text-mode scan
            // gets its own caption — the proxy caption would be
            // wrong here. Decode flow is untouched.
            TextView hint = findViewById(R.id.qr_hint);
            if (hint != null) {
                hint.setText(R.string.qr_scan_hint_text);
            }
        }

        mReader = new MultiFormatReader();
        Map<DecodeHintType, Object> hints = new EnumMap<>(DecodeHintType.class);
        hints.put(DecodeHintType.POSSIBLE_FORMATS,
                java.util.Collections.singletonList(BarcodeFormat.QR_CODE));
        hints.put(DecodeHintType.TRY_HARDER, Boolean.TRUE);
        mReader.setHints(hints);

        mPreview = findViewById(R.id.qr_preview);
        mPreview.getHolder().addCallback(this);
        mSweep = findViewById(R.id.qr_sweep);

        if (checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            mPermissionGranted = true;
        } else {
            requestPermissions(new String[]{Manifest.permission.CAMERA}, REQ_CAMERA);
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_CAMERA) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                mPermissionGranted = true;
                // The surface may already exist; (re)attach the camera.
                SurfaceHolder holder = mPreview.getHolder();
                if (holder.getSurface() != null && holder.getSurface().isValid()) {
                    surfaceCreated(holder);
                    surfaceChanged(holder, 0, mPreview.getWidth(), mPreview.getHeight());
                }
            } else {
                Toast.makeText(this, R.string.qr_perm_denied, Toast.LENGTH_LONG).show();
                finish();
            }
        }
    }

    @Override
    public void surfaceCreated(SurfaceHolder holder) {
        if (!mPermissionGranted || mCamera != null) {
            return;
        }
        try {
            mCamera = Camera.open();
        } catch (Exception e) {
            mCamera = null;
        }
        if (mCamera == null) {
            Toast.makeText(this, R.string.qr_camera_error, Toast.LENGTH_LONG).show();
            finish();
        }
    }

    @Override
    public void surfaceChanged(SurfaceHolder holder, int format, int width, int height) {
        if (mCamera == null) {
            return;
        }
        try {
            mCamera.stopPreview();
        } catch (Exception ignored) {
            // Not previewing yet.
        }
        try {
            Camera.Parameters params = mCamera.getParameters();
            Camera.Size best = null;
            for (Camera.Size s : params.getSupportedPreviewSizes()) {
                if (best == null || (s.width <= 1280 && s.width > best.width)) {
                    best = s;
                }
            }
            if (best != null) {
                params.setPreviewSize(best.width, best.height);
            }
            if (params.getSupportedFocusModes().contains(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE)) {
                params.setFocusMode(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE);
            } else if (params.getSupportedFocusModes().contains(Camera.Parameters.FOCUS_MODE_AUTO)) {
                params.setFocusMode(Camera.Parameters.FOCUS_MODE_AUTO);
            }
            mCamera.setParameters(params);
            // The activity is locked to portrait; the sensor is landscape.
            mCamera.setDisplayOrientation(90);
            mCamera.setPreviewDisplay(holder);
            mCamera.setPreviewCallback(mPreviewCallback);
            mCamera.startPreview();
        } catch (Exception e) {
            Toast.makeText(this, R.string.qr_camera_error, Toast.LENGTH_LONG).show();
            finish();
        }
    }

    @Override
    public void surfaceDestroyed(SurfaceHolder holder) {
        releaseCamera();
    }

    @Override
    protected void onResume() {
        super.onResume();
        startSweep();
    }

    @Override
    protected void onPause() {
        stopSweep();
        super.onPause();
        releaseCamera();
    }

    /** Sweep beam travelling the viewfinder height, back and forth. */
    private void startSweep() {
        if (mSweep == null) {
            return;
        }
        mSweep.post(() -> {
            View parent = (View) mSweep.getParent();
            if (parent == null) {
                return;
            }
            float travel = parent.getHeight() - mSweep.getHeight();
            if (travel <= 0) {
                return;
            }
            stopSweep();
            mSweepAnim = ObjectAnimator.ofFloat(mSweep, "translationY", 0f, travel);
            mSweepAnim.setDuration(1800);
            mSweepAnim.setRepeatCount(ValueAnimator.INFINITE);
            mSweepAnim.setRepeatMode(ValueAnimator.REVERSE);
            mSweepAnim.setInterpolator(new AccelerateDecelerateInterpolator());
            mSweepAnim.start();
        });
    }

    private void stopSweep() {
        if (mSweepAnim != null) {
            mSweepAnim.cancel();
            mSweepAnim = null;
        }
    }

    private void releaseCamera() {
        if (mCamera != null) {
            try {
                mCamera.setPreviewCallback(null);
                mCamera.stopPreview();
            } catch (Exception ignored) {
            }
            mCamera.release();
            mCamera = null;
        }
    }

    /** Returns the decoded text, or null when no QR code is in this frame. */
    private String decode(byte[] data, int width, int height) {
        // Display orientation is 90 degrees, so rotate the Y plane to
        // upright before decoding (ZXing luminance only needs the Y plane).
        byte[] rotated = rotateY90(data, width, height);
        PlanarYUVLuminanceSource source = new PlanarYUVLuminanceSource(
                rotated, height, width, 0, 0, height, width, false);
        BinaryBitmap bitmap = new BinaryBitmap(new HybridBinarizer(source));
        try {
            Result result = mReader.decodeWithState(bitmap);
            return result.getText();
        } catch (NotFoundException e) {
            return null;
        } finally {
            mReader.reset();
        }
    }

    /** Rotates the Y (luminance) plane of an NV21 frame 90 degrees clockwise. */
    private static byte[] rotateY90(byte[] data, int width, int height) {
        byte[] out = new byte[width * height];
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                out[x * height + (height - 1 - y)] = data[y * width + x];
            }
        }
        return out;
    }
}
