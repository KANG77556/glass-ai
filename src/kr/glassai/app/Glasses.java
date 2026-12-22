package kr.glassai.app;

import android.Manifest;
import android.app.Activity;
import android.companion.virtual.VirtualDevice;
import android.companion.virtual.VirtualDeviceManager;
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

/** 글라스는 'ProjectionDevice'로 시작하는 가상 장치로 폰에 연결된다. */
final class Glasses {
    interface Result {
        /** 성공하면 photo, 실패하면 reason만 채워진다. */
        void done(Uri photo, String reason);
    }

    private static final long LIMIT_MS = 10_000;
    private static final int MAX_PIXELS = 3_200_000;

    final Context context;
    final int deviceId;
    final boolean hasCamera;

    private Glasses(Context context, int deviceId, boolean hasCamera) {
        this.context = context;
        this.deviceId = deviceId;
        this.hasCamera = hasCamera;
    }

    /** 연결된 글라스가 없으면 null. */
    static Glasses find(Context c) {
        if (Build.VERSION.SDK_INT < 35) return null;
        try {
            VirtualDeviceManager m = (VirtualDeviceManager) c.getSystemService("virtualdevice");
            if (m == null) return null;
            for (VirtualDevice d : m.getVirtualDevices()) {
                if (d.getName() == null || !d.getName().startsWith("ProjectionDevice")) continue;
                Context g = (Context) Context.class.getMethod("createDeviceContext", int.class)
                        .invoke(c, d.getDeviceId());
                // 이 확인이 없으면 글라스 대신 폰 카메라로 찍힐 수 있다.
                return new Glasses(g, d.getDeviceId(), d.hasCustomCameraSupport());
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
            // 이 기능이 없는 폰
        }
        return null;
    }

    boolean allowed() {
        return context.checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED;
    }

    /** 글라스 카메라 권한은 폰과 따로 받는다. */
    boolean requestPermission(Activity a, int code) {
        try {
            Activity.class.getMethod("requestPermissions", String[].class, int.class, int.class)
                    .invoke(a, new String[]{Manifest.permission.CAMERA}, code, deviceId);
            return true;
        } catch (ReflectiveOperationException e) {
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
        private final CameraManager cameras =
                (CameraManager) context.getSystemService(Context.CAMERA_SERVICE);
        private final Runnable timeout = () -> finish(null, "10초 안에 사진을 받지 못함");
        private final Runnable look = this::lookForCamera;
        private CameraDevice device;
        private ImageReader reader;
        private boolean over;

        private Shot(Handler handler, Result result) {
            this.handler = handler;
            this.result = result;
        }

        private void start() {
            handler.postDelayed(timeout, LIMIT_MS);
            handler.post(look);
        }

        void cancel() {
            over = true;
            release();
        }

        private void lookForCamera() {
            if (over) return;
            try {
                String[] ids = cameras.getCameraIdList();
                // 글라스를 접거나 벗으면 카메라가 사라지므로 나타날 때까지 본다.
                if (ids.length == 0) {
                    handler.postDelayed(look, 400);
                    return;
                }
                open(ids[0]);
            } catch (Exception e) {
                finish(null, reason(e));
            }
        }

        private void open(String id) throws Exception {
            CameraCharacteristics info = cameras.getCameraCharacteristics(id);
            Size size = pick(info.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP));
            Integer turn = info.get(CameraCharacteristics.SENSOR_ORIENTATION);
            reader = ImageReader.newInstance(size.getWidth(), size.getHeight(), ImageFormat.JPEG, 2);
            reader.setOnImageAvailableListener(r -> {
                Image image = r.acquireLatestImage();
                if (image == null || over) return;
                ByteBuffer b = image.getPlanes()[0].getBuffer();
                byte[] jpeg = new byte[b.remaining()];
                b.get(jpeg);
                image.close();
                try {
                    finish(save(jpeg), null);
                } catch (Exception e) {
                    finish(null, reason(e));
                }
            }, handler);
            cameras.openCamera(id, new CameraDevice.StateCallback() {
                @Override
                public void onOpened(CameraDevice camera) {
                    device = camera;
                    if (over) release();
                    else capture(turn == null ? 0 : turn);
                }

                @Override
                public void onDisconnected(CameraDevice camera) {
                    device = camera;
                    finish(null, "글라스 카메라 연결이 끊김");
                }

                @Override
                public void onError(CameraDevice camera, int error) {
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
                                if (over) return;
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
            if (device != null) device.close();
            if (reader != null) reader.close();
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
        String m = e.getMessage();
        return e.getClass().getSimpleName() + (m == null ? "" : " " + m);
    }

    private Uri save(byte[] jpeg) throws Exception {
        ContentValues v = new ContentValues();
        v.put("_display_name", "GlassAI_" + System.currentTimeMillis() + ".jpg");
        v.put("mime_type", "image/jpeg");
        v.put("relative_path", "Pictures/GlassAI");
        v.put("is_pending", 1);
        android.content.ContentResolver r = context.getContentResolver();
        Uri uri = r.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v);
        if (uri == null) throw new IllegalStateException("사진 저장 공간을 열지 못함");
        try (OutputStream out = r.openOutputStream(uri)) {
            out.write(jpeg);
        }
        ContentValues ready = new ContentValues();
        ready.put("is_pending", 0);
        r.update(uri, ready, null, null);
        return uri;
    }
}
