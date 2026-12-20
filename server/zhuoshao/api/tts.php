<?php
/**
 * 掌勺在线语音（可选功能）
 *   GET  tts.php?text=...&lang=zh-CN        → 返回 audio/mpeg
 *   POST tts.php  {text, lang}              → 返回 audio/mpeg
 *   GET  tts.php?probe=1                    → {ok:true, service:...}
 * 服务端代取自然中文女声并缓存，App 端离线/在线可随时切换。
 * 说明：仅转发公开朗读接口用于个人学习，请勿滥用。
 */
require_once __DIR__ . '/lib.php';
zs_cors();

global $ZS_DATA_DIR;
$cacheDir = $ZS_DATA_DIR . '/tts-cache';

if (isset($_GET['probe'])) {
    zs_json(array('ok' => true, 'service' => 'online-tts', 'version' => '1.0', 'ts' => time()));
}

$in = zs_in();
$text = isset($_GET['text']) ? (string)$_GET['text'] : (isset($in['text']) ? (string)$in['text'] : '');
$text = trim(preg_replace('/\s+/u', ' ', $text));
if ($text === '') zs_json(array('ok' => false, 'error' => '没有文字可朗读。'), 400);
if (mb_strlen($text, 'UTF-8') > 500) $text = mb_substr($text, 0, 500, 'UTF-8');

$lang = isset($_GET['lang']) ? (string)$_GET['lang'] : (isset($in['lang']) ? (string)$in['lang'] : '');
if (!in_array($lang, array('zh-CN', 'zh-TW', 'en'), true)) {
    $lang = preg_match('/[\x{4e00}-\x{9fff}]/u', $text) ? 'zh-CN' : 'en';
}

if (!zs_rate_hit('tts:' . zs_client_ip(), 180, 300)) {
    zs_json(array('ok' => false, 'error' => '朗读请求太频繁，稍等一下。'), 429);
}

$key = md5($lang . '|' . $text);
$file = $cacheDir . '/' . $key . '.mp3';

function zs_serve_mp3($file) {
    $size = filesize($file);
    header('Content-Type: audio/mpeg');
    header('Content-Length: ' . $size);
    header('Cache-Control: public, max-age=604800');
    header('Accept-Ranges: none');
    if (isset($_SERVER['REQUEST_METHOD']) && $_SERVER['REQUEST_METHOD'] === 'HEAD') exit;
    readfile($file);
    exit;
}

if (is_file($file) && filesize($file) > 400) zs_serve_mp3($file);

/** 按标点切成 ≤95 字的小段（公开朗读接口单次有长度限制） */
function zs_tts_chunks($text, $max = 95) {
    $parts = preg_split('/(?<=[，。！？；、,.!?;:：\n])/u', $text, -1, PREG_SPLIT_NO_EMPTY);
    $chunks = array();
    $cur = '';
    foreach ($parts as $p) {
        $p = trim($p);
        if ($p === '') continue;
        if (mb_strlen($p, 'UTF-8') > $max) {
            if ($cur !== '') { $chunks[] = $cur; $cur = ''; }
            while (mb_strlen($p, 'UTF-8') > 0) {
                $chunks[] = mb_substr($p, 0, $max, 'UTF-8');
                $p = mb_substr($p, $max, null, 'UTF-8');
            }
            continue;
        }
        if ($cur !== '' && mb_strlen($cur . $p, 'UTF-8') > $max) {
            $chunks[] = $cur;
            $cur = $p;
        } else {
            $cur .= $p;
        }
    }
    if ($cur !== '') $chunks[] = $cur;
    return $chunks;
}

function zs_fetch_tts($chunk, $lang) {
    $q = urlencode($chunk);
    $urls = array(
        'https://translate.googleapis.com/translate_tts?ie=UTF-8&client=gtx&tl=' . rawurlencode($lang) . '&q=' . $q,
        'https://translate.google.com/translate_tts?ie=UTF-8&client=tw-ob&tl=' . rawurlencode($lang) . '&q=' . $q,
    );
    foreach ($urls as $url) {
        if (function_exists('curl_init')) {
            $ch = curl_init($url);
            curl_setopt($ch, CURLOPT_RETURNTRANSFER, true);
            curl_setopt($ch, CURLOPT_CONNECTTIMEOUT, 8);
            curl_setopt($ch, CURLOPT_TIMEOUT, 20);
            curl_setopt($ch, CURLOPT_FOLLOWLOCATION, true);
            curl_setopt($ch, CURLOPT_SSL_VERIFYPEER, true);
            curl_setopt($ch, CURLOPT_HTTPHEADER, array('User-Agent: Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Safari/537.36', 'Accept: */*'));
            $body = curl_exec($ch);
            $code = (int)curl_getinfo($ch, CURLINFO_RESPONSE_CODE);
            $type = (string)curl_getinfo($ch, CURLINFO_CONTENT_TYPE);
            curl_close($ch);
        } else {
            $ctx = stream_context_create(array('http' => array('timeout' => 20, 'ignore_errors' => true), 'ssl' => array('verify_peer' => true)));
            $body = @file_get_contents($url, false, $ctx);
            $code = $body !== false ? 200 : 0;
            $type = '';
        }
        if ($body === false || $code !== 200 || strlen($body) < 400) continue;
        if ($type !== '' && stripos($type, 'audio') === false) continue;
        $b0 = ord($body[0]);
        if ($b0 !== 0xFF && substr($body, 0, 3) !== 'ID3') continue;
        return $body;
    }
    return false;
}

$chunks = zs_tts_chunks($text, 95);
$audio = '';
foreach ($chunks as $c) {
    $part = zs_fetch_tts($c, $lang);
    if ($part === false) {
        if ($audio !== '') break; /* 已拿到一部分就先返回，别整段丢 */
        zs_json(array('ok' => false, 'error' => '在线语音服务暂时连不上，请检查网络或稍后再试。'), 502);
    }
    $audio .= $part;
}
if (strlen($audio) < 400) zs_json(array('ok' => false, 'error' => '没有取到语音数据。'), 502);

if (!is_dir($cacheDir)) @mkdir($cacheDir, 0775, true);
$tmp = $file . '.' . getmypid() . '.tmp';
if (@file_put_contents($tmp, $audio) !== false) @rename($tmp, $file);
/* 偶尔清理过旧缓存，避免目录无限涨 */
if (rand(1, 40) === 1) {
    $files = @glob($cacheDir . '/*.mp3');
    if (is_array($files) && count($files) > 700) {
        usort($files, function ($a, $b) { return filemtime($a) - filemtime($b); });
        foreach (array_slice($files, 0, 250) as $old) @unlink($old);
    }
}

header('Content-Type: audio/mpeg');
header('Content-Length: ' . strlen($audio));
header('Cache-Control: public, max-age=604800');
if (isset($_SERVER['REQUEST_METHOD']) && $_SERVER['REQUEST_METHOD'] === 'HEAD') exit;
echo $audio;
exit;