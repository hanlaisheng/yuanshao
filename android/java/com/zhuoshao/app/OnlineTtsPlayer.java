package com.zhuoshao.app;

import android.content.Context;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.media.PlaybackParams;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.webkit.JavascriptInterface;

import java.io.File;
import java.io.FileOutputStream;
import java.security.MessageDigest;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 源勺在线语音播放器（2.4.2）
 * 语音来自「服务器上由管理员安装并登记」的模型：前端先通过 catalog() 读取服务器真实目录（probe），
 * 朗读时把 model + voice + lang + pitch 一并传进来，原生层 POST 到 tts.php 取 mp3/wav，缓存后播放。
 *  - 不再硬编码 xiaoxiao，也不再把未知音色偷偷替换成 xiaoxiao；
 *  - 失败只回调前端 __ttsOnlineFail（提示原因），绝不自动落到离线语音或浏览器语音；
 *  - 缓存键包含 model + voice + lang + pitch + 文本，按实际返回格式存 .mp3 / .wav。
 */
public class OnlineTtsPlayer {

    /** 2.6.0：在线语音缓存原来无上限，听多了会越滚越大；现在封顶 24MB，按最久未用清理。 */
    private static final long CACHE_MAX_BYTES = 24L * 1024 * 1024;
    private static final long CACHE_MAX_AGE_MS = 30L * 24 * 3600 * 1000;

    private final Context ctx;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService pool = Executors.newSingleThreadExecutor();
    private MediaPlayer mp;
    private int token = 0;
    private boolean released = false;

    public OnlineTtsPlayer(Context ctx) {
        this.ctx = ctx.getApplicationContext();
    }

    private File cacheDir() {
        File d = new File(ctx.getCacheDir(), "tts_online");
        if (!d.exists()) d.mkdirs();
        return d;
    }

    private static String md5(String s) {
        try {
            MessageDigest md = MessageDigest.getInstance("MD5");
            byte[] b = md.digest(s.getBytes("UTF-8"));
            StringBuilder sb = new StringBuilder();
            for (byte x : b) sb.append(String.format("%02x", x & 0xff));
            return sb.toString();
        } catch (Exception e) {
            return String.valueOf(s.hashCode());
        }
    }

    private static String clean(String s) {
        return s == null ? "" : s.trim();
    }

    private static int safePitch(double pitch) {
        int p = (int) Math.round(pitch);
        if (p < -50) p = -50;
        if (p > 50) p = 50;
        return p;
    }

    private String cacheBase(String text, String lang, String model, String voice, int pitch) {
        String k = "v3|" + clean(model) + "|" + clean(voice) + "|" + clean(lang) + "|" + pitch + "|" + text;
        return md5(k);
    }

    private File fileFor(File dir, String base, String ext) {
        return new File(dir, base + "." + ext);
    }

    private File findCached(File dir, String base) {
        File mp3 = fileFor(dir, base, "mp3");
        if (mp3.exists() && mp3.length() > 500) return mp3;
        File wav = fileFor(dir, base, "wav");
        if (wav.exists() && wav.length() > 500) return wav;
        return null;
    }

    private static boolean isWav(byte[] data) {
        return data != null && data.length > 4 && data[0] == 'R' && data[1] == 'I' && data[2] == 'F' && data[3] == 'F';
    }

    private File ensureFile(String text, String lang, String model, String voice, int pitch) throws Exception {
        File dir = cacheDir();
        String base = cacheBase(text, lang, model, voice, pitch);
        File hit = findCached(dir, base);
        if (hit != null) return hit;
        byte[] data = OnlineApi.getTts(text, lang, clean(model), clean(voice), pitch);
        String ext = isWav(data) ? "wav" : "mp3";
        File f = fileFor(dir, base, ext);
        File tmp = new File(f.getAbsolutePath() + ".tmp");
        FileOutputStream fo = new FileOutputStream(tmp);
        fo.write(data);
        fo.flush();
        fo.close();
        if (!tmp.renameTo(f)) {
            f.delete();
            tmp.renameTo(f);
        }
        pruneCache(dir);
        return f;
    }

    /** 清理超过 30 天的旧缓存，并保证目录总大小不超过 24MB */
    private void pruneCache(File dir) {
        try {
            File[] fs = dir.listFiles();
            if (fs == null || fs.length == 0) return;
            long now = System.currentTimeMillis();
            long total = 0;
            java.util.List<File> keep = new java.util.ArrayList<File>();
            for (File x : fs) {
                if (x == null || !x.isFile()) continue;
                if (x.getName().endsWith(".tmp")) {
                    if (now - x.lastModified() > 3600 * 1000L) x.delete();
                    continue;
                }
                if (now - x.lastModified() > CACHE_MAX_AGE_MS) {
                    x.delete();
                    continue;
                }
                keep.add(x);
                total += x.length();
            }
            if (total <= CACHE_MAX_BYTES) return;
            java.util.Collections.sort(keep, new java.util.Comparator<File>() {
                @Override
                public int compare(File a, File b) {
                    return Long.compare(a.lastModified(), b.lastModified());
                }
            });
            for (File x : keep) {
                if (total <= CACHE_MAX_BYTES) break;
                long n = x.length();
                if (x.delete()) total -= n;
            }
        } catch (Throwable ignored) {
        }
    }

