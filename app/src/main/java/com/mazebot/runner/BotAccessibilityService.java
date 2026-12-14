
package com.mazebot.runner;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.graphics.Path;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.accessibility.AccessibilityEvent;

public class BotAccessibilityService extends AccessibilityService {

    private static final String TAG = "MazeBotAccessibility";
    private static BotAccessibilityService instance;

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        instance = this;
        Log.i(TAG, "ACCESSIBILITY CONNECTED");
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {}

    @Override
    public void onInterrupt() {
        BotController.onTapGestureResult(
                false, "Accessibility interrupted");
    }

    @Override
    public void onDestroy() {
        if (instance == this) {
            instance = null;
        }
        super.onDestroy();
    }

    public static boolean isConnected() {
        return instance != null;
    }

    public static boolean tap(float x, float y, long durationMs) {

        BotAccessibilityService service = instance;

        if (service == null) {
            Log.e(TAG, "TAP FAILED: SERVICE NOT CONNECTED");
            return false;
        }

        try {
            Path path = new Path();
            path.moveTo(x, y);

            GestureDescription.StrokeDescription stroke =
                    new GestureDescription.StrokeDescription(
                            path, 0, Math.max(50, durationMs));

            GestureDescription gesture =
                    new GestureDescription.Builder()
                            .addStroke(stroke)
                            .build();

            boolean accepted = service.dispatchGesture(
                    gesture,
                    new GestureResultCallback() {

                        @Override
                        public void onCompleted(
                                GestureDescription description) {
                            Log.i(TAG, "GESTURE COMPLETED: "
                                    + x + ", " + y);

                            BotController.onTapGestureResult(
                                    true, "Gesture completed");
                        }

                        @Override
                        public void onCancelled(
                                GestureDescription description) {
                            Log.e(TAG, "GESTURE CANCELLED");

                            BotController.onTapGestureResult(
                                    false, "Gesture cancelled");
                        }
                    },
                    new Handler(Looper.getMainLooper())
            );

            Log.i(TAG, accepted
                    ? "GESTURE DISPATCH ACCEPTED"
                    : "GESTURE DISPATCH REJECTED");

            return accepted;

        } catch (Exception e) {
            Log.e(TAG, "TAP EXCEPTION", e);
            return false;
        }
    }
}
