
package com.mazebot.runner;

import android.app.AlertDialog;
import android.app.Service;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.net.Uri;
import android.os.Build;
import android.os.IBinder;
import android.provider.Settings;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

public class FloatingControlService extends Service {

    private WindowManager windowManager;
    private LinearLayout panel;
    private TextView dragHandle;
    private SelectionOverlayView selectionView;

    private WindowManager.LayoutParams panelParams;
    private WindowManager.LayoutParams selectionParams;

    private boolean adjusting = false;
    private boolean minimized = false;

    @Override
    public void onCreate() {
        super.onCreate();

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M
                && !Settings.canDrawOverlays(this)) {
            Intent intent = new Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:" + getPackageName())
            );
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(intent);
            stopSelf();
            return;
        }

        windowManager = (WindowManager)
                getSystemService(WINDOW_SERVICE);

        createPanel();
        showPanel();
    }

    private WindowManager.LayoutParams createParams(
            int width, int height) {

        int type = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                : WindowManager.LayoutParams.TYPE_PHONE;

        return new WindowManager.LayoutParams(
                width,
                height,
                type,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
        );
    }

    private void createPanel() {
        panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(12, 8, 12, 8);
        panel.setBackgroundColor(Color.rgb(30, 35, 45));

        createExpandedControls();

        panelParams = createParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT
        );

        panelParams.gravity = Gravity.TOP | Gravity.START;
        panelParams.x = 30;
        panelParams.y = 120;
    }

    private void createExpandedControls() {
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(12, 8, 12, 8);
        panel.setBackgroundColor(Color.rgb(30, 35, 45));

        dragHandle = new TextView(this);
        dragHandle.setText("MAZE BOT RUNNER - DRAG HERE");
        dragHandle.setTextColor(Color.WHITE);
        dragHandle.setTextSize(14);
        dragHandle.setPadding(8, 12, 8, 12);

        setupDragging(dragHandle);
        panel.addView(dragHandle);

        addButton("START BOT", v -> {
            if (adjusting) hideSelection();
            // BotController connection comes next.
        });

        addButton("STOP BOT", v -> {
            // BotController stop connection comes next.
        });

        addButton("ADJUST AREA", v -> showSelection());
        addButton("DONE", v -> hideSelection());
        addButton("MINIMIZE", v -> minimizePanel());
        addButton("CLOSE X", v -> confirmClose());
    }

    private void setupDragging(View handle) {
        handle.setOnTouchListener(new View.OnTouchListener() {
            private int startX;
            private int startY;
            private float touchX;
            private float touchY;

            @Override
            public boolean onTouch(View view, MotionEvent event) {
                switch (event.getAction()) {
                    case MotionEvent.ACTION_DOWN:
                        startX = panelParams.x;
                        startY = panelParams.y;
                        touchX = event.getRawX();
                        touchY = event.getRawY();
                        return true;

                    case MotionEvent.ACTION_MOVE:
                        panelParams.x = startX
                                + (int) (event.getRawX() - touchX);
                        panelParams.y = startY
                                + (int) (event.getRawY() - touchY);

                        if (panel.getParent() != null) {
                            windowManager.updateViewLayout(
                                    panel, panelParams
                            );
                        }
                        return true;

                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        return true;
                }
                return false;
            }
        });
    }

    private void addButton(
            String label,
            View.OnClickListener listener) {

        Button button = new Button(this);
        button.setText(label);
        button.setOnClickListener(listener);
        panel.addView(button);
    }

    private void showPanel() {
        if (panel == null || panel.getParent() != null) return;
        windowManager.addView(panel, panelParams);
    }

    private void showSelection() {
        if (selectionView != null) return;

        selectionView = new SelectionOverlayView(this);

        selectionParams = createParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT
        );

        selectionParams.gravity = Gravity.TOP | Gravity.START;

        try {
            windowManager.addView(selectionView, selectionParams);
            adjusting = true;

            if (panel.getParent() != null) {
                windowManager.removeView(panel);
                windowManager.addView(panel, panelParams);
            }

        } catch (Exception e) {
            selectionView = null;
            adjusting = false;
        }
    }

    private void hideSelection() {
        if (selectionView != null) {
            try {
                windowManager.removeView(selectionView);
            } catch (Exception ignored) {
            }

            selectionView = null;
        }

        adjusting = false;
    }

    private void minimizePanel() {
        if (panel == null || minimized) return;

        panel.removeAllViews();
        panel.setOrientation(LinearLayout.HORIZONTAL);
        panel.setPadding(4, 4, 4, 4);
        panel.setBackgroundColor(Color.rgb(30, 35, 45));

        TextView moveIcon = new TextView(this);
        moveIcon.setText("☰");
        moveIcon.setTextColor(Color.WHITE);
        moveIcon.setTextSize(22);
        moveIcon.setGravity(Gravity.CENTER);
        moveIcon.setPadding(14, 10, 14, 10);
        moveIcon.setBackgroundColor(Color.rgb(50, 60, 75));

        setupDragging(moveIcon);
        panel.addView(moveIcon);

        Button expand = new Button(this);
        expand.setText("MAZE BOT +");
        expand.setOnClickListener(v -> expandPanel());
        panel.addView(expand);

        Button close = new Button(this);
        close.setText("CLOSE X");
        close.setOnClickListener(v -> confirmClose());
        panel.addView(close);

        minimized = true;

        if (panel.getParent() != null) {
            windowManager.updateViewLayout(panel, panelParams);
        }
    }

    private void expandPanel() {
        if (panel == null || !minimized) return;

        panel.removeAllViews();
        createExpandedControls();

        minimized = false;

        if (panel.getParent() != null) {
            windowManager.updateViewLayout(panel, panelParams);
        }
    }

    private void confirmClose() {
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("MAZE BOT RUNNER")
                .setMessage(
                        "Are you sure you want to close the floating controls?"
                )
                .setNegativeButton("CANCEL", (d, which) -> d.dismiss())
                .setPositiveButton("YES, CLOSE", (d, which) -> stopSelf())
                .setCancelable(true)
                .create();

        if (dialog.getWindow() != null) {
            int type = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                    ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                    : WindowManager.LayoutParams.TYPE_PHONE;

            dialog.getWindow().setType(type);
        }

        dialog.show();
    }

    @Override
    public void onDestroy() {
        hideSelection();

        if (panel != null && panel.getParent() != null) {
            try {
                windowManager.removeView(panel);
            } catch (Exception ignored) {
            }
        }

        panel = null;
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
