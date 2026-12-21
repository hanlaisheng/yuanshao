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
 * 在线语音播放器（可选）：从自己的服务器取自然女声 mp3，本地缓存后播放。
 * 与内置离线引擎互不影响：用户选「在线」时前端调这里，选「离线」时走 OfflineTtsEngine。
 * 播放完成回调 window.__ttsDone；失败回调 window.__ttsOnlineFail。
 */
public class OnlineTtsPlayer {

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

    private static String safeVoice(String voice) {
        if (voice == null || voice.length() == 0) return "xiaoxiao";
        if (voice.equals("xiaoxiao") || voice.equals("xiaoyi") || voice.equals("yunxi") || voice.equals("yunyang")) return voice;
        return "xiaoxiao";
    }

    private static int safePitch(double pitch) {
        int p = (int) Math.round(pitch);
        if (p < -12) p = -12;
        if (p > 12) p = 12;
        return p;
    }

    private File fileFor(String text, String lang, String voice, int pitch) {
        String k = (lang == null ? "zh-CN" : lang) + "|" + safeVoice(voice) + "|" + pitch + "|" + text;
        return new File(cacheDir(), md5(k) + ".mp3");
    }

    private File ensureFile(String text, String lang, String voice, int pitch) throws Exception {
        File f = fileFor(text, lang, voice, pitch);
        if (f.exists() && f.length() > 500) return f;
        byte[] data = OnlineApi.getTts(text, lang, safeVoice(voice), pitch);
        File tmp = new File(f.getAbsolutePath() + ".tmp");
        FileOutputStream fo = new FileOutputStream(tmp);
        fo.write(data);
        fo.flush();
        fo.close();
        if (!tmp.renameTo(f)) {
            f.delete();
            tmp.renameTo(f);
        }
        return f;
    }

    @JavascriptInterface
    public boolean available() {
        return true;
    }

    /** 预取：只下载缓存不播放，翻到下一步几乎秒出（2.4.0：带音色与音调） */
    @JavascriptInterface
    public void prefetch(final String text, double rate, final String lang, final String voice, double pitch) {
        if (released || text == null || text.length() == 0) return;
        final int fpitch = safePitch(pitch);
        final String fvoice = safeVoice(voice);
        pool.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    ensureFile(text, lang, fvoice, fpitch);
                } catch (Throwable ignored) {
                }
            }
        });
    }

    /** 朗读任意文字；读完回调前端 __ttsDone */
    @JavascriptInterface
    public void speak(final String text, double rate, final String lang, final String voice, double pitch) {
        if (released || text == null || text.length() == 0) return;
        final float frate = (float) rate;
        final int fpitch = safePitch(pitch);
        final String fvoice = safeVoice(voice);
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
                    final File f = ensureFile(text, lang, fvoice, fpitch);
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