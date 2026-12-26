package org.haotian.xoscompat;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Base64;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * 持久化 mDNS 发现记录。
 *
 * 记录每次收到的 mDNS 应答包（含完整原始字节）、来源设备地址、QNAME 以及
 * 是否真正完成过 AirDrop /Discover。只有成功过的记录才会在下次搜索时重放
 * 给 MiShare 原生 RawMdnsBrowser，用来把“已知设备”的发现时间压到百毫秒级。
 * 失败时会把对应记录临时拉黑，避免旧端点反复触发 CONNECT_FAILED。
 *
 * 同时把所有 mDNS 事件（应答、查询、重放、成功、失败、缓存摘要）写到
 * MiShare 私有文件 haotian-mdns.log / haotian-mdns-success.json，供导出分析。
 */
public final class MdnsStore {
    private static final String TAG = "HaotianMdns";
    private static final String PREF = "haotian_mdns_store_v1";
    private static final String KEY = "records";
    private static final int MAX_RECORDS = 8;
    private static final long SUCCESS_MAX_AGE_MS = 7L * 24 * 3600 * 1000;
    private static final long BLOCK_MS = 60_000;
    private static final Object LOCK = new Object();

    public static final class Record {
        public String id = "";
        public String peer = "";
        public String qname = "";
        public byte[] packet;
        public long firstSeen;
        public long lastSeen;
        public long lastSuccess;
        public long blockedUntil;
        public int successCount;
        public int failCount;
        public int replayCount;

        JSONObject toJson() throws Exception {
            JSONObject o = new JSONObject();
            o.put("id", id);
            o.put("peer", peer);
            o.put("qname", qname);
            o.put("packet", Base64.encodeToString(packet == null ? new byte[0] : packet,
                    Base64.NO_WRAP));
            o.put("firstSeen", firstSeen);
            o.put("lastSeen", lastSeen);
            o.put("lastSuccess", lastSuccess);
            o.put("blockedUntil", blockedUntil);
            o.put("successCount", successCount);
            o.put("failCount", failCount);
            o.put("replayCount", replayCount);
            return o;
        }

        static Record fromJson(JSONObject o) {
            Record r = new Record();
            r.id = o.optString("id", "");
            r.peer = o.optString("peer", "");
            r.qname = o.optString("qname", "");
            try {
                String b64 = o.optString("packet", "");
                r.packet = b64.isEmpty() ? null : Base64.decode(b64, Base64.NO_WRAP);
            } catch (Throwable ignored) {
                r.packet = null;
            }
            r.firstSeen = o.optLong("firstSeen", 0);
            r.lastSeen = o.optLong("lastSeen", 0);
            r.lastSuccess = o.optLong("lastSuccess", 0);
            r.blockedUntil = o.optLong("blockedUntil", 0);
            r.successCount = o.optInt("successCount", 0);
            r.failCount = o.optInt("failCount", 0);
            r.replayCount = o.optInt("replayCount", 0);
            return r;
        }
    }

    private static List<Record> sRecords;
    private static String sActiveId;
    private static long sActiveAt;
    private static long sPendingSuccessAt;
    private static long sLastLogRotate;
    private static String sExtLogPath;
    private static String sExtJsonPath;
    private static boolean sExtFailureLogged;

    private MdnsStore() { }

