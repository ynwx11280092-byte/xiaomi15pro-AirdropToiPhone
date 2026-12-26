package org.haotian.xoscompat;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.ClipData;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.net.Uri;
import android.os.Bundle;
import android.util.Log;

import java.io.File;
import java.util.concurrent.atomic.AtomicBoolean;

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
    private static final String ACTION_IPHONE_SEARCHING =
            "org.haotian.xoscompat.action.IPHONE_SEARCHING";
    private final AtomicBoolean mIphoneSearching = new AtomicBoolean(false);
    private BroadcastReceiver mIphoneReceiver;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        final Intent src = getIntent();
        if (src == null) { finish(); return; }
        // 预热阶段监听 MiShare 主进程：收到 iPhone 的 _airdrop._tcp 查询就说明“苹果正在搜小米”，
        // 与本人实测手动“先开等待被搜索页、再返回发送页”的时机一致。
        try {
            mIphoneReceiver = new BroadcastReceiver() {
                @Override public void onReceive(Context c, Intent intent) {
                    if (intent != null && ACTION_IPHONE_SEARCHING.equals(intent.getAction())) {
                        mIphoneSearching.set(true);
                        Log.i("HaotianBle", "prewarm: iPhone searching Xiaomi detected ("
                                + intent.getStringExtra("peer") + ")");
                    }
                }
            };
            IntentFilter f = new IntentFilter(ACTION_IPHONE_SEARCHING);
            registerReceiver(mIphoneReceiver, f, Context.RECEIVER_EXPORTED);
        } catch (Throwable t) {
            Log.w("HaotianBle", "prewarm receiver register failed: " + t);
        }
        new Thread(new Runnable() {
            @Override public void run() {
                grantAll(src);
                maybePrewarmReceive();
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

    /**
     * 复刻本人实测发现的有效路径：先让小米进入“等待被苹果搜索”的接收态（XOS/AirDropReceive + 广告），
     * 等 iPhone 开始搜小米（收到它的 mDNS 查询）或短暂预热后，再打开小米搜苹果的发送页。
     * 只有在 XOS 未运行时才做（冷启动）；热复用/缓存命中时跳过，保持 0.2 秒级搜索。
     */
    private void maybePrewarmReceive() {
        // 关键：app 进程读 /sys/class/net/xos0 会被 SELinux 拒绝，之前导致即使热复用也误判为冷启动、
        // 每次白等 4.5 秒（本人实测反馈的“卡一下”）。改用 getprop sys.xos.exclusive / NetworkInterface 判定。
        if (xosActive()) {
            Log.i("HaotianBle", "prewarm: xos already active, skip receive warmup");
            return;
        }
        long t0 = System.currentTimeMillis();
        Log.i("HaotianBle", "prewarm: start receive warmup (non-blocking) before send page");
        AirDropOpener.startReceiveForegroundViaRoot();
        // 留 500ms 让接收 FGS 请求先进入 MiShare（AirDropReceive 通常能先拿到 AWDL），
        // 然后立刻打开发送页；XOS/AirDropReceive 与发送页并行启动，不再把页面入口卡住 2.5~4.5 秒。
        sleep(500L);
        Log.i("HaotianBle", "prewarm: receive requested, launch send page after "
                + (System.currentTimeMillis() - t0) + "ms (iphoneSeen=" + mIphoneSearching.get() + ")");
    }

    private static boolean xosActive() {
        try {
            Process p = Runtime.getRuntime().exec(new String[]{"getprop", "sys.xos.exclusive"});
            java.io.BufferedReader br = new java.io.BufferedReader(
                    new java.io.InputStreamReader(p.getInputStream()));
            String v = br.readLine();
            br.close();
            try { p.waitFor(); } catch (Throwable ignored) { }
            if (v != null && "1".equals(v.trim())) return true;
        } catch (Throwable ignored) { }
        try {
            if (java.net.NetworkInterface.getByName("xos0") != null) return true;
        } catch (Throwable ignored) { }
        return false;
    }

    @Override
    protected void onDestroy() {
        try {
            if (mIphoneReceiver != null) unregisterReceiver(mIphoneReceiver);
        } catch (Throwable ignored) { }
        super.onDestroy();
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
