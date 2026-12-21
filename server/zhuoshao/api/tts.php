<?php
/**
 * 掌勺在线语音（可选功能 · 2.4.0 升级为神经语音）
 *   GET  tts.php?text=...&lang=zh-CN&voice=xiaoxiao&pitch=0   → 返回 audio/mpeg
 *   POST tts.php  {text, lang, voice, pitch}                   → 返回 audio/mpeg
 *   GET  tts.php?probe=1                                       → {ok, service, provider, voices}
 * 主通道：微软 Edge Read Aloud 神经语音（晓晓/晓伊/云希/云扬，温柔细腻，音色与音调可调），纯 PHP 直连。
 * 兜底：主通道临时不可用时回退旧版公开朗读接口，保证在线朗读不至于整体不可用。
 * 服务端按 (语言|音色|音调|文本) 缓存 7 天。App 端离线/在线可随时切换。
 */
require_once __DIR__ . '/lib.php';
require_once __DIR__ . '/edge_tts.php';
zs_cors();

global $ZS_DATA_DIR;
$cacheDir = $ZS_DATA_DIR . '/tts-cache';

$VOICE_META = array(
    'xiaoxiao' => array('name' => '晓晓', 'desc' => '温柔治愈 · 推荐', 'gender' => 'f'),
    'xiaoyi'   => array('name' => '晓伊', 'desc' => '细腻灵动', 'gender' => 'f'),
    'yunxi'    => array('name' => '云希', 'desc' => '温润男声', 'gender' => 'm'),
    'yunyang'  => array('name' => '云扬', 'desc' => '沉稳舒展', 'gender' => 'm'),
);

if (isset($_GET['probe'])) {
    $voices = array();
    foreach (zs_edge_voices() as $id => $map) {
        $voices[] = array('id' => $id, 'name' => $VOICE_META[$id]['name'], 'desc' => $VOICE_META[$id]['desc'],
            'gender' => $VOICE_META[$id]['gender'], 'langs' => array_keys($map));
    }
    zs_json(array('ok' => true, 'service' => 'online-tts', 'provider' => 'edge-neural', 'version' => '2.0',
        'voices' => $voices, 'ts' => time()));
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

$voice = isset($_GET['voice']) ? (string)$_GET['voice'] : (isset($in['voice']) ? (string)$in['voice'] : 'xiaoxiao');
if (!isset($VOICE_META[$voice])) $voice = 'xiaoxiao';
$pitch = isset($_GET['pitch']) ? (int)$_GET['pitch'] : (isset($in['pitch']) ? (int)$in['pitch'] : 0);
if ($pitch < -12) $pitch = -12;
if ($pitch > 12) $pitch = 12;

if (!zs_rate_hit('tts:' . zs_client_ip(), 180, 300)) {
    zs_json(array('ok' => false, 'error' => '朗读请求太频繁，稍等一下。'), 429);
}

$key = md5($lang . '|' . $voice . '|' . $pitch . '|' . $text);
$file = $cacheDir . '/' . $key . '.mp3';
/* 缓存保留：7 天过期、总数上限约 300 条（超了清到约 220 条） */
$ZS_TTS_TTL = (!empty($GLOBALS['ZS_CONFIG']['tts_ttl']) && (int)$GLOBALS['ZS_CONFIG']['tts_ttl'] > 0) ? (int)$GLOBALS['ZS_CONFIG']['tts_ttl'] : 7 * 86400;
$ZS_TTS_MAX = (!empty($GLOBALS['ZS_CONFIG']['tts_cache_max']) && (int)$GLOBALS['ZS_CONFIG']['tts_cache_max'] > 0) ? (int)$GLOBALS['ZS_CONFIG']['tts_cache_max'] : 300;

function zs_serve_mp3($file, $engine = 'edge-neural') {
    $size = filesize($file);
    header('Content-Type: audio/mpeg');
    header('Content-Length: ' . $size);
    header('Cache-Control: public, max-age=604800');
    header('Accept-Ranges: none');
    header('X-ZS-TTS-Engine: ' . $engine);
    if (isset($_SERVER['REQUEST_METHOD']) && $_SERVER['REQUEST_METHOD'] === 'HEAD') exit;
    readfile($file);
    exit;
}

if (is_file($file) && filesize($file) > 400 && (time() - filemtime($file)) < $ZS_TTS_TTL) zs_serve_mp3($file);

/** 按标点切段；神经语音单段可较长（默认 420 字），避免频繁建连 */
function zs_tts_chunks($text, $max = 420) {
    if (mb_strlen($text, 'UTF-8') <= $max) return array($text);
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

/** 兜底：旧版公开朗读接口（没有多音色，仅在神经语音通道失败时使用） */
function zs_fetch_tts_legacy($chunk, $lang) {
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

$audio = '';
$engine = 'edge-neural';
list($shortVoice, $voice) = zs_edge_resolve_voice($voice, $lang);
foreach (zs_tts_chunks($text, 420) as $c) {
    $err = '';
    $part = zs_edge_synthesize($c, $shortVoice, $pitch, $err);
    if ($part === false) { $audio = ''; break; }
    $audio .= $part;
}
if ($audio === '' || strlen($audio) < 400) {
    /* 神经语音不可用 → 回退旧版通道（只在短句上限内切分） */
    $engine = 'legacy-fallback';
    $audio = '';
    foreach (zs_tts_chunks($text, 95) as $c) {
        $part = zs_fetch_tts_legacy($c, $lang);
        if ($part === false) {
            zs_json(array('ok' => false, 'error' => '在线语音服务暂时连不上，请检查网络或稍后再试。'), 502);
        }
        $audio .= $part;
    }
}
if (strlen($audio) < 400) zs_json(array('ok' => false, 'error' => '没有取到语音数据。'), 502);

if (!is_dir($cacheDir)) @mkdir($cacheDir, 0775, true);
$tmp = $file . '.' . getmypid() . '.tmp';
if (@file_put_contents($tmp, $audio) !== false) @rename($tmp, $file);
/* 偶尔清理：过期（>7 天）的直接删；有效缓存超过 300 条时从最旧的删到约 220 条 */
if (rand(1, 10) === 1) {
    $files = @glob($cacheDir . '/*.mp3');
    if (is_array($files)) {
        $now = time();
        $alive = array();
        foreach ($files as $f) {
            if ($f === $file) { $alive[] = $f; continue; }
            $mt = @filemtime($f);
            if ($mt === false || $now - $mt > $ZS_TTS_TTL) @unlink($f);
            else $alive[] = $f;
        }
        if (count($alive) > $ZS_TTS_MAX) {
            usort($alive, function ($a, $b) { return (int)@filemtime($a) - (int)@filemtime($b); });
            $drop = count($alive) - 220;
            foreach (array_slice($alive, 0, $drop) as $old) {
                if ($old !== $file) @unlink($old);
            }
        }
    }
}

header('Content-Type: audio/mpeg');
header('Content-Length: ' . strlen($audio));
header('Cache-Control: public, max-age=604800');
header('X-ZS-TTS-Engine: ' . $engine);
if (isset($_SERVER['REQUEST_METHOD']) && $_SERVER['REQUEST_METHOD'] === 'HEAD') exit;
echo $audio;
exit;