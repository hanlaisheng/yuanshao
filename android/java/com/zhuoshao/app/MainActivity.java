package com.zhuoshao.app;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.media.AudioManager;
import android.media.ToneGenerator;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.view.KeyEvent;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.util.Locale;

/**
 * 源勺：用一个 WebView 装本地页面，所有菜谱和图片都在 assets 里，不联网也能用。
 * 语音走内置的离线引擎（Matcha-TTS + Vocos），不依赖手机语音包、不联网。
 */
public class MainActivity extends Activity {

    private static final int REQ_FILE = 1001;
    private static final int REQ_CAMERA = 1002;

    private WebView web;
    /** 内置离线语音引擎（sherpa-onnx + Matcha），不依赖手机语音包 */
    private OfflineTtsEngine voice;
    /** 权限（麦克风 / 通知 / 后台计时） */
    private ToolsBridge tools;
    /** 可选在线语音播放器（用户选「在线」时才用，不选不联网） */
    private OnlineTtsPlayer onlineTts;
    private static WebView sWeb;

    /** 选文件（导入菜谱 / 成果打卡拍照）用的回调，WebView 靠它把文件交回给网页 */
    private ValueCallback<Uri[]> fileCb;
    /** 成果打卡拍照的临时文件与 content URI（2.6.0） */
    private File cameraFile;
    private Uri cameraUri;

    private final Handler ui = new Handler(Looper.getMainLooper());
    /** 做菜模式：只有这时候才把音量键拦下来当翻页用 */
    private boolean cookMode = false;
    /** 首页连按两次返回才退出，防止手滑把 App 关掉 */
    private long lastBack = 0;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        web = new WebView(this);
        // 方便用电脑浏览器连上来看日志、排查问题（不影响正常使用）
        WebView.setWebContentsDebuggingEnabled(true);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setAllowFileAccess(true);
        s.setAllowContentAccess(true);
        // 2.4.0：在线内容包安装在 files/content 下，页面需要能加载这些本地 file:// 图片与配音
        try { s.setAllowFileAccessFromFileURLs(true); } catch (Throwable ignored) { }
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setTextZoom(100);
        s.setSupportZoom(false);
        s.setBuiltInZoomControls(false);
        s.setDisplayZoomControls(false);
        s.setUseWideViewPort(false);
        s.setLoadWithOverviewMode(false);
        s.setCacheMode(WebSettings.LOAD_DEFAULT);

