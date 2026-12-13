package com.mazebot.runner;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;

public class SelectionOverlayView extends View {

    private static final int NONE = 0;
    private static final int MOVE = 1;
    private static final int LEFT = 2;
    private static final int TOP = 3;
    private static final int RIGHT = 4;
    private static final int BOTTOM = 5;
    private static final int TOP_LEFT = 6;
    private static final int TOP_RIGHT = 7;
    private static final int BOTTOM_LEFT = 8;
    private static final int BOTTOM_RIGHT = 9;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF selection = new RectF();

    private int activeHandle = NONE;
    private float lastX;
    private float lastY;

    private float handleRadius;
    private float minimumSize;

    private OnAreaChangedListener listener;

    public interface OnAreaChangedListener {
        void onAreaChanged(RectF normalizedArea);
    }

    public SelectionOverlayView(Context context) {
        super(context);

        float density = getResources().getDisplayMetrics().density;

        handleRadius = 12f * density;
        minimumSize = 40f * density;

        setLayerType(View.LAYER_TYPE_SOFTWARE, null);

        RectF saved = ScanAreaManager.loadNormalized(context);

        selection.set(
                saved.left,
                saved.top,
                saved.right,
                saved.bottom
        );
    }

    public void setOnAreaChangedListener(OnAreaChangedListener listener) {
        this.listener = listener;
    }

    public RectF getSelection() {
        return new RectF(selection);
    }

    public void setSelection(RectF normalizedArea) {
        if (normalizedArea == null) return;

        selection.set(
                clamp(normalizedArea.left, 0f, 1f),
                clamp(normalizedArea.top, 0f, 1f),
                clamp(normalizedArea.right, 0f, 1f),
                clamp(normalizedArea.bottom, 0f, 1f)
        );

        invalidate();
    }

    private float screenX(float normalized) {
        return normalized * getWidth();
    }

    private float screenY(float normalized) {
        return normalized * getHeight();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);

        if (getWidth() == 0 || getHeight() == 0) return;

        float left = screenX(selection.left);
        float top = screenY(selection.top);
        float right = screenX(selection.right);
        float bottom = screenY(selection.bottom);

        paint.setColor(0x99000000);
        paint.setStyle(Paint.Style.FILL);

        canvas.drawRect(0, 0, getWidth(), top, paint);
        canvas.drawRect(0, bottom, getWidth(), getHeight(), paint);
        canvas.drawRect(0, top, left, bottom, paint);
        canvas.drawRect(right, top, getWidth(), bottom, paint);

        paint.setColor(Color.WHITE);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(2f);

        canvas.drawRect(left, top, right, bottom, paint);

        paint.setColor(Color.GREEN);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(4f);

