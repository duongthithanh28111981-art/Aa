package com.ducthang.vpnaim;

import android.content.Intent;
import android.net.VpnService;
import android.os.IBinder;
import android.os.ParcelFileDescriptor;

public class VpnAimService extends VpnService {
    private ParcelFileDescriptor vpnInterface;
    private Thread vpnThread;
    private volatile boolean running = false;

    static {
        System.loadLibrary("vpnaim");
    }

    public static native void nativeInitAim();
    public static native void nativeSetAimBot(boolean enable);
    public static native void nativeSetAimNeck(boolean enable);
    public static native void nativeSetLightAim(boolean enable);
    public static native void nativeSetAntiBan(boolean enable);
    public static native void nativeSetFov(int fov);
    public static native void nativeStopAll();

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && "STOP".equals(intent.getAction())) {
            stopVpn();
            stopSelf();
            return START_NOT_STICKY;
        }
        startVpn();
        nativeInitAim();
        nativeSetAntiBan(true);
        nativeSetFov(120);
        return START_STICKY;
    }

    private void startVpn() {
        if (running) return;
        try {
            Builder builder = new Builder();
            builder.setSession("DucThangVPN");
            builder.addAddress("10.0.0.2", 32);
            builder.addRoute("10.0.0.0", 24);
            builder.addDnsServer("8.8.8.8");
            vpnInterface = builder.establish();
            running = true;
            vpnThread = new Thread(new Runnable() {
                @Override
                public void run() {
                    while (running) {
                        try {
                            Thread.sleep(1000);
                        } catch (InterruptedException e) {
                            break;
                        }
                    }
                }
            });
            vpnThread.start();
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private void stopVpn() {
        running = false;
        nativeStopAll();
        if (vpnThread != null) {
            vpnThread.interrupt();
            vpnThread = null;
        }
        if (vpnInterface != null) {
            try {
                vpnInterface.close();
            } catch (Exception e) {
                e.printStackTrace();
            }
            vpnInterface = null;
        }
    }

    @Override
    public void onDestroy() {
        stopVpn();
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return super.onBind(intent);
    }
        }
