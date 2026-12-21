<?php
/**
 * 掌勺 · 在线语音接口（2.4.2：服务器已安装语音模型目录）
 *
 * 目录探测（不耗额度，不合成）：
 *   GET  tts.php?probe=1
 *   POST tts.php   {"action":"probe","probe":1}
 *   → {ok:true, installed:true|false, provider:"server-models"|"none", models:[{id,name,engine,capabilities,voices:[...]}], default_model, default_voice}
 *
 * 语音合成（返回音频字节，mp3 或 wav）：
 *   GET  tts.php?text=...&model=...&voice=...&lang=zh-CN&pitch=0
 *   POST tts.php   {"text":"...","model":"...","voice":"...","lang":"zh-CN","pitch":0}
 *   音频字节由 config.php 的 tts_models 里登记的服务器模型生成；不会偷偷回退 Google/Edge/浏览器。
 *   没装模型 → 503 {ok:false,error}；模型或音色未安装 → 404/400 {ok:false,error}；模型调用失败 → 502 {ok:false,error}。
 *
 * 服务器主人可在 config.php 里选择并安装模型（openai 兼容服务 / 本机命令行模型 / 可选的 edge）。
 * 详见 config.sample.php 的「在线语音模型」一节与 server/tools/tts_models_check.php。
 */
require_once __DIR__ . '/lib.php';
require_once __DIR__ . '/edge_tts.php';
require_once __DIR__ . '/tts_lib.php';

zs_cors();

global $ZS_DATA_DIR;
$cacheDir = rtrim($ZS_DATA_DIR, '/\\') . '/tts-cache';

$in = zs_in();

/* ---------- 1. 目录探测 ---------- */
$wantProbe = (isset($_GET['probe']) && (string)$_GET['probe'] === '1')
    || (isset($in['probe']) && (string)$in['probe'] === '1')
    || (isset($in['action']) && (string)$in['action'] === 'probe');
if ($wantProbe) {
    zs_json(zs_tts_catalog(), 200);
}

/* ---------- 2. 读取参数 ---------- */
$pick = function ($k, $def = '') use ($in) {
    if (isset($in[$k]) && is_scalar($in[$k])) return (string)$in[$k];
    if (isset($_GET[$k]) && is_scalar($_GET[$k])) return (string)$_GET[$k];
    if (isset($_POST[$k]) && is_scalar($_POST[$k])) return (string)$_POST[$k];
    return $def;
};
$text = trim($pick('text', ''));
$modelId = trim($pick('model', ''));
$voiceId = trim($pick('voice', ''));
$lang = trim($pick('lang', 'zh-CN'));
$pitch = (int)$pick('pitch', '0');

if ($lang === '' || !in_array($lang, array('zh-CN', 'zh-TW', 'en'), true)) {
    $hasZh = preg_match('/[\x{4e00}-\x{9fff}]/u', $text);
    $hasEn = preg_match('/[A-Za-z]/', $text);
    $lang = $hasZh ? 'zh-CN' : ($hasEn ? 'en' : 'zh-CN');
}
if ($pitch < -50) $pitch = -50;
if ($pitch > 50) $pitch = 50;

if ($text === '') zs_json(array('ok' => false, 'error' => '缺少 text 参数'), 400);
$len = function_exists('mb_strlen') ? mb_strlen($text, 'UTF-8') : strlen($text);
if ($len > 500) zs_json(array('ok' => false, 'error' => '文字太长（' . $len . ' 字），在线语音单次最多 500 字'), 400);

/* ---------- 3. 限流（只限制合成请求） ---------- */
if (!zs_rate_hit('tts:' . zs_client_ip(), 180, 300)) {
    @header('Retry-After: 60');
    zs_json(array('ok' => false, 'error' => '朗读请求太频繁，请稍后再试'), 429);
}

