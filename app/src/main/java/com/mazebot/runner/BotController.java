package com.mazebot.runner;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Rect;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class BotController {

    private static final String TAG = "MazeBotController";
    private static final Handler MAIN =
            new Handler(Looper.getMainLooper());

    private static final long TAP_DURATION_MS = 60;
    private static final int MAX_VERIFY_ATTEMPTS = 3;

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
        WAITING_FOR_GREEN,
        FINISHED,
        ERROR
    }

    private static final Set<String> completed = new HashSet<>();

    private static State state = State.STOPPED;
    private static Node target;
    private static int verifyAttempts = 0;
    private static long lastTapTime = 0;

    private BotController() {}

    public static synchronized void start() {
        completed.clear();
        target = null;
        verifyAttempts = 0;
        lastTapTime = 0;
        state = State.SCANNING;

        Log.d(TAG, "BOT STARTED - waiting for OCR");
    }

    public static synchronized void stop() {
        state = State.STOPPED;
        target = null;
        completed.clear();

        Log.d(TAG, "BOT STOPPED");
    }

    public static synchronized boolean isRunning() {
        return state == State.SCANNING
                || state == State.WAITING_FOR_GREEN;
    }

    public static synchronized void onFrame(
            List<Node> detected,
            Bitmap frame) {

        if (!isRunning() || frame == null || frame.isRecycled()) {
            return;
        }

        if (state == State.WAITING_FOR_GREEN) {
            verifyCurrentTarget(frame);
            return;
        }

        if (detected == null || detected.isEmpty()) {
            Log.d(TAG, "Waiting for readable numbers");
            return;
        }

        List<Node> sorted = new ArrayList<>(detected);

        Collections.sort(sorted, new Comparator<Node>() {
            @Override
            public int compare(Node a, Node b) {
                return Integer.compare(a.value, b.value);
            }
        });

        for (Node node : sorted) {
            if (completed.contains(key(node))) {
                continue;
            }

            target = node;
            requestTap(node);
            return;
        }

        state = State.FINISHED;
        Log.d(TAG, "ALL DETECTED NODES COMPLETED");
    }

    private static void requestTap(Node node) {
        long now = System.currentTimeMillis();

        if (now - lastTapTime < 150) {
            return;
        }

        lastTapTime = now;
        verifyAttempts = 0;

        boolean accepted = BotAccessibilityService.tap(
                node.centerX,
                node.centerY,
                TAP_DURATION_MS
        );

        if (!accepted) {
            state = State.ERROR;
            Log.e(TAG, "TAP NOT ACCEPTED - check Accessibility Service");
            return;
        }

        state = State.WAITING_FOR_GREEN;

        Log.d(TAG, "TAP REQUESTED: " + node.value);
    }

    private static void verifyCurrentTarget(Bitmap frame) {
        if (target == null) {
            state = State.SCANNING;
            return;
        }

        if (isGreen(frame, target.bounds)) {
            completed.add(key(target));

            Log.d(TAG, "GREEN VERIFIED: " + target.value);

            target = null;
            verifyAttempts = 0;
            state = State.SCANNING;
            return;
        }

        verifyAttempts++;

        if (verifyAttempts >= MAX_VERIFY_ATTEMPTS) {
            state = State.ERROR;
            Log.e(TAG, "STOPPED: GREEN STATE NOT VERIFIED");
            return;
        }

        Log.d(TAG, "Waiting for green verification: "
                + verifyAttempts);
    }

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

        sample.intersect(0, 0, bitmap.getWidth(), bitmap.getHeight());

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

    private static String key(Node node) {
        return node.value + ":" + node.centerX + ":" + node.centerY;
    }
}
