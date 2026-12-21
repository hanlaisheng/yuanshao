<?php
/**
 * 掌勺在线语音 · 服务器语音模型库（2.4.2）
 *
 * 设计目标：
 *  - 在线语音只用服务器上「由管理员选择并安装」的语音模型，不在服务端偷偷回退 Google/Edge；
 *  - `tts.php?probe=1` 或 POST {action:'probe'} 返回的模型/音色目录，完全来自 config.php 的 `tts_models`；
 *    客户端只展示这里真实可调用的模型与音色，避免「说有 4 个音色实际只有一个/浏览器语音」；
 *  - 支持三种引擎：
 *      openai  ：OpenAI 兼容的本地/内网语音服务（Kokoro-FastAPI、openedai-speech、CosyVoice/GPT-SoVITS 适配层等）
 *      command ：直接调用服务器上安装的命令行模型（sherpa-onnx-offline-tts、piper 等），参数模板见 config.sample.php
 *      edge    ：可选的微软 Edge 神经语音（需要管理员明确登记为一个模型才会启用）
 *
 * 注意：本文件只定义函数，不直接输出内容；由 tts.php 与 tools/tts_models_check.php 复用。
 */

if (!defined('ZS_TTS_LIB')) define('ZS_TTS_LIB', 1);

function zs_tts_cfg($key, $def = null) {
    global $ZS_CONFIG;
    if (is_array($ZS_CONFIG) && array_key_exists($key, $ZS_CONFIG) && $ZS_CONFIG[$key] !== '' && $ZS_CONFIG[$key] !== null) {
        return $ZS_CONFIG[$key];
    }
    return $def;
}

function zs_tts_models_raw() {
    $m = zs_tts_cfg('tts_models', array());
    return is_array($m) ? $m : array();
}

/** 将 config 里的模型配置整理成公开目录（只包含已安装且可调用的模型/音色） */
function zs_tts_catalog() {
    $raw = zs_tts_models_raw();
    $models = array();
    $issues = array();

    foreach ($raw as $id => $cfg) {
        $id = (string)$id;
        if ($id === '' || !is_array($cfg)) continue;
        if (array_key_exists('enabled', $cfg) && !$cfg['enabled']) continue;

        $engine = strtolower((string)(isset($cfg['engine']) ? $cfg['engine'] : 'openai'));
        if (!in_array($engine, array('openai', 'command', 'edge'), true)) {
            $issues[] = '模型 ' . $id . ' 的 engine 不支持：' . $engine;
            continue;
        }
        if ($engine === 'openai' && empty($cfg['endpoint'])) {
            $issues[] = '模型 ' . $id . ' 缺少 endpoint';
            continue;
        }
        if ($engine === 'command' && empty($cfg['command'])) {
            $issues[] = '模型 ' . $id . ' 缺少 command';
            continue;
        }

        $voices = array();
        $edgeShort = ($engine === 'edge' && function_exists('zs_edge_voices')) ? zs_edge_voices() : array();
        $vraw = (isset($cfg['voices']) && is_array($cfg['voices'])) ? $cfg['voices'] : array();
        foreach ($vraw as $vid => $vcfg) {
            $vid = (string)$vid;
            if ($vid === '' || !is_array($vcfg)) continue;
            if ($engine === 'edge' && !isset($edgeShort[$vid])) continue;
            $langs = isset($vcfg['langs']) && is_array($vcfg['langs']) ? array_values($vcfg['langs']) : array('zh-CN');
            $voices[] = array(
                'id' => $vid,
                'name' => (string)(isset($vcfg['name']) ? $vcfg['name'] : $vid),
                'desc' => (string)(isset($vcfg['desc']) ? $vcfg['desc'] : ''),
                'gender' => (string)(isset($vcfg['gender']) ? $vcfg['gender'] : ''),
                'langs' => $langs,
            );
        }
        if (!$voices) {
            $issues[] = '模型 ' . $id . ' 没有配置可用的音色';
            continue;
        }

        $models[] = array(
            'id' => $id,
            'name' => (string)(isset($cfg['name']) ? $cfg['name'] : $id),
            'engine' => $engine,
            'installed' => true,
            'capabilities' => array(
                'pitch' => !empty($cfg['pitch']),
                'speed' => !empty($cfg['speed']),
            ),
            'voices' => $voices,
        );
    }

    $defaultModel = (string)zs_tts_cfg('tts_default_model', '');
    $foundModel = null;
    foreach ($models as $m) {
        if ($m['id'] === $defaultModel) { $foundModel = $m; break; }
    }
    if (!$foundModel && count($models)) $foundModel = $models[0];
    $defaultModel = $foundModel ? $foundModel['id'] : '';

    $defaultVoice = (string)zs_tts_cfg('tts_default_voice', '');
    $foundVoice = null;
    if ($foundModel) {
        foreach ($foundModel['voices'] as $v) {
            if ($v['id'] === $defaultVoice) { $foundVoice = $v; break; }
        }
        if (!$foundVoice) { $foundVoice = $foundModel['voices'][0]; }
        $defaultVoice = $foundVoice['id'];
    } else {
        $defaultVoice = '';
    }

    $out = array(
        'ok' => true,
        'service' => 'online-tts',
        'version' => '3.0',
        'provider' => count($models) ? 'server-models' : 'none',
        'installed' => count($models) > 0,
        'models' => $models,
        'default_model' => $defaultModel,
        'default_voice' => $defaultVoice,
        'ts' => time(),
    );
    if (!count($models)) {
        $out['error'] = '服务器尚未安装语音模型';
        if ($issues) $out['issues'] = $issues;
    }
    return $out;
}

