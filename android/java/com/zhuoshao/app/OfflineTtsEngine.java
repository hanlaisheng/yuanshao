package com.zhuoshao.app;

import android.content.Context;
import android.content.res.AssetManager;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import com.k2fsa.sherpa.onnx.GeneratedAudio;
import com.k2fsa.sherpa.onnx.OfflineTts;
import com.k2fsa.sherpa.onnx.OfflineTtsConfig;
import com.k2fsa.sherpa.onnx.OfflineTtsMatchaModelConfig;
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.FutureTask;

/**
 * 源勺 2.0 内置离线语音。
 *
 * 模型：Matcha-TTS（中文 baker，int8 量化后约 37MB）+ Vocos 22kHz 声码器（int8 量化后约 13MB），sherpa-onnx 在本机推理，全程不联网。
 * 2.6.0：模型由 123MB 压到约 50MB（权重 int8 + DequantizeLinear，兼容内置 ONNX Runtime），并换用 .unpacked-3 标记，升级后自动用新版模型覆盖旧解包文件。
 *
 * 链路：文本 → 按标点断句 → 单线程合成队列（同一时刻只跑一个 generate，引擎本身不是线程安全的）
 *       → 转成 16 位 PCM 进 LRU 缓存 → 播放线程按顺序写 AudioTrack，边算边播。
 * 说明：
 *  - 合成全部走同一条单线程队列（朗读分段 + 下一步预取都排队），不会并发调用 native 引擎，也不会抢 CPU 让手机发烫；
 *  - 停止/切步骤时取消还没开始的分段任务，只等正在算的那一小段结束；
 *  - 第一段在第一个逗号就断开（≥8 字），后面的段才攒到 12 字，起播更快；
 *  - 每段首尾各做 3ms 淡入淡出防接缝爆音；不做静音裁剪，不丢字头气声；
 *  - 播完按播放头位置确认真播完才释放 AudioTrack，尾巴不会被砍；
 *  - 缓存直接存 short[]（比 float 省一半内存，播的时候不用再转换）。
 */
public class OfflineTtsEngine {

    private static final String TAG = "ZhuoShaoVOICE";
    private static final String DIR = "tts2";
    private static final String ACOUSTIC = "model-steps-3.onnx";
    private static final String VOCODER = "vocos-22khz-univ.onnx";
    private static final String MARK = ".unpacked-3";
    /** 单段最多 46 字：再长模型容易漏字，再短气口碎 */
    private static final int MAX_SEG = 46;
    /** 第一段的分段门槛：第一个逗号攒够 8 字就断，尽快出声 */
    private static final int FIRST_SOFT = 8;
    /** 后续段落的分段门槛：逗号攒够 12 字再断，避免"葱、姜、蒜"被切碎 */
    private static final int SOFT_MIN = 12;
    /** 整体提一点响度，同时留余量避免削波破音（实测该模型峰值 0.6~0.7） */
    private static final float GAIN = 1.2f;
    /** 段首/段尾淡入淡出的采样数（22kHz 下约 3ms） */
    private static final int EDGE = 66;
    /** 合成结果缓存上限（按 short 字节数算），重复朗读不用再算一遍 */
    private static final long CACHE_MAX = 12L * 1024 * 1024;
    /** 音频通道连续多久不收数据就判定为卡死，放弃当前这句话（正常播放时缓冲区每 0.5 秒就会腾出空位） */
    private static final long STALL_MS = 2500;
    /** 播放头连续多久不动就判定为播完/通道停摆 */
    private static final long DRAIN_STALL_MS = 3000;
    private static final short[] NONE = new short[0];

    private final Context ctx;
    private final Handler ui = new Handler(Looper.getMainLooper());
    /** 播放/朗读调度：单线程，负责 warmUp、speak 的 AudioTrack 写入与等待 */
    private final ExecutorService synth = Executors.newSingleThreadExecutor();
    /** 合成队列：单线程，所有 tts.generate 都在这里排队，绝不并发进入 native 引擎 */
    private final ExecutorService genPool = Executors.newSingleThreadExecutor();

    private volatile OfflineTts tts;
    private volatile boolean loading;
    private volatile String err;
    /** 朗读令牌：每次 speak/stop 递增，旧任务发现令牌变了就尽快退出 */
    private volatile int token = 0;
    /** 预取令牌：speak 或新的 prefetch 都会让它递增，旧预取在下一段前放弃 */
    private volatile int pfToken = 0;
    private volatile AudioTrack track;
    /** 本次朗读中音频通道是否卡死（卡死后不再补气口、不等播完，直接收尾让队列继续） */
    private volatile boolean stalled;
    /** 当前朗读已提交但还没播放完的分段任务，stop() 时逐个取消 */
    private volatile List<FutureTask<short[]>> pending;

