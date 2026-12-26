package com.zhuoshao.app;

import android.app.Activity;
import android.content.ClipData;
import android.content.ContentResolver;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ImageDecoder;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.media.ExifInterface;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Build;
import android.provider.MediaStore;
import android.provider.OpenableColumns;
import android.util.Base64;
import android.webkit.JavascriptInterface;
import android.widget.Toast;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Locale;

/**
 * 源勺 2.7.0：成果打卡媒体桥（window.ZhuoJournal）。
 * - 原生选图/系统相机/系统录像，不申请存储或相机权限；
 * - 任意常见图片格式 + 高像素照片统一用原生解码、按需采样、自动纠正方向并压成 1920px JPEG；
 * - 视频最多录 5 秒（设置里可选 3/5/8/10 秒），存本机并生成可同步的小封面；
 * - 照片/视频可后台上传到 media.php，供换手机后继续查看；失败静默保留本机；
 * - 生成分享卡片图片并调起系统分享面板。
 */
public class JournalBridge {

    private static final long MAX_MEDIA_BYTES = 30L * 1024 * 1024;
    private static final int PHOTO_MAX_DIM = 1920;
    private static final int THUMB_MAX_CHARS = 5600;
    private static final int VIDEO_MAX_MS = 15000;

    private final MainActivity act;

    private String pendingKind = null;
    private Uri pendingUri = null;

    public JournalBridge(MainActivity act) {
        this.act = act;
    }

    private static String err(String msg) {
        try {
            JSONObject j = new JSONObject();
            j.put("ok", false);
            j.put("error", msg);
            return j.toString();
        } catch (Exception e) {
            return "{\"ok\":false,\"error\":\"处理失败\"}";
        }
    }

