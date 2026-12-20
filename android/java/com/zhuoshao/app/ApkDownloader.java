package com.zhuoshao.app;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.RandomAccessFile;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.util.List;

/**
 * 2.2.0 纯 Java 的 APK 多源下载器（不依赖 Android API，可在普通 JVM 上做单测）：
 *   - 按顺序尝试多个下载源，任一失败自动换下一个源；
 *   - 断点续传：HTTP Range；换源续下（同一份文件的部分数据保留，从已有字节之后继续）；
 *   - 暂停 / 继续 / 取消；
 *   - 无论哪个源，全部下完后必须通过 SHA-256（以及版本信息给出的大小）校验才算成功；
 *     校验失败会删除文件并换下一个源。镜像只解决可用性，永远不是信任根。
 * 界面回调由调用方负责切回主线程。
 */
public class ApkDownloader {

    public static class Source {
        public final String name;
        public final String url;
        public final boolean mirror;

        public Source(String name, String url, boolean mirror) {
            this.name = name == null || name.length() == 0 ? hostOf(url) : name;
            this.url = url;
            this.mirror = mirror;
        }

        static String hostOf(String url) {
            try {
                String h = new URL(url).getHost();
                return h == null ? "下载源" : h;
            } catch (Exception e) {
                return "下载源";
            }
        }
    }

    public static abstract class Listener {
        /** 开始使用第 idx 个源（从 1 开始）；prevError 非空表示上一个源失败后切换过来 */
        public void onSource(int idx, int count, Source src, String prevError) {}
        /** 进度回调（约每 200ms 一次）：done/total 字节，speed 字节/秒，eta 秒（未知为 -1） */
        public void onProgress(int idx, int count, Source src, long done, long total, double speedBps, long etaSec) {}
        /** 暂停状态变化 */
        public void onPaused(boolean paused, long done, long total) {}
        /** 全部字节下完，开始校验 SHA-256 */
        public void onVerifying() {}
    }

    public static class Result {
        public boolean ok;
        public boolean cancelled;
        public boolean pausedAtEnd; // 不用于成功路径，保留
        public String error = "";
        public String usedSourceName = "";
        public File file;
    }

    private final File file;
    private final String expectedSha; // 小写 64 位；必须提供
    private final long expectedSize;  // 0 表示未知
    private final List<Source> sources;
    private final Listener listener;

    private final Object lock = new Object();
    private volatile boolean paused = false;
    private volatile boolean cancelled = false;
    private volatile HttpURLConnection current = null;

    public ApkDownloader(File file, String sha256, long size, List<Source> sources, Listener listener) {
        this.file = file;
        this.expectedSha = sha256 == null ? "" : sha256.trim().toLowerCase();
        this.expectedSize = Math.max(0, size);
        this.sources = sources;
        this.listener = listener == null ? new Listener() {} : listener;
    }

    public void pause() {
        synchronized (lock) {
            if (cancelled || paused) return;
            paused = true;
        }
        disconnectCurrent();
    }

    public void resume() {
        synchronized (lock) {
            if (!paused) return;
            paused = false;
            lock.notifyAll();
        }
    }

    public void cancel() {
        cancelled = true;
        synchronized (lock) {
            paused = false;
            lock.notifyAll();
        }
        disconnectCurrent();
    }

    public boolean isPaused() { return paused; }
    public long doneBytes() { return file == null ? 0 : file.length(); }

    private void disconnectCurrent() {
        HttpURLConnection c = current;
        if (c != null) {
            try { c.disconnect(); } catch (Throwable ignored) {}
        }
    }

    /** 返回 true 表示可以继续（未取消）；阻塞直到恢复或取消 */
    private boolean waitIfPaused() {
        synchronized (lock) {
            if (paused && !cancelled) {
                listener.onPaused(true, file.length(), expectedSize);
                while (paused && !cancelled) {
                    try { lock.wait(200); } catch (InterruptedException ignored) {}
                }
                listener.onPaused(false, file.length(), expectedSize);
            }
            return !cancelled;
        }
    }

