package com.mazebot.runner;

import android.app.Activity;
import android.content.Intent;
import android.media.projection.MediaProjectionManager;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

public class MainActivity extends Activity {
    private static final int REQUEST_CAPTURE = 4101;
    private MediaProjectionManager projectionManager;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        projectionManager = (MediaProjectionManager)getSystemService(MEDIA_PROJECTION_SERVICE);

        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(32, 48, 32, 32);

        TextView title = new TextView(this);
        title.setText("MAZE BOT RUNNER\nScreen OCR + Auto Tap");
        title.setTextSize(24);
        layout.addView(title);

        TextView note = new TextView(this);
        note.setText("\nSetup required:\n1. Allow display capture.\n2. Enable the accessibility service.\n3. Grant overlay permission.\n\nUse only with games/apps you own or are authorized to automate. Stop immediately if recognition is uncertain.");
        note.setTextSize(16);
        layout.addView(note);

        Button overlay = new Button(this);
        overlay.setText("Grant floating-window permission");
        overlay.setOnClickListener(v -> {
            if (!Settings.canDrawOverlays(this)) {
                Intent i = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:" + getPackageName()));
                startActivity(i);
            }
        });
        layout.addView(overlay);

        Button accessibility = new Button(this);
        accessibility.setText("Open accessibility settings");
        accessibility.setOnClickListener(v -> startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
        layout.addView(accessibility);

        Button capture = new Button(this);
        capture.setText("Grant screen-capture permission");
        capture.setOnClickListener(v -> startActivityForResult(projectionManager.createScreenCaptureIntent(), REQUEST_CAPTURE));
        layout.addView(capture);
        setContentView(layout);
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQUEST_CAPTURE && resultCode == RESULT_OK && data != null) {
            Intent service = new Intent(this, CaptureService.class);
            service.putExtra("resultCode", resultCode);
            service.putExtra("data", data);
            startForegroundService(service);
        }
    }
}