        canvas.drawRect(left, top, right, bottom, paint);

        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.WHITE);

        drawHandle(canvas, left, top);
        drawHandle(canvas, right, top);
        drawHandle(canvas, left, bottom);
        drawHandle(canvas, right, bottom);

        drawHandle(canvas, (left + right) / 2f, top);
        drawHandle(canvas, (left + right) / 2f, bottom);
        drawHandle(canvas, left, (top + bottom) / 2f);
        drawHandle(canvas, right, (top + bottom) / 2f);
    }

    private void drawHandle(Canvas canvas, float x, float y) {
        canvas.drawCircle(x, y, handleRadius, paint);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {

        float x = event.getX();
        float y = event.getY();

        switch (event.getAction()) {

            case MotionEvent.ACTION_DOWN:
                lastX = x;
                lastY = y;
                activeHandle = findHandle(x, y);
                return true;

            case MotionEvent.ACTION_MOVE:

                float dx = x - lastX;
                float dy = y - lastY;

                updateSelection(dx, dy);

                lastX = x;
                lastY = y;

                invalidate();
                notifyAreaChanged();

                return true;

            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:

                activeHandle = NONE;
                saveSelection();
                performClick();

                return true;
        }

        return true;
    }

    private int findHandle(float x, float y) {

        float left = screenX(selection.left);
        float top = screenY(selection.top);
        float right = screenX(selection.right);
        float bottom = screenY(selection.bottom);

        float middleX = (left + right) / 2f;
        float middleY = (top + bottom) / 2f;

        float hit = handleRadius * 2f;

        if (near(x, y, left, top, hit)) return TOP_LEFT;
        if (near(x, y, right, top, hit)) return TOP_RIGHT;
        if (near(x, y, left, bottom, hit)) return BOTTOM_LEFT;
        if (near(x, y, right, bottom, hit)) return BOTTOM_RIGHT;

        if (near(x, y, middleX, top, hit)) return TOP;
        if (near(x, y, middleX, bottom, hit)) return BOTTOM;
        if (near(x, y, left, middleY, hit)) return LEFT;
        if (near(x, y, right, middleY, hit)) return RIGHT;

        if (selection.contains(
                x / getWidth(),
                y / getHeight())) {
            return MOVE;
        }

        return NONE;
    }

    private boolean near(
            float x, float y,
            float targetX, float targetY,
            float distance) {

        return Math.abs(x - targetX) <= distance
                && Math.abs(y - targetY) <= distance;
    }

    private void updateSelection(float dx, float dy) {

        float width = getWidth();
        float height = getHeight();

        if (width <= 0 || height <= 0) return;

        float nx = dx / width;
        float ny = dy / height;

        float minX = minimumSize / width;
        float minY = minimumSize / height;

        switch (activeHandle) {

            case MOVE:
                moveSelection(nx, ny);
                break;

            case LEFT:
                selection.left = clamp(
                        selection.left + nx,
                        0f,
                        selection.right - minX
                );
                break;

            case RIGHT:
                selection.right = clamp(
                        selection.right + nx,
                        selection.left + minX,
                        1f
                );
                break;

            case TOP:
                selection.top = clamp(
                        selection.top + ny,
                        0f,
                        selection.bottom - minY
                );
                break;

            case BOTTOM:
                selection.bottom = clamp(
                        selection.bottom + ny,
                        selection.top + minY,
                        1f
                );
                break;

            case TOP_LEFT:
                resizeLeft(nx, minX);
                resizeTop(ny, minY);
                break;

            case TOP_RIGHT:
                resizeRight(nx, minX);
                resizeTop(ny, minY);
                break;

            case BOTTOM_LEFT:
                resizeLeft(nx, minX);
                resizeBottom(ny, minY);
                break;

            case BOTTOM_RIGHT:
                resizeRight(nx, minX);
                resizeBottom(ny, minY);
                break;
        }
    }

    private void moveSelection(float dx, float dy) {

        float width = selection.width();
        float height = selection.height();

        float left = clamp(
                selection.left + dx,
                0f,
                1f - width
        );

        float top = clamp(
                selection.top + dy,
                0f,
                1f - height
        );

        selection.set(
                left,
                top,
                left + width,
                top + height
        );
    }

    private void resizeLeft(float dx, float minimum) {
        selection.left = clamp(
                selection.left + dx,
                0f,
                selection.right - minimum
        );
    }

    private void resizeRight(float dx, float minimum) {
        selection.right = clamp(
                selection.right + dx,
                selection.left + minimum,
                1f
        );
    }

    private void resizeTop(float dy, float minimum) {
        selection.top = clamp(
                selection.top + dy,
                0f,
                selection.bottom - minimum
        );
    }

    private void resizeBottom(float dy, float minimum) {
        selection.bottom = clamp(
                selection.bottom + dy,
                selection.top + minimum,
                1f
        );
    }

    private float clamp(float value, float min, float max) {
        return Math.max(min, Math.min(max, value));
    }

    private void saveSelection() {
        ScanAreaManager.saveNormalized(getContext(), selection);
    }

    private void notifyAreaChanged() {
        if (listener != null) {
            listener.onAreaChanged(new RectF(selection));
        }
    }

    @Override
    public boolean performClick() {
        super.performClick();
        return true;
    }
}