    public Result run() {
        Result res = new Result();
        res.file = file;
        if (expectedSha.length() != 64 || !expectedSha.matches("[0-9a-f]{64}")) {
            res.error = "版本信息缺少有效的 SHA-256 校验值，已取消更新";
            return res;
        }
        if (sources == null || sources.isEmpty()) {
            res.error = "没有可用的下载源";
            return res;
        }
        try {
            // 上次已下完但还没来得及安装：先校验复用，校验不过就删掉重下
            if (file.exists() && file.length() > 0) {
                if (expectedSize > 0 && file.length() > expectedSize) {
                    file.delete();
                } else if (expectedSize > 0 && file.length() == expectedSize) {
                    listener.onVerifying();
                    if (expectedSha.equals(sha256(file))) {
                        res.ok = true;
                        res.usedSourceName = "已下载完成的安装包";
                        return res;
                    }
                    file.delete();
                }
            }
            if (expectedSize > 0 && file.length() > expectedSize) file.delete();

            String lastErr = "";
            for (int i = 0; i < sources.size(); i++) {
                if (cancelled) {
                    res.cancelled = true;
                    res.error = "已取消下载";
                    return res;
                }
                Source src = sources.get(i);
                listener.onSource(i + 1, sources.size(), src, i == 0 ? null : lastErr);
                try {
                    pullFromSource(src, i + 1, sources.size());
                    if (cancelled) {
                        res.cancelled = true;
                        res.error = "已取消下载";
                        return res;
                    }
                    // 校验：大小 + SHA-256
                    listener.onVerifying();
                    long len = file.length();
                    if (expectedSize > 0 && len != expectedSize) {
                        file.delete();
                        throw new IOException("文件大小校验不通过（" + len + " / " + expectedSize + "）");
                    }
                    String got = sha256(file);
                    if (!expectedSha.equals(got)) {
                        file.delete();
                        throw new IOException("SHA-256 校验不通过");
                    }
                    res.ok = true;
                    res.usedSourceName = src.name;
                    res.error = "";
                    return res;
                } catch (Throwable e) {
                    if (cancelled) {
                        res.cancelled = true;
                        res.error = "已取消下载";
                        return res;
                    }
                    String m = e.getMessage();
                    if (m == null || m.length() == 0) m = e.getClass().getSimpleName();
                    lastErr = src.name + "：" + m;
                    // 网络失败保留已下部分，换下一个源从已有字节之后续下
                }
            }
            res.error = lastErr.length() > 0 ? lastErr : "所有下载源都失败了";
            return res;
        } catch (Throwable t) {
            res.error = t.getMessage() == null ? t.toString() : t.getMessage();
            return res;
        }
    }

