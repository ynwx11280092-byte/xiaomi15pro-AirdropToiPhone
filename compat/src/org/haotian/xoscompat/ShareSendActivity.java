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
 * MiShare 自带的「与Apple设备互传」入口被隐藏（组件保持禁用），这里临时用 root
 * 启用 MiShare 的 trampoline，把完整分享 Intent 交给它；发送页打开后 Hook 会立刻
 * 再把 trampoline 禁用，避免分享面板里出现第二个入口。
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
                    Thread.sleep(450L);
                } catch (Throwable ignored) { }
                try {
                    final Intent fwd = new Intent(src);
                    fwd.setComponent(new ComponentName(MISHARE_PKG, TRAMPOLINE));
                    fwd.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    runOnUiThread(new Runnable() {
                        @Override public void run() {
                            try {
                                startActivity(fwd);
                            } catch (Throwable t) {
                                Log.w("HaotianBle", "ShareSendActivity start failed: " + t);
                                AirDropOpener.disableShareEntryViaRoot();
                                AirDropOpener.openSend(ShareSendActivity.this, src);
                            }
                            finish();
                        }
                    });
                } catch (Throwable t) {
                    Log.w("HaotianBle", "ShareSendActivity forward failed: " + t);
                    runOnUiThread(new Runnable() {
                        @Override public void run() {
                            AirDropOpener.disableShareEntryViaRoot();
                            AirDropOpener.openSend(ShareSendActivity.this, src);
                            finish();
                        }
                    });
                }
            }
        }, "HaotianShareSend").start();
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
}
