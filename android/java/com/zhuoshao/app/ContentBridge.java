package com.zhuoshao.app;

import android.content.Context;
import android.webkit.JavascriptInterface;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.URLEncoder;
import java.security.MessageDigest;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 源勺在线内容包桥（2.4.0，window.ZhuoContent）：
 * 通过服务器 content.php 拉取新菜谱 / 步骤图解 / 配音到 App 私有目录，校验 SHA-256 后离线可用。
 * - manifest() 同步返回清单 JSON；
 * - install(packId) 异步安装，进度与结果通过 window.__contentEvent(jsonString) 回推前端。
 */
public class ContentBridge {

    private final Context ctx;
    private final ExecutorService pool = Executors.newSingleThreadExecutor();
    private final AtomicBoolean busy = new AtomicBoolean(false);

    public ContentBridge(Context ctx) {
        this.ctx = ctx.getApplicationContext();
    }

    private static String errJson(String msg) {
        try {
            JSONObject j = new JSONObject();
            j.put("ok", false);
            j.put("error", msg);
            return j.toString();
        } catch (Exception e) {
            return "{\"ok\":false,\"error\":\"出错\"}";
        }
    }

    private static void emit(JSONObject j) {
        try {
            MainActivity.callJs("window.__contentEvent&&window.__contentEvent(" + JSONObject.quote(j.toString()) + ")");
        } catch (Throwable ignored) {
        }
    }

    @JavascriptInterface
    public boolean available() {
        return true;
    }

    /** 读取服务器内容清单（同步）；失败返回 {ok:false,error} */
    @JavascriptInterface
    public String manifest() {
        try {
            OnlineApi.Resp r = OnlineApi.request("GET", "content.php?action=manifest", null, null);
            String t = r.text();
            if (t != null && t.startsWith("{")) return t;
            return errJson("服务器返回异常（" + r.code + "）");
        } catch (Throwable e) {
            return errJson("连不上服务器，请检查网络后重试。");
        }
    }

