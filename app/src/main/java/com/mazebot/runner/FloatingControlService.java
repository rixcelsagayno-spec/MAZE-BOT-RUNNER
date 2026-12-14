
private void minimizePanel() {
    if (panel == null || minimized) return;

    panel.removeAllViews();
    panel.setOrientation(LinearLayout.HORIZONTAL);

    TextView move = new TextView(this);
    move.setText("☰");
    move.setTextColor(Color.WHITE);
    move.setTextSize(20);
    move.setGravity(Gravity.CENTER);
    move.setPadding(16, 12, 16, 12);
    move.setBackgroundColor(Color.rgb(50, 60, 75));

    move.setOnTouchListener(new View.OnTouchListener() {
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
                                panel, panelParams);
                    }
                    return true;
            }
            return true;
        }
    });

    panel.addView(move);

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