/* ---------- 4. 按服务器模型目录校验并合成 ---------- */
$catalog = zs_tts_catalog();
$sel = zs_tts_select($catalog, $modelId, $voiceId);
if (empty($sel['ok'])) {
    zs_json(array('ok' => false, 'error' => $sel['error'], 'installed' => !empty($catalog['installed']), 'models' => count($catalog['models'])), (int)$sel['status']);
}
$modelPublic = $sel['model_public'];
$engine = $modelPublic['engine'];
$pitchApplied = !empty($modelPublic['capabilities']['pitch']) ? $pitch : 0;

if (!is_dir($cacheDir)) @mkdir($cacheDir, 0775, true);
$cacheKey = md5('v3|' . $sel['model_id'] . '|' . $sel['voice_id'] . '|' . $pitchApplied . '|' . $lang . '|' . $text);
$ttl = (int)zs_tts_cfg('tts_ttl', 7 * 86400);
$cacheMax = (int)zs_tts_cfg('tts_cache_max', 300);

$serve = function ($file, $ext, $hit) use ($modelPublic, $sel, $lang, $pitchApplied) {
    $mime = ($ext === 'wav') ? 'audio/wav' : 'audio/mpeg';
    @header('Content-Type: ' . $mime);
    @header('Content-Length: ' . filesize($file));
    @header('Cache-Control: private, max-age=3600');
    @header('X-ZS-TTS-Model: ' . $modelPublic['id']);
    @header('X-ZS-TTS-Voice: ' . $sel['voice_id']);
    @header('X-ZS-TTS-Engine: ' . $modelPublic['engine']);
    @header('X-ZS-TTS-Lang: ' . $lang);
    @header('X-ZS-TTS-Pitch: ' . $pitchApplied);
    @header('X-ZS-TTS-Cache: ' . ($hit ? 'hit' : 'miss'));
    readfile($file);
    exit;
};

foreach (array('mp3', 'wav') as $ext) {
    $f = $cacheDir . '/' . $cacheKey . '.' . $ext;
    if (is_file($f) && filesize($f) > 400 && ($ttl <= 0 || (time() - filemtime($f)) < $ttl)) {
        @touch($f);
        $serve($f, $ext, true);
    }
}

$err = '';
$res = zs_tts_synthesize($sel['model'], $sel['model_id'], $engine, $sel['voice_id'], $text, $lang, $pitchApplied, $err);
if ($res === false) {
    zs_json(array(
        'ok' => false,
        'error' => '语音模型「' . $modelPublic['name'] . '」合成失败：' . ($err !== '' ? $err : '未知错误'),
        'model' => $sel['model_id'],
        'voice' => $sel['voice_id'],
        'engine' => $engine,
    ), 502);
}

$ext = $res['ext'];
$outFile = $cacheDir . '/' . $cacheKey . '.' . $ext;
$tmpFile = $outFile . '.tmp' . getmypid();
if (@file_put_contents($tmpFile, $res['data']) !== false) {
    @rename($tmpFile, $outFile);
} else {
    @unlink($tmpFile);
    @header('Content-Type: ' . $res['mime']);
    @header('Content-Length: ' . strlen($res['data']));
    @header('Cache-Control: no-store');
    @header('X-ZS-TTS-Model: ' . $modelPublic['id']);
    @header('X-ZS-TTS-Voice: ' . $sel['voice_id']);
    @header('X-ZS-TTS-Engine: ' . $engine);
    @header('X-ZS-TTS-Cache: bypass');
    echo $res['data'];
    exit;
}

/* 清理过期缓存，并控制在 tts_cache_max 内 */
$now = time();
$files = @glob($cacheDir . '/*.{mp3,wav}', GLOB_BRACE);
if (is_array($files)) {
    $alive = array();
    foreach ($files as $f) {
        if (!is_file($f)) continue;
        if ($ttl > 0 && ($now - filemtime($f)) > $ttl) { @unlink($f); continue; }
        $alive[] = $f;
    }
    if ($cacheMax > 0 && count($alive) > $cacheMax) {
        usort($alive, function ($a, $b) { return filemtime($a) - filemtime($b); });
        $drop = count($alive) - $cacheMax;
        for ($i = 0; $i < $drop; $i++) @unlink($alive[$i]);
    }
}

$serve($outFile, $ext, false);