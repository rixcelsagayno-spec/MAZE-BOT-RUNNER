
package com.mazebot.runner;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.hardware.display.*;
import android.media.*;
import android.media.projection.*;
import android.os.*;
import android.util.DisplayMetrics;

import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;

import java.nio.ByteBuffer;
import java.util.concurrent.atomic.AtomicBoolean;

public class CaptureService extends Service {
    private MediaProjection projection;
    private ImageReader reader;
    private VirtualDisplay display;
    private TextRecognizer recognizer;
    private final AtomicBoolean processing = new AtomicBoolean(false);
    private Handler handler;

    @Override
    public void onCreate() {
        super.onCreate();
        handler = new Handler(Looper.getMainLooper());
        recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);

        NotificationChannel channel = new NotificationChannel(
                "maze_capture",
                "Maze Bot screen capture",
                NotificationManager.IMPORTANCE_LOW
        );
        getSystemService(NotificationManager.class).createNotificationChannel(channel);

        Notification n = new Notification.Builder(this, "maze_capture")
                .setContentTitle("MAZE BOT RUNNER")
                .setContentText("Screen capture session active")
                .setSmallIcon(android.R.drawable.ic_menu_view)
                .build();

        startForeground(7, n);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent == null) {
            stopSelf();
            return START_NOT_STICKY;
        }

        int resultCode = intent.getIntExtra("resultCode", Activity.RESULT_CANCELED);
        Intent data = intent.getParcelableExtra("data");

        if (data == null || resultCode != Activity.RESULT_OK) {
            stopSelf();
            return START_NOT_STICKY;
        }

        projection = ((MediaProjectionManager) getSystemService(MEDIA_PROJECTION_SERVICE))
                .getMediaProjection(resultCode, data);

        projection.registerCallback(new MediaProjection.Callback() {
            @Override
            public void onStop() {
                stopCapture();
                stopSelf();
            }
        }, handler);

        DisplayMetrics dm = getResources().getDisplayMetrics();
        int width = dm.widthPixels;
        int height = dm.heightPixels;
        int density = dm.densityDpi;

        reader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2);
        reader.setOnImageAvailableListener(r -> processLatestFrame(), handler);

        display = projection.createVirtualDisplay(
                "MazeBotCapture",
                width,
                height,
                density,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                reader.getSurface(),
                null,
                handler
        );

        return START_NOT_STICKY;
    }

    private void processLatestFrame() {
        if (!processing.compareAndSet(false, true)) return;

        Image image = reader.acquireLatestImage();

        if (image == null) {
            processing.set(false);
            return;
        }

        try {
            Image.Plane plane = image.getPlanes()[0];
            ByteBuffer buffer = plane.getBuffer();

            int pixelStride = plane.getPixelStride();
            int rowStride = plane.getRowStride();
            int rowPadding = rowStride - pixelStride * image.getWidth();

            Bitmap padded = Bitmap.createBitmap(
                    image.getWidth() + rowPadding / pixelStride,
                    image.getHeight(),
                    Bitmap.Config.ARGB_8888
            );

            padded.copyPixelsFromBuffer(buffer);

            Bitmap frame = Bitmap.createBitmap(
                    padded, 0, 0, image.getWidth(), image.getHeight()
            );

            padded.recycle();

            InputImage input = InputImage.fromBitmap(frame, 0);

            recognizer.process(input)
                    .addOnSuccessListener(result -> {
                        android.util.Log.d(
                                "MazeBotOCR",
                                "Recognized blocks: " + result.getTextBlocks().size()
                        );
                    })
                    .addOnCompleteListener(task -> {
                        frame.recycle();
                        processing.set(false);
                    });

        } catch (Exception e) {
            android.util.Log.e("MazeBotOCR", "Frame processing failed", e);
            processing.set(false);
        } finally {
            image.close();
        }
    }

    private void stopCapture() {
        if (display != null) {
            display.release();
            display = null;
        }

        if (reader != null) {
            reader.close();
            reader = null;
        }

        if (projection != null) {
            projection.stop();
            projection = null;
        }
    }

    @Override
    public void onDestroy() {
        stopCapture();
        if (recognizer != null) recognizer.close();
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
