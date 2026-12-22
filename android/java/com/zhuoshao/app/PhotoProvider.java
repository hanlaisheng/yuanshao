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
 * 源勺 2.6.0：给系统相机提供一个可写的临时图片 URI（不申请存储权限）。
 * 只暴露 cache/camera_shot.jpg 这一个文件，不接受任意路径，避免目录穿越。
 */
public class PhotoProvider extends ContentProvider {

    public static final String AUTHORITY = "com.zhuoshao.app.photoprovider";
    public static final String CAMERA_FILE = "camera_shot.jpg";

    public static File cameraFile(Context ctx) {
        return new File(ctx.getCacheDir(), CAMERA_FILE);
    }

    public static Uri cameraUri() {
        return Uri.parse("content://" + AUTHORITY + "/camera.jpg");
    }

    @Override
    public boolean onCreate() {
        return true;
    }

    private File target() {
        Context c = getContext();
        return c == null ? null : cameraFile(c);
    }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        File f = target();
        if (f == null) throw new FileNotFoundException("no context");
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
        return "image/jpeg";
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection, String[] selectionArgs, String sortOrder) {
        File f = target();
        if (f == null) return null;
        if (projection == null) projection = new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE};
        String[] cols = new String[projection.length];
        Object[] vals = new Object[projection.length];
        for (int i = 0; i < projection.length; i++) {
            String col = projection[i];
            cols[i] = col;
            if (OpenableColumns.DISPLAY_NAME.equals(col)) vals[i] = CAMERA_FILE;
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