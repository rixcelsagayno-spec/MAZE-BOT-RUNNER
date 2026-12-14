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
        Bitmap frameForBot = null;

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

            // Preserve a full-screen frame for green-state verification.
            // Only make this copy while the bot is running.
            if (BotController.isRunning()) {
                frameForBot = Bitmap.createBitmap(
                        padded,
                        0,
                        0,
                        image.getWidth(),
                        image.getHeight()
                );
            }

            // OCR remains restricted to the selected scan rectangle.
            scanBitmap = Bitmap.createBitmap(
                    padded,
                    scanArea.left,
                    scanArea.top,
                    scanArea.width(),
                    scanArea.height()
            );

            padded.recycle();
            padded = null;

            image.close();
            image = null;

            final Bitmap bitmapForOCR = scanBitmap;
            final Bitmap verificationFrame = frameForBot;

            final int offsetX = scanArea.left;
            final int offsetY = scanArea.top;

            InputImage input = InputImage.fromBitmap(
                    bitmapForOCR,
                    0
            );

            recognizer.process(input)
                    .addOnSuccessListener(result -> {

                        List<BotController.Node> nodes =
                                new ArrayList<>();

                        for (Text.TextBlock block : result.getTextBlocks()) {

                            for (Text.Line line : block.getLines()) {

                                String lineText = line.getText().trim();

                                // Prefer the complete line when it is
                                // one numeric value.
                                if (lineText.matches("\\d+")) {

                                    Rect bounds = line.getBoundingBox();

                                    if (bounds != null) {
                                        addNode(
                                                nodes,
                                                lineText,
                                                bounds,
                                                offsetX,
                                                offsetY
                                        );
                                    }

                                } else {

                                    // Otherwise inspect individual elements.
                                    for (Text.Element element : line.getElements()) {

                                        String valueText =
                                                element.getText().trim();

                                        if (!valueText.matches("\\d+")) {
                                            continue;
                                        }

                                        Rect bounds =
                                                element.getBoundingBox();

                                        if (bounds == null) {
                                            continue;
                                        }

                                        addNode(
                                                nodes,
                                                valueText,
                                                bounds,
                                                offsetX,
                                                offsetY
                                        );
                                    }
                                }
                            }
                        }

                        Collections.sort(
                                nodes,
                                new Comparator<BotController.Node>() {
                                    @Override
                                    public int compare(
                                            BotController.Node a,
                                            BotController.Node b
                                    ) {
                                        return Integer.compare(
                                                a.value,
                                                b.value
                                        );
                                    }
                                }
                        );

                        StringBuilder output = new StringBuilder();

                        for (BotController.Node node : nodes) {
                            output.append(node.value)
                                    .append("@(")
                                    .append(node.centerX)
                                    .append(",")
                                    .append(node.centerY)
                                    .append(") ");
                        }

                        String resultText = output.toString().trim();

                        if (!resultText.equals(lastDetectedResult)) {

                            lastDetectedResult = resultText;

                            if (nodes.isEmpty()) {
                                Log.d(TAG, "NUMBERS: NONE");
                            } else {
                                Log.d(TAG, "NUMBERS: " + resultText);
                            }
                        }

                        // Send the detected nodes and full-screen frame
                        // to the controller while it is active.
                        if (verificationFrame != null
                                && BotController.isRunning()) {

                            BotController.onFrame(
                                    nodes,
                                    verificationFrame
                            );
                        }
                    })
                    .addOnFailureListener(error -> {
                        Log.e(TAG, "OCR FAILED", error);
                    })
                    .addOnCompleteListener(task -> {

                        if (!bitmapForOCR.isRecycled()) {
                            bitmapForOCR.recycle();
                        }

                        if (verificationFrame != null
                                && !verificationFrame.isRecycled()) {
                            verificationFrame.recycle();
                        }

                        processing.set(false);
                    });

            scanBitmap = null;
            frameForBot = null;

        } catch (Exception e) {

            Log.e(TAG, "FRAME PROCESSING ERROR", e);

            if (scanBitmap != null && !scanBitmap.isRecycled()) {
                scanBitmap.recycle();
            }

            if (padded != null && !padded.isRecycled()) {
                padded.recycle();
            }

            if (frameForBot != null && !frameForBot.isRecycled()) {
                frameForBot.recycle();
            }

            processing.set(false);

        } finally {

            if (image != null) {
                image.close();
            }
        }
    }

    private void addNode(
            List<BotController.Node> nodes,
            String valueText,
            Rect ocrBounds,
            int offsetX,
            int offsetY
    ) {

        try {
            int value = Integer.parseInt(valueText);

            // Convert OCR crop coordinates into actual screen coordinates.
            Rect screenBounds = new Rect(ocrBounds);
            screenBounds.offset(offsetX, offsetY);

            int centerX = screenBounds.centerX();
            int centerY = screenBounds.centerY();

            nodes.add(
                    new BotController.Node(
                            value,
                            centerX,
                            centerY,
                            screenBounds
                    )
            );

        } catch (NumberFormatException e) {
            Log.w(TAG, "Invalid number: " + valueText);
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
