package com.zhuoshao.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.graphics.Color;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 可选在线更新（2.2.0 重构）：
 *   - 自动检查更新（仅查版本号）：默认开，24 小时最多一次，失败静默；只请求 version.json，不带任何用户标识；
 *     关闭后绝不自动联网。结果写入 SharedPreferences，供前端在设置入口与检查更新行显示红点 +「新版本 vX」文字徽标。
 *   - 手动检查：先查官方 version.json（含 download_urls 多源列表 / mirror_prefixes 远程配置），失败回退 GitHub Releases；
 *     发现新版本可「以后再说」（该版本不再提醒，更高版本再提醒）；force_update=true 不可忽略、弹窗不可取消。
 *   - 下载：ApkDownloader 多源依次尝试、断点续传、换源续下、暂停/继续、移动网络二次确认、进度/速度/剩余时间；
 *     无论哪个源，最后都必须通过 version.json / GitHub digest 给出的 SHA-256 校验才安装。
 */
public class UpdateManager {

    private static final String VERSION_JSON = AppConfig.VERSION_JSON_URL;
    private static final String API_LATEST = AppConfig.GITHUB_LATEST_API;
    private static final String RELEASE_PAGE = AppConfig.RELEASE_PAGE;
    private static final String PREF = "zhuoshao_update";

    private static final Object LOCK = new Object();
    private static boolean sChecking = false;
    private static boolean sDownloading = false;
    private static ApkDownloader sDownloader = null;

    /** 2.6.0：是否正在检查/下载更新；用于回到前台时判断能否安全清掉已用完的 update.apk */
    public static boolean isBusy() {
        synchronized (LOCK) {
            return sChecking || sDownloading || sDownloader != null;
        }
    }

    private final Activity act;
    private final Handler ui = new Handler(Looper.getMainLooper());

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
        List<ApkDownloader.Source> sources = new ArrayList<>();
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

    private SharedPreferences sp() {
        return act.getApplicationContext().getSharedPreferences(PREF, Context.MODE_PRIVATE);
    }

    private boolean autoEnabled() {
        return sp().getBoolean("auto_check", true);
    }

    private boolean mirrorEnabled() {
        return sp().getBoolean("mirror_accel", true);
    }

    /** 前端把设置里的「自动检查更新」「使用镜像源加速」同步给原生层（原生层持久化，关掉后绝不自动联网） */
    public void setPrefs(boolean auto, boolean mirror) {
        sp().edit().putBoolean("auto_check", auto).putBoolean("mirror_accel", mirror).apply();
    }

    /* ======================= 状态（红点 / 徽标） ======================= */

    /** 返回给前端的更新状态 JSON；前端只渲染，不自己判断新旧 */
    public String getState() {
        try {
            String curName = currentVersionName();
            int curCode = currentVersionCode();
            SharedPreferences p = sp();
            Info info = loadStored();
            boolean newer = info != null && isNewer(info, curName, curCode);
            boolean force = newer && info.force;
            boolean ignored = newer && !force && isIgnored(info);
            JSONObject j = new JSONObject();
            j.put("current", curName);
            j.put("code", curCode);
            j.put("auto", autoEnabled());
            j.put("mirror", mirrorEnabled());
            j.put("latest", info == null ? "" : info.latest);
            j.put("latestCode", info == null ? 0 : info.versionCode);
            j.put("notes", info == null ? "" : info.notes);
            j.put("size", info == null ? 0 : info.size);
            j.put("hasUpdate", newer);
            j.put("force", force);
            j.put("ignored", ignored);
            j.put("badge", newer && (force || !ignored));
            j.put("lastSuccess", p.getLong("last_success", 0));
            j.put("lastAttempt", p.getLong("last_attempt", 0));
            return j.toString();
        } catch (Throwable t) {
            return "{\"hasUpdate\":false,\"badge\":false}";
        }
    }

    private boolean isNewer(Info info, String curName, int curCode) {
        if (info == null || info.latest == null || info.latest.length() == 0) return false;
        if (info.versionCode > 0 && curCode > 0) {
            return info.versionCode > curCode
                    || (info.versionCode == curCode && compareVersion(info.latest, curName) > 0);
        }
        return compareVersion(info.latest, curName) > 0;
    }

