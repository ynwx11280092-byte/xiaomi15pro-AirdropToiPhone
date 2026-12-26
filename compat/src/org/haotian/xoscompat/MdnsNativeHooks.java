package org.haotian.xoscompat;

import android.util.Log;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;

/**
 * 只针对 MiShare 50502 的轻量原生发现钩子（混淆类名已核对）：
 *
 *  - a.b0.h(AirDropPeer, boolean)       /Discover 真正成功后的 Peer discovered 回调
 *  - a.b0.g(La/X;)                      Discover 结果（含 LINK_ERROR / CONNECT_FAILED）
 *  - AirDropClient.a(int, Exception, long)  /Discover 失败统一出口
 *
 * 成功 -> MdnsStore 把当前应答包标记为“连接成功”，下次页面打开可重放；
 * 失败 -> 拉黑当前记录 60 秒、清掉缓存重放并立刻触发一轮新的 mDNS 查询。
 * 类/方法找不到时静默跳过，不影响其他 MiShare 版本。
 */
public final class MdnsNativeHooks {
    private static final String TAG = "HaotianMdns";
    private static volatile boolean sInstalled;

    private MdnsNativeHooks() { }

    private static Class<?> loadClass(ClassLoader cl, String name) {
        try {
            return Class.forName(name, false, cl);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static android.content.Context appCtx() {
        try {
            Object app = Class.forName("android.app.ActivityThread")
                    .getMethod("currentApplication").invoke(null);
            if (app instanceof android.content.Context) return (android.content.Context) app;
        } catch (Throwable ignored) { }
        return null;
    }

    public static void install(ClassLoader cl) {
        if (sInstalled) return;
        sInstalled = true;
        int ok = 0;
        try {
            ok += hookPeerDiscovered(cl);
        } catch (Throwable t) {
            Log.w(TAG, "peerDiscovered hook failed: " + t);
        }
        try {
            ok += hookDiscoverResult(cl);
        } catch (Throwable t) {
            Log.w(TAG, "discoverResult hook failed: " + t);
        }
        try {
            ok += hookDiscoverFailure(cl);
        } catch (Throwable t) {
            Log.w(TAG, "discoverFailure hook failed: " + t);
        }
        try {
            ok += hookSendDiscover(cl);
        } catch (Throwable t) {
            Log.w(TAG, "sendDiscover hook failed: " + t);
        }
        Log.i(TAG, "Loaded in MIShare: mdns native hooks=" + ok);
    }

    private static int hookPeerDiscovered(ClassLoader cl) {
        Class<?> c = loadClass(cl, "a.b0");
        if (c == null) return 0;
        int n = 0;
        for (Method m : c.getDeclaredMethods()) {
            Class<?>[] p = m.getParameterTypes();
            if (!"h".equals(m.getName()) || p.length != 2) continue;
            if (!p[0].getName().endsWith("AirDropPeer")) continue;
            try {
                XposedBridge.hookMethod(m, new XC_MethodHook() {
                    @Override protected void afterHookedMethod(MethodHookParam param) {
                        try {
                            String peer = param.args != null && param.args.length > 0
                                    ? String.valueOf(param.args[0]) : "?";
                            // 这里只是 RawMdnsBrowser 收到 mDNS 后的 Peer found，不代表 /Discover 成功；
                            // 真正的连接成功在 sendDiscover 返回非空结果时再标记。
                            MdnsStore.appendEvent(appCtx(), "native peerFound " + peer);
                        } catch (Throwable ignored) { }
                    }
                });
                n++;
            } catch (Throwable t) {
                Log.w(TAG, "hook peerDiscovered failed: " + t);
            }
        }
        return n;
    }

    private static int hookDiscoverResult(ClassLoader cl) {
        Class<?> c = loadClass(cl, "a.b0");
        if (c == null) return 0;
        int n = 0;
        for (Method m : c.getDeclaredMethods()) {
            Class<?>[] p = m.getParameterTypes();
            if (!"g".equals(m.getName()) || p.length != 1) continue;
            try {
                XposedBridge.hookMethod(m, new XC_MethodHook() {
                    @Override protected void afterHookedMethod(MethodHookParam param) {
                        try {
                            Object r = param.args != null && param.args.length > 0 ? param.args[0] : null;
                            String peer = null;
                            String codes = "";
                            if (r != null) {
                                peer = fieldString(r, "e");
                                codes = "b=" + fieldInt(r, "b") + " c=" + fieldInt(r, "c")
                                        + " d=" + fieldInt(r, "d");
                            }
                            MdnsStore.appendEvent(appCtx(), "discoverResult " + codes
                                    + " peer=" + peer);
                        } catch (Throwable ignored) { }
                    }
                });
                n++;
            } catch (Throwable t) {
                Log.w(TAG, "hook discoverResult failed: " + t);
            }
        }
        return n;
    }

    /** /Discover 真正成功的唯一可靠信号：sendDiscover 返回非空 La/r1；失败路径返回 null。 */
    private static int hookSendDiscover(ClassLoader cl) {
        Class<?> c = loadClass(cl, "com.xiaomi.sharop.client.AirDropClient");
        if (c == null) return 0;
        int n = 0;
        for (Method m : c.getDeclaredMethods()) {
            if (!"sendDiscover".equals(m.getName())) continue;
            try {
                XposedBridge.hookMethod(m, new XC_MethodHook() {
                    @Override protected void afterHookedMethod(MethodHookParam param) {
                        try {
                            Object res = param.getResult();
                            String info = "sendDiscover result="
                                    + (res == null ? "null" : res.getClass().getName());
                            if (res == null) {
                                MdnsStore.appendEvent(appCtx(), "native " + info);
                            } else {
                                Hook.onMdnsNativeSuccess(info);
                            }
                        } catch (Throwable ignored) { }
                    }
                });
                n++;
            } catch (Throwable t) {
                Log.w(TAG, "hook sendDiscover failed: " + t);
            }
        }
        return n;
    }

    private static int hookDiscoverFailure(ClassLoader cl) {
        Class<?> c = loadClass(cl, "com.xiaomi.sharop.client.AirDropClient");
        if (c == null) return 0;
        int n = 0;
        for (Method m : c.getDeclaredMethods()) {
            Class<?>[] p = m.getParameterTypes();
            if (p.length != 3) continue;
            if (p[0] != int.class || !Exception.class.isAssignableFrom(p[1]) || p[2] != long.class) {
                continue;
            }
            try {
                XposedBridge.hookMethod(m, new XC_MethodHook() {
                    @Override protected void beforeHookedMethod(MethodHookParam param) {
                        try {
                            int kind = param.args != null && param.args.length > 0
                                    ? ((Integer) param.args[0]) : -1;
                            Object ex = param.args != null && param.args.length > 1 ? param.args[1] : null;
                            long took = param.args != null && param.args.length > 2
                                    ? ((Long) param.args[2]) : 0L;
                            Hook.onMdnsNativeFailure("AirDropClient kind=" + kind
                                    + " tookMs=" + took + " ex=" + ex);
                        } catch (Throwable ignored) { }
                    }
                });
                n++;
            } catch (Throwable t) {
                Log.w(TAG, "hook discoverFailure failed: " + t);
            }
        }
        return n;
    }

    private static Object fieldObj(Object o, String name) {
        try {
            Field f = o.getClass().getDeclaredField(name);
            f.setAccessible(true);
            return f.get(o);
        } catch (Throwable t) {
            return null;
        }
    }

    private static String fieldString(Object o, String name) {
        Object v = fieldObj(o, name);
        return v == null ? "null" : String.valueOf(v);
    }

    private static int fieldInt(Object o, String name) {
        Object v = fieldObj(o, name);
        return v instanceof Integer ? (Integer) v : -1;
    }
}