        // 透明底：冷启动时先露出窗口背景上的启动画面，页面画出来再盖住，不会白屏
        web.setBackgroundColor(0x00000000);
        web.setOverScrollMode(WebView.OVER_SCROLL_NEVER);

        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, String url) {
                if (url == null) return false;
                if (url.startsWith("file://")) return false;
                if (url.startsWith("http")) {
                    openSmart(url);
                    return true;
                }
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
                } catch (Exception ignored) {
                }
                return true;
            }
        });

        // WebView 自己不会弹选文件框，要手动接住
        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> callback,
                                             FileChooserParams params) {
                if (fileCb != null) {
                    fileCb.onReceiveValue(null);
                    fileCb = null;
                }
                fileCb = callback;
                boolean image = isImageRequest(params);
                if (image && params != null && params.isCaptureEnabled()) {
                    // 2.6.0：成果打卡「拍照」——直接调系统相机，写到 PhotoProvider 暴露的临时文件
                    return launchCamera();
                }
                Intent intent;
                try {
                    intent = params.createIntent();
                    if (image) {
                        intent.setType("image/*");
                        intent.addCategory(Intent.CATEGORY_OPENABLE);
                    }
                } catch (Exception e) {
                    intent = new Intent(Intent.ACTION_GET_CONTENT);
                    intent.addCategory(Intent.CATEGORY_OPENABLE);
                    intent.setType(image ? "image/*" : "*/*");
                }
                try {
                    startActivityForResult(intent, REQ_FILE);
                } catch (Exception e) {
                    // 已经接住了这次选择请求，就必须回传结果；返回 false 让 WebView 再回传一次会触发 Duplicate showFileChooser result 崩溃
                    cancelFileChooser();
                    Toast.makeText(MainActivity.this, "打不开图片选择器：" + String.valueOf(e.getMessage()), Toast.LENGTH_SHORT).show();
                    return true;
                }
                return true;
            }
        });

        web.addJavascriptInterface(new NativeBridge(), "AndroidApp");
        web.addJavascriptInterface(new VoiceBridge(), "ZhuoVoice");
        tools = new ToolsBridge(this);
        web.addJavascriptInterface(tools, "Zhuo");
        onlineTts = new OnlineTtsPlayer(this);
        web.addJavascriptInterface(onlineTts, "ZhuoOnline");
        web.addJavascriptInterface(new CloudBridge(), "ZhuoCloud");
        web.addJavascriptInterface(new ContentBridge(this), "ZhuoContent");
        web.addJavascriptInterface(new JournalBridge(this), "ZhuoJournal");
        sWeb = web;
        voice = new OfflineTtsEngine(this);
        setContentView(web);
        cleanupStaleCache();
        web.loadUrl("file:///android_asset/index.html");
    }

    /** 2.6.0：清掉残留的更新安装包，避免 cache/update.apk 常年占 170MB */
    private void cleanupStaleCache() {
        try {
            if (UpdateManager.isBusy()) return;
            File dir = getCacheDir();
            if (dir == null) return;
            File apk = new File(dir, "update.apk");
            if (apk.exists()) {
                long now = System.currentTimeMillis();
                long installedAt = 0;
                try {
                    installedAt = getPackageManager().getPackageInfo(getPackageName(), 0).lastUpdateTime;
                } catch (Throwable ignored) {
                }
                // 更新包比当前版本还旧，说明已经装完/装失败了；或者放了一周还没用，也清掉。
                // 如果正在走「允许安装未知应用」的授权流程，包是新的，会保留下来继续用。
                boolean stale = installedAt > 0 && apk.lastModified() + 3000 < installedAt;
                if (!stale && now - apk.lastModified() > 7L * 24 * 3600 * 1000) stale = true;
                if (stale && apk.delete()) {
                    File meta = new File(dir, "update.apk.meta");
                    if (meta.exists()) meta.delete();
                }
            }
            File oldShot = new File(dir, PhotoProvider.CAMERA_FILE);
            if (oldShot.exists() && System.currentTimeMillis() - oldShot.lastModified() > 24L * 3600 * 1000) oldShot.delete();
        } catch (Throwable ignored) {
        }
    }

    private static boolean isImageRequest(WebChromeClient.FileChooserParams params) {
        if (params == null) return false;
        try {
            if (params.isCaptureEnabled()) return true;
            String[] types = params.getAcceptTypes();
            if (types != null) {
                for (String t : types) {
                    if (t != null) {
                        String s = t.trim().toLowerCase(Locale.US);
                        if (s.startsWith("image/") || s.equals("image/*") || s.contains("image/")) return true;
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    private void cancelFileChooser() {
        ValueCallback<Uri[]> cb = fileCb;
        fileCb = null;
        if (cb != null) {
            try { cb.onReceiveValue(null); } catch (Throwable ignored) {}
        }
    }

    /** 调系统相机拍照，输出到 PhotoProvider 的临时文件 */
    private boolean launchCamera() {
        try {
            Intent i = new Intent(MediaStore.ACTION_IMAGE_CAPTURE);
            cameraFile = PhotoProvider.cameraFile(this);
            File parent = cameraFile.getParentFile();
            if (parent != null && !parent.exists()) parent.mkdirs();
            if (cameraFile.exists()) cameraFile.delete();
            cameraUri = PhotoProvider.cameraUri();
            i.putExtra(MediaStore.EXTRA_OUTPUT, cameraUri);
            i.setClipData(ClipData.newRawUri("photo", cameraUri));
            i.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_READ_URI_PERMISSION);
            if (i.resolveActivity(getPackageManager()) == null) {
                cancelFileChooser();
                Toast.makeText(this, "没有找到相机应用，可从相册选择照片", Toast.LENGTH_SHORT).show();
                return true;
            }
            startActivityForResult(i, REQ_CAMERA);
            return true;
        } catch (Exception e) {
            cancelFileChooser();
            Toast.makeText(this, "打不开相机：" + String.valueOf(e.getMessage()) + "，可从相册选择照片", Toast.LENGTH_SHORT).show();
            return true;
        }
    }

    /* ---------------- 内置离线语音（不依赖手机语音包） ---------------- */

    public static void callJs(final String js) {
        final WebView w = sWeb;
        if (w == null) return;
        w.post(new Runnable() {
            @Override
            public void run() {
                try {
                    w.evaluateJavascript(js, null);
                } catch (Throwable ignored) {
                }
            }
        });
    }

    public class VoiceBridge {
        /** 引擎可用（模型已加载完成） */
        @JavascriptInterface
        public boolean ready() {
            return voice != null && voice.isReady();
        }

        /** 预热：提前把模型摊开、加载好，第一次点朗读就不用等 */
        @JavascriptInterface
        public void warm() {
            if (voice != null) voice.warmUp();
        }

        /** 朗读任意文字，读完回调 window.__ttsDone */
        @JavascriptInterface
        public void speak(String text, float rate) {
            if (voice != null) voice.speak(text, rate);
        }

        /** 预取下一段：先合成好放缓存，翻到下一步几乎秒出 */
        @JavascriptInterface
        public void prefetch(String text, float rate) {
            if (voice != null) voice.prefetch(text, rate);
        }

        @JavascriptInterface
        public void stop() {
            if (voice != null) voice.stop();
        }

        /** 诊断：只合成不播放 */
        @JavascriptInterface
        public String probe(String text) {
            return voice == null ? "no engine" : voice.probe(text);
        }
    }

    /* ---------------- 原生小工具：存文件 / 常亮 / 做菜模式 / 闹铃 ---------------- */

    public class NativeBridge {

        /** 把文字存成文件，返回给用户看的位置；失败返回空串 */
        @JavascriptInterface
        public String saveFile(String name, String content) {
            if (name == null || content == null) return "";
            String safe = name.replaceAll("[\\\\/:*?\"<>|]", "-");
            try {
                if (Build.VERSION.SDK_INT >= 29) {
                    ContentValues cv = new ContentValues();
                    cv.put(MediaStore.MediaColumns.DISPLAY_NAME, safe);
                    cv.put(MediaStore.MediaColumns.MIME_TYPE, "application/json");
                    cv.put(MediaStore.MediaColumns.RELATIVE_PATH,
                            Environment.DIRECTORY_DOWNLOADS + "/源勺");
                    Uri uri = getContentResolver()
                            .insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv);
                    if (uri == null) return "";
                    OutputStream os = getContentResolver().openOutputStream(uri);
                    if (os == null) return "";
                    os.write(content.getBytes("UTF-8"));
                    os.flush();
                    os.close();
                    return "下载/源勺/" + safe;
                } else {
                    File dir = new File(getExternalFilesDir(null), "备份");
                    if (!dir.exists() && !dir.mkdirs()) return "";
                    File f = new File(dir, safe);
                    FileOutputStream fo = new FileOutputStream(f);
                    fo.write(content.getBytes("UTF-8"));
                    fo.flush();
                    fo.close();
                    return f.getAbsolutePath();
                }
            } catch (Exception e) {
                return "";
            }
        }

        /** 打开站外链接：手机上装了抖音 / B 站 / 下厨房就先进 App，没装才走浏览器 */
        @JavascriptInterface
        public boolean openLink(final String url) {
            return openSmart(url);
        }

        /** 复制文字到剪贴板，微信里直接粘贴 */
        @JavascriptInterface
        public void copyText(final String text) {
            if (text == null) return;
            ui.post(new Runnable() {
                @Override
                public void run() {
                    try {
                        ClipboardManager cm =
                                (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                        if (cm != null) {
                            cm.setPrimaryClip(ClipData.newPlainText("源勺", text));
                        }
                    } catch (Exception ignored) {
                    }
                }
            });
        }

        /** 做菜时别让屏幕自己黑掉 */
        @JavascriptInterface
        public void keepScreen(final boolean on) {
            ui.post(new Runnable() {
                @Override
                public void run() {
                    if (on) {
                        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                    } else {
                        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                    }
                }
            });
        }

        /** 做菜模式开关：打开后音量键变成上一步 / 下一步 */
        @JavascriptInterface
        public void setCookMode(final boolean on) {
            cookMode = on;
        }

        /** 时间到：用铃声通道响，比网页的提示音大得多，静音也听得见 */
        @JavascriptInterface
        public void ringAlarm() {
            ui.post(new Runnable() {
                @Override
                public void run() {
                    playAlarm();
                }
            });
        }

        /** 计时交给系统排程：网页被切到后台、手机锁屏也不耽误响 */
        @JavascriptInterface
        public void scheduleAlarm(final int seconds) {
            ui.post(new Runnable() {
                @Override
                public void run() {
                    cancelAlarmNow();
                    if (seconds <= 0) return;
                    alarmRun = new Runnable() {
                        @Override
                        public void run() {
                            alarmRun = null;
                            playAlarm();
                        }
                    };
                    ui.postDelayed(alarmRun, seconds * 1000L);
                }
            });
        }

        @JavascriptInterface
        public void cancelAlarm() {
            ui.post(new Runnable() {
                @Override
                public void run() {
                    cancelAlarmNow();
                }
            });
        }

        /** 手动检查更新（2.2.0：多源下载、断点续传、暂停/继续、移动网络确认、SHA-256 强校验） */
        @JavascriptInterface
        public void checkUpdate() {
            ui.post(new Runnable() {
                @Override
                public void run() {
                    new UpdateManager(MainActivity.this).check();
                }
            });
        }

        @JavascriptInterface
        public String appVersion() {
            return new UpdateManager(MainActivity.this).currentVersion();
        }

        /** 2.2.0 静默检查更新：仅查版本号；原生层负责 24h 节流、自动开关与失败静默，结果经 __updateState 回推前端 */
        @JavascriptInterface
        public void silentCheckUpdate() {
            ui.post(new Runnable() {
                @Override
                public void run() {
                    new UpdateManager(MainActivity.this).silentCheck();
                }
            });
        }

        /** 2.2.0 读取更新状态（是否有新版本 / 是否已忽略 / 是否显示红点徽标） */
        @JavascriptInterface
        public String getUpdateState() {
            return new UpdateManager(MainActivity.this).getState();
        }

        /** 2.2.0 同步设置里的「自动检查更新」「使用镜像源加速」开关（原生层持久化） */
        @JavascriptInterface
        public void setUpdatePrefs(final boolean auto, final boolean mirror) {
            new UpdateManager(MainActivity.this).setPrefs(auto, mirror);
        }

        /** 2.2.0 随前端深色/浅色主题同步系统状态栏、导航栏底色与图标明暗（避免深色页面顶部一条白条） */
        @JavascriptInterface
        public void setSystemBarTheme(final boolean dark) {
            ui.post(new Runnable() {
                @Override
                public void run() {
                    try {
                        android.view.Window w = getWindow();
                        int bar = Color.parseColor(dark ? "#1B1512" : "#FAF6EF");
                        w.setStatusBarColor(bar);
                        w.setNavigationBarColor(bar);
                        if (Build.VERSION.SDK_INT >= 30) {
                            WindowInsetsController ic = w.getInsetsController();
                            if (ic != null) {
                                int light = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
                                ic.setSystemBarsAppearance(dark ? 0 : light, light);
                            }
                        } else {
                            int f = w.getDecorView().getSystemUiVisibility();
                            int lightFlags = android.view.View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | (Build.VERSION.SDK_INT >= 26 ? android.view.View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR : 0);
                            w.getDecorView().setSystemUiVisibility(dark ? (f & ~lightFlags) : (f | lightFlags));
                        }
                    } catch (Throwable ignored) {}
                }
            });
        }
    }

    private Runnable alarmRun;

    private void cancelAlarmNow() {
        if (alarmRun != null) {
            ui.removeCallbacks(alarmRun);
            alarmRun = null;
        }
    }

    private void playAlarm() {
        final ToneGenerator tg;
        try {
            tg = new ToneGenerator(AudioManager.STREAM_ALARM, 100);
        } catch (Exception e) {
            return;
        }
        for (int i = 0; i < 3; i++) {
            final int k = i;
            ui.postDelayed(new Runnable() {
                @Override
                public void run() {
                    try {
                        tg.startTone(ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, 900);
                    } catch (Exception ignored) {
                    }
                    if (k == 2) {
                        ui.postDelayed(new Runnable() {
                            @Override
                            public void run() {
                                try {
                                    tg.release();
                                } catch (Exception ignored) {
                                }
                            }
                        }, 1100);
                    }
                }
            }, i * 1300L);
        }
    }

    /* ---------------- 站外链接：先 App 后网页 ---------------- */

    /** 依次尝试：App 内的搜索页 → App 首页 → 浏览器 */
    private boolean openSmart(String url) {
        if (url == null) return false;
        Uri uri;
        try {
            uri = Uri.parse(url);
        } catch (Exception e) {
            return false;
        }
        String host = uri.getHost() == null ? "" : uri.getHost().toLowerCase(Locale.ROOT);
        String keyword = searchKeyword(uri, host);

        java.util.ArrayList<String> deep = new java.util.ArrayList<>();
        if (host.contains("douyin.com") || host.contains("iesdouyin.com")) {
            if (keyword != null) deep.add("snssdk1128://search?keyword=" + Uri.encode(keyword));
            deep.add("snssdk1128://");
        } else if (host.contains("bilibili.com") || host.contains("b23.tv")) {
            if (keyword != null) deep.add("bilibili://search?keyword=" + Uri.encode(keyword));
            deep.add("bilibili://");
        } else if (host.contains("xiachufang.com")) {
            if (keyword != null) deep.add("xiachufang://search?keyword=" + Uri.encode(keyword));
            deep.add("xiachufang://");
        }

        for (String d : deep) {
            if (launchIfPossible(d)) return true;   // 进了 App 就不再开浏览器
        }
        return launchIfPossible(url.startsWith("http") ? url : "https://" + url);
    }

    /** 从搜索链接里把“红烧肉 做法”这种关键词抠出来 */
    private String searchKeyword(Uri uri, String host) {
        try {
            String kw = uri.getQueryParameter("keyword");
            if (kw == null) kw = uri.getQueryParameter("q");
            if (kw == null && host.contains("douyin.com")) {
                String path = uri.getPath();
                if (path != null && path.startsWith("/search/")) {
                    kw = Uri.decode(path.substring("/search/".length()));
                }
            }
            if (kw == null && host.contains("bilibili.com")) {
                String path = uri.getPath();
                if (path != null && path.startsWith("/search/")) {
                    kw = Uri.decode(path.substring("/search/".length()));
                }
            }
            return kw;
        } catch (Exception e) {
            return null;
        }
    }

    private boolean launchIfPossible(String url) {
        try {
            Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    /* ---------------- 文件选择回调 ---------------- */

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        if (requestCode == REQ_CAMERA) {
            Uri[] result = null;
            if (resultCode == RESULT_OK && cameraFile != null && cameraFile.exists() && cameraFile.length() > 0) {
                result = new Uri[]{cameraUri};
            }
            if (fileCb != null) {
                fileCb.onReceiveValue(result);
                fileCb = null;
            }
            return;
        }
        if (requestCode == REQ_FILE) {
            Uri[] result = null;
            if (resultCode == RESULT_OK && data != null) {
                if (data.getClipData() != null) {
                    int n = data.getClipData().getItemCount();
                    result = new Uri[n];
                    for (int i = 0; i < n; i++) {
                        result[i] = data.getClipData().getItemAt(i).getUri();
                    }
                } else if (data.getData() != null) {
                    result = new Uri[]{data.getData()};
                }
            }
            if (fileCb != null) {
                fileCb.onReceiveValue(result);
                fileCb = null;
            }
            return;
        }
        super.onActivityResult(requestCode, resultCode, data);
    }

    /* ---------------- 按键 ---------------- */

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        // 做菜模式里，音量下 = 下一步，音量上 = 上一步（手上有油也能翻）
        if (cookMode && (keyCode == KeyEvent.KEYCODE_VOLUME_DOWN || keyCode == KeyEvent.KEYCODE_VOLUME_UP)) {
            final int d = keyCode == KeyEvent.KEYCODE_VOLUME_DOWN ? 1 : -1;
            if (web != null) {
                web.evaluateJavascript("window.__volKey&&window.__volKey(" + d + ")", null);
            }
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }

    @Override
    public void onBackPressed() {
        if (web == null) {
            super.onBackPressed();
            return;
        }
        web.evaluateJavascript("(window.__appBack&&window.__appBack())?'1':'0'", new ValueCallback<String>() {
            @Override
            public void onReceiveValue(String value) {
                if (value == null || value.indexOf('1') < 0) {
                    long now = System.currentTimeMillis();
                    if (now - lastBack > 2000) {
                        lastBack = now;
                        Toast.makeText(MainActivity.this, "再按一次退出源勺", Toast.LENGTH_SHORT).show();
                    } else {
                        finish();
                    }
                }
            }
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        cleanupStaleCache();
        // 从系统授权页回来时刷新状态：电池优化这类授权没有回调，只能在这里问一次
        if (tools != null) {
            web.postDelayed(new Runnable() {
                @Override
                public void run() {
                    callJs("window.__permRefresh&&window.__permRefresh()");
                }
            }, 400);
        }
    }

    @Override
    protected void onPause() {
        if (tools != null) tools.onPause();
        super.onPause();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        boolean ok = grantResults != null && grantResults.length > 0
                && grantResults[0] == android.content.pm.PackageManager.PERMISSION_GRANTED;
        if (requestCode == ToolsBridge.REQ_NOTIF) {
            callJs("window.__permResult&&window.__permResult('notif'," + (ok ? "1" : "0") + ")");
        }
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
    }

    @Override
    protected void onDestroy() {
        cancelAlarmNow();
        if (tools != null) {
            try {
                tools.onDestroy();
            } catch (Throwable ignored) {
            }
            tools = null;
        }
        if (voice != null) {
            try {
                voice.shutdown();
            } catch (Throwable ignored) {
            }
            voice = null;
        }
        if (onlineTts != null) {
            try {
                onlineTts.shutdown();
            } catch (Throwable ignored) {
            }
            onlineTts = null;
        }
        if (web != null) {
            web.destroy();
            web = null;
            sWeb = null;
        }
        super.onDestroy();
    }
}