    /** 分段文本+语速 -> PCM16（22050Hz 单声道），LRU，重复朗读/听全文更快 */
    private final LinkedHashMap<String, short[]> cache =
            new LinkedHashMap<String, short[]>(16, 0.75f, true);
    private long cacheBytes = 0;

    public OfflineTtsEngine(Context c) {
        this.ctx = c.getApplicationContext();
    }

    public boolean isReady() {
        return tts != null;
    }

    public boolean isLoading() {
        return loading;
    }

    public String lastError() {
        return err;
    }

    /** 后台预热：第一次安装要把模型从 apk 摊到 data 目录，晚点开始不抢启动 */
    public void warmUp() {
        if (tts != null || loading) return;
        loading = true;
        synth.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    OfflineTts e = ensure();
                    Log.i(TAG, "ready sampleRate=" + e.getSampleRate() + " speakers=" + e.getNumSpeakers());
                    MainActivity.callJs("window.__ttsReady&&window.__ttsReady()");
                } catch (Throwable t) {
                    err = String.valueOf(t.getMessage());
                    Log.e(TAG, "init failed", t);
                } finally {
                    loading = false;
                }
            }
        });
    }

    /** 朗读一段文字；播完/失败都会回调 JS 的 __ttsDone，让队列继续 */
    public void speak(final String text, final float speed) {
        final int my = ++token;
        pfToken++;
        cancelPending();
        if (text == null || text.trim().length() == 0) {
            doneLater(0);
            return;
        }
        synth.execute(new Runnable() {
            @Override
            public void run() {
                AudioTrack t = null;
                long frames = 0;
                long t0 = System.currentTimeMillis();
                long firstAt = 0;
                try {
                    OfflineTts e = ensure();
                    if (my != token) return;
                    final String clean = clean(text);
                    if (clean.length() == 0) {
                        doneLater(0);
                        return;
                    }
                    final float sp = speed <= 0f ? 1f : speed;
                    final List<String> segs = split(clean);
                    final int rate = e.getSampleRate();
                    stalled = false;
                    t = openTrack(rate);
                    if (my != token) return;
                    track = t;
                    t.play();

                    // 把所有分段按顺序丢进单线程合成队列：
                    // 第 1 段算完立刻写进 AudioTrack 开口，后面几段在播放的同时接着算。
                    List<FutureTask<short[]>> futs = new ArrayList<FutureTask<short[]>>(segs.size());
                    for (int i = 0; i < segs.size(); i++) {
                        final String seg = segs.get(i);
                        final float speed2 = sp;
                        futs.add(new FutureTask<short[]>(new Callable<short[]>() {
                            @Override
                            public short[] call() {
                                if (my != token) return NONE;
                                short[] hit = cacheGet(seg, speed2);
                                if (hit != null) return hit;
                                short[] pcm = generateToPcm(seg, speed2);
                                if (pcm.length > 0) cachePut(seg, speed2, pcm);
                                return pcm;
                            }
                        }));
                    }
                    pending = futs;
                    for (FutureTask<short[]> ft : futs) genPool.submit(ft);

                    for (int k = 0; k < segs.size(); k++) {
                        if (my != token) break;
                        short[] pcm;
                        try {
                            pcm = futs.get(k).get();
                        } catch (Throwable t2) {
                            pcm = NONE;
                        }
                        if (my != token) break;
                        if (firstAt == 0 && pcm.length > 0) {
                            firstAt = System.currentTimeMillis() - t0;
                            Log.i(TAG, "first audio in " + firstAt + "ms");
                        }
                        if (pcm.length > 0) frames += writePcm(t, pcm, 0, pcm.length, my);
                        if (stalled) break;
                        if (k < segs.size() - 1 && my == token) {
                            frames += writeSilence(t, gapOf(segs.get(k), rate), my);
                            if (stalled) break;
                        }
                    }
                    if (my == token && !stalled) drain(t, frames, my);

                    long cost = System.currentTimeMillis() - t0;
                    float audio = frames / (float) rate;
                    Log.i(TAG, "speak chars=" + clean.length() + " segs=" + segs.size()
                            + " audio=" + String.format(Locale.US, "%.2f", audio) + "s"
                            + " cost=" + cost + "ms"
                            + " first=" + firstAt + "ms"
                            + " rtf=" + String.format(Locale.US, "%.2f", audio <= 0 ? 0 : cost / 1000f / audio)
                            + (stalled ? " STALLED" : ""));
                } catch (Throwable t2) {
                    err = String.valueOf(t2.getMessage());
                    Log.e(TAG, "speak failed", t2);
                    ui.post(new Runnable() {
                        @Override
                        public void run() {
                            MainActivity.callJs("window.__ttsErr&&window.__ttsErr('语音引擎出错了，完全退出源勺再开一次')");
                        }
                    });
                } finally {
                    closeTrack(t);
                    if (my == token) doneLater(60);
                }
            }
        });
    }

    /** 预热下一段：排进同一条合成队列，当前朗读的各段算完就顺手把下一步也合成好 */
    public void prefetch(final String text, final float speed) {
        if (text == null || text.trim().length() == 0) return;
        final int my = ++pfToken;
        genPool.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    OfflineTts e = ensure();
                    if (my != pfToken) return;
                    String clean = clean(text);
                    if (clean.length() == 0) return;
                    final float sp = speed <= 0f ? 1f : speed;
                    List<String> segs = split(clean);
                    for (int i = 0; i < segs.size(); i++) {
                        if (my != pfToken || Thread.currentThread().isInterrupted()) return;
                        String seg = segs.get(i);
                        if (seg.length() == 0 || cacheGet(seg, sp) != null) continue;
                        short[] pcm = generateToPcm(seg, sp);
                        if (my != pfToken) return;
                        if (pcm.length > 0) cachePut(seg, sp, pcm);
                    }
                } catch (Throwable t) {
                    Log.w(TAG, "prefetch failed: " + t);
                }
            }
        });
    }

    /** 诊断用：只合成不播放，返回样本数与采样率（走同一条合成队列，不和朗读抢） */
    public String probe(String text) {
        try {
            final OfflineTts e = ensure();
            if (text == null || text.trim().length() == 0) return "empty";
            final String clean = clean(text);
            FutureTask<GeneratedAudio> ft = new FutureTask<GeneratedAudio>(new Callable<GeneratedAudio>() {
                @Override
                public GeneratedAudio call() {
                    return e.generate(clean, 0, 1.0f);
                }
            });
            genPool.submit(ft);
            GeneratedAudio a = ft.get();
            int n = a == null || a.getSamples() == null ? -1 : a.getSamples().length;
            Log.i(TAG, "probe samples=" + n);
            return "samples=" + n + " rate=" + (a == null ? 0 : a.getSampleRate()) + " loadErr=" + err;
        } catch (Throwable t) {
            Log.e(TAG, "probe failed", t);
            return "err " + t;
        }
    }

    public void stop() {
        token++;
        pfToken++;
        cancelPending();
        AudioTrack t = track;
        track = null;
        if (t != null) {
            // 只暂停+清空缓冲，真正 release 交给合成线程，避免两个线程同时动同一个 AudioTrack
            try {
                t.pause();
                t.flush();
            } catch (Throwable ignored) {
            }
        }
    }

    public void shutdown() {
        stop();
        synth.shutdownNow();
        genPool.shutdownNow();
    }

    /* ---------------- 内部 ---------------- */

    private void cancelPending() {
        List<FutureTask<short[]>> p = pending;
        pending = null;
        if (p == null) return;
        for (int i = 0; i < p.size(); i++) {
            try {
                p.get(i).cancel(false);
            } catch (Throwable ignored) {
            }
        }
    }

    /** float 样本 → 16 位 PCM：增益 + 限幅 + 段首尾 3ms 淡入淡出（防接缝爆音），全部在缓存前算一次 */
    private short[] toPcm(float[] src) {
        int n = src.length;
        if (n == 0) return NONE;
        short[] out = new short[n];
        int edge = Math.min(EDGE, n / 4);
        for (int i = 0; i < n; i++) {
            float v = src[i] * GAIN;
            if (edge > 0) {
                if (i < edge) v *= i / (float) edge;
                else if (i >= n - edge) v *= (n - 1 - i) / (float) edge;
            }
            if (v > 1f) v = 1f;
            if (v < -1f) v = -1f;
            out[i] = (short) Math.round(v * 32767f);
        }
        return out;
    }

    /** 只能在 genPool 线程里调用：真正跑模型的唯一入口 */
    private short[] generateToPcm(String seg, float speed) {
        try {
            OfflineTts e = tts;
            if (e == null) return NONE;
            GeneratedAudio a = e.generate(seg, 0, speed);
            if (a == null || a.getSamples() == null) return NONE;
            return toPcm(a.getSamples());
        } catch (Throwable t2) {
            Log.w(TAG, "gen failed [" + seg + "]: " + t2);
            return NONE;
        }
    }

    private AudioTrack openTrack(int rate) {
        int min = AudioTrack.getMinBufferSize(rate, AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT);
        if (min <= 0) min = rate;                    // 兜底 0.5 秒
        // 缓冲至少 0.5 秒，且必须按帧（2 字节）对齐，否则 Builder 直接抛 "Invalid audio buffer size"
        int want = Math.max(min, rate * 2 / 2);
        int bufSize = (want + 3) / 4 * 4;
        if (Build.VERSION.SDK_INT >= 23) {
            try {
                return new AudioTrack.Builder()
                        .setAudioAttributes(new AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_MEDIA)
                                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                                .build())
                        .setAudioFormat(new AudioFormat.Builder()
                                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                                .setSampleRate(rate)
                                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                                .build())
                        .setBufferSizeInBytes(bufSize)
                        .setTransferMode(AudioTrack.MODE_STREAM)
                        .build();
            } catch (Throwable e) {
                Log.w(TAG, "AudioTrack.Builder failed, fallback: " + e);
            }
        }
        AudioTrack t = new AudioTrack(AudioManager.STREAM_MUSIC, rate, AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT, bufSize, AudioTrack.MODE_STREAM);
        return t;
    }

    /**
     * 非阻塞写入 PCM：声音正常推进时和阻塞写一样快；被 stop() 时下一轮立刻退出；
     * 万一音频通道卡死（蓝牙爆音、HAL 无响应、模拟器没声卡）写不进数据，等 STALL_MS 后放弃这一句，
     * 绝不会让播放线程永远卡在 write 里，后面的步骤也就不会被堵死。
     */
    private long writePcm(AudioTrack t, short[] pcm, int off, int len, int my) {
        if (t == null || len <= 0) return 0;
        int done = 0;
        long last = System.currentTimeMillis();
        while (done < len) {
            if (my != token) break;
            int got = writeSome(t, pcm, off + done, len - done);
            if (got < 0) {
                Log.w(TAG, "write err " + got);
                stalled = true;
                break;
            }
            if (got == 0) {
                if (System.currentTimeMillis() - last > STALL_MS) {
                    stalled = true;
                    Log.w(TAG, "audio sink stalled (wrote " + done + "/" + len + ")");
                    break;
                }
                try {
                    Thread.sleep(5);
                } catch (InterruptedException e) {
                    break;
                }
                continue;
            }
            done += got;
            last = System.currentTimeMillis();
        }
        return done;
    }

    private int writeSome(AudioTrack t, short[] pcm, int off, int len) {
        try {
            if (Build.VERSION.SDK_INT >= 23) return t.write(pcm, off, len, AudioTrack.WRITE_NON_BLOCKING);
            return t.write(pcm, off, len);
        } catch (Throwable e) {
            Log.w(TAG, "write failed: " + e);
            return -1;
        }
    }

    private long writeSilence(AudioTrack t, int frames, int my) {
        if (t == null || frames <= 0) return 0;
        return writePcm(t, new short[frames], 0, frames, my);
    }

    /** 等音频真的播完再收摊，最后几个字不会被 stop() 砍掉 */
    private void drain(AudioTrack t, long frames, int my) {
        if (t == null || frames <= 0) return;
        long base = t.getPlaybackHeadPosition();
        long limit = System.currentTimeMillis() + 30000;
        long lastPlayed = 0;
        long lastMove = System.currentTimeMillis();
        while (System.currentTimeMillis() < limit && my == token) {
            long played = (t.getPlaybackHeadPosition() - base) & 0xffffffffL;
            if (played >= frames) return;
            long now = System.currentTimeMillis();
            if (played != lastPlayed) {
                lastPlayed = played;
                lastMove = now;
            } else if (now - lastMove > DRAIN_STALL_MS) {
                Log.w(TAG, "drain stall played=" + played + "/" + frames);
                return;
            }
            try {
                Thread.sleep(30);
            } catch (InterruptedException e) {
                return;
            }
        }
    }

    private void closeTrack(AudioTrack t) {
        if (t == null) return;
        try {
            t.stop();
        } catch (Throwable ignored) {
        }
        try {
            t.release();
        } catch (Throwable ignored) {
        }
        if (track == t) track = null;
    }

    private void doneLater(final int delay) {
        ui.postDelayed(new Runnable() {
            @Override
            public void run() {
                MainActivity.callJs("window.__ttsDone&&window.__ttsDone()");
            }
        }, delay);
    }

    private OfflineTts ensure() throws IOException {
        OfflineTts e = tts;
        if (e != null) return e;
        synchronized (this) {
            if (tts != null) return tts;
            tts = build();
            return tts;
        }
    }

    private OfflineTts build() throws IOException {
        File dir = ensureModel();
        try {
            System.loadLibrary("onnxruntime");
        } catch (Throwable ignored) {
        }
        OfflineTtsMatchaModelConfig matcha = OfflineTtsMatchaModelConfig.builder()
                .setAcousticModel(new File(dir, ACOUSTIC).getAbsolutePath())
                .setVocoder(new File(dir, VOCODER).getAbsolutePath())
                .setLexicon(new File(dir, "lexicon.txt").getAbsolutePath())
                .setTokens(new File(dir, "tokens.txt").getAbsolutePath())
                .build();
        OfflineTtsModelConfig model = OfflineTtsModelConfig.builder()
                .setMatcha(matcha)
                .setNumThreads(2)
                .setDebug(false)
                .setProvider("cpu")
                .build();
        String fsts = new File(dir, "phone.fst").getAbsolutePath() + ","
                + new File(dir, "date.fst").getAbsolutePath() + ","
                + new File(dir, "number.fst").getAbsolutePath();
        OfflineTtsConfig cfg = OfflineTtsConfig.builder()
                .setModel(model)
                .setRuleFsts(fsts)
                .setMaxNumSentences(4)
                .setSilenceScale(0.3f)
                .build();
        return new OfflineTts(cfg);
    }

    /** 第一次运行把模型从安装包摊到 data 目录，之后直接复用；旧的 1.9 语音目录顺手清掉 */
    private File ensureModel() throws IOException {
        File dir = new File(ctx.getFilesDir(), DIR);
        File mark = new File(dir, MARK);
        if (mark.exists() && new File(dir, ACOUSTIC).exists() && new File(dir, VOCODER).exists()) {
            return dir;
        }
        dir.mkdirs();
        AssetManager am = ctx.getAssets();
        String[] names;
        try {
            names = am.list(DIR);
        } catch (IOException e) {
            names = new String[0];
        }
        if (names == null || names.length == 0) throw new IOException("安装包里没有语音模型");
        byte[] buf = new byte[1024 * 1024];
        for (String n : names) {
            if (n.endsWith(".md") || n.startsWith(".")) continue;
            InputStream in = null;
            FileOutputStream out = null;
            try {
                in = am.open(DIR + "/" + n);
                out = new FileOutputStream(new File(dir, n));
                int r;
                while ((r = in.read(buf)) > 0) out.write(buf, 0, r);
            } finally {
                if (in != null) try { in.close(); } catch (IOException ignored) {}
                if (out != null) try { out.close(); } catch (IOException ignored) {}
            }
        }
        new FileOutputStream(mark).close();
        deleteLegacy();
        return dir;
    }

    /** 1.9 的 Piper 模型（18MB）留着也没用，直接删掉腾空间 */
    private void deleteLegacy() {
        try {
            File old = new File(ctx.getFilesDir(), "tts");
            if (old.exists()) {
                File[] fs = old.listFiles();
                if (fs != null) for (File f : fs) f.delete();
                old.delete();
            }
        } catch (Throwable ignored) {
        }
    }

    /* ---------------- 文本处理 ---------------- */

    /**
     * 按标点断句：句号/问号/感叹号/分号必断；
     * 第一段在第一个逗号（≥8 字）就断，尽快出声；后续逗号要攒够 12 字（避免"葱、姜、蒜"切碎）；
     * 单段最长 46 字，每段保证有句末标点收尾，模型不会吞掉最后一个字。
     */
    private List<String> split(String s) {
        List<String> out = new ArrayList<String>();
        StringBuilder cur = new StringBuilder();
        boolean first = true;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            cur.append(c);
            boolean hard = (c == '。' || c == '！' || c == '？' || c == '；');
            boolean soft = (c == '，' || c == '：');
            int need = first ? FIRST_SOFT : SOFT_MIN;
            if (hard || (soft && cur.length() >= need) || cur.length() >= MAX_SEG) {
                out.add(finish(cur.toString()));
                cur.setLength(0);
                first = false;
            }
        }
        if (cur.length() > 0) out.add(finish(cur.toString()));
        List<String> kept = new ArrayList<String>();
        for (int i = 0; i < out.size(); i++) {
            String p = out.get(i);
            if (p.replaceAll("[。，！？；：、\\s]", "").length() > 0) kept.add(p);
        }
        return kept;
    }

    private String finish(String s) {
        String t = s.trim();
        if (t.length() == 0) return t;
        char last = t.charAt(t.length() - 1);
        if (last == '。' || last == '！' || last == '？' || last == '；' || last == '，' || last == '：') return t;
        return t + "。";
    }

    private int gapOf(String seg, int rate) {
        String t = seg.trim();
        char last = t.length() == 0 ? '，' : t.charAt(t.length() - 1);
        float sec;
        if (last == '。' || last == '！' || last == '？') sec = 0.26f;
        else if (last == '；' || last == '：') sec = 0.20f;
        else sec = 0.13f;
        return Math.max(1, Math.round(rate * sec));
    }

    /**
     * 模型只认字词，去掉表情、圈码、多余符号。
     * 连续标点会切出空句子让模型崩掉，所以必须合并；开头的标点也要去掉。
     */
    private String clean(String s) {
        StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '①' || c == '②' || c == '③' || c == '④' || c == '⑤'
                    || c == '⑥' || c == '⑦' || c == '⑧' || c == '⑨' || c == '⑩') {
                sb.append("第").append("一二三四五六七八九十".charAt(c - '①')).append("、");
            } else if (c == '～' || c == '~') {
                sb.append('到');
            } else if (c == '·' || c == '*') {
                sb.append(' ');
            } else if (c == '、' || c == ',' || c == '，') {
                sb.append('，');
            } else if (c == '.' || c == '。') {
                sb.append('。');
            } else if (c == '\n' || c == '\r' || c == '\t') {
                sb.append('。');
            } else if (isReadable(c)) {
                sb.append(c);
            } else if (c == ' ') {
                sb.append(' ');
            }
        }
        String out = sb.toString();
        out = out.replaceAll("\\s+", " ");
        out = out.replaceAll("([。，！？；：])(?:\\s*\\1)+", "$1");
        out = out.replaceAll("[。，！？；：][。，！？；：]+", "。");
        out = out.replaceAll("^[。，！？；：、\\s]+", "");
        out = out.trim();
        if (out.length() == 0) return "";
        if (!out.matches(".*[\\u4e00-\\u9fa5A-Za-z0-9].*")) return "";
        return out;
    }

    private boolean isReadable(char c) {
        if (c >= '\u4e00' && c <= '\u9fa5') return true;
        if (c >= 'a' && c <= 'z') return true;
        if (c >= 'A' && c <= 'Z') return true;
        if (c >= '0' && c <= '9') return true;
        return c == '。' || c == '，' || c == '！' || c == '？' || c == '；' || c == '：'
                || c == '、' || c == '（' || c == '）' || c == '“' || c == '”'
                || c == '《' || c == '》' || c == '—' || c == '…';
    }

    /* ---------------- 缓存（存 short[]，按字节数做 LRU） ---------------- */

    private String key(String seg, float sp) {
        return Math.round(sp * 100) + "|" + seg;
    }

    private short[] cacheGet(String seg, float sp) {
        synchronized (cache) {
            return cache.get(key(seg, sp));
        }
    }

    private void cachePut(String seg, float sp, short[] data) {
        if (data == null || data.length == 0) return;
        long bytes = data.length * 2L;
        if (bytes > CACHE_MAX / 3) return;
        synchronized (cache) {
            String k = key(seg, sp);
            short[] old = cache.remove(k);
            if (old != null) cacheBytes -= old.length * 2L;
            cache.put(k, data);
            cacheBytes += bytes;
            Iterator<Map.Entry<String, short[]>> it = cache.entrySet().iterator();
            while (cacheBytes > CACHE_MAX && it.hasNext()) {
                Map.Entry<String, short[]> en = it.next();
                cacheBytes -= en.getValue().length * 2L;
                it.remove();
            }
        }
    }
}