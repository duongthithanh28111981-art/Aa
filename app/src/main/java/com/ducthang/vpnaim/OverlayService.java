package com.ducthang.vpnaim;

import android.app.Service;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.os.IBinder;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;

public class OverlayService extends Service {
    private WindowManager windowManager;
    private View overlayView;
    private LinearLayout contentLayout;

    @Override
    public void onCreate() {
        super.onCreate();
        windowManager = (WindowManager) getSystemService(WINDOW_SERVICE);
        createOverlay();
    }

    private GradientDrawable makeBorder(int bgColor, int strokeColor, int radius, int strokeWidth) {
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(bgColor);
        gd.setStroke(strokeWidth, strokeColor);
        gd.setCornerRadius(radius);
        return gd;
    }

    private void createOverlay() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.HORIZONTAL);
        root.setBackground(makeBorder(Color.parseColor("#CC000000"), Color.parseColor("#FF0000"), 8, 2));
        root.setPadding(16, 16, 16, 16);

        LinearLayout leftMenu = new LinearLayout(this);
        leftMenu.setOrientation(LinearLayout.VERTICAL);
        leftMenu.setPadding(8, 8, 8, 8);

        TextView header = new TextView(this);
        header.setText("DUC THANG MOD");
        header.setTextColor(Color.RED);
        header.setTextSize(18);
        header.setGravity(Gravity.CENTER);
        header.setPadding(8, 8, 8, 16);
        leftMenu.addView(header);

        String[] tabs = {"NGẮM BẮN", "BỔ TRỢ", "TRANG PHỤC", "SAFE"};
        for (String tab : tabs) {
            Button btn = new Button(this);
            btn.setText(tab);
            btn.setTextColor(Color.WHITE);
            btn.setBackground(makeBorder(Color.parseColor("#33000000"), Color.parseColor("#FF0000"), 4, 1));
            btn.setOnClickListener(v -> showTab(tab));
            leftMenu.addView(btn);
        }
        root.addView(leftMenu);

        contentLayout = new LinearLayout(this);
        contentLayout.setOrientation(LinearLayout.VERTICAL);
        contentLayout.setPadding(16, 16, 16, 16);
        showTab("NGẮM BẮN");
        root.addView(contentLayout);

        int layoutFlag = (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O)
                ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                : WindowManager.LayoutParams.TYPE_PHONE;

        WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                layoutFlag,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                PixelFormat.TRANSLUCENT
        );
        params.gravity = Gravity.TOP | Gravity.START;
        params.x = 100;
        params.y = 100;

        overlayView = root;
        windowManager.addView(overlayView, params);

        overlayView.setOnTouchListener(new View.OnTouchListener() {
            private int initialX, initialY;
            private float initialTouchX, initialTouchY;

            @Override
            public boolean onTouch(View v, MotionEvent event) {
                switch (event.getAction()) {
                    case MotionEvent.ACTION_DOWN:
                        initialX = params.x;
                        initialY = params.y;
                        initialTouchX = event.getRawX();
                        initialTouchY = event.getRawY();
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        params.x = initialX + (int) (event.getRawX() - initialTouchX);
                        params.y = initialY + (int) (event.getRawY() - initialTouchY);
                        windowManager.updateViewLayout(overlayView, params);
                        return true;
                }
                return false;
            }
        });
    }

    private void showTab(String tab) {
        contentLayout.removeAllViews();

        TextView sectionTitle = new TextView(this);
        sectionTitle.setText("| HỆ THỐNG " + tab);
        sectionTitle.setTextColor(Color.WHITE);
        sectionTitle.setTextSize(14);
        contentLayout.addView(sectionTitle);

        if (tab.equals("NGẮM BẮN")) {
            Switch swAimBot = new Switch(this);
            swAimBot.setText("AIMBOT HEADSHOT");
            swAimBot.setTextColor(Color.WHITE);
            swAimBot.setOnCheckedChangeListener((btn, checked) -> VpnAimService.nativeSetAimBot(checked));
            contentLayout.addView(swAimBot);

            Switch swAimNeck = new Switch(this);
            swAimNeck.setText("AIMNECK");
            swAimNeck.setTextColor(Color.WHITE);
            swAimNeck.setOnCheckedChangeListener((btn, checked) -> VpnAimService.nativeSetAimNeck(checked));
            contentLayout.addView(swAimNeck);

            Switch swLightAim = new Switch(this);
            swLightAim.setText("NHẸ TÂM");
            swLightAim.setTextColor(Color.WHITE);
            swLightAim.setOnCheckedChangeListener((btn, checked) -> VpnAimService.nativeSetLightAim(checked));
            contentLayout.addView(swLightAim);

            TextView sliderLabel = new TextView(this);
            sliderLabel.setText("FOV: 120");
            sliderLabel.setTextColor(Color.RED);
            contentLayout.addView(sliderLabel);

            SeekBar fovBar = new SeekBar(this);
            fovBar.setMax(360);
            fovBar.setProgress(120);
            fovBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                    sliderLabel.setText("FOV: " + progress);
                    VpnAimService.nativeSetFov(progress);
                }
                @Override public void onStartTrackingTouch(SeekBar seekBar) {}
                @Override public void onStopTrackingTouch(SeekBar seekBar) {}
            });
            contentLayout.addView(fovBar);
        } else if (tab.equals("BỔ TRỢ")) {
            Switch swAntiBan = new Switch(this);
            swAntiBan.setText("ANTI-BAN / BYPASS");
            swAntiBan.setChecked(true);
            swAntiBan.setTextColor(Color.WHITE);
            swAntiBan.setOnCheckedChangeListener((btn, checked) -> VpnAimService.nativeSetAntiBan(checked));
            contentLayout.addView(swAntiBan);
        } else if (tab.equals("SAFE")) {
            Button closeAll = new Button(this);
            closeAll.setText("TẮT TẤT CẢ");
            closeAll.setTextColor(Color.WHITE);
            closeAll.setBackground(makeBorder(Color.parseColor("#FF0000"), Color.parseColor("#FFFFFF"), 4, 1));
            closeAll.setOnClickListener(v -> {
                VpnAimService.nativeStopAll();
                stopSelf();
            });
            contentLayout.addView(closeAll);
        }

        Button closeMenu = new Button(this);
        closeMenu.setText("ĐÓNG MENU");
        closeMenu.setTextColor(Color.WHITE);
        closeMenu.setBackground(makeBorder(Color.parseColor("#FF0000"), Color.parseColor("#FFFFFF"), 4, 1));
        closeMenu.setOnClickListener(v -> stopSelf());
        contentLayout.addView(closeMenu);
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        if (overlayView != null) windowManager.removeView(overlayView);
    }

    @Override
    public IBinder onBind(Intent intent) { return null; }
                                }