/**
 * 校验并解析请求里的模型与音色。
 * 返回 ['ok'=>true, 'model_id'=>..., 'model'=>raw cfg, 'voice_id'=>..., 'voice'=>public voice]
 * 或 ['ok'=>false, 'status'=>..., 'error'=>...]
 */
function zs_tts_select($catalog, $modelId, $voiceId) {
    if (empty($catalog['models'])) {
        return array('ok' => false, 'status' => 503, 'error' => '服务器尚未安装语音模型，请管理员在服务端安装并在 tts_models 中登记后再试。');
    }
    $modelId = trim((string)$modelId);
    if ($modelId === '') $modelId = (string)$catalog['default_model'];
    $pub = null;
    foreach ($catalog['models'] as $m) {
        if ($m['id'] === $modelId) { $pub = $m; break; }
    }
    if (!$pub) {
        return array('ok' => false, 'status' => 404, 'error' => '服务器未安装该语音模型（' . $modelId . '）。');
    }
    $rawAll = zs_tts_models_raw();
    $raw = isset($rawAll[$modelId]) && is_array($rawAll[$modelId]) ? $rawAll[$modelId] : array();

    $voiceId = trim((string)$voiceId);
    if ($voiceId === '') {
        $voiceId = $catalog['default_model'] === $modelId ? (string)$catalog['default_voice'] : '';
        if ($voiceId === '') $voiceId = $pub['voices'][0]['id'];
    }
    $voice = null;
    foreach ($pub['voices'] as $v) {
        if ($v['id'] === $voiceId) { $voice = $v; break; }
    }
    if (!$voice) {
        $avail = array();
        foreach ($pub['voices'] as $v) $avail[] = $v['id'];
        return array('ok' => false, 'status' => 400, 'error' => '该音色未在模型「' . $pub['name'] . '」中安装；可用音色：' . implode(', ', $avail));
    }
    return array('ok' => true, 'model_id' => $modelId, 'model' => $raw, 'model_public' => $pub, 'voice_id' => $voiceId, 'voice' => $voice);
}

/** 识别音频格式（mp3 / wav） */
function zs_tts_audio_kind($data, $hint = '') {
    if (!is_string($data) || strlen($data) < 400) return null;
    if (substr($data, 0, 4) === 'RIFF') return array('wav', 'audio/wav');
    if (substr($data, 0, 3) === 'ID3') return array('mp3', 'audio/mpeg');
    if (strlen($data) > 1 && ord($data[0]) === 0xFF && (ord($data[1]) & 0xE0) === 0xE0) return array('mp3', 'audio/mpeg');
    $hint = strtolower((string)$hint);
    if (strpos($hint, 'wav') !== false) return array('wav', 'audio/wav');
    if (strpos($hint, 'mpeg') !== false || strpos($hint, 'mp3') !== false) return array('mp3', 'audio/mpeg');
    return null;
}

