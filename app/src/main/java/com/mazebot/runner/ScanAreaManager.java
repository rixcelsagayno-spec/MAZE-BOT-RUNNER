package com.mazebot.runner;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Rect;
import android.graphics.RectF;
import android.util.DisplayMetrics;
import android.view.WindowManager;

public final class ScanAreaManager {
    private static final String PREFS = "maze_scan_area";

    private ScanAreaManager() {}

    public static RectF loadNormalized(Context context) {
        SharedPreferences p = context.getSharedPreferences(
                PREFS, Context.MODE_PRIVATE);

        return new RectF(
                p.getFloat("left", 0.10f),
                p.getFloat("top", 0.20f),
                p.getFloat("right", 0.90f),
                p.getFloat("bottom", 0.80f)
        );
    }

    public static void saveNormalized(Context context, RectF area) {
        if (area == null) return;

        float left = clamp(Math.min(area.left, area.right));
        float top = clamp(Math.min(area.top, area.bottom));
        float right = clamp(Math.max(area.left, area.right));
        float bottom = clamp(Math.max(area.top, area.bottom));

        if (right - left < 0.03f || bottom - top < 0.03f) return;

        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit()
                .putFloat("left", left)
                .putFloat("top", top)
                .putFloat("right", right)
                .putFloat("bottom", bottom)
                .apply();
    }

    public static Rect toScreenRect(Context context) {
        DisplayMetrics dm = new DisplayMetrics();

        WindowManager wm = (WindowManager)
                context.getSystemService(Context.WINDOW_SERVICE);

        if (wm == null) return new Rect();

        wm.getDefaultDisplay().getRealMetrics(dm);

        RectF area = loadNormalized(context);

        return new Rect(
                Math.round(area.left * dm.widthPixels),
                Math.round(area.top * dm.heightPixels),
                Math.round(area.right * dm.widthPixels),
                Math.round(area.bottom * dm.heightPixels)
        );
    }

    private static float clamp(float value) {
        return Math.max(0f, Math.min(1f, value));
    }
}