    @JavascriptInterface
    public boolean available() {
        return true;
    }

    /**
     * 读取服务器已安装的语音模型目录（tts.php probe）。
     * 返回原始 JSON 字符串；失败时返回 {ok:false,error:...}，前端会显示明确错误而不是假装有音色。
     */
    @JavascriptInterface
    public String catalog() {
        try {
            return OnlineApi.probeTts();
        } catch (Throwable e) {
            String m = e.getMessage();
            if (m == null || m.length() == 0) m = "连不上服务器";
            try {
                org.json.JSONObject j = new org.json.JSONObject();
                j.put("ok", false);
                j.put("error", m);
                j.put("installed", false);
                j.put("models", new org.json.JSONArray());
                return j.toString();
            } catch (Exception ignored) {
                return "{\"ok\":false,\"error\":\"连不上服务器\",\"installed\":false,\"models\":[]}";
            }
        }
    }

    /** 预取：只下载缓存不播放（2.4.2：model + voice 动态传入） */
    @JavascriptInterface
    public void prefetch(final String text, double rate, final String lang, final String model, final String voice, double pitch) {
        if (released || text == null || text.length() == 0) return;
        final int fpitch = safePitch(pitch);
        pool.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    ensureFile(text, clean(lang), clean(model), clean(voice), fpitch);
                } catch (Throwable ignored) {
                }
            }
        });
    }

    /** 朗读任意文字；读完回调前端 __ttsDone */
    @JavascriptInterface
    public void speak(final String text, double rate, final String lang, final String model, final String voice, double pitch) {
        if (released || text == null || text.length() == 0) return;
        final float frate = (float) rate;
        final int fpitch = safePitch(pitch);
        final int my = ++token;
        main.post(new Runnable() {
            @Override
            public void run() {
                releasePlayer();
            }
        });
        pool.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    final File f = ensureFile(text, clean(lang), clean(model), clean(voice), fpitch);
                    main.post(new Runnable() {
                        @Override
                        public void run() {
                            if (my != token) return;
                            playFile(f, frate, my);
                        }
                    });
                } catch (final Throwable e) {
                    main.post(new Runnable() {
                        @Override
                        public void run() {
                            if (my != token) return;
                            String m = e.getMessage();
                            if (m == null || m.length() == 0) m = "网络";
                            MainActivity.callJs("window.__ttsOnlineFail&&window.__ttsOnlineFail(" + quote(m) + ")");
                        }
                    });
                }
            }
        });
    }

    private static String quote(String s) {
        try {
            return org.json.JSONObject.quote(s);
        } catch (Exception e) {
            return "\"\"";
        }
    }

    private void playFile(final File f, final float rate, final int my) {
        try {
            releasePlayer();
            final MediaPlayer p = new MediaPlayer();
            mp = p;
            p.setAudioStreamType(AudioManager.STREAM_MUSIC);
            p.setDataSource(f.getAbsolutePath());
            p.setOnPreparedListener(new MediaPlayer.OnPreparedListener() {
                @Override
                public void onPrepared(MediaPlayer m) {
                    if (my != token) return;
                    if (Build.VERSION.SDK_INT >= 23) {
                        try {
                            PlaybackParams pp = new PlaybackParams();
                            pp.setSpeed(rate <= 0 ? 1f : rate);
                            m.setPlaybackParams(pp);
                        } catch (Throwable ignored) {
                        }
                    }
                    try {
                        m.start();
                    } catch (Throwable ignored) {
                    }
                }
            });
            p.setOnCompletionListener(new MediaPlayer.OnCompletionListener() {
                @Override
                public void onCompletion(MediaPlayer m) {
                    if (my == token) {
                        if (mp == m) mp = null;
                        try {
                            m.release();
                        } catch (Throwable ignored) {
                        }
                        MainActivity.callJs("window.__ttsDone&&window.__ttsDone()");
                    }
                }
            });
            p.setOnErrorListener(new MediaPlayer.OnErrorListener() {
                @Override
                public boolean onError(MediaPlayer m, int what, int extra) {
                    if (my == token) {
                        if (mp == m) mp = null;
                        try {
                            m.release();
                        } catch (Throwable ignored) {
                        }
                        /* 文件可能下坏了，删掉下次重下 */
                        try {
                            f.delete();
                        } catch (Throwable ignored) {
                        }
                        MainActivity.callJs("window.__ttsOnlineFail&&window.__ttsOnlineFail(\"播放失败\")");
                    }
                    return true;
                }
            });
            p.prepareAsync();
        } catch (Throwable e) {
            MainActivity.callJs("window.__ttsOnlineFail&&window.__ttsOnlineFail(\"播放失败\")");
        }
    }

    @JavascriptInterface
    public void stop() {
        token++;
        main.post(new Runnable() {
            @Override
            public void run() {
                releasePlayer();
            }
        });
    }

    private void releasePlayer() {
        if (mp != null) {
            try {
                mp.stop();
            } catch (Throwable ignored) {
            }
            try {
                mp.release();
            } catch (Throwable ignored) {
            }
            mp = null;
        }
    }

    public void shutdown() {
        released = true;
        stop();
        try {
            pool.shutdownNow();
        } catch (Throwable ignored) {
        }
    }
}