    private static SharedPreferences prefs(Context ctx) {
        return ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE);
    }

    private static void ensureLoaded(Context ctx) {
        if (sRecords != null) return;
        List<Record> list = new ArrayList<>();
        try {
            SharedPreferences sp = prefs(ctx);
            String raw = sp.getString(KEY, "");
            if (raw != null && !raw.isEmpty()) {
                JSONArray arr = new JSONArray(raw);
                for (int i = 0; i < arr.length(); i++) {
                    try {
                        list.add(Record.fromJson(arr.getJSONObject(i)));
                    } catch (Throwable ignored) { }
                }
            }
        } catch (Throwable t) {
            Log.w(TAG, "load store failed: " + t);
        }
        sRecords = list;
    }

    private static void persist(Context ctx, List<Record> recs) {
        try {
            JSONArray arr = new JSONArray();
            for (Record r : recs) {
                if (r.packet == null || r.packet.length < 12) continue;
                arr.put(r.toJson());
            }
            String raw = arr.toString();
            prefs(ctx).edit().putString(KEY, raw).apply();
            writeFile(successFile(ctx), raw.getBytes(StandardCharsets.UTF_8));
            writeExternalJson(ctx, raw);
        } catch (Throwable t) {
            Log.w(TAG, "persist store failed: " + t);
        }
    }

    private static void trim(List<Record> recs) {
        if (recs.size() <= MAX_RECORDS) return;
        Collections.sort(recs, new Comparator<Record>() {
            @Override public int compare(Record a, Record b) {
                long ta = Math.max(a.lastSuccess, a.lastSeen);
                long tb = Math.max(b.lastSuccess, b.lastSeen);
                return Long.compare(tb, ta);
            }
        });
        while (recs.size() > MAX_RECORDS) recs.remove(recs.size() - 1);
    }

    /** 规范化 peer：去掉 Inet6Address.toString() 的前导 '/' 和 '%xos0' scope。 */
    public static String normalizePeer(String peer) {
        if (peer == null) return "";
        String p = peer.trim();
        while (p.startsWith("/")) p = p.substring(1);
        int pct = p.indexOf('%');
        if (pct > 0) p = p.substring(0, pct);
        return p;
    }

    /** 是否只含/包含 AirDrop 服务名（8 "_airdrop" 4 "_tcp"）。 */
    public static boolean isAirDropPacket(byte[] d, int len) {
        try {
            if (d == null || len < 20) return false;
            byte[] patA = new byte[] { 8, '_', 'a', 'i', 'r', 'd', 'r', 'o', 'p' };
            byte[] patB = new byte[] { 4, '_', 't', 'c', 'p' };
            boolean a = false, b = false;
            for (int i = 0; i + patA.length <= len; i++) {
                boolean ok = true;
                for (int j = 0; j < patA.length; j++) if (d[i + j] != patA[j]) { ok = false; break; }
                if (ok) { a = true; break; }
            }
            for (int i = 0; i + patB.length <= len; i++) {
                boolean ok = true;
                for (int j = 0; j < patB.length; j++) if (d[i + j] != patB[j]) { ok = false; break; }
                if (ok) { b = true; break; }
            }
            return a && b;
        } catch (Throwable t) {
            return false;
        }
    }

    /** 跳过 goodbye（所有 answer TTL=0）或纯空应答；这类包不能作为“成功缓存”重放。 */
    public static boolean hasPositiveTtl(byte[] d, int len) {
        try {
            if (d == null || len < 12) return false;
            int qd = ((d[4] & 0xff) << 8) | (d[5] & 0xff);
            int an = ((d[6] & 0xff) << 8) | (d[7] & 0xff);
            if (an <= 0) return false;
            int pos = 12;
            for (int i = 0; i < qd; i++) {
                pos = skipDnsName(d, len, pos);
                if (pos < 0 || pos + 4 > len) return false;
                pos += 4;
            }
            boolean any = false;
            for (int i = 0; i < an; i++) {
                pos = skipDnsName(d, len, pos);
                if (pos < 0 || pos + 10 > len) break;
                int ttl = ((d[pos + 4] & 0xff) << 24) | ((d[pos + 5] & 0xff) << 16)
                        | ((d[pos + 6] & 0xff) << 8) | (d[pos + 7] & 0xff);
                if (ttl > 0) any = true;
                int rdlen = ((d[pos + 8] & 0xff) << 8) | (d[pos + 9] & 0xff);
                pos += 10 + rdlen;
                if (pos > len) break;
            }
            return any;
        } catch (Throwable t) {
            return false;
        }
    }

    private static int skipDnsName(byte[] d, int len, int pos) {
        int jumps = 0;
        while (pos >= 0 && pos < len && jumps < 32) {
            int l = d[pos] & 0xff;
            if (l == 0) return pos + 1;
            if ((l & 0xc0) == 0xc0) return pos + 2;
            pos += 1 + l;
            jumps++;
        }
        return -1;
    }

    /** 启动时清掉旧版本留下的非 AirDrop 记录（如 _applicationServicePairing），避免误重放。 */
    public static void pruneNonAirDrop(Context ctx) {
        if (ctx == null) return;
        int removed = 0;
        synchronized (LOCK) {
            ensureLoaded(ctx);
            boolean changed = false;
            java.util.Iterator<Record> it = sRecords.iterator();
            while (it.hasNext()) {
                Record r = it.next();
                if (r.packet == null || !isAirDropPacket(r.packet, r.packet.length)
                        || !hasPositiveTtl(r.packet, r.packet.length)) {
                    it.remove();
                    removed++;
                    changed = true;
                    continue;
                }
                String np = normalizePeer(r.peer);
                if (!np.equals(r.peer)) {
                    r.peer = np;
                    changed = true;
                }
            }
            if (changed) persist(ctx, sRecords);
        }
        if (removed > 0) appendEvent(ctx, "pruned non-AirDrop records=" + removed);
    }

    public static String responseKey(String peer, byte[] packet) {
        return (peer == null ? "?" : peer) + "#" + Arrays.hashCode(packet == null ? new byte[0] : packet);
    }

    /** 收到一个外部 mDNS 应答；保存为候选，等待原生 /Discover 成功后才升级为成功记录。 */
    public static String onResponse(Context ctx, byte[] packet, String peer, String qname) {
        if (ctx == null || packet == null || packet.length < 12) return "";
        // 只把带 answer 的 AirDrop 应答当作候选；后续的额外记录/goodbye（ANCOUNT=0）不能覆盖当前候选。
        int an = ((packet[6] & 0xff) << 8) | (packet[7] & 0xff);
        int ar = ((packet[10] & 0xff) << 8) | (packet[11] & 0xff);
        if (an <= 0 && ar <= 0) {
            appendEvent(ctx, "skip response without answers len=" + packet.length);
            return "";
        }
        if (!hasPositiveTtl(packet, packet.length)) {
            appendEvent(ctx, "skip goodbye/zero-ttl peer=" + peer + " len=" + packet.length);
            return "";
        }
        String id = responseKey(peer, packet);
        long now = System.currentTimeMillis();
        int total;
        int succ;
        boolean pendingHit = false;
        synchronized (LOCK) {
            ensureLoaded(ctx);
            Record r = null;
            for (Record x : sRecords) {
                if (id.equals(x.id)) { r = x; break; }
            }
            if (r == null) {
                r = new Record();
                r.id = id;
                r.firstSeen = now;
                sRecords.add(r);
            }
            r.peer = normalizePeer(peer);
            r.qname = qname == null ? "" : qname;
            r.packet = packet;
            r.lastSeen = now;
            pendingHit = sPendingSuccessAt > 0 && now - sPendingSuccessAt < 3000L;
            if (pendingHit) {
                // Peer discovered 回调可能比探测线程收到应答早几毫秒（23:58:48.728 实测），
                // 这时先把成功挂起，等这条应答入库后立刻升级为成功记录。
                r.successCount++;
                r.lastSuccess = now;
                r.failCount = 0;
                r.blockedUntil = 0;
                sPendingSuccessAt = 0;
                sActiveId = id;
                sActiveAt = now;
            } else {
                sActiveId = id;
                sActiveAt = now;
            }
            trim(sRecords);
            persist(ctx, sRecords);
            total = sRecords.size();
            succ = 0;
            for (Record x : sRecords) if (x.successCount > 0) succ++;
        }
        appendEvent(ctx, "response peer=" + peer + " len=" + packet.length
                + " qname=" + (qname == null ? "?" : qname) + " records=" + total
                + " successRecords=" + succ + (pendingHit ? " SUCCESS(matched)" : ""));
        return id;
    }

    /** RawMdnsBrowser / AirDropService 真正报告 Peer discovered（/Discover 成功）时调用。 */
    public static void onPeerDiscovered(Context ctx, String peerInfo) {
        if (ctx == null) return;
        long now = System.currentTimeMillis();
        String log;
        synchronized (LOCK) {
            ensureLoaded(ctx);
            Record r = null;
            if (sActiveId != null && now - sActiveAt < 120_000L) {
                for (Record x : sRecords) if (sActiveId.equals(x.id)) { r = x; break; }
            }
            if (r == null) {
                for (Record x : sRecords) {
                    if (x.lastSeen > 0 && now - x.lastSeen < 120_000L
                            && (r == null || x.lastSeen > r.lastSeen)) r = x;
                }
            }
            if (r == null) {
                // 成功回调比应答入库早几毫秒：挂起，等下一批 AirDrop 应答入库时补记。
                sPendingSuccessAt = now;
                log = "SUCCESS pending response peerInfo=" + peerInfo;
            } else {
                r.successCount++;
                r.lastSuccess = now;
                r.failCount = 0;
                r.blockedUntil = 0;
                sActiveId = r.id;
                sActiveAt = now;
                persist(ctx, sRecords);
                log = "SUCCESS peer=" + r.peer + " records=" + sRecords.size()
                        + " successCount=" + r.successCount + " peerInfo=" + peerInfo;
            }
        }
        appendEvent(ctx, log);
    }

    /** AirDropClient /Discover 失败（LINK_ERROR / CONNECT_FAILED 等）时调用。 */
    public static boolean onDiscoverFailure(Context ctx, String kind) {
        if (ctx == null) return false;
        long now = System.currentTimeMillis();
        boolean hit;
        Record hitRec = null;
        synchronized (LOCK) {
            ensureLoaded(ctx);
            Record r = null;
            if (sActiveId != null && now - sActiveAt < 120_000L) {
                for (Record x : sRecords) if (sActiveId.equals(x.id)) { r = x; break; }
            }
            if (r == null) {
                for (Record x : sRecords) {
                    if (x.successCount > 0 && (r == null || x.lastSuccess > r.lastSuccess)) r = x;
                }
            }
            hit = r != null;
            if (hit) {
                r.failCount++;
                r.blockedUntil = now + BLOCK_MS;
                hitRec = r;
                persist(ctx, sRecords);
            }
        }
        appendEvent(ctx, "FAILURE kind=" + kind + (hitRec == null ? " (no cached record)"
                : " peer=" + hitRec.peer + " blocked=60s failCount=" + hitRec.failCount));
        return hit;
    }

    /** 页面打开时，选出可重放的“曾经成功”记录（按最近成功排序）。 */
    public static List<Record> replayCandidates(Context ctx, int max) {
        List<Record> out = new ArrayList<>();
        if (ctx == null) return out;
        long now = System.currentTimeMillis();
        synchronized (LOCK) {
            ensureLoaded(ctx);
            for (Record r : sRecords) {
                if (r.packet == null || r.packet.length < 12) continue;
                if (r.successCount <= 0) continue;
                if (r.lastSuccess <= 0 || now - r.lastSuccess > SUCCESS_MAX_AGE_MS) continue;
                if (r.blockedUntil > now) continue;
                out.add(r);
            }
            Collections.sort(out, new Comparator<Record>() {
                @Override public int compare(Record a, Record b) {
                    return Long.compare(b.lastSuccess, a.lastSuccess);
                }
            });
            if (out.size() > max) out = new ArrayList<>(out.subList(0, max));
        }
        return out;
    }

    public static void noteReplay(Context ctx, Record r) {
        if (ctx == null || r == null) return;
        synchronized (LOCK) {
            r.replayCount++;
            sActiveId = r.id;
            sActiveAt = System.currentTimeMillis();
            persist(ctx, sRecords);
        }
        appendEvent(ctx, "REPLAY peer=" + r.peer + " age="
                + ((System.currentTimeMillis() - r.lastSuccess) / 1000) + "s successes="
                + r.successCount + " replays=" + r.replayCount + " len="
                + (r.packet == null ? 0 : r.packet.length));
    }

    /** 已知的对端地址（最近出现过的记录），可用于优先单播查询。 */
    public static List<String> knownPeers(Context ctx) {
        List<String> out = new ArrayList<>();
        if (ctx == null) return out;
        long now = System.currentTimeMillis();
        synchronized (LOCK) {
            ensureLoaded(ctx);
            for (Record r : sRecords) {
                String np = normalizePeer(r.peer);
                if (!np.isEmpty() && now - r.lastSeen < 15 * 60_000L && !out.contains(np)) {
                    out.add(np);
                }
            }
        }
        return out;
    }

    public static String summary(Context ctx) {
        if (ctx == null) return "records=0";
        long now = System.currentTimeMillis();
        synchronized (LOCK) {
            ensureLoaded(ctx);
            int succ = 0;
            long last = 0;
            int replays = 0;
            for (Record r : sRecords) {
                if (r.successCount > 0) succ++;
                if (r.lastSuccess > last) last = r.lastSuccess;
                replays += r.replayCount;
            }
            int blocked = 0;
            for (Record r : sRecords) if (r.blockedUntil > now) blocked++;
            return "records=" + sRecords.size() + " successRecords=" + succ
                    + " lastSuccessAge=" + (last <= 0 ? "never" : ((now - last) / 1000) + "s")
                    + " blocked=" + blocked + " replays=" + replays;
        }
    }

    /** MiShare 是系统应用，通常有存储权限；直接把 mDNS 日志/成功缓存同时写一份到 Download，方便免 root 拉取。 */
    private static String resolveExternal(Context ctx, String name, boolean json) {
        try {
            String existing = json ? sExtJsonPath : sExtLogPath;
            if (existing != null) return existing;
            File ext = null;
            try { ext = ctx.getExternalFilesDir(null); } catch (Throwable ignored) { }
            java.util.List<File> candidates = new java.util.ArrayList<>();
            if (ext != null) candidates.add(ext);
            candidates.add(new File("/sdcard/Download"));
            candidates.add(new File("/storage/emulated/0/Download"));
            for (File dir : candidates) {
                try {
                    if (dir == null) continue;
                    if (!dir.exists()) dir.mkdirs();
                    File f = new File(dir, name);
                    FileOutputStream fos = new FileOutputStream(f, true);
                    fos.close();
                    if (json) sExtJsonPath = f.getAbsolutePath();
                    else sExtLogPath = f.getAbsolutePath();
                    return f.getAbsolutePath();
                } catch (Throwable ignored) { }
            }
        } catch (Throwable ignored) { }
        if (!sExtFailureLogged) {
            sExtFailureLogged = true;
            Log.w(TAG, "external log dir not writable; keep internal files only");
        }
        return null;
    }

    private static void appendExternalLog(Context ctx, String line) {
        try {
            String path = resolveExternal(ctx, "haotian-mdns.log", false);
            if (path == null) return;
            FileOutputStream fos = new FileOutputStream(path, true);
            try { fos.write((line + "\n").getBytes(StandardCharsets.UTF_8)); } finally { fos.close(); }
        } catch (Throwable t) {
            if (!sExtFailureLogged) {
                sExtFailureLogged = true;
                Log.w(TAG, "external log write failed: " + t);
            }
        }
    }

    private static void writeExternalJson(Context ctx, String raw) {
        try {
            String path = resolveExternal(ctx, "haotian-mdns-success.json", true);
            if (path == null) return;
            FileOutputStream fos = new FileOutputStream(path, false);
            try { fos.write(raw.getBytes(StandardCharsets.UTF_8)); } finally { fos.close(); }
        } catch (Throwable ignored) { }
    }

    public static String externalDirPath(Context ctx) {
        try {
            File ext = ctx.getExternalFilesDir(null);
            if (ext != null) return ext.getAbsolutePath();
        } catch (Throwable ignored) { }
        return "null";
    }

    public static File logFile(Context ctx) {
        return new File(ctx.getFilesDir(), "haotian-mdns.log");
    }

    public static File successFile(Context ctx) {
        return new File(ctx.getFilesDir(), "haotian-mdns-success.json");
    }

    /** 写入私有 log 文件并同步 logcat，作为 mDNS 抓包记录。 */
    public static void appendEvent(Context ctx, String msg) {
        String line = new SimpleDateFormat("HH:mm:ss.SSS", Locale.US).format(new Date())
                + " " + msg;
        Log.i(TAG, msg);
        if (ctx == null) return;
        synchronized (LOCK) {
            try {
                File f = logFile(ctx);
                if (f.length() > 512 * 1024L) {
                    File old = new File(f.getParentFile(), "haotian-mdns.log.1");
                    if (old.exists()) old.delete();
                    f.renameTo(old);
                }
                FileOutputStream fos = new FileOutputStream(f, true);
                try {
                    fos.write((line + "\n").getBytes(StandardCharsets.UTF_8));
                } finally {
                    fos.close();
                }
            } catch (Throwable ignored) { }
            appendExternalLog(ctx, line);
        }
    }

    private static void writeFile(File f, byte[] data) {
        try {
            File dir = f.getParentFile();
            if (dir != null && !dir.exists()) dir.mkdirs();
            FileOutputStream fos = new FileOutputStream(f, false);
            try { fos.write(data); } finally { fos.close(); }
        } catch (Throwable ignored) { }
    }
}
