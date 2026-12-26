package com.zhuoshao.app;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;

import java.io.File;
import java.io.FileNotFoundException;

/**
 * 源勺 2.7.0：给系统相机 / 分享卡片提供临时文件 URI（不申请存储权限）。
 * 只暴露 cache 下的三个固定文件：拍的照片、录的视频、生成的分享卡片，
 * 不接受任意路径，避免目录穿越。
 */
public class PhotoProvider extends ContentProvider {

    public static final String AUTHORITY = "com.zhuoshao.app.photoprovider";
    public static final String CAMERA_FILE = "camera_shot.jpg";
    public static final String CAMERA_VIDEO_FILE = "camera_video.mp4";
    public static final String SHARE_FILE = "share_card.png";

    public static File cameraFile(Context ctx) {
        return new File(ctx.getCacheDir(), CAMERA_FILE);
    }

    public static File cameraVideoFile(Context ctx) {
        return new File(ctx.getCacheDir(), CAMERA_VIDEO_FILE);
    }

    public static File shareFile(Context ctx) {
        return new File(ctx.getCacheDir(), SHARE_FILE);
    }

    public static Uri cameraUri() {
        return Uri.parse("content://" + AUTHORITY + "/camera.jpg");
    }

    public static Uri cameraVideoUri() {
        return Uri.parse("content://" + AUTHORITY + "/camera.mp4");
    }

    public static Uri shareUri() {
        return Uri.parse("content://" + AUTHORITY + "/share.png");
    }

    @Override
    public boolean onCreate() {
        return true;
    }

    private File target(Uri uri) {
        Context c = getContext();
        if (c == null || uri == null) return null;
        String seg = uri.getLastPathSegment();
        if (seg == null) return null;
        if ("camera.jpg".equals(seg)) return cameraFile(c);
        if ("camera.mp4".equals(seg)) return cameraVideoFile(c);
        if ("share.png".equals(seg)) return shareFile(c);
        return null;
    }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        File f = target(uri);
        if (f == null) throw new FileNotFoundException("unsupported uri");
        File parent = f.getParentFile();
        if (parent != null && !parent.exists()) parent.mkdirs();
        int flags;
        if (mode != null && (mode.contains("w") || mode.contains("t"))) {
            flags = ParcelFileDescriptor.MODE_READ_WRITE
                    | ParcelFileDescriptor.MODE_CREATE
                    | ParcelFileDescriptor.MODE_TRUNCATE;
        } else {
            flags = ParcelFileDescriptor.MODE_READ_ONLY;
        }
        return ParcelFileDescriptor.open(f, flags);
    }

    @Override
    public String getType(Uri uri) {
        File f = target(uri);
        if (f == null) return null;
        String n = f.getName().toLowerCase();
        if (n.endsWith(".mp4")) return "video/mp4";
        if (n.endsWith(".png")) return "image/png";
        return "image/jpeg";
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection, String[] selectionArgs, String sortOrder) {
        File f = target(uri);
        if (f == null) return null;
        if (projection == null) projection = new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE};
        String[] cols = new String[projection.length];
        Object[] vals = new Object[projection.length];
        for (int i = 0; i < projection.length; i++) {
            String col = projection[i];
            cols[i] = col;
            if (OpenableColumns.DISPLAY_NAME.equals(col)) vals[i] = f.getName();
            else if (OpenableColumns.SIZE.equals(col)) vals[i] = f.length();
            else vals[i] = null;
        }
        MatrixCursor c = new MatrixCursor(cols, 1);
        c.addRow(vals);
        return c;
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        return null;
    }

    @Override
    public int delete(Uri uri, String selection, String[] selectionArgs) {
        return 0;
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) {
        return 0;
    }
}