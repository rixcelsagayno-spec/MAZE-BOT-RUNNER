
package com.mazebot.runner;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Rect;

import java.util.ArrayList;
import java.util.List;

public final class TileColorDatabase extends SQLiteOpenHelper {

    public static final String PENDING = "PENDING";
    public static final String COMPLETED = "COMPLETED";
    public static final String UNKNOWN = "UNKNOWN";

    private static final String DB_NAME = "maze_tile_colors.db";
    private static final int DB_VERSION = 1;
    private static final String TABLE = "tile_color_samples";

    private static final int GRID = 8;
    private static final float HUE_LIMIT = 42f;
    private static final float SV_LIMIT = 0.42f;
    private static final float MIN_SCORE = 0.60f;
    private static final float MIN_GAP = 0.12f;

    public static final class Classification {
        public final String state;
        public final float pendingScore;
        public final float completedScore;
        public final boolean confident;

        Classification(String state, float pendingScore,
                       float completedScore, boolean confident) {
            this.state = state;
            this.pendingScore = pendingScore;
            this.completedScore = completedScore;
            this.confident = confident;
        }
    }

    private static final class Sample {
        final float h, s, v;

        Sample(float h, float s, float v) {
            this.h = h;
            this.s = s;
            this.v = v;
        }
    }

    public TileColorDatabase(Context context) {
        super(context.getApplicationContext(), DB_NAME, null, DB_VERSION);
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE " + TABLE + " ("
                + "id INTEGER PRIMARY KEY AUTOINCREMENT,"
                + "tile_state TEXT NOT NULL,"
                + "red INTEGER NOT NULL,"
                + "green INTEGER NOT NULL,"
                + "blue INTEGER NOT NULL,"
                + "hue REAL NOT NULL,"
                + "saturation REAL NOT NULL,"
                + "brightness REAL NOT NULL,"
                + "created_at INTEGER NOT NULL)");

        db.execSQL("CREATE INDEX idx_tile_state ON "
                + TABLE + "(tile_state)");
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion,
                          int newVersion) {
        // Preserve learned samples during future upgrades.
    }

    // Learn colors from an actual tile screenshot.
    public synchronized int learnTile(
            Bitmap bitmap, Rect tileBounds, String tileState) {

        if (!valid(bitmap, tileBounds) || !validState(tileState)) {
            return 0;
        }

        List<Integer> pixels = samplePixels(bitmap, tileBounds);
        SQLiteDatabase db = getWritableDatabase();

        db.beginTransaction();
        int saved = 0;

        try {
            long now = System.currentTimeMillis();

            for (int pixel : pixels) {
                int r = Color.red(pixel);
                int g = Color.green(pixel);
                int b = Color.blue(pixel);

                float[] hsv = new float[3];
                Color.RGBToHSV(r, g, b, hsv);

                ContentValues values = new ContentValues();
                values.put("tile_state", tileState);
                values.put("red", r);
                values.put("green", g);
                values.put("blue", b);
                values.put("hue", hsv[0]);
                values.put("saturation", hsv[1]);
                values.put("brightness", hsv[2]);
                values.put("created_at", now);

                if (db.insert(TABLE, null, values) != -1) {
                    saved++;
                }
            }

            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }

        return saved;
    }

    // Compare a tile with previously learned pending/completed colors.
    public synchronized Classification classifyTile(
            Bitmap bitmap, Rect tileBounds) {

        if (!valid(bitmap, tileBounds)) {
            return unknown();
        }

        List<Integer> pixels = samplePixels(bitmap, tileBounds);
        List<Sample> pending = loadSamples(PENDING);
        List<Sample> completed = loadSamples(COMPLETED);

        if (pixels.isEmpty() || pending.isEmpty()
                || completed.isEmpty()) {
            return unknown();
        }

        float pendingScore = score(pixels, pending);
        float completedScore = score(pixels, completed);

        float best = Math.max(pendingScore, completedScore);
        float gap = Math.abs(pendingScore - completedScore);

        if (best < MIN_SCORE || gap < MIN_GAP) {
            return new Classification(
                    UNKNOWN, pendingScore, completedScore, false);
        }

        String state = completedScore > pendingScore
                ? COMPLETED : PENDING;

        return new Classification(
                state, pendingScore, completedScore, true);
    }