    private void toast(final String msg) {
        act.runOnUiThread(new Runnable() {
            @Override
            public void run() {
                Toast.makeText(act, msg, Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void emit(final JSONObject obj) {
        final String js = "window.__journalEvent&&window.__journalEvent(" + JSONObject.quote(obj.toString()) + ")";
        MainActivity.callJs(js);
    }

    private void emitError(final String msg) {
        try {
            JSONObject j = new JSONObject();
            j.put("ok", false);
            j.put("error", msg == null ? "处理失败" : msg);
            emit(j);
        } catch (Exception ignored) {
        }
    }

    private void emitCancel() {
        try {
            JSONObject j = new JSONObject();
            j.put("ok", false);
            j.put("cancel", true);
            emit(j);
        } catch (Exception ignored) {
        }
    }

    private File photoDir() {
        File d = new File(act.getFilesDir(), "journal_photos");
        if (!d.exists()) d.mkdirs();
        return d;
    }

    private File videoDir() {
        File d = new File(act.getFilesDir(), "journal_videos");
        if (!d.exists()) d.mkdirs();
        return d;
    }

    private static String safeId(String id) {
        String safe = (id == null ? "" : id).replaceAll("[^A-Za-z0-9_-]", "");
        if (safe.length() == 0) safe = "m_" + System.currentTimeMillis();
        if (safe.length() > 64) safe = safe.substring(0, 64);
        return safe;
    }

    @JavascriptInterface
    public boolean available() {
        return true;
    }

    /** 2.7.0：原生选择器。kind = photo_camera / media_album / video_record */
    @JavascriptInterface
    public boolean pick(final String kind, final int seconds) {
        act.runOnUiThread(new Runnable() {
            @Override
            public void run() {
                if (pendingKind != null) {
                    toast("正在选择，稍等一下");
                    return;
                }
                pendingKind = kind == null ? "media_album" : kind;
                pendingUri = null;
                if ("photo_camera".equals(pendingKind)) {
                    launchPhotoCamera();
                } else if ("video_record".equals(pendingKind)) {
                    launchVideoCamera(seconds);
                } else {
                    launchAlbum();
                }
            }
        });
        return true;
    }

    private void failPick(String msg) {
        pendingKind = null;
        pendingUri = null;
        toast(msg);
        emitError(msg);
    }

    private void launchPhotoCamera() {
        try {
            Intent i = new Intent(MediaStore.ACTION_IMAGE_CAPTURE);
            File f = PhotoProvider.cameraFile(act);
            File parent = f.getParentFile();
            if (parent != null && !parent.exists()) parent.mkdirs();
            if (f.exists()) f.delete();
            pendingUri = PhotoProvider.cameraUri();
            i.putExtra(MediaStore.EXTRA_OUTPUT, pendingUri);
            i.setClipData(ClipData.newRawUri("photo", pendingUri));
            i.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_READ_URI_PERMISSION);
            if (i.resolveActivity(act.getPackageManager()) == null) {
                failPick("没有找到相机应用，可从相册选照片");
                return;
            }
            act.startActivityForResult(i, MainActivity.REQ_JOURNAL_PICK);
        } catch (Exception e) {
            failPick("打不开相机，可从相册选照片");
        }
    }

    private void launchVideoCamera(int seconds) {
        try {
            int sec = Math.max(3, Math.min(15, seconds <= 0 ? 5 : seconds));
            Intent i = new Intent(MediaStore.ACTION_VIDEO_CAPTURE);
            File f = PhotoProvider.cameraVideoFile(act);
            File parent = f.getParentFile();
            if (parent != null && !parent.exists()) parent.mkdirs();
            if (f.exists()) f.delete();
            pendingUri = PhotoProvider.cameraVideoUri();
            i.putExtra(MediaStore.EXTRA_OUTPUT, pendingUri);
            i.putExtra(MediaStore.EXTRA_DURATION_LIMIT, sec);
            /* 相机支持时会自动把文件控制在服务器可直接接收的大小内；界面不展示这个数字 */
            i.putExtra("android.intent.extra.sizeLimit", 29L * 1024 * 1024);
            i.putExtra(MediaStore.EXTRA_VIDEO_QUALITY, 1);
            i.setClipData(ClipData.newRawUri("video", pendingUri));
            i.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_READ_URI_PERMISSION);
            if (i.resolveActivity(act.getPackageManager()) == null) {
                failPick("没有找到可录像的相机应用，可从相册选视频");
                return;
            }
            act.startActivityForResult(i, MainActivity.REQ_JOURNAL_PICK);
        } catch (Exception e) {
            failPick("打不开录像，可从相册选视频");
        }
    }

    private void launchAlbum() {
        try {
            Intent i = new Intent(Intent.ACTION_GET_CONTENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("*/*");
            i.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"image/*", "video/*"});
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            act.startActivityForResult(Intent.createChooser(i, "选择照片或视频"), MainActivity.REQ_JOURNAL_PICK);
        } catch (Exception e) {
            failPick("打不开相册，换一种方式试试");
        }
    }

    /** 由 MainActivity.onActivityResult 转发 */
    public void onActivityResult(int requestCode, int resultCode, Intent data) {
        if (requestCode != MainActivity.REQ_JOURNAL_PICK) return;
        final String kind = pendingKind;
        final Uri launchUri = pendingUri;
        pendingKind = null;
        pendingUri = null;
        if (kind == null) return;
        if (resultCode != Activity.RESULT_OK) {
            emitCancel();
            return;
        }
        Uri chosen = null;
        if ("photo_camera".equals(kind) || "video_record".equals(kind)) {
            File tmp = "video_record".equals(kind) ? PhotoProvider.cameraVideoFile(act) : PhotoProvider.cameraFile(act);
            if (tmp.exists() && tmp.length() > 0) chosen = launchUri;
            else if (data != null && data.getData() != null) chosen = data.getData();
        } else if (data != null) {
            chosen = data.getData();
        }
        if (chosen == null) {
            emitError("没有选到文件，再试一次吧");
            return;
        }
        final Uri uri = chosen;
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    JSONObject res;
                    if ("video_record".equals(kind)) {
                        res = processVideo(uri, safeId("v_" + System.currentTimeMillis()));
                        File cache = PhotoProvider.cameraVideoFile(act);
                        if (cache.exists()) cache.delete();
                    } else if ("photo_camera".equals(kind)) {
                        res = processImageFile(PhotoProvider.cameraFile(act), safeId("p_" + System.currentTimeMillis()));
                        File cache = PhotoProvider.cameraFile(act);
                        if (cache.exists()) cache.delete();
                    } else {
                        res = processAlbumUri(uri);
                    }
                    emit(res);
                } catch (Throwable e) {
                    String msg = e.getMessage();
                    if (msg == null || msg.length() == 0) msg = "处理失败，换一个文件试试";
                    emitError(msg);
                }
            }
        }).start();
    }

    /* ---------------- 图片：原生解码任意格式 + 高像素采样 ---------------- */

    private JSONObject processAlbumUri(Uri uri) throws Exception {
        String mime = "";
        try {
            String t = act.getContentResolver().getType(uri);
            if (t != null) mime = t.toLowerCase(Locale.US);
        } catch (Throwable ignored) {
        }
        String name = displayName(uri);
        String lower = name == null ? "" : name.toLowerCase(Locale.US);
        boolean video = mime.startsWith("video/")
                || lower.endsWith(".mp4") || lower.endsWith(".mov") || lower.endsWith(".m4v")
                || lower.endsWith(".webm") || lower.endsWith(".mkv") || lower.endsWith(".3gp") || lower.endsWith(".avi");
        if (video) return processVideo(uri, safeId("v_" + System.currentTimeMillis()));
        return processAlbumImage(uri);
    }

    /** 相册/文件选择器里的图片：API 28+ 直接从 Uri 采样解码，不先整份拷盘，也不受 30MB 限制 */
    private JSONObject processAlbumImage(Uri uri) throws Exception {
        String id = safeId("p_" + System.currentTimeMillis());
        if (Build.VERSION.SDK_INT >= 28) {
            try {
                Bitmap bm = ImageDecoderHelper.decodeUri(act.getContentResolver(), uri, PHOTO_MAX_DIM);
                if (bm != null) return saveImageBitmap(bm, id);
            } catch (Throwable ignored) {
                // 个别格式或设备解不了，退回先落临时文件再试
            }
        }
        File tmp = new File(act.getCacheDir(), "journal_import_" + System.currentTimeMillis() + ".tmp");
        copyUriToFile(uri, tmp, 160L * 1024 * 1024, "这张照片有点大，换一张试试吧");
        try {
            return processImageFile(tmp, id);
        } finally {
            if (tmp.exists()) tmp.delete();
        }
    }

    private String displayName(Uri uri) {
        Cursor c = null;
        try {
            c = act.getContentResolver().query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null);
            if (c != null && c.moveToFirst()) return c.getString(0);
        } catch (Throwable ignored) {
        } finally {
            if (c != null) try { c.close(); } catch (Throwable ignored) {}
        }
        String last = uri == null ? null : uri.getLastPathSegment();
        return last == null ? "" : last;
    }

    private Bitmap decodePhoto(File src, int maxDim) throws Exception {
        if (Build.VERSION.SDK_INT >= 28) {
            try {
                Bitmap bm = ImageDecoderHelper.decode(src, maxDim);
                if (bm != null) return bm;
            } catch (Throwable ignored) {
                // 部分格式/设备退回到 BitmapFactory
            }
        }
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(src.getAbsolutePath(), bounds);
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            throw new IOException("这张图片格式暂时无法识别，换一张常见照片试试");
        }
        int sample = 1;
        int maxSide = Math.max(bounds.outWidth, bounds.outHeight);
        while (maxSide / (sample * 2) >= maxDim) sample *= 2;
        BitmapFactory.Options opt = new BitmapFactory.Options();
        opt.inSampleSize = sample;
        opt.inPreferredConfig = Bitmap.Config.ARGB_8888;
        Bitmap bm = BitmapFactory.decodeFile(src.getAbsolutePath(), opt);
        if (bm == null) throw new IOException("这张图片读取失败，换一张试试");
        int orientation = ExifInterface.ORIENTATION_NORMAL;
        try {
            ExifInterface exif = new ExifInterface(src.getAbsolutePath());
            orientation = exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
        } catch (Throwable ignored) {
        }
        Matrix m = new Matrix();
        if (orientation == ExifInterface.ORIENTATION_ROTATE_90) m.postRotate(90);
        else if (orientation == ExifInterface.ORIENTATION_ROTATE_180) m.postRotate(180);
        else if (orientation == ExifInterface.ORIENTATION_ROTATE_270) m.postRotate(270);
        else if (orientation == ExifInterface.ORIENTATION_FLIP_HORIZONTAL) m.postScale(-1, 1);
        else if (orientation == ExifInterface.ORIENTATION_FLIP_VERTICAL) m.postScale(1, -1);
        if (!m.isIdentity()) {
            Bitmap rotated = Bitmap.createBitmap(bm, 0, 0, bm.getWidth(), bm.getHeight(), m, true);
            if (rotated != bm) bm.recycle();
            bm = rotated;
        }
        return bm;
    }

    /** API 28+ 原生解码器独立成类，避免低版本系统校验到不存在的 ImageDecoder 类 */
    private static class ImageDecoderHelper {
        static Bitmap decode(File src, int maxDim) throws Exception {
            return decodeSource(ImageDecoder.createSource(src), maxDim);
        }
        static Bitmap decodeUri(ContentResolver cr, Uri uri, int maxDim) throws Exception {
            return decodeSource(ImageDecoder.createSource(cr, uri), maxDim);
        }
        private static Bitmap decodeSource(ImageDecoder.Source s, final int maxDim) throws Exception {
            return ImageDecoder.decodeBitmap(s, new ImageDecoder.OnHeaderDecodedListener() {
                @Override
                public void onHeaderDecoded(ImageDecoder decoder, ImageDecoder.ImageInfo info, ImageDecoder.Source source) {
                    decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                    int w = info.getSize().getWidth();
                    int h = info.getSize().getHeight();
                    int sample = 1;
                    while (w / (sample * 2) >= maxDim || h / (sample * 2) >= maxDim) sample *= 2;
                    if (sample > 1) decoder.setTargetSampleSize(sample);
                }
            });
        }
    }

    /** 等比缩到 maxSide 以内，并铺白底（PNG 透明图转 JPEG 不会变黑） */
    private Bitmap scaleToWhite(Bitmap src, int maxSide) {
        int w = src.getWidth(), h = src.getHeight();
        float scale = Math.min(1f, maxSide / (float) Math.max(w, h));
        int outW = Math.max(1, Math.round(w * scale));
        int outH = Math.max(1, Math.round(h * scale));
        Bitmap out = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        c.drawColor(Color.WHITE);
        Paint p = new Paint(Paint.FILTER_BITMAP_FLAG);
        c.drawBitmap(src, null, new android.graphics.Rect(0, 0, outW, outH), p);
        return out;
    }

    private static byte[] jpegBytes(Bitmap bm, int quality) {
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        bm.compress(Bitmap.CompressFormat.JPEG, quality, bo);
        return bo.toByteArray();
    }

    private String thumbBase64(Bitmap src) {
        for (int max = 240; max >= 112; max = Math.round(max * 0.78f)) {
            Bitmap t = scaleToWhite(src, max);
            try {
                for (int q = 58; q >= 24; q -= 8) {
                    byte[] b = jpegBytes(t, q);
                    String u = "data:image/jpeg;base64," + Base64.encodeToString(b, Base64.NO_WRAP);
                    if (u.length() <= THUMB_MAX_CHARS) return u;
                }
            } finally {
                if (t != src) t.recycle();
            }
        }
        return "";
    }

    private JSONObject processImageFile(File src, String id) throws Exception {
        if (!src.exists() || src.length() == 0) throw new IOException("没有读到照片，再试一次吧");
        Bitmap bm = decodePhoto(src, PHOTO_MAX_DIM);
        if (bm == null) throw new IOException("照片读取失败，换一张试试");
        return saveImageBitmap(bm, id);
    }

    /** 把已解码的位图铺白底、压成 1920px JPEG，同时生成小缩略图；负责回收 bm */
    private JSONObject saveImageBitmap(Bitmap bm, String id) throws Exception {
        Bitmap out = null;
        try {
            out = scaleToWhite(bm, PHOTO_MAX_DIM);
            String thumb = thumbBase64(bm);
            File f = new File(photoDir(), safeId(id) + ".jpg");
            File tmp = new File(photoDir(), safeId(id) + ".jpg.tmp");
            FileOutputStream fo = new FileOutputStream(tmp);
            try {
                if (!out.compress(Bitmap.CompressFormat.JPEG, 88, fo)) throw new IOException("照片保存失败");
                fo.flush();
            } finally {
                try { fo.close(); } catch (Throwable ignored) {}
            }
            if (!tmp.renameTo(f)) {
                f.delete();
                if (!tmp.renameTo(f)) { tmp.delete(); throw new IOException("照片保存失败"); }
            }
            JSONObject j = new JSONObject();
            j.put("ok", true);
            j.put("type", "image");
            j.put("path", "file://" + f.getAbsolutePath());
            j.put("thumb", thumb);
            j.put("width", out.getWidth());
            j.put("height", out.getHeight());
            j.put("bytes", f.length());
            return j;
        } finally {
            if (out != null && out != bm) out.recycle();
            if (bm != null) bm.recycle();
        }
    }

    /* ---------------- 视频：系统录像 / 相册选视频 ---------------- */

    private String mimeOfVideo(String path) {
        String p = path == null ? "" : path.toLowerCase(Locale.US);
        if (p.endsWith(".webm")) return "video/webm";
        if (p.endsWith(".3gp")) return "video/3gpp";
        return "video/mp4";
    }

    private static String extOfVideo(String mime) {
        if (mime == null) return ".mp4";
        String m = mime.toLowerCase(Locale.US);
        if (m.contains("webm")) return ".webm";
        if (m.contains("3gpp")) return ".3gp";
        return ".mp4";
    }

    private JSONObject processVideo(Uri uri, String id) throws Exception {
        String mime = "";
        try {
            String t = act.getContentResolver().getType(uri);
            if (t != null) mime = t.toLowerCase(Locale.US);
        } catch (Throwable ignored) {
        }
        String safe = safeId(id);
        File tmp = new File(videoDir(), safe + ".tmp");
        try {
            copyUriToFile(uri, tmp, MAX_MEDIA_BYTES, "这段视频有点大，换一段短一点的吧");
        } catch (Exception e) {
            if (tmp.exists()) tmp.delete();
            throw e;
        }
        File f = new File(videoDir(), safe + extOfVideo(mime));
        if (!tmp.renameTo(f)) {
            f.delete();
            if (!tmp.renameTo(f)) { tmp.delete(); throw new IOException("视频保存失败"); }
        }
        long dur = 0;
        String poster = "";
        MediaMetadataRetriever mm = new MediaMetadataRetriever();
        try {
            mm.setDataSource(f.getAbsolutePath());
            String ds = mm.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
            if (ds != null) dur = Long.parseLong(ds);
            Bitmap frame = null;
            try { frame = mm.getFrameAtTime(300000, MediaMetadataRetriever.OPTION_CLOSEST_SYNC); } catch (Throwable ignored) {}
            if (frame == null) { try { frame = mm.getFrameAtTime(); } catch (Throwable ignored) {} }
            if (frame != null) {
                try { poster = thumbBase64(frame); } finally { frame.recycle(); }
            }
        } catch (Throwable ignored) {
        } finally {
            try { mm.release(); } catch (Throwable ignored) {}
        }
        if (dur > VIDEO_MAX_MS) {
            f.delete();
            throw new IOException("这段视频有点长，换一段短一点的吧");
        }
        JSONObject j = new JSONObject();
        j.put("ok", true);
        j.put("type", "video");
        j.put("path", "file://" + f.getAbsolutePath());
        j.put("poster", poster);
        j.put("duration", dur);
        j.put("bytes", f.length());
        return j;
    }

    /** 流式复制，超限立即中止（不在界面暴露具体数字） */
    private void copyUriToFile(Uri uri, File dst, long maxBytes, String tooBigMsg) throws IOException {
        ContentResolver cr = act.getContentResolver();
        InputStream in = null;
        FileOutputStream out = null;
        try {
            in = uri != null && "file".equals(uri.getScheme())
                    ? new FileInputStream(new File(uri.getPath()))
                    : cr.openInputStream(uri);
            if (in == null) throw new IOException("读不到这个文件");
            File parent = dst.getParentFile();
            if (parent != null && !parent.exists()) parent.mkdirs();
            out = new FileOutputStream(dst);
            byte[] buf = new byte[64 * 1024];
            long total = 0;
            int n;
            while ((n = in.read(buf)) > 0) {
                total += n;
                if (total > maxBytes) {
                    throw new IOException(tooBigMsg);
                }
                out.write(buf, 0, n);
            }
            out.flush();
        } finally {
            try { if (in != null) in.close(); } catch (Throwable ignored) {}
            try { if (out != null) out.close(); } catch (Throwable ignored) {}
        }
    }

    /* ---------------- 本地保存 / 删除（兼容 2.6.0 接口） ---------------- */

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
            String safe = safeId(id == null ? "photo_" + System.currentTimeMillis() : id);
            File f = new File(photoDir(), safe + ".jpg");
            File tmp = new File(photoDir(), safe + ".jpg.tmp");
            FileOutputStream fo = new FileOutputStream(tmp);
            try {
                fo.write(data);
                fo.flush();
            } finally {
                try { fo.close(); } catch (Exception ignored) {}
            }
            if (!tmp.renameTo(f)) {
                f.delete();
                if (!tmp.renameTo(f)) { tmp.delete(); return err("照片写入失败"); }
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

    /** 删除单个本地打卡媒体（只删 journal_photos / journal_videos 内的文件） */
    @JavascriptInterface
    public boolean deletePhoto(String path) {
        try {
            if (path == null || path.length() == 0) return true;
            String p = path;
            if (p.startsWith("file://")) p = p.substring(7);
            File f = new File(p).getCanonicalFile();
            File base1 = photoDir().getCanonicalFile();
            File base2 = videoDir().getCanonicalFile();
            String fp = f.getPath();
            if (!fp.startsWith(base1.getPath() + File.separator) && !fp.startsWith(base2.getPath() + File.separator)) return false;
            return !f.exists() || f.delete();
        } catch (Throwable e) {
            return false;
        }
    }

    /** 清空所有本地打卡媒体（清空打卡记录时用） */
    @JavascriptInterface
    public boolean clearPhotos() {
        try {
            File[] dirs = new File[]{photoDir(), videoDir()};
            for (File d : dirs) {
                File[] fs = d.listFiles();
                if (fs != null) {
                    for (File f : fs) {
                        try { f.delete(); } catch (Throwable ignored) {}
                    }
                }
            }
            return true;
        } catch (Throwable e) {
            return false;
        }
    }

    /* ---------------- 云端媒体上传 / 删除 ---------------- */

    /** 后台上传单个媒体；结果通过 window.__journalEvent({cb, ok, id, kind}) 回调 */
    @JavascriptInterface
    public void uploadMedia(final String token, final String path, final String id, final String kind, final String cb) {
        new Thread(new Runnable() {
            @Override
            public void run() {
                JSONObject out = new JSONObject();
                try {
                    if (token == null || token.length() == 0) throw new IOException("未登录");
                    String p = path == null ? "" : path;
                    if (p.startsWith("file://")) p = p.substring(7);
                    File f = new File(p);
                    if (!f.exists() || f.length() < 16) throw new IOException("媒体不存在");
                    if (f.length() > MAX_MEDIA_BYTES) throw new IOException("媒体超过上限");
                    byte[] data = readAll(f);
                    String mime = "video".equals(kind) ? mimeOfVideo(f.getName()) : "image/jpeg";
                    OnlineApi.Resp r = OnlineApi.uploadMedia(id, kind, token, mime, data);
                    String t = r.text();
                    boolean ok = false;
                    if (t != null && t.startsWith("{")) {
                        try {
                            JSONObject j = new JSONObject(t);
                            ok = j.optBoolean("ok", false);
                        } catch (Throwable ignored) {}
                    }
                    out.put("ok", ok);
                    out.put("id", id);
                    out.put("kind", kind);
                } catch (Throwable e) {
                    try { out.put("ok", false); out.put("id", id); out.put("kind", kind); } catch (Throwable ignored) {}
                }
                try { out.put("cb", cb == null ? "" : cb); } catch (Throwable ignored) {}
                emit(out);
            }
        }).start();
    }

    @JavascriptInterface
    public void deleteCloudMedia(final String token, final String id) {
        new Thread(new Runnable() {
            @Override
            public void run() {
                OnlineApi.deleteMedia(token, id);
            }
        }).start();
    }

    private static byte[] readAll(File f) throws IOException {
        if (f.length() > Integer.MAX_VALUE) throw new IOException("文件过大");
        byte[] data = new byte[(int) f.length()];
        FileInputStream in = new FileInputStream(f);
        try {
            int off = 0;
            while (off < data.length) {
                int n = in.read(data, off, data.length - off);
                if (n <= 0) break;
                off += n;
            }
            if (off == data.length) return data;
            byte[] out = new byte[off];
            System.arraycopy(data, 0, out, 0, off);
            return out;
        } finally {
            try { in.close(); } catch (Throwable ignored) {}
        }
    }

    /* ---------------- 分享成果卡片 ---------------- */

    private Bitmap loadSharePic(String mediaPath, String posterDataUrl, int maxDim) {
        try {
            if (mediaPath != null && mediaPath.startsWith("file://")) {
                /* 视频文件不能当图片解，直接用它的小封面 */
                String lower = mediaPath.toLowerCase(Locale.US);
                boolean isVideo = lower.endsWith(".mp4") || lower.endsWith(".webm") || lower.endsWith(".3gp")
                        || lower.endsWith(".mov") || lower.endsWith(".m4v") || lower.endsWith(".mkv") || lower.endsWith(".avi");
                if (!isVideo) {
                    File f = new File(mediaPath.substring(7));
                    if (f.exists() && f.length() > 0) return decodePhoto(f, maxDim);
                }
            }
            if (posterDataUrl != null && posterDataUrl.startsWith("data:image/")) {
                int comma = posterDataUrl.indexOf(',');
                if (comma > 0) {
                    byte[] b = Base64.decode(posterDataUrl.substring(comma + 1), Base64.DEFAULT);
                    if (b != null && b.length > 0) return BitmapFactory.decodeByteArray(b, 0, b.length);
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static float drawShareText(Canvas c, String text, Paint p, float x, float startY,
                                       float maxW, int maxLines, float lineH, String fallback) {
        String s = text == null ? "" : text.replace("\r", "").trim();
        if (s.length() == 0) s = fallback == null ? "" : fallback;
        if (s.length() == 0) return startY;
        String[] paras = s.split("\n");
        int lines = 0;
        float y = startY;
        for (int pi = 0; pi < paras.length && lines < maxLines; pi++) {
            String rest = paras[pi].trim();
            if (rest.length() == 0) {
                y += lineH;
                lines++;
                continue;
            }
            while (rest.length() > 0 && lines < maxLines) {
                int n = p.breakText(rest, true, maxW, null);
                if (n <= 0) n = 1;
                if (n < rest.length() && lines == maxLines - 1) {
                    String cut = rest.substring(0, n);
                    while (cut.length() > 1 && p.measureText(cut + "…") > maxW) cut = cut.substring(0, cut.length() - 1);
                    c.drawText(cut + "…", x, y, p);
                    y += lineH;
                    lines++;
                    break;
                }
                c.drawText(rest.substring(0, n), x, y, p);
                rest = rest.substring(n);
                y += lineH;
                lines++;
            }
        }
        return y;
    }

    private Bitmap renderShareCard(String mediaPath, String posterDataUrl, String dish,
                                   String dateText, String note, String insight) {
        int W = 1080, H = 1440;
        Bitmap bg = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bg);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setShader(new LinearGradient(0, 0, W, H,
                new int[]{0xFFFDF6EC, 0xFFF8E9D6, 0xFFF1D9BF}, null, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, W, H, p);
        p.setShader(null);
        p.setColor(0x1FC97B36);
        c.drawCircle(940, 110, 230, p);
        p.setColor(0x14B9633F);
        c.drawCircle(40, 1380, 210, p);

        /* 图片区：本地成品照片 / 视频封面 / 暖色兜底 */
        RectF imgRect = new RectF(68, 148, 1012, 816);
        c.save();
        Path clip = new Path();
        clip.addRoundRect(imgRect, 46, 46, Path.Direction.CW);
        c.clipPath(clip);
        p.setShader(new LinearGradient(68, 148, 1012, 816,
                new int[]{0xFFEFC18C, 0xFFDD955F, 0xFFBC6B46}, null, Shader.TileMode.CLAMP));
        c.drawRect(imgRect, p);
        p.setShader(null);
        Bitmap pic = loadSharePic(mediaPath, posterDataUrl, 940);
        if (pic != null) {
            Paint ip = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
            int bw = pic.getWidth(), bh = pic.getHeight();
            float targetRatio = imgRect.width() / imgRect.height();
            float srcRatio = bw / (float) Math.max(1, bh);
            Rect src;
            if (srcRatio > targetRatio) {
                int sw = Math.round(bh * targetRatio);
                int sx = (bw - sw) / 2;
                src = new Rect(sx, 0, sx + sw, bh);
            } else {
                int sh = Math.round(bw / targetRatio);
                int sy = (bh - sh) / 2;
                src = new Rect(0, sy, bw, sy + sh);
            }
            c.drawBitmap(pic, src, imgRect, ip);
            pic.recycle();
        } else {
            Paint tp = new Paint(Paint.ANTI_ALIAS_FLAG);
            tp.setColor(0x66FFFFFF);
            tp.setTextSize(280);
            tp.setTextAlign(Paint.Align.CENTER);
            tp.setTypeface(Typeface.create(Typeface.SERIF, Typeface.BOLD));
            c.drawText("味", 540, 620, tp);
        }
        c.restore();

        /* 顶部品牌 */
        p.setColor(0xFF9A6B3F);
        p.setTextSize(32);
        p.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
        c.drawText("源勺 · 下厨成果", 78, 96, p);
        p.setTextSize(24);
        p.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL));
        p.setTextAlign(Paint.Align.RIGHT);
        c.drawText(dateText == null ? "" : dateText, 1002, 94, p);
        p.setTextAlign(Paint.Align.LEFT);

        /* 菜名与分隔线 */
        p.setColor(0xFF2D2018);
        p.setTextSize(66);
        p.setTypeface(Typeface.create(Typeface.SERIF, Typeface.BOLD));
        c.drawText(dish == null || dish.length() == 0 ? "下厨记录" : dish, 78, 926, p);
        p.setColor(0x33B9834A);
        p.setStrokeWidth(2);
        c.drawLine(78, 956, 1002, 956, p);

        /* 备注与感悟 */
        Paint bp = new Paint(Paint.ANTI_ALIAS_FLAG);
        bp.setColor(0xFF4A3A2E);
        bp.setTextSize(37);
        bp.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL));
        float y = drawShareText(c, note, bp, 78, 1020, 924, 4, 54, "这道菜，是我今天认真生活的证据。");
        if (insight != null && insight.trim().length() > 0 && y <= 1215) {
            Paint insp = new Paint(Paint.ANTI_ALIAS_FLAG);
            insp.setColor(0xFF8A6A4E);
            insp.setTextSize(30);
            insp.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL));
            drawShareText(c, "感悟：" + insight, insp, 78, y + 10, 924, 2, 44, null);
        }

        /* 底部寄语 */
        p.setShader(null);
        p.setColor(0xFFB9834A);
        p.setTextSize(36);
        p.setTypeface(Typeface.create(Typeface.SERIF, Typeface.BOLD));
        c.drawText("好好吃饭，认真生活。", 78, 1330, p);
        p.setColor(0xFFA58A73);
        p.setTextSize(23);
        p.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL));
        c.drawText("源勺 Yuanshao · 把每一次下厨，留成自己的味道", 78, 1382, p);
        return bg;
    }

    /** 生成 1080×1440 成果分享卡片并调起系统分享面板 */
    @JavascriptInterface
    public boolean shareCard(final String mediaPath, final String posterDataUrl, final String dish,
                             final String dateText, final String note, final String insight) {
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    Bitmap card = renderShareCard(mediaPath, posterDataUrl, dish, dateText, note, insight);
                    File f = PhotoProvider.shareFile(act);
                    File parent = f.getParentFile();
                    if (parent != null && !parent.exists()) parent.mkdirs();
                    FileOutputStream fo = new FileOutputStream(f);
                    try {
                        card.compress(Bitmap.CompressFormat.PNG, 96, fo);
                        fo.flush();
                    } finally {
                        try { fo.close(); } catch (Throwable ignored) {}
                    }
                    card.recycle();
                    final String text = "我做了「" + (dish == null ? "一道菜" : dish) + "」—— 好好吃饭，认真生活。来自源勺";
                    act.runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            try {
                                Intent i = new Intent(Intent.ACTION_SEND);
                                i.setType("image/png");
                                i.putExtra(Intent.EXTRA_STREAM, PhotoProvider.shareUri());
                                i.putExtra(Intent.EXTRA_TEXT, text);
                                i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                                act.startActivity(Intent.createChooser(i, "分享我的下厨成果"));
                            } catch (Throwable ignored) {
                            }
                        }
                    });
                } catch (Throwable e) {
                    toast("分享卡片生成失败，再试一次吧");
                }
            }
        }).start();
        return true;
    }

    @JavascriptInterface
    public boolean shareImage(final String dataUrl, final String text) {
        try {
            if (dataUrl == null) return false;
            int comma = dataUrl.indexOf(',');
            if (comma < 0) return false;
            byte[] data = Base64.decode(dataUrl.substring(comma + 1), Base64.DEFAULT);
            File f = PhotoProvider.shareFile(act);
            File parent = f.getParentFile();
            if (parent != null && !parent.exists()) parent.mkdirs();
            FileOutputStream fo = new FileOutputStream(f);
            try {
                fo.write(data);
                fo.flush();
            } finally {
                try { fo.close(); } catch (Throwable ignored) {}
            }
            final String safeText = text == null ? "" : text;
            act.runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    try {
                        Intent i = new Intent(Intent.ACTION_SEND);
                        i.setType("image/png");
                        i.putExtra(Intent.EXTRA_STREAM, PhotoProvider.shareUri());
                        if (safeText.length() > 0) i.putExtra(Intent.EXTRA_TEXT, safeText);
                        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                        act.startActivity(Intent.createChooser(i, "分享我的下厨成果"));
                    } catch (Throwable ignored) {
                    }
                }
            });
            return true;
        } catch (Throwable e) {
            return false;
        }
    }
}