    private HttpURLConnection open(String url, long pos) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(30000);
        c.setInstanceFollowRedirects(true);
        c.setRequestProperty("User-Agent",
                "Mozilla/5.0 (Linux; Android 14; Pixel 5) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36");
        c.setRequestProperty("Accept", "application/octet-stream,application/vnd.android.package-archive,*/*");
        if (pos > 0) c.setRequestProperty("Range", "bytes=" + pos + "-");
        return c;
    }

    private void pullFromSource(Source src, int idx, int count) throws Exception {
        int sameSourceRetries = 0;
        while (true) {
            if (cancelled) return;
            if (!waitIfPaused()) return;
            long pos = file.length();
            if (expectedSize > 0 && pos > expectedSize) {
                file.delete();
                pos = 0;
            }
            if (expectedSize > 0 && pos == expectedSize) return;

            HttpURLConnection c = open(src.url, pos);
            current = c;
            try {
                int code = c.getResponseCode();
                if (code == 416) {
                    // Range 不被接受或已下完
                    if (expectedSize > 0 && pos == expectedSize) return;
                    file.delete();
                    if (sameSourceRetries < 1) { sameSourceRetries++; continue; }
                    throw new IOException("HTTP 416");
                }
                if (code != 200 && code != 206) throw new IOException("HTTP " + code);
                String ct = c.getContentType();
                if (ct != null && ct.toLowerCase().contains("text/html")) {
                    throw new IOException("返回了网页而不是安装包");
                }
                long total = -1;
                if (code == 206) {
                    String cr = c.getHeaderField("Content-Range"); // bytes start-end/total
                    long[] parsed = parseContentRange(cr);
                    if (parsed == null) throw new IOException("续传响应缺少 Content-Range");
                    if (parsed[0] != pos) {
                        file.delete();
                        throw new IOException("续传区间不一致");
                    }
                    total = parsed[2];
                } else {
                    // 200：服务器忽略 Range 或本来就是从头下
                    if (pos > 0) {
                        file.delete();
                        pos = 0;
                    }
                    String cl = c.getHeaderField("Content-Length");
                    if (cl != null) {
                        try { total = Long.parseLong(cl.trim()); } catch (Exception ignored) {}
                    }
                }
                if (expectedSize > 0 && total > 0 && total != expectedSize) {
                    throw new IOException("文件大小与版本信息不一致（" + total + " / " + expectedSize + "）");
                }
                long progTotal = expectedSize > 0 ? expectedSize : total;

                RandomAccessFile raf = null;
                InputStream in = null;
                try {
                    raf = new RandomAccessFile(file, "rw");
                    raf.seek(pos);
                    in = c.getInputStream();
                    byte[] buf = new byte[65536];
                    long sessionStart = pos;
                    long lastT = System.currentTimeMillis();
                    long lastB = pos;
                    double speed = 0;
                    long lastCb = 0;
                    boolean hitPause = false;
                    while (!cancelled) {
                        if (paused) { hitPause = true; break; }
                        int n;
                        try {
                            n = in.read(buf);
                        } catch (IOException ioe) {
                            if (cancelled) return;
                            if (paused) { hitPause = true; break; }
                            throw ioe;
                        }
                        if (n < 0) break;
                        if (n == 0) continue;
                        raf.write(buf, 0, n);
                        pos += n;
                        long now = System.currentTimeMillis();
                        if (now - lastT >= 1000) {
                            double inst = (pos - lastB) * 1000.0 / (now - lastT);
                            speed = speed <= 0 ? inst : speed * 0.65 + inst * 0.35;
                            lastT = now;
                            lastB = pos;
                        }
                        if (now - lastCb >= 200) {
                            lastCb = now;
                            double sp = speed > 0 ? speed : 0;
                            long eta = (progTotal > 0 && sp > 0) ? (long) Math.max(0, (progTotal - pos) / sp) : -1;
                            listener.onProgress(idx, count, src, pos, progTotal, sp, eta);
                        }
                    }
                    if (!cancelled && !hitPause && !paused) {
                        double sp = 0;
                        long now = System.currentTimeMillis();
                        if (now > lastT) sp = (pos - lastB) * 1000.0 / (now - lastT);
                        if (sp > 0) {
                            long eta = (progTotal > 0) ? (long) Math.max(0, (progTotal - pos) / sp) : -1;
                            listener.onProgress(idx, count, src, pos, progTotal, sp, eta);
                        } else {
                            listener.onProgress(idx, count, src, pos, progTotal, 0, -1);
                        }
                    }
                    if (cancelled) return;
                    if (hitPause || paused) {
                        // 回到外层 waitIfPaused，恢复后从已有字节处 Range 续下
                        sameSourceRetries = 0;
                        continue;
                    }
                    // 正常读完：确认是否真的下满
                    if (total > 0 && pos < total) {
                        if (pos > sessionStart && sameSourceRetries < 2) {
                            sameSourceRetries++;
                            continue; // 同源续传重试
                        }
                        throw new IOException("连接提前中断");
                    }
                    if (total <= 0 && expectedSize > 0 && pos < expectedSize) {
                        if (pos > sessionStart && sameSourceRetries < 2) {
                            sameSourceRetries++;
                            continue;
                        }
                        throw new IOException("连接提前中断");
                    }
                    return;
                } finally {
                    if (in != null) { try { in.close(); } catch (Exception ignored) {} }
                    if (raf != null) { try { raf.close(); } catch (Exception ignored) {} }
                }
            } catch (IOException e) {
                if (cancelled) return;
                if (paused) { continue; } // 恢复后重开 Range
                throw e;
            } finally {
                current = null;
                try { c.disconnect(); } catch (Exception ignored) {}
            }
        }
    }

    /** 解析 "bytes start-end/total"；total 可能是 * → -1 */
    static long[] parseContentRange(String h) {
        if (h == null) return null;
        try {
            String s = h.trim();
            if (!s.toLowerCase().startsWith("bytes ")) return null;
            s = s.substring(6).trim();
            int slash = s.indexOf('/');
            String range = slash >= 0 ? s.substring(0, slash) : s;
            String tot = slash >= 0 ? s.substring(slash + 1) : "*";
            int dash = range.indexOf('-');
            if (dash < 0) return null;
            long a = Long.parseLong(range.substring(0, dash).trim());
            long b = Long.parseLong(range.substring(dash + 1).trim());
            long t = tot.equals("*") ? -1 : Long.parseLong(tot.trim());
            return new long[]{a, b, t};
        } catch (Exception e) {
            return null;
        }
    }

    public static String sha256(File f) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        InputStream in = new java.io.FileInputStream(f);
        try {
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) > 0) md.update(buf, 0, n);
        } finally {
            try { in.close(); } catch (Exception ignored) {}
        }
        byte[] d = md.digest();
        StringBuilder sb = new StringBuilder();
        for (byte b : d) sb.append(String.format("%02x", b & 0xff));
        return sb.toString();
    }
}