    private boolean isIgnored(Info info) {
        SharedPreferences p = sp();
        String iv = p.getString("ignored_version", "");
        int ic = p.getInt("ignored_code", 0);
        if (iv.length() == 0) return false;
        if (!iv.equals(info.latest)) return false;
        if (info.versionCode > 0 && ic > 0 && ic != info.versionCode) return false;
        return true;
    }

    private void rememberIgnored(Info info) {
        sp().edit().putString("ignored_version", info.latest)
                .putInt("ignored_code", info.versionCode).apply();
    }

    private void pushState() {
        try {
            String s = getState();
            MainActivity.callJs("window.__updateState&&window.__updateState(" + JSONObject.quote(s) + ")");
        } catch (Throwable ignored) {
        }
    }

    private Info loadStored() {
        try {
            String raw = sp().getString("latest_json", "");
            if (raw == null || raw.length() == 0) return null;
            return infoFromJson(new JSONObject(raw));
        } catch (Throwable t) {
            return null;
        }
    }

    private void storeInfo(Info info) {
        long now = System.currentTimeMillis();
        SharedPreferences.Editor e = sp().edit().putLong("last_attempt", now);
        if (info != null) {
            e.putLong("last_success", now);
            try { e.putString("latest_json", infoToJson(info).toString()); } catch (Throwable ignored) {}
        }
        e.apply();
    }

    private static JSONObject infoToJson(Info info) throws Exception {
        JSONObject o = new JSONObject();
        o.put("latest", info.latest);
        o.put("code", info.versionCode);
        o.put("notes", info.notes == null ? "" : info.notes);
        o.put("sha256", info.sha256);
        o.put("size", info.size);
        o.put("force", info.force);
        o.put("primary", info.primaryUrl);
        o.put("backup", info.backupUrl);
        JSONArray arr = new JSONArray();
        for (ApkDownloader.Source s : info.sources) {
            JSONObject so = new JSONObject();
            so.put("name", s.name);
            so.put("url", s.url);
            so.put("mirror", s.mirror);
            arr.put(so);
        }
        o.put("sources", arr);
        return o;
    }

    private static Info infoFromJson(JSONObject o) throws Exception {
        Info info = new Info();
        info.latest = clean(o.optString("latest", ""));
        info.versionCode = o.optInt("code", 0);
        info.notes = o.optString("notes", "");
        info.sha256 = normSha(o.optString("sha256", ""));
        info.size = o.optLong("size", 0);
        info.force = o.optBoolean("force", false);
        info.primaryUrl = clean(o.optString("primary", ""));
        info.backupUrl = clean(o.optString("backup", ""));
        JSONArray arr = o.optJSONArray("sources");
        if (arr != null) {
            for (int i = 0; i < arr.length(); i++) {
                JSONObject so = arr.getJSONObject(i);
                String u = clean(so.optString("url", ""));
                if (u.length() == 0) continue;
                info.sources.add(new ApkDownloader.Source(so.optString("name", ""), u, so.optBoolean("mirror", false)));
            }
        }
        return info;
    }

    /* ======================= 检查更新 ======================= */

