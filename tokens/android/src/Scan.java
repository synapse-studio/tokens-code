package studio.synapse.tokenscode;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.hardware.Camera;
import android.os.Bundle;
import android.view.Gravity;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.TextView;
import com.google.zxing.BinaryBitmap;
import com.google.zxing.PlanarYUVLuminanceSource;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.qrcode.QRCodeReader;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

@SuppressWarnings("deprecation")
public final class Scan extends Activity implements SurfaceHolder.Callback {
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private Camera camera;
    private SurfaceView preview;
    private TextView hint;
    private boolean ready;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        FrameLayout frame = new FrameLayout(this);
        preview = new SurfaceView(this);
        preview.getHolder().addCallback(this);
        frame.addView(preview);
        hint = new TextView(this);
        hint.setText("Наведите камеру на QR-код компьютера");
        hint.setTextSize(17);
        hint.setGravity(Gravity.CENTER);
        hint.setPadding(24, 55, 24, 95);
        hint.setTextColor(Color.WHITE);
        hint.setBackgroundColor(0xe00b1718);
        frame.addView(hint, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));
        setContentView(frame);
    }

    private void start() {
        if (!ready || camera != null || !hasWindowFocus()) return;
        try {
            camera = Camera.open();
            Camera.Parameters params = camera.getParameters();
            if (params.getSupportedFocusModes().contains(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE)) {
                params.setFocusMode(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE);
            }
            camera.setParameters(params);
            Camera.Size size = params.getPreviewSize();
            int w = getResources().getDisplayMetrics().widthPixels;
            preview.setLayoutParams(new FrameLayout.LayoutParams(w, w * size.width / size.height, Gravity.CENTER));
            camera.setDisplayOrientation(90);
            camera.setPreviewDisplay(preview.getHolder());
            camera.startPreview();
            camera.setOneShotPreviewCallback(this::decode);
        } catch (Exception e) {
            stop();
            hint.setText("Камера недоступна. Вернитесь назад и вставьте ссылку.");
        }
    }

    private void decode(byte[] bytes, Camera source) {
        if (source != camera || bytes == null) return;
        Camera.Size s = source.getParameters().getPreviewSize();
        worker.execute(() -> {
            try {
                PlanarYUVLuminanceSource y =
                    new PlanarYUVLuminanceSource(bytes, s.width, s.height, 0, 0, s.width, s.height, false);
                String content = new QRCodeReader().decode(new BinaryBitmap(new HybridBinarizer(y))).getText();
                runOnUiThread(() -> {
                    if (source != camera) return;
                    setResult(RESULT_OK, new Intent().putExtra("value", content));
                    finish();
                });
            } catch (Exception ignored) {
                preview.postDelayed(() -> {
                    if (source == camera) source.setOneShotPreviewCallback(this::decode);
                }, 140);
            }
        });
    }

    private void stop() {
        if (camera != null) {
            camera.release();
            camera = null;
        }
    }
    @Override public void surfaceCreated(SurfaceHolder h) { ready = true; start(); }
    @Override public void surfaceChanged(SurfaceHolder h, int f, int w, int height) {}
    @Override public void surfaceDestroyed(SurfaceHolder h) { ready = false; stop(); }
    @Override public void onWindowFocusChanged(boolean focus) { super.onWindowFocusChanged(focus); if (focus) start(); }
    @Override protected void onPause() { stop(); super.onPause(); }
    @Override protected void onDestroy() { worker.shutdownNow(); super.onDestroy(); }
}