    public synchronized int getSampleCount(String state) {
        if (!validState(state)) return 0;

        Cursor cursor = getReadableDatabase().rawQuery(
                "SELECT COUNT(*) FROM " + TABLE
                        + " WHERE tile_state=?",
                new String[]{state});

        try {
            return cursor.moveToFirst() ? cursor.getInt(0) : 0;
        } finally {
            cursor.close();
        }
    }

    public synchronized void clearSamples(String state) {
        if (validState(state)) {
            getWritableDatabase().delete(
                    TABLE, "tile_state=?", new String[]{state});
        }
    }

    private List<Sample> loadSamples(String state) {
        List<Sample> result = new ArrayList<>();

        Cursor cursor = getReadableDatabase().query(
                TABLE,
                new String[]{"hue", "saturation", "brightness"},
                "tile_state=?",
                new String[]{state},
                null, null, "id DESC", "500");

        try {
            while (cursor.moveToNext()) {
                result.add(new Sample(
                        cursor.getFloat(0),
                        cursor.getFloat(1),
                        cursor.getFloat(2)));
            }
        } finally {
            cursor.close();
        }

        return result;
    }

    private float score(List<Integer> pixels,
                        List<Sample> prototypes) {
        int matches = 0;

        for (int pixel : pixels) {
            float[] hsv = new float[3];
            Color.colorToHSV(pixel, hsv);

            if (matchesAny(hsv, prototypes)) {
                matches++;
            }
        }

        return pixels.isEmpty()
                ? 0f : (float) matches / pixels.size();
    }

    private boolean matchesAny(float[] hsv,
                               List<Sample> prototypes) {
        for (Sample sample : prototypes) {
            float hue = Math.abs(hsv[0] - sample.h);
            hue = Math.min(hue, 360f - hue);

            float saturation = Math.abs(hsv[1] - sample.s);
            float brightness = Math.abs(hsv[2] - sample.v);

            if (hue <= HUE_LIMIT
                    && saturation <= SV_LIMIT
                    && brightness <= SV_LIMIT) {
                return true;
            }
        }

        return false;
    }

    // Sample an outer ring, avoiding most of the center number.
    private List<Integer> samplePixels(Bitmap bitmap, Rect bounds) {
        List<Integer> pixels = new ArrayList<>();
        Rect safe = new Rect(bounds);

        if (!safe.intersect(0, 0,
                bitmap.getWidth(), bitmap.getHeight())
                || safe.width() < 8 || safe.height() < 8) {
            return pixels;
        }

        for (int row = 0; row < GRID; row++) {
            for (int col = 0; col < GRID; col++) {
                float nx = (col + 0.5f) / GRID;
                float ny = (row + 0.5f) / GRID;

                if (nx > 0.25f && nx < 0.75f
                        && ny > 0.25f && ny < 0.75f) {
                    continue;
                }

                int x = safe.left + Math.min(
                        safe.width() - 1,
                        (int) (nx * safe.width()));

                int y = safe.top + Math.min(
                        safe.height() - 1,
                        (int) (ny * safe.height()));

                pixels.add(bitmap.getPixel(x, y));
            }
        }

        return pixels;
    }

    private boolean valid(Bitmap bitmap, Rect bounds) {
        return bitmap != null && !bitmap.isRecycled()
                && bounds != null && !bounds.isEmpty();
    }

    private boolean validState(String state) {
        return PENDING.equals(state) || COMPLETED.equals(state);
    }

    private Classification unknown() {
        return new Classification(UNKNOWN, 0f, 0f, false);
    }
}
