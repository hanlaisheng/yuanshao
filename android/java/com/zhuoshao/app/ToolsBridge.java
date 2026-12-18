package com.zhuoshao.app;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.provider.Settings;
import android.webkit.JavascriptInterface;

/**
 * 权限小工具：通知权限、电池优化白名单。
 * 1.9.1 起语音控制已移除（手机自带的语音识别服务并不可靠），这里不再处理麦克风。
 */
public class ToolsBridge {

    static final int REQ_NOTIF = 1003;

    private final Activity act;
    private final Handler ui = new Handler(Looper.getMainLooper());

    ToolsBridge(Activity a) {
        this.act = a;
    }

    @JavascriptInterface
    public boolean notifGranted() {
        if (Build.VERSION.SDK_INT < 33) return true;
        try {
            return act.checkSelfPermission("android.permission.POST_NOTIFICATIONS")
                    == PackageManager.PERMISSION_GRANTED;
        } catch (Throwable t) {
            return false;
        }
    }

    @JavascriptInterface
    public void requestNotif() {
        ui.post(new Runnable() {
            @Override
            public void run() {
                if (Build.VERSION.SDK_INT < 33) return;
                try {
                    act.requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, REQ_NOTIF);
                } catch (Throwable ignored) {
                }
            }
        });
    }

    @JavascriptInterface
    public boolean batteryIgnored() {
        try {
            PowerManager pm = (PowerManager) act.getSystemService(Context.POWER_SERVICE);
            return pm != null && pm.isIgnoringBatteryOptimizations(act.getPackageName());
        } catch (Throwable t) {
            return true;
        }
    }

    @JavascriptInterface
    public void requestBattery() {
        ui.post(new Runnable() {
            @Override
            public void run() {
                try {
                    Intent i = new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS);
                    i.setData(Uri.parse("package:" + act.getPackageName()));
                    act.startActivity(i);
                } catch (Throwable t) {
                    openAppSettingsNow();
                }
            }
        });
    }

    @JavascriptInterface
    public void openAppSettings() {
        ui.post(new Runnable() {
            @Override
            public void run() {
                openAppSettingsNow();
            }
        });
    }

    private void openAppSettingsNow() {
        try {
            Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
            i.setData(Uri.parse("package:" + act.getPackageName()));
            act.startActivity(i);
        } catch (Throwable ignored) {
        }
    }

    void onPause() {
    }

    void onDestroy() {
    }
}