
package com.mazebot.runner;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.hardware.display.*;
import android.media.*;
import android.media.projection.*;
import android.os.*;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.WindowManager;

import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.Text;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

public class CaptureService extends Service {

    private static final String TAG = "MazeBotOCR";
    private static final long OCR_INTERVAL_MS = 100;

    private MediaProjection projection;
    private ImageReader reader;
    private VirtualDisplay display;
    private TextRecognizer recognizer;

    private final AtomicBoolean processing = new AtomicBoolean(false);

    private Handler handler;
    private long lastFrameTime = 0;
    private String lastDetectedResult = "";

    private static class DetectedNumber {
        int value;
        int centerX;
        int centerY;

        DetectedNumber(int value, int centerX, int centerY) {
            this.value = value;
            this.centerX = centerX;
            this.centerY = centerY;
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();

        handler = new Handler(Looper.getMainLooper());

        recognizer = TextRecognition.getClient(
                TextRecognizerOptions.DEFAULT_OPTIONS
        );

        NotificationChannel channel = new NotificationChannel(
                "maze_capture",
                "Maze Bot screen capture",
                NotificationManager.IMPORTANCE_LOW
        );

        getSystemService(NotificationManager.class)
                .createNotificationChannel(channel);

        Notification notification = new Notification.Builder(
                this,
                "maze_capture"
        )
                .setContentTitle("MAZE BOT RUNNER")
                .setContentText("Fast OCR engine active")
                .setSmallIcon(android.R.drawable.ic_menu_view)
                .build();

        startForeground(7, notification);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {

        if (intent == null) {
            stopSelf();
            return START_NOT_STICKY;
        }

        int resultCode = intent.getIntExtra(
                "resultCode",
                Activity.RESULT_CANCELED
        );

        Intent data = intent.getParcelableExtra("data");

        if (data == null || resultCode != Activity.RESULT_OK) {
            stopSelf();
            return START_NOT_STICKY;
        }

        projection = ((MediaProjectionManager)
                getSystemService(MEDIA_PROJECTION_SERVICE))
                .getMediaProjection(resultCode, data);

        if (projection == null) {
            stopSelf();
            return START_NOT_STICKY;
        }

        projection.registerCallback(new MediaProjection.Callback() {
            @Override
            public void onStop() {
                stopCapture();
                stopSelf();
            }
        }, handler);

        DisplayMetrics dm = new DisplayMetrics();

        WindowManager wm = (WindowManager)
                getSystemService(Context.WINDOW_SERVICE);

        if (wm == null) {
            stopSelf();
            return START_NOT_STICKY;
        }

        wm.getDefaultDisplay().getRealMetrics(dm);

        int width = dm.widthPixels;
        int height = dm.heightPixels;
        int density = dm.densityDpi;

        reader = ImageReader.newInstance(
                width,
                height,
                PixelFormat.RGBA_8888,
                2
        );

        reader.setOnImageAvailableListener(
                r -> processLatestFrame(),
                handler
        );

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

        Log.d(TAG, "FAST OCR READY: " + width + "x" + height);

        return START_NOT_STICKY;
    }

    private void processLatestFrame() {

        long now = SystemClock.elapsedRealtime();

        // Limit OCR frequency to avoid unnecessary repeated work.
        if (now - lastFrameTime < OCR_INTERVAL_MS) {
            return;
        }

        if (!processing.compareAndSet(false, true)) {
            return;
        }

        lastFrameTime = now;

        if (reader == null) {
            processing.set(false);
            return;
        }

        Image image = null;
        Bitmap padded = null;
        Bitmap scanBitmap = null;

        try {
            image = reader.acquireLatestImage();

            if (image == null) {
                processing.set(false);
                return;
            }

            Image.Plane plane = image.getPlanes()[0];
            ByteBuffer buffer = plane.getBuffer();

            int pixelStride = plane.getPixelStride();
            int rowStride = plane.getRowStride();

            int rowPadding =
                    rowStride - pixelStride * image.getWidth();

            padded = Bitmap.createBitmap(
                    image.getWidth() + rowPadding / pixelStride,
                    image.getHeight(),
                    Bitmap.Config.ARGB_8888
            );

            padded.copyPixelsFromBuffer(buffer);

            Rect scanArea = ScanAreaManager.toScreenRect(this);

            scanArea.intersect(
                    0,
                    0,
                    image.getWidth(),
                    image.getHeight()
            );

            if (scanArea.width() <= 0 || scanArea.height() <= 0) {
                Log.w(TAG, "Invalid scan area.");
                padded.recycle();
                padded = null;
                processing.set(false);
                return;
            }

            // OCR only the selected scan rectangle.
            scanBitmap = Bitmap.createBitmap(
                    padded,
                    scanArea.left,
                    scanArea.top,
                    scanArea.width(),
                    scanArea.height()
            );

            if (scanBitmap != padded) {
                padded.recycle();
            }

            padded = null;

            image.close();
            image = null;

            final Bitmap bitmapForOCR = scanBitmap;
            final int offsetX = scanArea.left;
            final int offsetY = scanArea.top;

            InputImage input = InputImage.fromBitmap(
                    bitmapForOCR,
                    0
            );

            recognizer.process(input)
                    .addOnSuccessListener(result -> {

                        List<DetectedNumber> numbers =
                                new ArrayList<>();

                        for (Text.TextBlock block : result.getTextBlocks()) {

                            for (Text.Line line : block.getLines()) {

                                for (Text.Element element : line.getElements()) {

                                    String valueText =
                                            element.getText().trim();

                                    if (!valueText.matches("\\d+")) {
                                        continue;
                                    }

                                    try {
                                        int value = Integer.parseInt(valueText);

                                        Rect bounds = element.getBoundingBox();

                                        if (bounds == null) {
                                            continue;
                                        }

                                        int centerX = offsetX +
                                                bounds.centerX();

                                        int centerY = offsetY +
                                                bounds.centerY();

                                        numbers.add(
                                                new DetectedNumber(
                                                        value,
                                                        centerX,
                                                        centerY
                                                )
                                        );

                                    } catch (NumberFormatException e) {
                                        Log.w(TAG, "Invalid number: " + valueText);
                                    }
                                }
                            }
                        }

                        Collections.sort(
                                numbers,
                                new Comparator<DetectedNumber>() {
                                    @Override
                                    public int compare(
                                            DetectedNumber a,
                                            DetectedNumber b
                                    ) {
                                        return Integer.compare(
                                                a.value,
                                                b.value
                                        );
                                    }
                                }
                        );

                        StringBuilder output = new StringBuilder();

                        for (DetectedNumber number : numbers) {
                            output.append(number.value)
                                    .append("@(")
                                    .append(number.centerX)
                                    .append(",")
                                    .append(number.centerY)
                                    .append(") ");
                        }

                        String resultText = output.toString().trim();

                        // Log only when the detected result changes.
                        if (!resultText.equals(lastDetectedResult)) {

                            lastDetectedResult = resultText;

                            if (numbers.isEmpty()) {
                                Log.d(TAG, "NUMBERS: NONE");
                            } else {
                                Log.d(TAG, "NUMBERS: " + resultText);
                            }
                        }
                    })
                    .addOnFailureListener(error -> {
                        Log.e(TAG, "OCR FAILED", error);
                    })
                    .addOnCompleteListener(task -> {

                        if (!bitmapForOCR.isRecycled()) {
                            bitmapForOCR.recycle();
                        }

                        processing.set(false);
                    });

            scanBitmap = null;

        } catch (Exception e) {

            Log.e(TAG, "FRAME PROCESSING ERROR", e);

            if (scanBitmap != null && !scanBitmap.isRecycled()) {
                scanBitmap.recycle();
            }

            if (padded != null && !padded.isRecycled()) {
                padded.recycle();
            }

            processing.set(false);

        } finally {

            if (image != null) {
                image.close();
            }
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

        if (recognizer != null) {
            recognizer.close();
            recognizer = null;
        }

        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
