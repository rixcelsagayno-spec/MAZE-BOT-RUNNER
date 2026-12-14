
package com.mazebot.runner;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Rect;
import android.util.Log;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class BotController {

    private static final String TAG = "MazeBotController";

    private static final long TAP_DURATION_MS = 60;
    private static final long TAP_INTERVAL_MS = 150;
    private static final int MAX_VERIFY_ATTEMPTS = 5;

    // Require repeated identical OCR board scans before accepting a board.
    private static final int REQUIRED_STABLE_SCANS = 3;

    // A changed board resets stability tracking.
    private static final int MAX_EMPTY_SCANS = 5;

    public static final class Node {
        public final int value;
        public final int centerX;
        public final int centerY;
        public final Rect bounds;

        public Node(int value, int centerX, int centerY, Rect bounds) {
            this.value = value;
            this.centerX = centerX;
            this.centerY = centerY;
            this.bounds = new Rect(bounds);
        }
    }

    private enum State {
        STOPPED,
        SCANNING,
        WAITING_FOR_GESTURE,
        WAITING_FOR_GREEN,
        FINISHED,
        ERROR
    }

    private static final Set<String> completed = new HashSet<>();

    private static State state = State.STOPPED;
    private static Node target;

    private static int verifyAttempts = 0;
    private static int stableScans = 0;
    private static int emptyScans = 0;

    private static long lastTapTime = 0;

    private static String lastBoardSignature = "";
    private static String errorMessage = "";

    private BotController() {}

    public static synchronized void start() {
        completed.clear();

        target = null;
        verifyAttempts = 0;
        stableScans = 0;
        emptyScans = 0;

        lastTapTime = 0;
        lastBoardSignature = "";
        errorMessage = "";

        state = State.SCANNING;

        Log.i(TAG, "BOT STARTED - waiting for stable OCR board");
    }

    public static synchronized void stop() {
        state = State.STOPPED;

        target = null;
        completed.clear();

        stableScans = 0;
        emptyScans = 0;

        Log.i(TAG, "BOT STOPPED");
    }

    public static synchronized boolean isRunning() {
        return state == State.SCANNING
                || state == State.WAITING_FOR_GESTURE
                || state == State.WAITING_FOR_GREEN;
    }

    public static synchronized String getStatus() {
        switch (state) {
            case STOPPED:
                return "STOPPED";

            case SCANNING:
                return "SCANNING";

            case WAITING_FOR_GESTURE:
                return "TAPPING";

            case WAITING_FOR_GREEN:
                return "VERIFYING";

            case FINISHED:
                return "FINISHED";

            case ERROR:
                return "ERROR: " + errorMessage;

            default:
                return "UNKNOWN";
        }
    }

    public static synchronized int getCompletedCount() {
        return completed.size();
    }

    public static synchronized String getErrorMessage() {
        return errorMessage;
    }

    public static synchronized void onTapGestureResult(
            boolean success,
            String message) {

        if (state != State.WAITING_FOR_GESTURE) {
            Log.w(TAG, "Ignoring gesture result: " + message);
            return;
        }

        if (success) {
            state = State.WAITING_FOR_GREEN;
            verifyAttempts = 0;

            Log.i(TAG, "TAP COMPLETED: "
                    + (target != null ? target.value : "unknown"));

        } else {
            setError("TAP GESTURE FAILED: " + message);
        }
    }

    public static synchronized void onFrame(
            List<Node> detected,
            Bitmap frame) {

        if (!isRunning() || frame == null || frame.isRecycled()) {
            return;
        }

        if (state == State.WAITING_FOR_GESTURE) {
            return;
        }

        if (state == State.WAITING_FOR_GREEN) {
            verifyCurrentTarget(frame);
            return;
        }

        if (detected == null || detected.isEmpty()) {
            emptyScans++;

            Log.d(TAG, "Waiting for readable board: "
                    + emptyScans + "/" + MAX_EMPTY_SCANS);

            if (emptyScans >= MAX_EMPTY_SCANS) {
                stableScans = 0;
                lastBoardSignature = "";
            }

            return;
        }

        emptyScans = 0;

        List<Node> sorted = new ArrayList<>(detected);

        Collections.sort(sorted, new Comparator<Node>() {
            @Override
            public int compare(Node a, Node b) {
                return Integer.compare(a.value, b.value);
            }
        });

        String signature = createBoardSignature(sorted);

        if (signature.equals(lastBoardSignature)) {
            stableScans++;
        } else {
            lastBoardSignature = signature;
            stableScans = 1;
        }

        Log.d(TAG, "BOARD STABILITY: "
                + stableScans + "/" + REQUIRED_STABLE_SCANS);

        if (stableScans < REQUIRED_STABLE_SCANS) {
            return;
        }

        for (Node node : sorted) {
            if (completed.contains(key(node))) {
                continue;
            }

            target = node;
            requestTap(node);
            return;
        }

        // OCR alone cannot prove that the entire game board was scanned.
        // Never declare FINISHED based only on the current OCR result.
        Log.w(TAG,
                "NO UNCOMPLETED OCR NODES FOUND. "
                + "Full-board completion has not been verified.");
    }

    private static String createBoardSignature(List<Node> nodes) {
        StringBuilder result = new StringBuilder();

        for (Node node : nodes) {
            result.append(node.value)
                    .append("@")
                    .append(node.centerX)
                    .append(",")
                    .append(node.centerY)
                    .append("|");
        }

        return result.toString();
    }

    private static void requestTap(Node node) {

        long now = System.currentTimeMillis();

        if (now - lastTapTime < TAP_INTERVAL_MS) {
            return;
        }

        if (!BotAccessibilityService.isConnected()) {
            setError("ACCESSIBILITY SERVICE NOT CONNECTED");
            return;
        }

        lastTapTime = now;
        verifyAttempts = 0;

        state = State.WAITING_FOR_GESTURE;

        Log.i(TAG, "REQUESTING TAP: " + node.value
                + " at " + node.centerX + ", " + node.centerY);

        boolean accepted = BotAccessibilityService.tap(
                node.centerX,
                node.centerY,
                TAP_DURATION_MS
        );

        if (!accepted && state == State.WAITING_FOR_GESTURE) {
            setError("TAP DISPATCH REJECTED");
        }
    }

    private static void verifyCurrentTarget(Bitmap frame) {

        if (target == null) {
            state = State.SCANNING;
            return;
        }

        if (isGreen(frame, target.bounds)) {

            completed.add(key(target));

            Log.i(TAG, "GREEN VERIFIED: " + target.value);

            target = null;
            verifyAttempts = 0;
            stableScans = 0;
            lastBoardSignature = "";

            state = State.SCANNING;
            return;
        }

        verifyAttempts++;

        Log.d(TAG, "GREEN VERIFICATION ATTEMPT "
                + verifyAttempts + "/" + MAX_VERIFY_ATTEMPTS);

        if (verifyAttempts >= MAX_VERIFY_ATTEMPTS) {
            setError("GREEN STATE NOT VERIFIED FOR NODE "
                    + target.value);
        }
    }

    /*
     * This is a temporary color heuristic using the OCR number area.
     * It is NOT full-tile color classification.
     */
    private static boolean isGreen(Bitmap bitmap, Rect textBounds) {

        if (bitmap == null || bitmap.isRecycled()
                || textBounds == null) {
            return false;
        }

        int expandX = Math.max(12, textBounds.width() * 2);
        int expandY = Math.max(12, textBounds.height() * 2);

        Rect sample = new Rect(
                textBounds.left - expandX,
                textBounds.top - expandY,
                textBounds.right + expandX,
                textBounds.bottom + expandY
        );

        sample.intersect(
                0,
                0,
                bitmap.getWidth(),
                bitmap.getHeight()
        );

        if (sample.isEmpty()) {
            return false;
        }

        int greenPixels = 0;
        int validPixels = 0;

        int stepX = Math.max(1, sample.width() / 12);
        int stepY = Math.max(1, sample.height() / 12);

        for (int y = sample.top; y < sample.bottom; y += stepY) {
            for (int x = sample.left; x < sample.right; x += stepX) {

                int pixel = bitmap.getPixel(x, y);

                int red = Color.red(pixel);
                int green = Color.green(pixel);
                int blue = Color.blue(pixel);

                validPixels++;

                if (green > red * 1.25
                        && green > blue * 1.15
                        && green > 55) {
                    greenPixels++;
                }
            }
        }

        if (validPixels == 0) {
            return false;
        }

        return greenPixels >= Math.max(3, validPixels / 5);
    }

    /*
     * Stable key based on the node value and OCR position.
     * A future full-tile detector should replace this with
     * a normalized tile-grid position.
     */
    private static String key(Node node) {
        return node.value + ":" + node.centerX + ":" + node.centerY;
    }

    private static void setError(String message) {
        state = State.ERROR;
        errorMessage = message;
        Log.e(TAG, "BOT ERROR: " + message);
    }
}
