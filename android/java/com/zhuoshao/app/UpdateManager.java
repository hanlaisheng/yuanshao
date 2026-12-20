package com.zhuoshao.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.ProgressDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;

/**
 * 可选在线更新：只有用户在设置里手动点「检查更新」时才联网，平时完全离线。
 *
 * 2.1.1 起两条通道：
 *   1) 先查官方版本接口 https://api.hls.gt.tc/zhuoshao/version.json
 *      （latest_version / version_code / download_url / download_url_backup / sha256 / size / notes / force_update）
 *      用 version_code 比较新旧；force_update=true 时弹窗不可取消（仍可点「去下载页」用浏览器下载）；
 *      下载优先本地直链 download_url，失败自动改试 download_url_backup（GitHub）。
 *   2) 版本接口连不上 / 格式不对时，回退到原来的 GitHub Releases 最新版（api.github.com），逻辑与 2.1.0 相同。
 * 两条通道下载完都必须通过 SHA-256 校验（有 sha256 时）才调起安装器。
 */
public class UpdateManager {

    private static final String VERSION_JSON = "https://api.hls.gt.tc/zhuoshao/version.json";
    private static final String API_LATEST =
            "https://api.github.com/repos/hanlaisheng/zhuoshao/releases/latest";
    private static final String RELEASE_PAGE =
            "https://github.com/hanlaisheng/zhuoshao/releases/latest";

    private final Activity act;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private boolean busy = false;

    /** 两条通道归一化后的更新信息 */
    private static class Info {
        String latest = "";
        String notes = "";
        String primaryUrl = "";
        String backupUrl = "";
        String sha256 = "";     // 纯 64 位十六进制，小写；空表示没有
        long size = 0;
        int versionCode = 0;    // 0 表示未知，退回比较版本名
        boolean force = false;
    }

    public UpdateManager(Activity act) {
        this.act = act;
    }

    public String currentVersion() {
        return currentVersionName();
    }

    private String currentVersionName() {
        try {
            PackageInfo pi = act.getPackageManager()
                    .getPackageInfo(act.getPackageName(), 0);
            return pi.versionName == null ? "" : pi.versionName;
        } catch (Exception e) {
            return "";
        }
    }

    private int currentVersionCode() {
        try {
            PackageInfo pi = act.getPackageManager()
                    .getPackageInfo(act.getPackageName(), 0);
            if (Build.VERSION.SDK_INT >= 28) {
                return (int) pi.getLongVersionCode();
            }
            return pi.versionCode;
        } catch (Exception e) {
            return 0;
        }
    }