    /** 启动或进入设置/关于时的静默检查：24 小时内不重复，失败静默，只查版本号 */
    public void silentCheck() {
        if (!autoEnabled()) return;
        final SharedPreferences p = sp();
        long now = System.currentTimeMillis();
        synchronized (LOCK) {
            if (sChecking || sDownloading) return;
            long last = p.getLong("last_attempt", 0);
            if (last > 0) {
                if (now >= last && now - last < AppConfig.AUTO_CHECK_INTERVAL_MS) return;
                if (last > now && last - now < 86400000L) return; // 时钟被调回也不重复
            }
            p.edit().putLong("last_attempt", now).apply();
            sChecking = true;
        }
        new Thread(new Runnable() {
            @Override
            public void run() {
                Info info = null;
                try { info = fromVersionJson(); } catch (Throwable ignore) { info = null; }
                if (info == null) {
                    try { info = fromGithub(); } catch (Throwable ignore) { info = null; }
                }
                if (info != null) storeInfo(info);
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        synchronized (LOCK) { sChecking = false; }
                        pushState();
                    }
                });
            }
        }).start();
    }

    /** 用户手动点「检查更新」：不受 24 小时限制，也不用自动开关约束（显式操作） */
    public void check() {
        synchronized (LOCK) {
            if (sDownloading) {
                toast("正在下载更新，请稍候…");
                return;
            }
            if (sChecking) {
                toast("正在检查更新…");
                return;
            }
            sChecking = true;
        }
        toast("正在检查更新…");
        new Thread(new Runnable() {
            @Override
            public void run() {
                Info info = null;
                try { info = fromVersionJson(); } catch (Throwable ignore) { info = null; }
                if (info == null) {
                    try { info = fromGithub(); } catch (Throwable ignore) { info = null; }
                }
                final Info fInfo = info;
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        synchronized (LOCK) { sChecking = false; }
                        if (fInfo == null) {
                            pushState();
                            showError("检查更新失败，可能是网络不通，或版本服务暂时不可用。");
                            return;
                        }
                        storeInfo(fInfo);
                        pushState();
                        onChecked(fInfo);
                    }
                });
            }
        }).start();
    }

    /** 通道 1：官方版本接口（大陆优先；download_urls / mirror_prefixes 可远程配置源列表） */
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
        if (info.sha256.length() != 64) throw new Exception("no sha256");
        String[] prefixes = parsePrefixes(j.optJSONArray("mirror_prefixes"));
        info.sources = buildSources(j.optJSONArray("download_urls"), info.primaryUrl, info.backupUrl,
                info.latest, prefixes);
        if (info.sources.isEmpty()) throw new Exception("no download url");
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
        if (info.sha256.length() != 64) throw new Exception("no sha256 digest");
        info.sources = buildSources(null, "", info.primaryUrl, info.latest, AppConfig.DEFAULT_MIRROR_PREFIXES);
        return info;
    }

    /** version.json 的 mirror_prefixes；缺省用内置默认；显式空数组表示不用镜像 */
    private static String[] parsePrefixes(JSONArray a) {
        if (a == null) return AppConfig.DEFAULT_MIRROR_PREFIXES;
        List<String> out = new ArrayList<>();
        for (int i = 0; i < a.length(); i++) {
            String s = clean(a.optString(i, ""));
            if (s.length() > 0) out.add(s);
        }
        return out.toArray(new String[0]);
    }

    /**
     * 生成有序下载源列表：
     *   - 若 version.json 给了 download_urls：按它给的顺序（字符串或 {url,name,mirror} 对象）；
     *   - 否则：1) 官方国内直链 download_url  2) 国内镜像（前缀 + GitHub 直链）  3) GitHub Release 直链。
     * 兼容旧字段 download_url / download_url_backup。
     */
    private static List<ApkDownloader.Source> buildSources(JSONArray urls, String primary, String backup,
                                                           String latest, String[] mirrorPrefixes) {
        List<ApkDownloader.Source> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        if (urls != null && urls.length() > 0) {
            for (int i = 0; i < urls.length(); i++) {
                Object item = urls.opt(i);
                String u = "";
                String name = "";
                boolean mirror = false;
                if (item instanceof JSONObject) {
                    JSONObject o = (JSONObject) item;
                    u = clean(o.optString("url", ""));
                    name = clean(o.optString("name", ""));
                    mirror = o.has("mirror") ? o.optBoolean("mirror", false) : inferMirror(u);
                } else if (item != null) {
                    u = clean(String.valueOf(item));
                    mirror = inferMirror(u);
                }
                if (u.length() == 0 || !seen.add(u)) continue;
                out.add(new ApkDownloader.Source(name.length() > 0 ? name : defaultName(u, mirror), u, mirror));
            }
        }
        if (out.isEmpty()) {
            if (primary.length() > 0 && seen.add(primary)) {
                out.add(new ApkDownloader.Source("官方国内直链", primary, false));
            }
            String gh = backup;
            if (gh.length() == 0 && latest.length() > 0) {
                gh = AppConfig.GITHUB_REPO + "/releases/download/v" + latest + "/yuanshao-" + latest + ".apk";
            }
            if (gh.length() > 0 && mirrorPrefixes != null) {
                for (String pre : mirrorPrefixes) {
                    if (pre == null || pre.length() == 0) continue;
                    String u = pre.endsWith("/") ? pre + gh : pre + "/" + gh;
                    if (seen.add(u)) {
                        out.add(new ApkDownloader.Source("镜像 " + hostOf(pre), u, true));
                    }
                }
            }
            if (gh.length() > 0 && seen.add(gh)) {
                out.add(new ApkDownloader.Source("GitHub Release", gh, false));
            }
        }
        return out;
    }

    /** 官方源白名单之外的都当作镜像（第三方代理） */
    private static boolean inferMirror(String url) {
        String h = hostOf(url).toLowerCase(Locale.ROOT);
        if (h.length() == 0) return false;
        if (h.equals("github.com") || h.endsWith(".github.com") || h.endsWith(".githubusercontent.com")) return false;
        if (h.contains("hls.gt.tc")) return false;
        return true;
    }

    private static String defaultName(String url, boolean mirror) {
        String h = hostOf(url);
        if (!mirror) {
            if (h.equals("github.com")) return "GitHub Release";
            if (h.contains("hls.gt.tc")) return "官方国内直链";
            return h.length() > 0 ? h : "下载源";
        }
        return "镜像 " + h;
    }

    private static String hostOf(String url) {
        try {
            String h = new URL(url).getHost();
            return h == null ? "" : h;
        } catch (Exception e) {
            return "";
        }
    }

    private void onChecked(final Info info) {
        String curName = currentVersionName();
        int curCode = currentVersionCode();
        if (!isNewer(info, curName, curCode)) {
            new AlertDialog.Builder(act)
                    .setTitle("已是最新版本")
                    .setMessage("当前版本 " + curName + "，暂时没有更新。")
                    .setPositiveButton("好", null)
                    .show();
            return;
        }
        StringBuilder msg = new StringBuilder();
        msg.append("新版本 ").append(info.latest).append("（当前 ").append(curName).append("）");
        if (info.size > 0) msg.append("\n安装包约 ").append(Math.round(info.size / 1048576.0)).append(" MB");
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
                        requestDownload(info);
                    }
                });
        if (info.force) {
            b.setNegativeButton("去下载页", new DialogInterface.OnClickListener() {
                @Override
                public void onClick(DialogInterface d, int w) {
                    openReleasePage();
                }
            });
            b.setCancelable(false);
        } else {
            b.setNegativeButton("以后再说", new DialogInterface.OnClickListener() {
                @Override
                public void onClick(DialogInterface d, int w) {
                    rememberIgnored(info);
                    pushState();
                    toast("已忽略 v" + info.latest + "，更高版本会再提醒");
                }
            });
        }
        b.show();
    }

    private void openReleasePage() {
        try {
            act.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(RELEASE_PAGE)));
        } catch (Exception ignore) {
        }
    }

    /* ======================= 下载（多源 / 续传 / 暂停） ======================= */

    /** 移动网络下载前二次确认；确认后进入下载界面 */
    private void requestDownload(final Info info) {
        if (info.sha256 == null || info.sha256.length() != 64) {
            showError("版本信息缺少 SHA-256 校验值，已取消下载。");
            return;
        }
        List<ApkDownloader.Source> list = effectiveSources(info);
        if (list.isEmpty()) {
            showError("没有可用的下载源。");
            return;
        }
        if (isMobileData(act)) {
            String mb = info.size > 0 ? ("约 " + Math.round(info.size / 1048576.0) + " MB") : "较大";
            new AlertDialog.Builder(act)
                    .setTitle("正在使用移动网络")
                    .setMessage("当前没有连接 Wi-Fi，下载安装包将消耗移动数据流量（" + mb + "）。\n\n是否继续下载？")
                    .setPositiveButton("继续下载", new DialogInterface.OnClickListener() {
                        @Override
                        public void onClick(DialogInterface d, int w) {
                            beginDownload(info);
                        }
                    })
                    .setNegativeButton("取消", null)
                    .show();
            return;
        }
        beginDownload(info);
    }

    /** 按当前「使用镜像源加速」开关过滤候选源（关闭时去掉全部 mirror 源） */
    private List<ApkDownloader.Source> effectiveSources(Info info) {
        List<ApkDownloader.Source> list = new ArrayList<>();
        boolean useMirror = mirrorEnabled();
        for (ApkDownloader.Source s : info.sources) {
            if (s.mirror && !useMirror) continue;
            list.add(s);
        }
        if (list.isEmpty()) {
            // 极端情况：版本信息里全是镜像且用户关了镜像，回退官方/GitHub 字段
            if (info.primaryUrl.length() > 0) list.add(new ApkDownloader.Source("官方直链", info.primaryUrl, false));
            else if (info.backupUrl.length() > 0) list.add(new ApkDownloader.Source("GitHub Release", info.backupUrl, false));
        }
        return list;
    }

    private File updateFile() {
        return new File(act.getCacheDir(), "update.apk");
    }

    private File metaFile() {
        return new File(act.getCacheDir(), "update.apk.meta");
    }

    private void prepareMeta(Info info) {
        File mf = metaFile();
        String want = info.sha256 + "|" + info.size;
        String have = "";
        try {
            if (mf.exists()) {
                byte[] b = new byte[(int) Math.min(256, mf.length())];
                java.io.FileInputStream in = new java.io.FileInputStream(mf);
                int n = in.read(b); in.close();
                if (n > 0) have = new String(b, 0, n, "UTF-8");
            }
        } catch (Exception ignored) {}
        if (!want.equals(have)) {
            try { if (updateFile().exists()) updateFile().delete(); } catch (Exception ignored) {}
            try {
                FileOutputStream fo = new FileOutputStream(mf);
                fo.write(want.getBytes("UTF-8"));
                fo.close();
            } catch (Exception ignored) {}
        }
    }

    private void beginDownload(final Info info) {
        synchronized (LOCK) {
            if (sDownloading) { toast("正在下载更新，请稍候…"); return; }
            sDownloading = true;
        }
        final List<ApkDownloader.Source> list = effectiveSources(info);
        prepareMeta(info);
        final File out = updateFile();

        // ---- 自定义下载对话框（进度条 + 状态 + 速度/剩余时间/线路） ----
        final float d = act.getResources().getDisplayMetrics().density;
        LinearLayout ll = new LinearLayout(act);
        ll.setOrientation(LinearLayout.VERTICAL);
        ll.setPadding((int) (20 * d), (int) (14 * d), (int) (20 * d), (int) (4 * d));
        final TextView tvStatus = new TextView(act);
        tvStatus.setTextSize(15);
        tvStatus.setText("准备下载…");
        tvStatus.setTextColor(0xFF3A2A20);
        final TextView tvSource = new TextView(act);
        tvSource.setTextSize(12);
        tvSource.setTextColor(0xFF8A7565);
        tvSource.setPadding(0, (int) (4 * d), 0, (int) (8 * d));
        tvSource.setText("线路 1/" + list.size() + " · " + list.get(0).name);
        final ProgressBar pb = new ProgressBar(act, null, android.R.attr.progressBarStyleHorizontal);
        pb.setMax(1000);
        pb.setProgress(0);
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (int) (10 * d));
        plp.bottomMargin = (int) (10 * d);
        final TextView tvDetail = new TextView(act);
        tvDetail.setTextSize(13);
        tvDetail.setTextColor(0xFF5A4638);
        tvDetail.setText("0% · 0 MB" + (info.size > 0 ? " / " + fmtBytes(info.size) : ""));
        ll.addView(tvStatus);
        ll.addView(tvSource);
        ll.addView(pb, plp);
        ll.addView(tvDetail);

        AlertDialog.Builder b = new AlertDialog.Builder(act)
                .setTitle("正在下载更新 v" + info.latest)
                .setView(ll)
                .setCancelable(false)
                .setPositiveButton("暂停", null)
                .setNegativeButton("取消", null);
        final AlertDialog dlg = b.create();
        dlg.show();
        final Button btnPos = dlg.getButton(AlertDialog.BUTTON_POSITIVE);
        final Button btnNeg = dlg.getButton(AlertDialog.BUTTON_NEGATIVE);
        if (btnPos != null) btnPos.setTextSize(15);
        if (btnNeg != null) btnNeg.setTextSize(15);

        final ApkDownloader dl = new ApkDownloader(out, info.sha256, info.size, list, new ApkDownloader.Listener() {
            @Override
            public void onSource(final int idx, final int count, final ApkDownloader.Source src, final String prevError) {
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        if (!dlg.isShowing()) return;
                        tvSource.setText("线路 " + idx + "/" + count + " · " + src.name
                                + (src.mirror ? "（第三方镜像）" : ""));
                        if (prevError != null && prevError.length() > 0 && idx > 1) {
                            tvStatus.setText("上一个源不可用，已自动切换线路（保留已下载部分继续）");
                        } else {
                            tvStatus.setText(idx > 1 ? "正在从新线路继续下载…" : "正在下载…");
                        }
                    }
                });
            }

            @Override
            public void onProgress(int idx, int count, ApkDownloader.Source src, final long done,
                                   final long total, final double speedBps, final long etaSec) {
                final int pct = total > 0 ? (int) Math.min(100, done * 100 / total) : 0;
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        if (!dlg.isShowing()) return;
                        if (sDownloader != null && sDownloader.isPaused()) return;
                        pb.setProgress(total > 0 ? (int) Math.min(1000, done * 1000 / total) : 0);
                        StringBuilder sb = new StringBuilder();
                        sb.append(pct).append("% · ").append(fmtBytes(done));
                        if (total > 0) sb.append(" / ").append(fmtBytes(total));
                        if (speedBps > 0) sb.append(" · ").append(fmtSpeed(speedBps));
                        if (etaSec >= 0) sb.append(" · 剩余约 ").append(fmtEta(etaSec));
                        tvDetail.setText(sb.toString());
                    }
                });
            }

            @Override
            public void onPaused(final boolean paused, final long done, final long total) {
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        if (!dlg.isShowing() || sDownloader == null) return;
                        if (paused) {
                            tvStatus.setText("已暂停 · 已下载 " + fmtBytes(done));
                            if (btnPos != null) btnPos.setText("继续");
                        } else {
                            tvStatus.setText("正在下载…");
                            if (btnPos != null) btnPos.setText("暂停");
                        }
                    }
                });
            }

            @Override
            public void onVerifying() {
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        if (!dlg.isShowing()) return;
                        tvStatus.setText("下载完成，正在校验 SHA-256…");
                        tvDetail.setText("校验通过后才会调起系统安装器");
                        pb.setProgress(1000);
                    }
                });
            }
        });
        sDownloader = dl;
        if (btnPos != null) {
            btnPos.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (dl.isPaused()) {
                        dl.resume();
                    } else {
                        dl.pause();
                    }
                }
            });
        }
        if (btnNeg != null) {
            btnNeg.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    dl.cancel();
                    if (dlg.isShowing()) dlg.dismiss();
                }
            });
        }

        new Thread(new Runnable() {
            @Override
            public void run() {
                final ApkDownloader.Result r = dl.run();
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        synchronized (LOCK) { sDownloading = false; sDownloader = null; }
                        if (dlg.isShowing()) dlg.dismiss();
                        if (r.ok) {
                            toast("下载完成，SHA-256 校验通过");
                            install();
                        } else if (r.cancelled) {
                            try { if (updateFile().exists()) updateFile().delete(); } catch (Exception ignored) {}
                            try { if (metaFile().exists()) metaFile().delete(); } catch (Exception ignored) {}
                            toast("已取消下载");
                        } else {
                            showDownloadError(info, r.error);
                        }
                    }
                });
            }
        }).start();
    }

    private void showDownloadError(final Info info, String detail) {
        if (detail == null) detail = "";
        String d = detail.length() > 260 ? detail.substring(0, 260) + "…" : detail;
        new AlertDialog.Builder(act)
                .setTitle("下载未完成")
                .setMessage("所有下载源都失败了，或文件校验不通过，已取消安装。\n\n原因：" + d
                        + "\n\n已下载的部分会保留，点「重试」可从断点继续；也可以到发布页用浏览器手动下载。")
                .setPositiveButton("重试", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dlg, int w) {
                        beginDownload(info);
                    }
                })
                .setNeutralButton("打开发布页", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dlg, int w) {
                        openReleasePage();
                    }
                })
                .setNegativeButton("关闭", null)
                .show();
    }

    private void install() {
        if (Build.VERSION.SDK_INT >= 26
                && !act.getPackageManager().canRequestPackageInstalls()) {
            new AlertDialog.Builder(act)
                    .setTitle("需要允许安装")
                    .setMessage("第一次在应用内更新，需要在系统设置里允许源勺安装应用。允许后回来再点一次「检查更新」即可。")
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
        Uri uri = Uri.parse("content://" + act.getPackageName() + ".apkprovider/update.apk");
        Intent i = new Intent(Intent.ACTION_VIEW);
        i.setDataAndType(uri, "application/vnd.android.package-archive");
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
        act.startActivity(i);
    }

    private void showError(String msg) {
        new AlertDialog.Builder(act)
                .setTitle("更新")
                .setMessage(msg)
                .setPositiveButton("打开发布页", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        openReleasePage();
                    }
                })
                .setNegativeButton("关闭", null)
                .show();
    }

    private static boolean isMobileData(Context c) {
        try {
            ConnectivityManager cm = (ConnectivityManager) c.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) return false;
            if (Build.VERSION.SDK_INT >= 23) {
                android.net.Network n = cm.getActiveNetwork();
                if (n == null) return false;
                android.net.NetworkCapabilities nc = cm.getNetworkCapabilities(n);
                if (nc == null) return false;
                boolean cell = nc.hasTransport(android.net.NetworkCapabilities.TRANSPORT_CELLULAR);
                boolean wifi = nc.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI);
                boolean eth = nc.hasTransport(android.net.NetworkCapabilities.TRANSPORT_ETHERNET);
                return cell && !wifi && !eth;
            }
            NetworkInfo ni = cm.getActiveNetworkInfo();
            return ni != null && ni.isConnected() && ni.getType() == ConnectivityManager.TYPE_MOBILE;
        } catch (Throwable t) {
            return false;
        }
    }

    private static String fmtBytes(long b) {
        if (b < 0) b = 0;
        if (b < 1024) return b + " B";
        if (b < 1048576) return String.format(Locale.US, "%.0f KB", b / 1024.0);
        return String.format(Locale.US, "%.1f MB", b / 1048576.0);
    }

    private static String fmtSpeed(double bps) {
        if (bps < 1024) return String.format(Locale.US, "%.0f B/s", bps);
        if (bps < 1048576) return String.format(Locale.US, "%.0f KB/s", bps / 1024.0);
        return String.format(Locale.US, "%.1f MB/s", bps / 1048576.0);
    }

    private static String fmtEta(long sec) {
        if (sec < 0) return "";
        if (sec < 60) return sec + " 秒";
        long m = sec / 60, s = sec % 60;
        if (m < 60) return s > 0 ? (m + " 分 " + s + " 秒") : (m + " 分钟");
        long h = m / 60; m = m % 60;
        return h + " 小时 " + m + " 分";
    }

    private void toast(final String s) {
        ui.post(new Runnable() {
            @Override
            public void run() {
                Toast.makeText(act, s, Toast.LENGTH_SHORT).show();
            }
        });
    }

    private String httpGet(String url) throws Exception {
        return httpGet(url, 10000, 20000);
    }

    private String httpGet(String url, int connectMs, int readMs) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(connectMs);
        c.setReadTimeout(readMs);
        c.setRequestProperty("User-Agent", "yuanshao-app");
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
        c.disconnect();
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
}