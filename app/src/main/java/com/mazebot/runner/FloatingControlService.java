
package com.mazebot.runner;

import android.app.Service;
import android.content.Intent;
import android.graphics.PixelFormat;
import android.os.Build;
import android.os.IBinder;
import android.provider.Settings;
import android.net.Uri;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.graphics.Color;

public class FloatingControlService extends Service {

    private WindowManager windowManager;
    private LinearLayout panel;
    private WindowManager.LayoutParams panelParams;
    private SelectionOverlayView selectionView;
    private WindowManager.LayoutParams selectionParams;
    private boolean adjusting = false;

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

    private void showPanel() {
        panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(16, 12, 16, 12);
        panel.setBackgroundColor(Color.rgb(30, 35, 45));

        TextView title = new TextView(this);
        title.setText("MAZE BOT RUNNER");
        title.setTextColor(Color.WHITE);
        title.setTextSize(16);
        panel.addView(title);

        addButton("START BOT", v -> {
            if (adjusting) hideSelection();
            // Bot activation will be connected to BotController.
        });

        addButton("STOP BOT", v -> {
            // Stop command will be connected to BotController.
        });

        addButton("ADJUST AREA", v -> showSelection());

        addButton("MINIMIZE", v -> minimizePanel());

        panelParams = createParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT
        );

        panelParams.gravity = Gravity.TOP | Gravity.START;
        panelParams.x = 30;
        panelParams.y = 120;

        panel.setOnTouchListener(new View.OnTouchListener() {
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
                        return false;

                    case MotionEvent.ACTION_MOVE:
                        panelParams.x = startX
                                + (int) (event.getRawX() - touchX);
                        panelParams.y = startY
                                + (int) (event.getRawY() - touchY);
                        windowManager.updateViewLayout(
                                panel, panelParams);
                        return true;
                }
                return false;
            }
        });

        windowManager.addView(panel, panelParams);
    }

    private void addButton(String label,
                           View.OnClickListener listener) {
        Button button = new Button(this);
        button.setText(label);
        button.setOnClickListener(listener);
        panel.addView(button);
    }

    private void showSelection() {
        if (selectionView != null) return;

        selectionView = new SelectionOverlayView(this);

        selectionParams = createParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT
        );

        selectionParams.gravity = Gravity.TOP | Gravity.START;
        selectionParams.flags =
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN;

        try {
            windowManager.addView(selectionView, selectionParams);
            adjusting = true;
        } catch (Exception e) {
            selectionView = null;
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
        if (panel == null) return;

        panel.removeAllViews();

        Button expand = new Button(this);
        expand.setText("MAZE BOT  +");
        expand.setOnClickListener(v -> {
            panel.removeAllViews();
            showPanelContents();
        });

        panel.addView(expand);
    }

    private void showPanelContents() {
        TextView title = new TextView(this);
        title.setText("MAZE BOT RUNNER");
        title.setTextColor(Color.WHITE);
        panel.addView(title);

        addButton("START BOT", v -> {
            if (adjusting) hideSelection();
            // Bot activation will be connected to BotController.
        });

        addButton("STOP BOT", v -> {
            // Stop command will be connected to BotController.
        });

        addButton("ADJUST AREA", v -> showSelection());

        addButton("MINIMIZE", v -> minimizePanel());
    }

    @Override
    public void onDestroy() {
        hideSelection();

        if (panel != null && windowManager != null) {
            try {
                windowManager.removeView(panel);
            } catch (Exception ignored) {
            }
            panel = null;
        }

        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
