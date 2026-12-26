package org.haotian.xoscompat;

import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

/** 重启/更新后清掉上一次遗留的“磁贴开启”状态，并确保 MiShare trampoline 组件可用（重复项由解析器隐藏）。 */
public class BootReceiver extends BroadcastReceiver {
    private static final String TRAMPOLINE_CMD =
            "settings put global haotian_send_mode 0 >/dev/null 2>&1;"
                    + " pm enable --user 0 com.miui.mishare.connectivity/"
                    + "com.xiaomi.sharop.AirDropShareTrampolineActivity >/dev/null 2>&1";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null) return;
        String action = intent.getAction();
        boolean boot = Intent.ACTION_BOOT_COMPLETED.equals(action);
        boolean updated = Intent.ACTION_MY_PACKAGE_REPLACED.equals(action);
        if (!boot && !updated) return;
        if (boot) {
            SharedPreferences p = context.getSharedPreferences("haotian_tile", Context.MODE_PRIVATE);
            p.edit().putBoolean("active", false).apply();
            try {
                AirDropTileService.requestListeningState(context,
                        new ComponentName(context, AirDropTileService.class));
            } catch (Throwable ignored) { }
        }
        // trampoline 常开，分享面板的重复项由 IntentResolver 过滤隐藏；这里确保它没有被 MiShare 禁掉。
        new Thread(new Runnable() {
            @Override public void run() {
                runRoot(TRAMPOLINE_CMD);
            }
        }, "HaotianBootDisable").start();
    }

    private static void runRoot(String cmd) {
        String[] paths = {"su", "/system/bin/su", "/system/xbin/su", "/debug_ramdisk/su", "/data/adb/ksu/bin/su"};
        for (String su : paths) {
            try {
                Process p = new ProcessBuilder(su, "-c", cmd).redirectErrorStream(true).start();
                java.io.BufferedReader r = new java.io.BufferedReader(
                        new java.io.InputStreamReader(p.getInputStream()));
                while (r.readLine() != null) { }
                r.close();
                p.waitFor();
                return;
            } catch (Throwable ignored) { }
        }
    }
}
