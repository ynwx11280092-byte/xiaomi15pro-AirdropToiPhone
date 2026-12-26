package org.haotian.xoscompat;

import android.app.Activity;
import android.content.ClipData;
import android.content.ComponentName;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.util.Log;

/**
 * 分享面板唯一入口「与iPhone设备互传」。
 *
 * MiShare 自带 trampoline 保持启用（重复项由 IntentResolver 过滤隐藏），这里直接把它
 * 作为发送页入口启动，不切换组件状态——之前 root pm enable 会触发系统杀 MiShare
 * 进程，冷启动时偶发丢 discovery 回调、页面被关、搜索 10 秒以上才启动。
 * 启动失败（例如 file:// 不能经 app 转发）才走 root 兜底。
 */
public class ShareSendActivity extends Activity {
    private static final String MISHARE_PKG = "com.miui.mishare.connectivity";
    private static final String TRAMPOLINE = "com.xiaomi.sharop.AirDropShareTrampolineActivity";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        final Intent src = getIntent();
        if (src == null) { finish(); return; }
        new Thread(new Runnable() {
            @Override public void run() {
                grantAll(src);
                AirDropOpener.setSendModeViaRoot(1);
                if (hasFileUri(src)) {
                    Log.i("HaotianBle", "ShareSendActivity file URI -> root fallback");
                    AirDropOpener.openSend(ShareSendActivity.this, src);
                    sleep(2600L);
                    runOnUiThread(new Runnable() {
                        @Override public void run() { finish(); }
                    });
                    return;
                }
                final Intent fwd = new Intent(src);
                fwd.setComponent(new ComponentName(MISHARE_PKG, TRAMPOLINE));
                fwd.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                runOnUiThread(new Runnable() {
                    int tries = 0;
                    @Override public void run() {
                        try {
                            startActivity(fwd);
                            finish();
                        } catch (Throwable t) {
                            if (tries++ < 8 && !(t instanceof android.os.FileUriExposedException)) {
                                Log.i("HaotianBle", "ShareSendActivity start retry " + tries);
                                new android.os.Handler(android.os.Looper.getMainLooper())
                                        .postDelayed(this, 100L);
                                return;
                            }
                            Log.w("HaotianBle", "ShareSendActivity start failed: " + t);
                            AirDropOpener.openSend(ShareSendActivity.this, src);
                            finish();
                        }
                    }
                });
            }
        }, "HaotianShareSend").start();
    }

    private boolean hasFileUri(Intent src) {
        try {
            if (src.getData() != null && "file".equalsIgnoreCase(src.getData().getScheme())) return true;
            ClipData cd = src.getClipData();
            if (cd != null) {
                for (int i = 0; i < cd.getItemCount(); i++) {
                    Uri u = cd.getItemAt(i).getUri();
                    if (u != null && "file".equalsIgnoreCase(u.getScheme())) return true;
                }
            }
            if (src.hasExtra(Intent.EXTRA_STREAM)) {
                Object o = src.getExtras().get(Intent.EXTRA_STREAM);
                if (o instanceof Uri && "file".equalsIgnoreCase(((Uri) o).getScheme())) return true;
                if (o instanceof java.util.ArrayList) {
                    for (Object x : (java.util.ArrayList) o) {
                        if (x instanceof Uri && "file".equalsIgnoreCase(((Uri) x).getScheme())) return true;
                    }
                }
            }
        } catch (Throwable ignored) { }
        return false;
    }

    private void grantAll(Intent src) {
        try {
            if (src.getClipData() != null) {
                ClipData cd = src.getClipData();
                for (int i = 0; i < cd.getItemCount(); i++) {
                    Uri u = cd.getItemAt(i).getUri();
                    if (u != null) {
                        try {
                            grantUriPermission(MISHARE_PKG, u,
                                    Intent.FLAG_GRANT_READ_URI_PERMISSION);
                        } catch (Throwable ignored) { }
                    }
                }
            }
            if (src.getData() != null) {
                try {
                    grantUriPermission(MISHARE_PKG, src.getData(),
                            Intent.FLAG_GRANT_READ_URI_PERMISSION);
                } catch (Throwable ignored) { }
            }
        } catch (Throwable ignored) { }
    }

    private static void sleep(long ms) {
        try { Thread.sleep(ms); } catch (InterruptedException ignored) { }
    }
}