/* ---------------- 引擎一：OpenAI 兼容语音服务 ---------------- */
function zs_tts_synth_openai($raw, $modelId, $voiceId, $text, $lang, $pitch, &$err) {
    $url = (string)$raw['endpoint'];
    $fmt = strtolower((string)(isset($raw['format']) ? $raw['format'] : 'mp3'));
    if (!in_array($fmt, array('mp3', 'wav'), true)) $fmt = 'mp3';
    $payload = array(
        'model' => (string)(isset($raw['model']) && $raw['model'] !== '' ? $raw['model'] : $modelId),
        'input' => $text,
        'voice' => $voiceId,
        'response_format' => $fmt,
    );
    if (!empty($raw['pitch'])) $payload['pitch'] = (int)$pitch;
    if (!empty($raw['send_lang'])) $payload['language'] = $lang;
    if (!empty($raw['send_speed'])) $payload['speed'] = 1.0;
    $json = json_encode($payload, JSON_UNESCAPED_UNICODE | JSON_UNESCAPED_SLASHES);
    $headers = array('Content-Type: application/json; charset=utf-8', 'Accept: audio/*, application/json');
    if (!empty($raw['api_key'])) $headers[] = 'Authorization: Bearer ' . $raw['api_key'];

    $code = 0; $ctype = ''; $body = false; $curlErr = '';
    if (function_exists('curl_init')) {
        $ch = curl_init($url);
        $timeout = !empty($raw['timeout']) ? max(5, (int)$raw['timeout']) : 45;
        curl_setopt($ch, CURLOPT_RETURNTRANSFER, true);
        curl_setopt($ch, CURLOPT_POST, true);
        curl_setopt($ch, CURLOPT_POSTFIELDS, $json);
        curl_setopt($ch, CURLOPT_HTTPHEADER, $headers);
        curl_setopt($ch, CURLOPT_CONNECTTIMEOUT, 4);
        curl_setopt($ch, CURLOPT_TIMEOUT, $timeout);
        curl_setopt($ch, CURLOPT_FOLLOWLOCATION, false);
        $body = curl_exec($ch);
        $code = (int)curl_getinfo($ch, CURLINFO_RESPONSE_CODE);
        $ctype = (string)curl_getinfo($ch, CURLINFO_CONTENT_TYPE);
        $curlErr = curl_error($ch);
        curl_close($ch);
    } else {
        $ctx = stream_context_create(array(
            'http' => array(
                'method' => 'POST', 'header' => implode("\r\n", $headers), 'content' => $json,
                'timeout' => !empty($raw['timeout']) ? (int)$raw['timeout'] : 45, 'ignore_errors' => true,
            ),
            'ssl' => array('verify_peer' => true),
        ));
        $body = @file_get_contents($url, false, $ctx);
        if (isset($http_response_header[0]) && preg_match('#\s(\d{3})\s#', $http_response_header[0], $mm)) $code = (int)$mm[1];
        $curlErr = $body === false ? '无法连接' : '';
    }
    if ($body === false) { $err = '语音服务连不上（' . $url . '）' . ($curlErr ? '：' . $curlErr : ''); return false; }
    if ($code < 200 || $code >= 300) {
        $msg = trim(substr((string)$body, 0, 240));
        $j = json_decode((string)$body, true);
        if (is_array($j)) {
            if (isset($j['error']['message'])) $msg = (string)$j['error']['message'];
            elseif (isset($j['error']) && is_string($j['error'])) $msg = $j['error'];
            elseif (isset($j['detail'])) $msg = is_string($j['detail']) ? $j['detail'] : json_encode($j['detail'], JSON_UNESCAPED_UNICODE);
        }
        $err = '语音服务返回 HTTP ' . $code . ($msg !== '' ? '：' . $msg : '');
        return false;
    }
    $kind = zs_tts_audio_kind($body, $ctype);
    if (!$kind) {
        $snippet = trim(substr((string)$body, 0, 160));
        $err = '语音服务返回的不是有效音频（需要 mp3 或 wav）' . ($snippet !== '' ? '：' . $snippet : '');
        return false;
    }
    return array('data' => $body, 'ext' => $kind[0], 'mime' => $kind[1]);
}

