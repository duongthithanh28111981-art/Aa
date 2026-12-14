package com.ducthang.vpnaim;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.net.VpnService;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.Toast;

public class MainActivity extends Activity {
    private static final int VPN_REQUEST_CODE = 100;
    private static final int OVERLAY_REQUEST_CODE = 101;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);

        Button btnStart = new Button(this);
        btnStart.setText("BẬT VPN AIMBOT");
        btnStart.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent prepare = VpnService.prepare(MainActivity.this);
                if (prepare != null) {
                    startActivityForResult(prepare, VPN_REQUEST_CODE);
                } else {
                    startVpnService();
                }
            }
        });
        layout.addView(btnStart);

        Button btnOverlay = new Button(this);
        btnOverlay.setText("MỞ MENU NỔI");
        btnOverlay.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(MainActivity.this)) {
                    Intent intent = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                            Uri.parse("package:" + getPackageName()));
                    startActivityForResult(intent, OVERLAY_REQUEST_CODE);
                } else {
                    startService(new Intent(MainActivity.this, OverlayService.class));
                }
            }
        });
        layout.addView(btnOverlay);

        Button btnStop = new Button(this);
        btnStop.setText("TẮT TẤT CẢ");
        btnStop.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                VpnAimService.nativeStopAll();
                stopService(new Intent(MainActivity.this, VpnAimService.class));
                stopService(new Intent(MainActivity.this, OverlayService.class));
            }
        });
        layout.addView(btnStop);

        setContentView(layout);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == VPN_REQUEST_CODE && resultCode == RESULT_OK) {
            startVpnService();
        }
        if (requestCode == OVERLAY_REQUEST_CODE) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && Settings.canDrawOverlays(this)) {
                startService(new Intent(this, OverlayService.class));
            } else {
                Toast.makeText(this, "Cần quyền nổi", Toast.LENGTH_SHORT).show();
            }
        }
    }

    private void startVpnService() {
        Intent intent = new Intent(this, VpnAimService.class);
        startService(intent);
        Toast.makeText(this, "VPN AimBot đang chạy", Toast.LENGTH_SHORT).show();
    }
  }
