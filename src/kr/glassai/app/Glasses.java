package kr.glassai.app;

import android.Manifest;
import android.app.Activity;
import androidx.xr.projected.ProjectedContext;
import kotlinx.coroutines.Job;
import android.content.ContentValues;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.ImageFormat;
import android.hardware.camera2.CameraCaptureSession;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraDevice;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.CaptureFailure;
import android.hardware.camera2.CaptureRequest;
import android.hardware.camera2.params.StreamConfigurationMap;
import android.media.Image;
import android.media.ImageReader;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.provider.MediaStore;
import android.util.Size;

import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.util.Collections;

/** 공식 Jetpack XR의 projected context에서만 단일 JPEG 촬영을 한다. */
final class Glasses {
    interface Result {
        /** 성공하면 photo, 실패하면 reason만 채워진다. */
        void done(Uri photo, String reason);
    }

    private static final long LIMIT_MS = 10_000;
    private static final int MAX_PIXELS = 3_200_000;

    final Context host;
    final Context context;
    final int deviceId;
    final boolean hasCamera;

    private Glasses(Context host, Context context, int deviceId, boolean hasCamera) {
        this.host = host;
        this.context = context;
        this.deviceId = deviceId;
        this.hasCamera = hasCamera;
    }

    /** API36 이상에서 공식 XR SDK로 찾은 projected context만 허용한다. */
    static Glasses find(Context c) {
        if (Build.VERSION.SDK_INT < 36) return null;
        try {
            Context g = ProjectedContext.createProjectedDeviceContext(c);
            if (!ProjectedContext.isProjectedDeviceContext(g)
                    || g.getDeviceId() == Context.DEVICE_ID_DEFAULT) return null;
            return new Glasses(c, g, g.getDeviceId(), g.getSystemService(CameraManager.class) != null);
        } catch (RuntimeException | LinkageError ignored) {
            return null;
        }
    }

    private boolean current() {
        Glasses current = find(host);
        return current != null && current.deviceId == deviceId;
    }

    boolean allowed() {
        try {
            return current() && context.checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED;
        } catch (RuntimeException | LinkageError ignored) {
            return false;
        }
    }

    /** 휴대폰 카메라 권한과 별개인 기기 ID를 시스템 권한 창에 넘긴다. */
    boolean requestPermission(Activity a, int code) {
        if (!current() || Build.VERSION.SDK_INT < 36) return false;
        try {
            a.requestPermissions(new String[]{Manifest.permission.CAMERA}, code, deviceId);
            return true;
        } catch (RuntimeException | LinkageError ignored) {
            return false;
        }
    }

    Shot shoot(Handler handler, Result result) {
        Shot shot = new Shot(handler, result);
        shot.start();
        return shot;
    }

    /** 한 장 찍기. 어떤 경로로 끝나도 카메라를 놓고 결과를 한 번만 알린다. */
    final class Shot {
        private final Handler handler;
        private final Result result;
        private CameraManager cameras;
        private final Runnable timeout = () -> finish(null, "10초 안에 사진을 받지 못함");
        private final Runnable look = this::lookForCamera;
        private CameraDevice device;
        private CameraCaptureSession session;
        private Job connection;
        private boolean started;
        private ImageReader reader;
        private boolean over;

        private Shot(Handler handler, Result result) {
            this.handler = handler;
            this.result = result;
        }

        private void start() {
            handler.postDelayed(timeout, LIMIT_MS);
            connection = XrConnectivity.observe(host, () -> {
                if (over || started) return;
                started = true;
                if (!allowed()) finish(null, "글라스 카메라 권한 또는 연결 없음");
                else handler.post(look);
            }, () -> finish(null, "글라스 카메라 연결이 끊김"));
        }

        void cancel() {
            over = true;
            release();
        }

        private void lookForCamera() {
            if (over) return;
            if (!allowed()) {
                finish(null, "글라스 카메라 권한 또는 연결 없음");
                return;
            }
            try {
                if (cameras == null) cameras = context.getSystemService(CameraManager.class);
                if (cameras == null) { finish(null, "글라스 카메라 사용 불가"); return; }
                String[] ids = cameras.getCameraIdList();
                // 글라스를 접거나 벗으면 카메라가 사라지므로 나타날 때까지 본다.
                if (ids.length == 0) {
                    handler.postDelayed(look, 400);
                    return;
                }
                for (String id : ids) {
                    Integer facing = cameras.getCameraCharacteristics(id).get(CameraCharacteristics.LENS_FACING);
                    if (facing != null && facing == CameraCharacteristics.LENS_FACING_BACK) {
                        open(id);
                        return;
                    }
                }
                finish(null, "글라스 후면 카메라 사용 불가");
            } catch (Exception e) {
                finish(null, reason(e));
            }
        }

