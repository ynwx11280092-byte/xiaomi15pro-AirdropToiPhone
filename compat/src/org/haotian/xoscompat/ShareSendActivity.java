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
 * MiShare 自带 trampoline 保持禁用；这里临时 root 启用它把完整分享 Intent 交给发送页，
 * 发送页销毁后 Hook 再禁用。启动失败（例如 file:// 不能经 app 转发）走 root 兜底。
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
                try {
                    AirDropOpener.enableShareEntryViaRoot();
                    Thread.sleep(80L);
                } catch (Throwable ignored) { }
                if (hasFileUri(src)) {
                    // file:// URI 不能通过 app 的 startActivity 外发（FileUriExposedException）；
                    // 交给 root 兜底启动 MiShare 发送页，再用 Hook 收尾隐藏入口。
                    Log.i("HaotianBle", "ShareSendActivity file URI -> root fallback");
                    AirDropOpener.openSend(ShareSendActivity.this, src);
                    sleep(5000L);
                    AirDropOpener.cleanupShareEntryIfNoPageViaRoot();
                    runOnUiThread(new Runnable() {
                        @Override public void run() { finish(); }
                    });
                    return;
                }
                try {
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
                                new Thread(new Runnable() {
                                    @Override public void run() {
                                        sleep(5000L);
                                        AirDropOpener.cleanupShareEntryIfNoPageViaRoot();
                                    }
                                }, "HaotianShareCleanup").start();
                                finish();
                            }
                        }
                    });
                } catch (Throwable t) {
                    Log.w("HaotianBle", "ShareSendActivity forward failed: " + t);
                    runOnUiThread(new Runnable() {
                        @Override public void run() {
                            AirDropOpener.openSend(ShareSendActivity.this, src);
                            finish();
                        }
                    });
                }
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
