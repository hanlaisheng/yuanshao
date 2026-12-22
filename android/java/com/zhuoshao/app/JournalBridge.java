package com.zhuoshao.app;

import android.content.Context;
import android.util.Base64;
import android.webkit.JavascriptInterface;

import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;

/**
 * 源勺 2.6.0：成果打卡照片本地存储桥（window.ZhuoJournal）。
 * 前端把拍好/选好的图片压缩成 JPEG dataURL 交过来，这里存进 files/journal_photos，
 * 返回 file:// 地址给页面显示；换手机/云同步只带一张很小的缩略图，避免把 JSON 撑爆。
 */
public class JournalBridge {

    private final Context ctx;

    public JournalBridge(Context ctx) {
        this.ctx = ctx.getApplicationContext();
    }

    private File dir() {
        File d = new File(ctx.getFilesDir(), "journal_photos");
        if (!d.exists()) d.mkdirs();
        return d;
    }

    private static String err(String msg) {
        try {
            JSONObject j = new JSONObject();
            j.put("ok", false);
            j.put("error", msg);
            return j.toString();
        } catch (Exception e) {
            return "{\"ok\":false,\"error\":\"保存照片失败\"}";
        }
    }

    @JavascriptInterface
    public boolean available() {
        return true;
    }

    /** 保存一张打卡照片；id 由前端生成，只允许字母数字下划线连字符 */
    @JavascriptInterface
    public String savePhoto(String dataUrl, String id) {
        try {
            if (dataUrl == null) return err("没有照片数据");
            int comma = dataUrl.indexOf(',');
            if (comma < 0 || !dataUrl.startsWith("data:image/")) return err("照片格式不支持");
            String b64 = dataUrl.substring(comma + 1);
            if (b64.length() > 8 * 1024 * 1024) return err("照片太大了");
            byte[] data = Base64.decode(b64, Base64.DEFAULT);
            if (data == null || data.length < 100) return err("照片是空的");
            String safe = (id == null ? "" : id).replaceAll("[^A-Za-z0-9_-]", "");
            if (safe.length() == 0) safe = "photo_" + System.currentTimeMillis();
            File f = new File(dir(), safe + ".jpg");
            File tmp = new File(dir(), safe + ".jpg.tmp");
            FileOutputStream fo = new FileOutputStream(tmp);
            try {
                fo.write(data);
                fo.flush();
            } finally {
                try { fo.close(); } catch (Exception ignored) {}
            }
            if (!tmp.renameTo(f)) {
                f.delete();
                if (!tmp.renameTo(f)) {
                    tmp.delete();
                    return err("照片写入失败");
                }
            }
            JSONObject j = new JSONObject();
            j.put("ok", true);
            j.put("path", "file://" + f.getAbsolutePath());
            j.put("bytes", data.length);
            return j.toString();
        } catch (Throwable e) {
            return err("保存照片失败：" + String.valueOf(e.getMessage()));
        }
    }

    /** 删除单张本地打卡照片（只删 journal_photos 目录内的文件） */
    @JavascriptInterface
    public boolean deletePhoto(String path) {
        try {
            if (path == null || path.length() == 0) return true;
            String p = path;
            if (p.startsWith("file://")) p = p.substring(7);
            File f = new File(p).getCanonicalFile();
            File base = dir().getCanonicalFile();
            if (!f.getPath().startsWith(base.getPath() + File.separator)) return false;
            return !f.exists() || f.delete();
        } catch (Throwable e) {
            return false;
        }
    }

    /** 清空所有本地打卡照片（清空打卡记录时用） */
    @JavascriptInterface
    public boolean clearPhotos() {
        try {
            File d = dir();
            File[] fs = d.listFiles();
            if (fs != null) {
                for (File f : fs) {
                    try { f.delete(); } catch (Throwable ignored) {}
                }
            }
            return true;
        } catch (Throwable e) {
            return false;
        }
    }
}