        private void open(String id) throws Exception {
            if (!allowed()) {
                finish(null, "글라스 카메라 권한 또는 연결 없음");
                return;
            }
            CameraCharacteristics info = cameras.getCameraCharacteristics(id);
            Size size = pick(info.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP));
            Integer turn = info.get(CameraCharacteristics.SENSOR_ORIENTATION);
            reader = ImageReader.newInstance(size.getWidth(), size.getHeight(), ImageFormat.JPEG, 2);
            reader.setOnImageAvailableListener(r -> {
                if (over) return;
                try {
                    byte[] jpeg = null;
                    try (Image image = r.acquireLatestImage()) {
                        if (image == null) return;
                        if (allowed()) {
                            ByteBuffer b = image.getPlanes()[0].getBuffer();
                            jpeg = new byte[b.remaining()];
                            b.get(jpeg);
                        }
                    }
                    if (jpeg == null || !allowed()) finish(null, "글라스 카메라 권한 또는 연결 없음");
                    else finish(save(jpeg), null);
                } catch (Exception e) {
                    finish(null, reason(e));
                }
            }, handler);
            cameras.openCamera(id, new CameraDevice.StateCallback() {
                @Override
                public void onOpened(CameraDevice camera) {
                    if (over) { camera.close(); return; }
                    device = camera;
                    if (!allowed()) finish(null, "글라스 카메라 권한 또는 연결 없음");
                    else capture(turn == null ? 0 : turn);
                }

                @Override
                public void onDisconnected(CameraDevice camera) {
                    if (over) { camera.close(); return; }
                    device = camera;
                    finish(null, "글라스 카메라 연결이 끊김");
                }

                @Override
                public void onError(CameraDevice camera, int error) {
                    if (over) { camera.close(); return; }
                    device = camera;
                    finish(null, "글라스 카메라 오류 " + error);
                }
            }, handler);
        }

        private void capture(int turn) {
            try {
                device.createCaptureSession(Collections.singletonList(reader.getSurface()),
                        new CameraCaptureSession.StateCallback() {
                            @Override
                            public void onConfigured(CameraCaptureSession session) {
                                if (over) { session.close(); return; }
                                Shot.this.session = session;
                                if (!allowed()) { finish(null, "글라스 카메라 권한 또는 연결 없음"); return; }
                                try {
                                    CaptureRequest.Builder q =
                                            device.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE);
                                    q.addTarget(reader.getSurface());
                                    q.set(CaptureRequest.JPEG_ORIENTATION, turn);
                                    session.capture(q.build(), new CameraCaptureSession.CaptureCallback() {
                                        @Override
                                        public void onCaptureFailed(CameraCaptureSession s, CaptureRequest r,
                                                                    CaptureFailure f) {
                                            finish(null, "촬영 실패 " + f.getReason());
                                        }
                                    }, handler);
                                } catch (Exception e) {
                                    finish(null, reason(e));
                                }
                            }

                            @Override
                            public void onConfigureFailed(CameraCaptureSession session) {
                                session.close();
                                finish(null, "촬영 설정 실패");
                            }
                        }, handler);
            } catch (Exception e) {
                finish(null, reason(e));
            }
        }

        private void finish(Uri photo, String reason) {
            if (over) return;
            over = true;
            release();
            result.done(photo, reason);
        }

        private void release() {
            handler.removeCallbacks(timeout);
            handler.removeCallbacks(look);
            if (connection != null) connection.cancel(null);
            connection = null;
            if (session != null) session.close();
            session = null;
            if (device != null) device.close();
            if (reader != null) {
                reader.setOnImageAvailableListener(null, null);
                reader.close();
            }
            device = null;
            reader = null;
        }
    }

    /** 글자를 읽을 만큼 선명하면서 전송이 느리지 않은 크기. */
    static Size pick(StreamConfigurationMap map) {
        Size[] sizes = map == null ? null : map.getOutputSizes(ImageFormat.JPEG);
        if (sizes == null || sizes.length == 0) return new Size(1920, 1080);
        Size best = null;
        Size smallest = sizes[0];
        for (Size s : sizes) {
            if (area(s) < area(smallest)) smallest = s;
            if (area(s) <= MAX_PIXELS && (best == null || area(s) > area(best))) best = s;
        }
        return best != null ? best : smallest;
    }

    private static long area(Size s) {
        return (long) s.getWidth() * s.getHeight();
    }

    private static String reason(Exception e) {
        return "촬영 오류 (" + e.getClass().getSimpleName() + ")";
    }

    private Uri save(byte[] jpeg) throws Exception {
        ContentValues v = new ContentValues();
        v.put("_display_name", "GlassAI_" + System.currentTimeMillis() + ".jpg");
        v.put("mime_type", "image/jpeg");
        v.put("relative_path", "Pictures/GlassAI");
        v.put("is_pending", 1);
        android.content.ContentResolver r = host.getContentResolver();
        Uri uri = r.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v);
        if (uri == null) throw new IllegalStateException("사진 저장 공간을 열지 못함");
        try {
            try (OutputStream out = r.openOutputStream(uri)) {
                if (out == null) throw new IllegalStateException("사진 저장 실패");
                out.write(jpeg);
            }
            if (!allowed()) throw new IllegalStateException("글라스 연결 종료");
            ContentValues ready = new ContentValues();
            ready.put("is_pending", 0);
            r.update(uri, ready, null, null);
            return uri;
        } catch (Exception e) {
            r.delete(uri, null, null);
            throw e;
        }
    }
}
