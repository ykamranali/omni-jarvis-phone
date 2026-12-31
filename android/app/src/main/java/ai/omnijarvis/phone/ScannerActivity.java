package ai.omnijarvis.phone;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.ImageFormat;
import android.hardware.Camera;
import android.os.Bundle;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.SystemClock;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.TextView;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.BinaryBitmap;
import com.google.zxing.DecodeHintType;
import com.google.zxing.MultiFormatReader;
import com.google.zxing.PlanarYUVLuminanceSource;
import com.google.zxing.Result;
import com.google.zxing.common.HybridBinarizer;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

@SuppressWarnings("deprecation")
public class ScannerActivity extends Activity implements SurfaceHolder.Callback, Camera.PreviewCallback {

    public static final String EXTRA_TEXT = "text";
    public static final String EXTRA_ERROR = "error";
    private static final int REQ_CAMERA = 7;
    private static final long DECODE_INTERVAL_MS = 220;

    private SurfaceView surfaceView;
    private HandlerThread cameraThread;
    private Handler cameraHandler;
    private Camera camera;
    private Camera.Size previewSize;
    private MultiFormatReader reader;
    private volatile boolean finished;
    private volatile boolean surfaceReady;
    private volatile long lastDecode;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);

        surfaceView = new SurfaceView(this);
        root.addView(surfaceView, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        TextView hint = new TextView(this);
        hint.setText("Point the camera at the QR code shown in Omni Jarvis on your PC.");
        hint.setTextColor(Color.WHITE);
        hint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        hint.setGravity(Gravity.CENTER);
        hint.setPadding(48, 64, 48, 48);
        root.addView(hint, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP));

        Button cancel = new Button(this);
        cancel.setText("Cancel");
        cancel.setOnClickListener(v -> finishWithError(null));
        FrameLayout.LayoutParams cancelParams = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        cancelParams.bottomMargin = 72;
        root.addView(cancel, cancelParams);
        setContentView(root);

        Map<DecodeHintType, Object> hints = new EnumMap<>(DecodeHintType.class);
        List<BarcodeFormat> formats = new ArrayList<>();
        formats.add(BarcodeFormat.QR_CODE);
        hints.put(DecodeHintType.POSSIBLE_FORMATS, formats);
        hints.put(DecodeHintType.TRY_HARDER, Boolean.TRUE);
        reader = new MultiFormatReader();
        reader.setHints(hints);

        surfaceView.getHolder().addCallback(this);

        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.CAMERA}, REQ_CAMERA);
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode != REQ_CAMERA) return;
        if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            if (cameraHandler != null && surfaceReady) {
                cameraHandler.post(this::openCamera);
            }
        } else {
            finishWithError("Camera permission is needed to scan the QR code.");
        }
    }

    @Override
    public void surfaceCreated(SurfaceHolder holder) {
        surfaceReady = true;
        if (cameraThread == null) {
            cameraThread = new HandlerThread("omni-scanner");
            cameraThread.start();
            cameraHandler = new Handler(cameraThread.getLooper());
        }
        if (checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            cameraHandler.post(this::openCamera);
        }
    }

    @Override
    public void surfaceChanged(SurfaceHolder holder, int format, int width, int height) {
    }

    @Override
    public void surfaceDestroyed(SurfaceHolder holder) {
        surfaceReady = false;
        releaseCamera();
    }

    @Override
    public void onPreviewFrame(byte[] data, Camera cam) {
        if (data == null) return;
        if (finished || previewSize == null) {
            cam.addCallbackBuffer(data);
            return;
        }
        long now = SystemClock.elapsedRealtime();
        if (now - lastDecode < DECODE_INTERVAL_MS) {
            cam.addCallbackBuffer(data);
            return;
        }
        lastDecode = now;
        int width = previewSize.width;
        int height = previewSize.height;
        if (data.length < width * height) {
            cam.addCallbackBuffer(data);
            return;
        }
        try {
            PlanarYUVLuminanceSource source = new PlanarYUVLuminanceSource(data, width, height, 0, 0, width, height, false);
            BinaryBitmap bitmap = new BinaryBitmap(new HybridBinarizer(source));
            reader.reset();
            Result result = reader.decodeWithState(bitmap);
            final String text = result != null ? result.getText() : null;
            if (text != null && !text.isEmpty()) {
                finished = true;
                runOnUiThread(() -> {
                    Intent out = new Intent();
                    out.putExtra(EXTRA_TEXT, text);
                    setResult(RESULT_OK, out);
                    finish();
                });
            }
        } catch (Exception ignored) {
        } finally {
            try {
                cam.addCallbackBuffer(data);
            } catch (Exception ignored) {
            }
        }
    }

    private void openCamera() {
        if (finished || camera != null || !surfaceReady) return;
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) return;
        try {
            camera = Camera.open();
        } catch (RuntimeException err) {
            finishWithErrorOnUi("The camera is not available on this phone.");
            return;
        }
        try {
            Camera.Parameters params = camera.getParameters();
            previewSize = chooseSize(params.getSupportedPreviewSizes());
            if (previewSize == null) {
                throw new IllegalStateException("No preview size");
            }
            params.setPreviewSize(previewSize.width, previewSize.height);
            params.setPreviewFormat(ImageFormat.NV21);
            List<String> focusModes = params.getSupportedFocusModes();
            if (focusModes != null && focusModes.contains(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE)) {
                params.setFocusMode(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE);
            }
            camera.setParameters(params);
            camera.setDisplayOrientation(90);
            camera.setPreviewTexture(surfaceView.getHolder().getSurface());
            int bufferSize = previewSize.width * previewSize.height
                    * ImageFormat.getBitsPerPixel(ImageFormat.NV21) / 8;
            for (int i = 0; i < 3; i++) {
                camera.addCallbackBuffer(new byte[bufferSize]);
            }
            camera.setPreviewCallbackWithBuffer(this);
            camera.startPreview();
        } catch (Exception err) {
            releaseCamera();
            finishWithErrorOnUi("The camera could not be started.");
        }
    }

    private static Camera.Size chooseSize(List<Camera.Size> sizes) {
        if (sizes == null || sizes.isEmpty()) return null;
        Camera.Size best = sizes.get(0);
        long target = 1280L * 720L;
        long bestDiff = Long.MAX_VALUE;
        for (Camera.Size size : sizes) {
            long area = (long) size.width * size.height;
            if (area > 1920L * 1080L) continue;
            long diff = Math.abs(area - target);
            if (diff < bestDiff) {
                bestDiff = diff;
                best = size;
            }
        }
        return best;
    }

    private void closeCamera() {
        Camera cam = camera;
        camera = null;
        if (cam != null) {
            try {
                cam.setPreviewCallbackWithBuffer(null);
            } catch (Exception ignored) {
            }
            try {
                cam.stopPreview();
            } catch (Exception ignored) {
            }
            try {
                cam.release();
            } catch (Exception ignored) {
            }
        }
    }

    private void releaseCamera() {
        Handler handler = cameraHandler;
        if (handler != null) {
            handler.post(this::closeCamera);
        } else {
            closeCamera();
        }
    }

    private void finishWithErrorOnUi(String message) {
        runOnUiThread(() -> finishWithError(message));
    }

    private void finishWithError(String message) {
        finished = true;
        Intent out = new Intent();
        if (message != null) {
            out.putExtra(EXTRA_ERROR, message);
            setResult(RESULT_OK, out);
        } else {
            setResult(RESULT_CANCELED);
        }
        finish();
    }

    @Override
    protected void onDestroy() {
        finished = true;
        releaseCamera();
        if (cameraThread != null) {
            cameraThread.quitSafely();
        }
        super.onDestroy();
    }
}
