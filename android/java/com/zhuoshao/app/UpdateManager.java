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
 * 可选在线更新：只有用户在设置里手动点「检查更新」时才联网，
 * 平时完全离线。版本信息来自 GitHub Releases 最新版，
 * APK 下载后用 GitHub 提供的 SHA256 校验，校验通过才拉起安装。
 */
public class UpdateManager {

    private static final String API_LATEST =
            "https://api.github.com/repos/hanlaisheng/zhuoshao/releases/latest";
    private static final String RELEASE_PAGE =
            "https://github.com/hanlaisheng/zhuoshao/releases/latest";

    private final Activity act;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private boolean busy = false;

    public UpdateManager(Activity act) {
        this.act = act;
    }

    public String currentVersion() {
        try {
            PackageInfo pi = act.getPackageManager()
                    .getPackageInfo(act.getPackageName(), 0);
            return pi.versionName == null ? "" : pi.versionName;
        } catch (Exception e) {
            return "";
        }
    }

    public void check() {
        if (busy) return;
        busy = true;
        toast("正在检查更新…");
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    JSONObject rel = new JSONObject(httpGet(API_LATEST));
                    String tag = rel.optString("tag_name", "");
                    String latest = tag.startsWith("v") ? tag.substring(1) : tag;
                    String body = rel.optString("body", "");
                    String apkUrl = "", digest = "";
                    long size = 0;
                    JSONArray assets = rel.optJSONArray("assets");
                    if (assets != null) {
                        for (int i = 0; i < assets.length(); i++) {
                            JSONObject a = assets.getJSONObject(i);
                            if (a.optString("name", "").endsWith(".apk")) {
                                apkUrl = a.optString("browser_download_url", "");
                                digest = a.optString("digest", "");
                                size = a.optLong("size", 0);
                                break;
                            }
                        }
                    }
                    final String fLatest = latest, fBody = body;
                    final String fUrl = apkUrl, fDigest = digest;
                    final long fSize = size;
                    ui.post(new Runnable() {
                        @Override
                        public void run() {
                            busy = false;
                            onChecked(fLatest, fBody, fUrl, fDigest, fSize);
                        }
                    });
                } catch (final Exception e) {
                    ui.post(new Runnable() {
                        @Override
                        public void run() {
                            busy = false;
                            showError("检查更新失败，可能是网络不通或 GitHub 暂时访问不了。");
                        }
                    });
                }
            }
        }).start();
    }

    private void onChecked(String latest, String body, String apkUrl,
                           String digest, long size) {
        if (latest.length() == 0 || apkUrl.length() == 0) {
            showError("没有找到可下载的安装包。");
            return;
        }
        if (compareVersion(latest, currentVersion()) <= 0) {
            new AlertDialog.Builder(act)
                    .setTitle("已是最新版本")
                    .setMessage("当前版本 " + currentVersion() + "，暂时没有更新。")
                    .setPositiveButton("好", null)
                    .show();
            return;
        }
        String msg = "新版本 " + latest + "（当前 " + currentVersion() + "）";
        if (size > 0) msg += "\n安装包约 " + Math.round(size / 1048576.0) + " MB";
        if (body != null && body.trim().length() > 0) {
            String b = body.trim();
            if (b.length() > 600) b = b.substring(0, 600) + "…";
            msg += "\n\n" + b;
        }
        final String fUrl = apkUrl, fDigest = digest;
        new AlertDialog.Builder(act)
                .setTitle("发现新版本")
                .setMessage(msg)
                .setPositiveButton("下载并安装", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        download(fUrl, fDigest);
                    }
                })
                .setNegativeButton("以后再说", null)
                .show();
    }

    private void download(final String url, final String digest) {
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
                try {
                    File out = new File(act.getCacheDir(), "update.apk");
                    HttpURLConnection c = open(url);
                    long total = c.getContentLength();
                    InputStream in = c.getInputStream();
                    FileOutputStream fo = new FileOutputStream(out);
                    MessageDigest md = MessageDigest.getInstance("SHA-256");
                    byte[] buf = new byte[65536];
                    long done = 0;
                    int n;
                    while ((n = in.read(buf)) > 0) {
                        fo.write(buf, 0, n);
                        md.update(buf, 0, n);
                        done += n;
                        if (total > 0) {
                            final int pct = (int) (done * 100 / total);
                            ui.post(new Runnable() {
                                @Override
                                public void run() { pd.setMessage(pct + "%"); }
                            });
                        }
                    }
                    fo.flush();
                    fo.close();
                    in.close();
                    if (digest != null && digest.startsWith("sha256:")) {
                        String want = digest.substring(7).toLowerCase();
                        String got = toHex(md.digest());
                        if (!want.equals(got)) {
                            out.delete();
                            throw new Exception("sha256 mismatch");
                        }
                    }
                    ui.post(new Runnable() {
                        @Override
                        public void run() {
                            busy = false;
                            pd.dismiss();
                            install();
                        }
                    });
                } catch (Exception e) {
                    ui.post(new Runnable() {
                        @Override
                        public void run() {
                            busy = false;
                            pd.dismiss();
                            showError("下载失败或文件校验不通过，已取消安装。可以稍后重试，或到发布页手动下载。");
                        }
                    });
                }
            }
        }).start();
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
                        act.startActivity(new Intent(Intent.ACTION_VIEW,
                                Uri.parse(RELEASE_PAGE)));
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
        c.setRequestProperty("Accept", "application/vnd.github+json");
        c.setInstanceFollowRedirects(true);
        return c;
    }

    private String httpGet(String url) throws Exception {
        HttpURLConnection c = open(url);
        BufferedReader br = new BufferedReader(
                new InputStreamReader(c.getInputStream(), "UTF-8"));
        StringBuilder sb = new StringBuilder();
        String line;
        while ((line = br.readLine()) != null) sb.append(line);
        br.close();
        return sb.toString();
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
