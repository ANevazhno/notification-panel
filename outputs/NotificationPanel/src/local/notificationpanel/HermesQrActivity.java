package local.notificationpanel;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.ImageFormat;
import android.graphics.Matrix;
import android.graphics.SurfaceTexture;
import android.hardware.camera2.*;
import android.hardware.camera2.params.StreamConfigurationMap;
import android.media.Image;
import android.media.ImageReader;
import android.os.*;
import android.util.Size;
import android.view.*;
import android.widget.*;
import java.util.Arrays;
import java.util.List;

/** Private camera screen. Only a validated draft can leave this activity. */
public final class HermesQrActivity extends Activity implements TextureView.SurfaceTextureListener {
    static final String ORIGIN = "origin";
    private static final int CAMERA = 1;
    private TextureView preview;
    private TextView hint;
    private CameraDevice device;
    private Surface surface;
    private HandlerThread worker;
    private Handler decoder;
    private ImageReader frames;
    private boolean resumed, pending, asking;
    private int generation;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setOnApplyWindowInsetsListener((v, i) -> {
            v.setPadding(i.getSystemWindowInsetLeft(), i.getSystemWindowInsetTop(),
                    i.getSystemWindowInsetRight(), i.getSystemWindowInsetBottom());
            return i;
        });
        int pad = (int) (16 * getResources().getDisplayMetrics().density);
        hint = new TextView(this);
        hint.setGravity(Gravity.CENTER);
        hint.setTextSize(17);
        hint.setTextColor(PanelColors.TEXT);
        hint.setPadding(pad, pad, pad, pad);
        hint.setText("Наведите камеру на QR-код панели Гермеса");
        root.addView(hint);
        preview = new TextureView(this);
        preview.setSurfaceTextureListener(this);
        root.addView(preview, new LinearLayout.LayoutParams(-1, 0, 1));
        Button cancel = new Button(this);
        PanelDialog.style(cancel);
        cancel.setText("Отмена");
        cancel.setGravity(Gravity.CENTER);
        cancel.setOnClickListener(v -> finish());
        root.addView(cancel, new LinearLayout.LayoutParams(-1, -2));
        setContentView(root);
        asking = state != null && state.getBoolean("asking");
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        state.putBoolean("asking", asking);
        super.onSaveInstanceState(state);
    }

    private boolean permitted() {
        return checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED;
    }

    @Override public void onRequestPermissionsResult(int code, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(code, permissions, results);
        if (code != CAMERA) return;
        asking = false;
        if (permitted()) start();
        else fail("Без доступа к камере можно ввести адрес вручную");
    }

    @Override protected void onResume() {
        super.onResume();
        resumed = true;
        if (permitted()) start();
        else if (!asking && !isFinishing()) {
            asking = true;
            requestPermissions(new String[]{Manifest.permission.CAMERA}, CAMERA);
        }
    }
    @Override protected void onPause() { resumed = false; stop(); super.onPause(); }
    @Override public void onSurfaceTextureAvailable(SurfaceTexture t, int w, int h) { start(); }
    @Override public void onSurfaceTextureUpdated(SurfaceTexture t) {}
    @Override public void onSurfaceTextureSizeChanged(SurfaceTexture t, int w, int h) { stop(); start(); }
    @Override public boolean onSurfaceTextureDestroyed(SurfaceTexture t) { stop(); return true; }

    private void stop() {
        generation++;
        pending = false;
        if (device != null) { device.close(); device = null; }
        if (surface != null) { surface.release(); surface = null; }
        if (worker != null) {
            ImageReader old = frames;
            if (old != null) {
                old.setOnImageAvailableListener(null, null);
                decoder.post(old::close);
            }
            worker.quitSafely();
            worker = null;
            frames = null;
            decoder = null;
        }
    }

    private void fail(String message) {
        if (isFinishing()) return;
        stop();
        Toast.makeText(this, message, Toast.LENGTH_LONG).show();
        finish();
    }

    private void unavailable() { fail("Камера недоступна. Можно ввести адрес вручную"); }

    private static Size select(StreamConfigurationMap map) {
        if (map == null) return null;
        List<Size> supported = Arrays.asList(map.getOutputSizes(ImageFormat.YUV_420_888));
        Size best = null;
        for (Size s : map.getOutputSizes(SurfaceTexture.class)) {
            if (s.getWidth() > 1920 || s.getHeight() > 1080 || !supported.contains(s)) continue;
            if (best == null || Math.abs(s.getWidth() - 1280) < Math.abs(best.getWidth() - 1280))
                best = s;
        }
        return best;
    }

    private void start() {
        if (!resumed || pending || isFinishing() || !preview.isAvailable() || !permitted()) return;
        pending = true;
        int token = ++generation;
        try {
            CameraManager manager = getSystemService(CameraManager.class);
            for (String id : manager.getCameraIdList()) {
                CameraCharacteristics info = manager.getCameraCharacteristics(id);
                if (!Integer.valueOf(CameraCharacteristics.LENS_FACING_BACK)
                        .equals(info.get(CameraCharacteristics.LENS_FACING))) continue;
                Size size = select(info.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP));
                if (size == null) continue;
                int rotation = getWindowManager().getDefaultDisplay().getRotation() * 90;
                int sensor = info.get(CameraCharacteristics.SENSOR_ORIENTATION);
                boolean swap = (sensor - rotation) % 180 != 0;
                float w = preview.getWidth(), h = preview.getHeight();
                float ratio = swap ? (float) size.getHeight() / size.getWidth()
                                   : (float) size.getWidth() / size.getHeight();
                Matrix transform = new Matrix();
                transform.setRotate(-rotation, w / 2, h / 2);
                boolean landscapeTurn = rotation % 180 != 0;
                transform.postScale(Math.min(w, h * ratio) / (landscapeTurn ? h : w),
                        Math.min(h, w / ratio) / (landscapeTurn ? w : h), w / 2, h / 2);
                preview.setTransform(transform);
                SurfaceTexture texture = preview.getSurfaceTexture();
                texture.setDefaultBufferSize(size.getWidth(), size.getHeight());
                surface = new Surface(texture);
                manager.openCamera(id, new CameraDevice.StateCallback() {
                    @Override public void onOpened(CameraDevice camera) {
                        if (generation != token || isFinishing()) { camera.close(); return; }
                        device = camera;
                        stream(token, size, info);
                    }
                    @Override public void onDisconnected(CameraDevice camera) {
                        camera.close();
                        if (generation == token) unavailable();
                    }
                    @Override public void onError(CameraDevice camera, int error) { onDisconnected(camera); }
                }, new Handler(getMainLooper()));
                return;
            }
        } catch (CameraAccessException | RuntimeException ignored) {}
        unavailable();
    }

    private void stream(int token, Size size, CameraCharacteristics info) {
        try {
            worker = new HandlerThread("HermesQr");
            worker.start();
            decoder = new Handler(worker.getLooper());
            frames = ImageReader.newInstance(size.getWidth(), size.getHeight(), ImageFormat.YUV_420_888, 2);
            frames.setOnImageAvailableListener(new ImageReader.OnImageAvailableListener() {
                private final HermesQr qr = new HermesQr();
                private long next;
                @Override public void onImageAvailable(ImageReader source) {
                    try (Image image = source.acquireLatestImage()) {
                        long now = SystemClock.elapsedRealtime();
                        if (image == null || now < next) return;
                        next = now + 180;
                        Image.Plane y = image.getPlanes()[0];
                        String value = qr.decode(y.getBuffer(), image.getWidth(), image.getHeight(), y.getRowStride());
                        if (value != null) runOnUiThread(() -> result(token, value));
                    } catch (IllegalStateException closed) { /* Camera was paused. */ }
                }
            }, decoder);
            CaptureRequest.Builder request = device.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW);
            int[] modes = info.get(CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES);
            if (modes != null) for (int mode : modes) {
                if (mode == CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE)
                    request.set(CaptureRequest.CONTROL_AF_MODE, mode);
            }
            request.addTarget(surface);
            request.addTarget(frames.getSurface());
            device.createCaptureSession(Arrays.asList(surface, frames.getSurface()),
                    new CameraCaptureSession.StateCallback() {
                @Override public void onConfigured(CameraCaptureSession session) {
                    if (generation != token) { session.close(); return; }
                    try { session.setRepeatingRequest(request.build(), null, null); }
                    catch (CameraAccessException | RuntimeException error) { unavailable(); }
                }
                @Override public void onConfigureFailed(CameraCaptureSession session) {
                    if (generation == token) unavailable();
                }
            }, new Handler(getMainLooper()));
        } catch (CameraAccessException | RuntimeException error) { unavailable(); }
    }

    private void result(int token, String value) {
        if (generation != token || isFinishing()) return;
        if (HermesQr.INVALID.equals(value)) {
            hint.setText("В коде нет адреса панели. Наведите камеру на другой QR-код");
            return;
        }
        stop();
        setResult(RESULT_OK, new Intent().putExtra(ORIGIN, value));
        finish();
    }
}