    public void check() {
        if (busy) return;
        busy = true;
        toast("正在检查更新…");
        new Thread(new Runnable() {
            @Override
            public void run() {
                Info info = null;
                try {
                    info = fromVersionJson();
                } catch (Throwable ignore) {
                    info = null;
                }
                if (info == null) {
                    try {
                        info = fromGithub();
                    } catch (Throwable ignore) {
                        info = null;
                    }
                }
                final Info fInfo = info;
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        busy = false;
                        if (fInfo == null) {
                            showError("检查更新失败，可能是网络不通，或版本服务暂时不可用。");
                            return;
                        }
                        onChecked(fInfo);
                    }
                });
            }
        }).start();
    }

    /** 通道 1：官方版本接口（大陆优先，说明与强制更新可由服务端控制） */
    private Info fromVersionJson() throws Exception {
        JSONObject j = new JSONObject(httpGet(VERSION_JSON, 6000, 10000));
        Info info = new Info();
        info.latest = clean(j.optString("latest_version", ""));
        info.versionCode = j.optInt("version_code", 0);
        info.primaryUrl = clean(j.optString("download_url", ""));
        info.backupUrl = clean(j.optString("download_url_backup", ""));
        info.sha256 = normSha(j.optString("sha256", ""));
        info.size = j.optLong("size", 0);
        info.notes = j.optString("notes", "");
        info.force = j.optBoolean("force_update", false);
        if (info.latest.length() == 0) throw new Exception("no latest_version");
        if (info.primaryUrl.length() == 0 && info.backupUrl.length() == 0) throw new Exception("no download url");
        if (info.primaryUrl.length() == 0) { info.primaryUrl = info.backupUrl; info.backupUrl = ""; }
        return info;
    }

    /** 通道 2：GitHub Releases 最新版（兜底） */
    private Info fromGithub() throws Exception {
        JSONObject rel = new JSONObject(httpGet(API_LATEST, 10000, 20000));
        String tag = rel.optString("tag_name", "");
        Info info = new Info();
        info.latest = clean(tag.startsWith("v") ? tag.substring(1) : tag);
        info.notes = rel.optString("body", "");
        info.force = false;
        JSONArray assets = rel.optJSONArray("assets");
        if (assets != null) {
            for (int i = 0; i < assets.length(); i++) {
                JSONObject a = assets.getJSONObject(i);
                if (a.optString("name", "").endsWith(".apk")) {
                    info.primaryUrl = clean(a.optString("browser_download_url", ""));
                    info.sha256 = normSha(a.optString("digest", ""));
                    info.size = a.optLong("size", 0);
                    break;
                }
            }
        }
        if (info.latest.length() == 0 || info.primaryUrl.length() == 0) throw new Exception("no apk asset");
        return info;
    }

    private void onChecked(final Info info) {
        String curName = currentVersionName();
        int curCode = currentVersionCode();
        boolean newer;
        if (info.versionCode > 0 && curCode > 0) {
            newer = info.versionCode > curCode
                    || (info.versionCode == curCode && compareVersion(info.latest, curName) > 0);
        } else {
            newer = compareVersion(info.latest, curName) > 0;
        }
        if (!newer) {
            new AlertDialog.Builder(act)
                    .setTitle("已是最新版本")
                    .setMessage("当前版本 " + curName + "，暂时没有更新。")
                    .setPositiveButton("好", null)
                    .show();
            return;
        }
        StringBuilder msg = new StringBuilder();
        msg.append("新版本 ").append(info.latest).append("（当前 ").append(curName).append("）");
        long mb = info.size > 0 ? info.size : 0;
        if (mb > 0) msg.append("\n安装包约 ").append(Math.round(mb / 1048576.0)).append(" MB");
        if (info.force) {
            msg.append("\n\n这是一次重要更新，建议尽快安装。也可以点「去下载页」用浏览器下载。");
        }
        if (info.notes != null && info.notes.trim().length() > 0) {
            String b = info.notes.trim();
            if (b.length() > 600) b = b.substring(0, 600) + "…";
            msg.append("\n\n").append(b);
        }
        AlertDialog.Builder b = new AlertDialog.Builder(act)
                .setTitle(info.force ? "重要更新" : "发现新版本")
                .setMessage(msg.toString())
                .setPositiveButton("下载并安装", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        download(info);
                    }
                });
        if (info.force) {
            b.setNegativeButton("去下载页", new DialogInterface.OnClickListener() {
                @Override
                public void onClick(DialogInterface d, int w) {
                    try {
                        act.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(RELEASE_PAGE)));
                    } catch (Exception ignore) {}
                }
            });
            b.setCancelable(false);
        } else {
            b.setNegativeButton("以后再说", null);
        }
        b.show();
    }

    private void download(final Info info) {
        if (busy) return;
        busy = true;
        final ProgressDialog pd = new ProgressDialog(act);
        pd.setTitle("正在下载更新");
        pd.setMessage("0%");
        pd.setCancelable(false);
        pd.show();
        new Thread(new Runnable() {
            @Override
            public void run() {
                String lastErr = "";
                String[] urls = info.backupUrl.length() > 0 && !info.backupUrl.equals(info.primaryUrl)
                        ? new String[]{info.primaryUrl, info.backupUrl}
                        : new String[]{info.primaryUrl};
                for (int attempt = 0; attempt < urls.length; attempt++) {
                    try {
                        downloadOnce(urls[attempt], info, pd, attempt > 0);
                        ui.post(new Runnable() {
                            @Override
                            public void run() {
                                busy = false;
                                pd.dismiss();
                                install();
                            }
                        });
                        return;
                    } catch (Exception e) {
                        lastErr = e.getMessage();
                        if (lastErr == null) lastErr = e.toString();
                    }
                }
                final String fe = lastErr;
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        busy = false;
                        pd.dismiss();
                        showError("下载失败或文件校验不通过，已取消安装。可以稍后重试，或到发布页手动下载。"
                                + (fe != null && fe.length() > 0 && !fe.contains("sha256") ? "\n（" + fe + "）" : ""));
                    }
                });
            }
        }).start();
    }

    private void downloadOnce(String url, Info info, ProgressDialog pd, final boolean isBackup) throws Exception {
        File out = new File(act.getCacheDir(), "update.apk");
        if (out.exists()) out.delete();
        if (isBackup) {
            ui.post(new Runnable() {
                @Override
                public void run() { pd.setMessage("主线路不可用，正在改走备用线路…"); }
            });
        }
        HttpURLConnection c = open(url);
        int code = c.getResponseCode();
        if (code != 200) throw new Exception("HTTP " + code);
        long total = c.getContentLength();
        InputStream in = c.getInputStream();
        FileOutputStream fo = new FileOutputStream(out);
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        byte[] buf = new byte[65536];
        long done = 0;
        int n;
        try {
            while ((n = in.read(buf)) > 0) {
                fo.write(buf, 0, n);
                md.update(buf, 0, n);
                done += n;
                if (total > 0) {
                    final int pct = (int) Math.min(100, done * 100 / total);
                    ui.post(new Runnable() {
                        @Override
                        public void run() { pd.setMessage(pct + "%"); }
                    });
                }
            }
            fo.flush();
        } finally {
            try { fo.close(); } catch (Exception ignore) {}
            try { in.close(); } catch (Exception ignore) {}
        }
        String got = toHex(md.digest());
        if (info.sha256.length() == 64) {
            if (!info.sha256.equals(got)) {
                out.delete();
                throw new Exception("sha256 mismatch");
            }
        } else if (info.size > 0 && done != info.size) {
            out.delete();
            throw new Exception("size mismatch");
        }
    }

    private void install() {
        if (Build.VERSION.SDK_INT >= 26
                && !act.getPackageManager().canRequestPackageInstalls()) {
            new AlertDialog.Builder(act)
                    .setTitle("需要允许安装")
                    .setMessage("第一次在应用内更新，需要在系统设置里允许掌勺安装应用。允许后回来再点一次「检查更新」即可。")
                    .setPositiveButton("去设置", new DialogInterface.OnClickListener() {
                        @Override
                        public void onClick(DialogInterface d, int w) {
                            Intent i = new Intent(
                                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                    Uri.parse("package:" + act.getPackageName()));
                            act.startActivity(i);
                        }
                    })
                    .setNegativeButton("取消", null)
                    .show();
            return;
        }
        Uri uri = Uri.parse("content://" + act.getPackageName()
                + ".apkprovider/update.apk");
        Intent i = new Intent(Intent.ACTION_VIEW);
        i.setDataAndType(uri, "application/vnd.android.package-archive");
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                | Intent.FLAG_ACTIVITY_NEW_TASK);
        act.startActivity(i);
    }

    private void showError(String msg) {
        new AlertDialog.Builder(act)
                .setTitle("更新")
                .setMessage(msg)
                .setPositiveButton("打开发布页", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        try {
                            act.startActivity(new Intent(Intent.ACTION_VIEW,
                                    Uri.parse(RELEASE_PAGE)));
                        } catch (Exception ignore) {}
                    }
                })
                .setNegativeButton("关闭", null)
                .show();
    }

    private void toast(final String s) {
        ui.post(new Runnable() {
            @Override
            public void run() {
                Toast.makeText(act, s, Toast.LENGTH_SHORT).show();
            }
        });
    }

    private HttpURLConnection open(String url) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(60000);
        c.setRequestProperty("User-Agent", "zhuoshao-app");
        c.setRequestProperty("Accept", "*/*");
        c.setInstanceFollowRedirects(true);
        return c;
    }

    private String httpGet(String url) throws Exception {
        return httpGet(url, 10000, 20000);
    }

    private String httpGet(String url, int connectMs, int readMs) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(connectMs);
        c.setReadTimeout(readMs);
        c.setRequestProperty("User-Agent", "zhuoshao-app");
        c.setRequestProperty("Accept", "application/json");
        c.setInstanceFollowRedirects(true);
        int code = c.getResponseCode();
        if (code != 200) throw new Exception("HTTP " + code);
        BufferedReader br = new BufferedReader(
                new InputStreamReader(c.getInputStream(), "UTF-8"));
        StringBuilder sb = new StringBuilder();
        String line;
        while ((line = br.readLine()) != null) sb.append(line);
        br.close();
        return sb.toString();
    }

    private static String clean(String s) {
        return s == null ? "" : s.trim();
    }

    /** 接受 "sha256:abcd..." 或裸 64 位十六进制，统一成小写裸串；其它返回空 */
    private static String normSha(String s) {
        if (s == null) return "";
        s = s.trim().toLowerCase();
        if (s.startsWith("sha256:")) s = s.substring(7).trim();
        return s.matches("[0-9a-f]{64}") ? s : "";
    }

    static int compareVersion(String a, String b) {
        String[] pa = a.split("\\."), pb = b.split("\\.");
        int len = Math.max(pa.length, pb.length);
        for (int i = 0; i < len; i++) {
            int va = i < pa.length ? parseInt(pa[i]) : 0;
            int vb = i < pb.length ? parseInt(pb[i]) : 0;
            if (va != vb) return va < vb ? -1 : 1;
        }
        return 0;
    }

    private static int parseInt(String s) {
        try {
            return Integer.parseInt(s.replaceAll("[^0-9].*$", ""));
        } catch (Exception e) {
            return 0;
        }
    }

    private static String toHex(byte[] bytes) {
        StringBuilder sb = new StringBuilder();
        for (byte b : bytes) sb.append(String.format("%02x", b & 0xff));
        return sb.toString();
    }
}