    /** 异步下载并安装一个内容包 */
    @JavascriptInterface
    public void install(final String packId) {
        if (packId == null || !packId.matches("^[a-zA-Z0-9][a-zA-Z0-9._-]{1,60}$")) {
            try {
                JSONObject j = new JSONObject();
                j.put("type", "done");
                j.put("ok", false);
                j.put("packId", packId == null ? "" : packId);
                j.put("error", "内容包编号不合法。");
                emit(j);
            } catch (Exception ignored) {
            }
            return;
        }
        if (!busy.compareAndSet(false, true)) {
            try {
                JSONObject j = new JSONObject();
                j.put("type", "done");
                j.put("ok", false);
                j.put("packId", packId);
                j.put("error", "已有内容包正在下载，请稍候。");
                emit(j);
            } catch (Exception ignored) {
            }
            return;
        }
        pool.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    doInstall(packId);
                } catch (Throwable e) {
                    try {
                        JSONObject j = new JSONObject();
                        j.put("type", "done");
                        j.put("ok", false);
                        j.put("packId", packId);
                        String m = e.getMessage();
                        j.put("error", (m == null || m.length() == 0) ? "内容包安装失败" : m);
                        emit(j);
                    } catch (Exception ignored) {
                    }
                } finally {
                    busy.set(false);
                }
            }
        });
    }

    private static boolean safeRelPath(String p) {
        if (p == null || p.length() == 0 || p.length() > 200) return false;
        if (p.indexOf("..") >= 0 || p.startsWith("/") || p.indexOf('\\') >= 0 || p.indexOf('\0') >= 0) return false;
        if (!p.matches("^[A-Za-z0-9._\\-/]+$")) return false;
        String lower = p.toLowerCase();
        return lower.endsWith(".json") || lower.endsWith(".jpg") || lower.endsWith(".jpeg")
                || lower.endsWith(".png") || lower.endsWith(".webp") || lower.endsWith(".mp3") || lower.endsWith(".m4a");
    }

    private static String sha256(byte[] data) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        byte[] d = md.digest(data);
        StringBuilder sb = new StringBuilder();
        for (byte b : d) sb.append(String.format("%02x", b & 0xff));
        return sb.toString();
    }

    private void doInstall(String packId) throws Exception {
        OnlineApi.Resp mr = OnlineApi.request("GET", "content.php?action=manifest", null, null);
        if (mr.code != 200) throw new Exception("读取内容清单失败（" + mr.code + "）");
        JSONObject manifest = new JSONObject(mr.text());
        if (!manifest.optBoolean("ok", false)) throw new Exception(manifest.optString("error", "读取内容清单失败"));
        JSONArray packs = manifest.optJSONArray("packs");
        JSONObject pack = null;
        if (packs != null) {
            for (int i = 0; i < packs.length(); i++) {
                JSONObject p = packs.optJSONObject(i);
                if (p != null && packId.equals(p.optString("id", ""))) {
                    pack = p;
                    break;
                }
            }
        }
        if (pack == null) throw new Exception("服务器清单里没有这个内容包。");
        JSONArray files = pack.optJSONArray("files");
        if (files == null || files.length() == 0) throw new Exception("内容包没有可下载的文件。");

        File root = new File(ctx.getFilesDir(), "content");
        File packDir = new File(root, packId);
        String rootCanon = root.getCanonicalPath();
        String packCanon = packDir.getCanonicalPath();
        if (!packCanon.startsWith(rootCanon + File.separator)) throw new Exception("内容包目录不合法。");
        if (!packDir.exists() && !packDir.mkdirs()) throw new Exception("无法创建内容包目录。");

        Map<String, String> localMap = new HashMap<String, String>();
        String recipesText = null;
        int total = files.length();
        for (int i = 0; i < total; i++) {
            JSONObject f = files.optJSONObject(i);
            if (f == null) throw new Exception("内容包清单格式不对。");
            String path = f.optString("path", "");
            if (!safeRelPath(path)) throw new Exception("内容包含有不安全的文件路径：" + path);
            long expectSize = f.optLong("size", -1);
            String expectSha = f.optString("sha256", "").toLowerCase();

            try {
                JSONObject pg = new JSONObject();
                pg.put("type", "progress");
                pg.put("packId", packId);
                pg.put("done", i);
                pg.put("total", total);
                pg.put("name", path);
                emit(pg);
            } catch (Exception ignored) {
            }

            String apiPath = "content.php?action=file&pack=" + URLEncoder.encode(packId, "UTF-8")
                    + "&path=" + URLEncoder.encode(path, "UTF-8");
            OnlineApi.Resp r = OnlineApi.request("GET", apiPath, null, null);
            if (r.code != 200) {
                String msg = "下载失败（" + r.code + "）：" + path;
                try {
                    String t = r.text();
                    if (t != null && t.startsWith("{")) msg = new JSONObject(t).optString("error", msg);
                } catch (Exception ignored) {
                }
                throw new Exception(msg);
            }
            byte[] body = r.body;
            if (body == null || body.length == 0) throw new Exception("下载到的文件为空：" + path);
            if (expectSize > 0 && body.length != expectSize) throw new Exception("文件大小校验失败：" + path);
            if (expectSha.length() == 64) {
                String got = sha256(body);
                if (!got.equalsIgnoreCase(expectSha)) throw new Exception("文件 SHA-256 校验失败：" + path);
            }

            File out = new File(packDir, path);
            String outCanon = out.getCanonicalPath();
            if (!outCanon.startsWith(packCanon + File.separator)) throw new Exception("内容包文件路径越界：" + path);
            File parent = out.getParentFile();
            if (parent != null && !parent.exists() && !parent.mkdirs()) throw new Exception("无法创建内容目录：" + path);
            File tmp = new File(out.getAbsolutePath() + ".tmp");
            FileOutputStream fo = new FileOutputStream(tmp);
            fo.write(body);
            fo.flush();
            fo.close();
            if (!tmp.renameTo(out)) {
                // 覆盖旧文件：先删目标再重命名
                if (out.exists()) out.delete();
                if (!tmp.renameTo(out)) throw new Exception("无法保存文件：" + path);
            }
            localMap.put(path, "file://" + out.getAbsolutePath());
            if (path.equals("recipes.json")) {
                recipesText = new String(body, "UTF-8");
            }
        }
        if (recipesText == null || recipesText.length() == 0) throw new Exception("内容包缺少 recipes.json。");
        // 确认 recipes.json 是合法 JSON 数组，避免装进坏数据
        new JSONArray(recipesText);

        JSONObject meta = new JSONObject();
        meta.put("installedAt", System.currentTimeMillis());
        meta.put("title", pack.optString("title", packId));
        meta.put("version", pack.optInt("version", 1));
        JSONObject fmap = new JSONObject();
        for (Map.Entry<String, String> en : localMap.entrySet()) fmap.put(en.getKey(), en.getValue());
        meta.put("files", fmap);
        File mf = new File(packDir, ".installed.json");
        FileOutputStream mo = new FileOutputStream(mf);
        mo.write(meta.toString().getBytes("UTF-8"));
        mo.flush();
        mo.close();

        JSONObject done = new JSONObject();
        done.put("type", "done");
        done.put("ok", true);
        done.put("packId", packId);
        done.put("title", pack.optString("title", packId));
        done.put("version", pack.optInt("version", 1));
        done.put("summary", pack.optString("summary", ""));
        done.put("base", "file://" + packDir.getAbsolutePath() + "/");
        done.put("files", fmap);
        done.put("recipesText", recipesText);
        emit(done);
    }
}