/* ---------------- 引擎二：本机命令行模型 ---------------- */
function zs_tts_synth_command($raw, $modelId, $voiceId, $text, $lang, $pitch, &$err) {
    global $ZS_DATA_DIR;
    $cmd = (string)$raw['command'];
    if (!is_file($cmd) && !@is_executable($cmd)) {
        $err = '找不到模型命令：' . $cmd;
        return false;
    }
    $fmt = strtolower((string)(isset($raw['format']) ? $raw['format'] : 'wav'));
    if (!in_array($fmt, array('mp3', 'wav'), true)) $fmt = 'wav';
    $tmpDir = rtrim($ZS_DATA_DIR, '/\\') . '/tts-tmp';
    if (!is_dir($tmpDir)) @mkdir($tmpDir, 0775, true);
    $base = $tmpDir . '/cmd-' . getmypid() . '-' . mt_rand(100000, 999999);
    $textFile = $base . '.txt';
    $outFile = $base . '.' . $fmt;
    $stdoutFile = $base . '.out';
    $stderrFile = $base . '.err';
    if (@file_put_contents($textFile, $text) === false) { $err = '无法写入临时文本文件'; return false; }

    $map = array(
        '{text_file}' => $textFile,
        '{out_file}' => $outFile,
        '{voice}' => $voiceId,
        '{model}' => (string)(isset($raw['model']) && $raw['model'] !== '' ? $raw['model'] : $modelId),
        '{lang}' => $lang,
        '{pitch}' => (string)(int)$pitch,
        '{speed}' => '1.0',
    );
    $argv = array($cmd);
    $args = isset($raw['args']) && is_array($raw['args']) ? $raw['args'] : array();
    $usesTextFile = false;
    foreach ($args as $a) {
        $a = (string)$a;
        if (strpos($a, '{text_file}') !== false) $usesTextFile = true;
        $argv[] = strtr($a, $map);
    }

    $desc = array(
        0 => array('pipe', 'r'),
        1 => array('file', $stdoutFile, 'w'),
        2 => array('file', $stderrFile, 'w'),
    );
    $proc = @proc_open($argv, $desc, $pipes, null, null, array('bypass_shell' => true));
    if (!is_resource($proc)) {
        @unlink($textFile);
        $err = '无法启动模型命令（proc_open 失败）';
        return false;
    }
    if (isset($pipes[0]) && is_resource($pipes[0])) {
        /* 参数里没有 {text_file} 的 CLI（如 piper）从 stdin 读待朗读文本 */
        if (!$usesTextFile) @fwrite($pipes[0], $text);
        fclose($pipes[0]);
    }
    $timeout = !empty($raw['timeout']) ? max(5, (int)$raw['timeout']) : 60;
    $start = microtime(true);
    $exit = null;
    while (true) {
        $st = proc_get_status($proc);
        if (!$st || empty($st['running'])) {
            $exit = isset($st['exitcode']) ? (int)$st['exitcode'] : 0;
            break;
        }
        if (microtime(true) - $start > $timeout) {
            @proc_terminate($proc, 9);
            $err = '模型命令超时（' . $timeout . ' 秒）';
            break;
        }
        usleep(50000);
    }
    if ($exit === null) { @proc_close($proc); } else { @proc_close($proc); }
    $data = is_file($outFile) ? @file_get_contents($outFile) : false;
    $errText = is_file($stderrFile) ? trim((string)@file_get_contents($stderrFile)) : '';
    foreach (array($textFile, $outFile, $stdoutFile, $stderrFile) as $f) @unlink($f);
    if ($exit !== 0 && $exit !== null) {
        $err = '模型命令退出码 ' . $exit . ($errText !== '' ? '：' . substr($errText, 0, 240) : '');
        return false;
    }
    if ($data === false || strlen($data) < 400) {
        $err = '模型命令没有产出有效音频' . ($errText !== '' ? '：' . substr($errText, 0, 240) : '');
        return false;
    }
    $kind = zs_tts_audio_kind($data, '');
    if (!$kind) {
        $err = '模型命令输出的不是有效音频（需要 mp3 或 wav）';
        return false;
    }
    return array('data' => $data, 'ext' => $kind[0], 'mime' => $kind[1]);
}

/* ---------------- 引擎三：可选的 Edge 神经语音（须管理员显式登记） ---------------- */
function zs_tts_synth_edge($raw, $modelId, $voiceId, $text, $lang, $pitch, &$err) {
    if (!function_exists('zs_edge_synthesize')) { $err = 'Edge 语音模块未加载'; return false; }
    list($shortVoice, $edgeVoice) = zs_edge_resolve_voice($voiceId, $lang);
    $part = zs_edge_synthesize($text, $shortVoice, (int)$pitch, $err);
    if ($part === false || strlen($part) < 400) {
        if (!$err) $err = 'Edge 语音合成失败';
        return false;
    }
    $kind = zs_tts_audio_kind($part, 'audio/mpeg');
    if (!$kind) { $err = 'Edge 返回的不是有效音频'; return false; }
    return array('data' => $part, 'ext' => $kind[0], 'mime' => $kind[1]);
}

/** 统一入口：按模型引擎合成 */
function zs_tts_synthesize($raw, $modelId, $engine, $voiceId, $text, $lang, $pitch, &$err) {
    $err = '';
    if ($engine === 'openai') return zs_tts_synth_openai($raw, $modelId, $voiceId, $text, $lang, $pitch, $err);
    if ($engine === 'command') return zs_tts_synth_command($raw, $modelId, $voiceId, $text, $lang, $pitch, $err);
    if ($engine === 'edge') return zs_tts_synth_edge($raw, $modelId, $voiceId, $text, $lang, $pitch, $err);
    $err = '不支持的语音引擎：' . $engine;
    return false;
}