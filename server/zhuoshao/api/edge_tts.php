<?php
/**
 * 掌勺 · 在线神经语音（Microsoft Edge Read Aloud / 晓晓等神经音色）
 * 纯 PHP 实现（PHP 7.4+，依赖 openssl 扩展做 TLS，不依赖 curl / Composer）：
 *   - Sec-MS-GEC v2 签名与 edge-tts 官方客户端算法保持一致（时钟按整 5 分钟取整）
 *   - WebSocket 握手、发送 speech.config + SSML、接收 audio 二进制帧拼接为 MP3
 * 说明：仅作为掌勺 App 的可选朗读通道（经自己的服务器代理并缓存），不提供公开 API。
 */
if (!defined('ZS_EDGE_TTS')) define('ZS_EDGE_TTS', 1);

function zs_edge_u32($v) { return $v & 0xFFFFFFFF; }
function zs_edge_rotr($x, $n) { $x &= 0xFFFFFFFF; return (($x >> $n) | (($x << (32 - $n)) & 0xFFFFFFFF)) & 0xFFFFFFFF; }
function zs_edge_rol16($x) { $x &= 0xFFFFFFFF; return (($x << 16) | ($x >> 16)) & 0xFFFFFFFF; }
/** 32 位无符号乘法（避免 64 位 PHP 整数溢出成浮点） */
function zs_edge_mul32($a, $b) {
    $a &= 0xFFFFFFFF; $b &= 0xFFFFFFFF;
    $lo = ($a & 0xFFFF) * $b;
    $hi = (($a >> 16) * $b) & 0xFFFF;
    return ($lo + ($hi * 65536)) & 0xFFFFFFFF;
}

function zs_edge_hex_consts() {
    static $c = null;
    if ($c !== null) return $c;
    $c = array(
        0x428A2F98, 0x71374491, 0xB5C0FBCF, 0xE9B5DBA5, 0x3956C25B, 0x59F111F1, 0x923F82A4, 0xAB1C5ED5,
        0xD807AA98, 0x12835B01, 0x243185BE, 0x550C7DC3, 0x72BE5D74, 0x80DEB1FE, 0x9BDC06A7, 0xC19BF174,
        0xE49B69C1, 0xEFBE4786, 0x0FC19DC6, 0x240CA1CC, 0x2DE92C6F, 0x4A7484AA, 0x5CB0A9DC, 0x76F988DA,
        0x983E5152, 0xA831C66D, 0xB00327C8, 0xBF597FC7, 0xC6E00BF3, 0xD5A79147, 0x06CA6351, 0x14292967,
        0x27B70A85, 0x2E1B2138, 0x4D2C6DFC, 0x53380D13, 0x650A7354, 0x766A0ABB, 0x81C2C92E, 0x92722C85,
        0xA2BFE8A1, 0xA81A664B, 0xC24B8B70, 0xC76C51A3, 0xD192E819, 0xD6990624, 0xF40E3585, 0x106AA070,
        0x19A4C116, 0x1E376C08, 0x2748774C, 0x34B0BCB5, 0x391C0CB3, 0x4ED8AA4A, 0x5B9CCA4F, 0x682E6FF3,
        0x748F82EE, 0x78A5636F, 0x84C87814, 0x8CC70208, 0x90BEFFFA, 0xA4506CEB, 0xBEF9A3F7, 0xC67178F2
    );
    return $c;
}

function zs_edge_expand_schedule(&$w, $first = 16) {
    for ($i = $first; $i < 64; $i++) {
        $x = $w[$i - 2]; $y = $w[$i - 15];
        $s1 = zs_edge_rotr($x, 17) ^ zs_edge_rotr($x, 19) ^ ($x >> 10);
        $s0 = zs_edge_rotr($y, 7) ^ zs_edge_rotr($y, 18) ^ ($y >> 3);
        $w[$i] = ($s1 + $w[$i - 7] + $s0 + $w[$i - 16]) & 0xFFFFFFFF;
    }
}

function zs_edge_sha256_rounds($state, $w, $firstRound = 0, $blockConst = false) {
    $a = $state[0]; $b = $state[1]; $c = $state[2]; $d = $state[3];
    $e = $state[4]; $f = $state[5]; $g = $state[6]; $h = $state[7];
    $K = zs_edge_hex_consts();
    for ($i = $firstRound; $i < 64; $i++) {
        $ki = ($blockConst && $i === 14) ? 0xC9DC06A7 : $K[$i];
        $S1 = zs_edge_rotr($e, 6) ^ zs_edge_rotr($e, 11) ^ zs_edge_rotr($e, 25);
        $ch = ($e & $f) ^ ((~$e & 0xFFFFFFFF) & $g);
        $t1 = ($h + $S1 + $ch + $ki + $w[$i]) & 0xFFFFFFFF;
        $S0 = zs_edge_rotr($a, 2) ^ zs_edge_rotr($a, 13) ^ zs_edge_rotr($a, 22);
        $maj = ($a & $b) ^ ($a & $c) ^ ($b & $c);
        $t2 = ($S0 + $maj) & 0xFFFFFFFF;
        $h = $g; $g = $f; $f = $e; $e = ($d + $t1) & 0xFFFFFFFF;
        $d = $c; $c = $b; $b = $a; $a = ($t1 + $t2) & 0xFFFFFFFF;
    }
    return array($a, $b, $c, $d, $e, $f, $g, $h);
}

/** edge-tts v2 的定制 SHA-256（仅用于 Sec-MS-GEC 令牌计算，与客户端实现逐位一致） */
function zs_edge_sha256_digest($data) {
    $initial = array(0x6A09E667, 0xBB67AE85, 0x3C6EF372, 0xA54FF53A, 0x510E527F, 0x9B05688C, 0x1F83D9AB, 0x5BE0CD19);
    $state0 = array(0xFD9FBEA2, 0x91243CE7, 0xBE499094, 0xCD2E1E0A, 0x6C006F49, 0x04BD35AB, 0xFEB0A7E4, 0x03EFFBD2);
    $schedule = array(
        0xEB24BF9E, 0x1558691F, 0xA0C09EE2, 0x0CFA32BA, 0xA622EE8C, 0xD1DD9491,
        0xC0DD25A0, 0xF9E70AB6, 0xF0C31573, 0x7058CE4E, 0x7188E606, 0x00E5AB33,
        0xD258B060, 0x72766564
    );
    $len = strlen($data);
    if ($len < 7) return false;
    $w = array_fill(0, 14, 0);
    $w[14] = (ord($data[0]) << 16) | (ord($data[1]) << 8) | ord($data[2]);
    $w[15] = (ord($data[3]) << 24) | (ord($data[4]) << 16) | (ord($data[5]) << 8) | ord($data[6]);
    for ($i = 16; $i < 30; $i++) {
        $value = $schedule[$i - 16];
        if ($i - 2 >= 14) {
            $s1 = zs_edge_rotr($w[$i - 2], 17) ^ zs_edge_rotr($w[$i - 2], 19) ^ ($w[$i - 2] >> 10);
            if ($i === 16) $s1 ^= 0x000B92C0;
            $value += $s1;
        }
        if ($i - 7 >= 14) $value += $w[$i - 7];
        if ($i - 15 >= 14) {
            $s0 = zs_edge_rotr($w[$i - 15], 7) ^ zs_edge_rotr($w[$i - 15], 18) ^ ($w[$i - 15] >> 3);
            if ($i === 29) $s0 ^= 0x059C0B80;
            $value += $s0;
        }
        $w[$i] = $value & 0xFFFFFFFF;
    }
    $s1 = zs_edge_rotr($w[28], 17) ^ zs_edge_rotr($w[28], 19) ^ ($w[28] >> 10);
    $s0 = zs_edge_rotr($w[15], 7) ^ zs_edge_rotr($w[15], 18) ^ ($w[15] >> 3);
    $w[30] = ($s1 + $w[23] + $s0 + $w[14] + 0xC9DC06A7 - zs_edge_hex_consts()[14]) & 0xFFFFFFFF;
    zs_edge_expand_schedule($w, 31);
    $working = zs_edge_sha256_rounds($state0, $w, 14, true);
    $state = array();
    for ($i = 0; $i < 8; $i++) $state[$i] = ($initial[$i] + $working[$i]) & 0xFFFFFFFF;

    $total = 57 + $len;
    $padded = substr($data, 7) . "\x80";
    $padLen = (55 - $total) % 64;
    if ($padLen < 0) $padLen += 64;
    $padded .= str_repeat("\x00", $padLen);
    $bits = $total * 8;
    $padded .= pack('NN', intdiv($bits, 4294967296), $bits & 0xFFFFFFFF);

    for ($off = 0; $off < strlen($padded); $off += 64) {
        $block = substr($padded, $off, 64);
        $words = array_values(unpack('N*', $block));
        zs_edge_expand_schedule($words, 16);
        $working = zs_edge_sha256_rounds($state, $words, 0, false);
        for ($i = 0; $i < 8; $i++) $state[$i] = ($state[$i] + $working[$i]) & 0xFFFFFFFF;
    }
    $out = '';
    foreach ($state as $x) $out .= pack('N', $x);
    return $out;
}

function zs_edge_words_le4_even($data) {
    $pad = (4 - (strlen($data) % 4)) % 4;
    $padded = $data . str_repeat("\x00", $pad);
    if ($padded === '') return array();
    $words = array_values(unpack('V*', $padded));
    if (count($words) % 2 === 1) $words[] = 0;
    return $words;
}

function zs_edge_cs64_digest($data, $digest) {
    $first = unpack('Va/Vb', substr($digest, 0, 8));
    $keyA = $first['a'] | 1; $keyB = $first['b'] | 1;
    $factor = 0x82893933;
    $factors = array(zs_edge_mul32($keyA, $factor), zs_edge_mul32($keyB, $factor));
    $coef = array(
        array(0xE82E91B1, 0xB32700D0), array(0x44DE24C6, 0x88DFF51D), array(0x3BEB65BC, 0x29514038),
        array(0xC89C5933, 0xB328CBDF), array(0x8D1EC211, 0xD405B4D5), array(0x314EF5D5, 0x26E55F3C),
        array(0xE92491B1, 0x607801C6), array(0xF0A5B9D5, 0x82B2C1FB), array(0x06064CF3, 0xFA51A3DA),
        array(0xDA79FA60, 0x207CC464), array(0xBED20560, 0x3C3C74F3), array(0x89F9C9F8, 0xD2D14B61),
        array(0x35FA38C6, 0xBB04A2C1), array(0xCB49E3C6, 0xC5626167)
    );
    $terms = array(); $offsets = array();
    foreach ($coef as $idx => $pair) {
        $terms[] = zs_edge_mul32($pair[0], $factors[$idx % 2]);
        $offsets[] = $pair[1];
    }
    $words = zs_edge_words_le4_even("\x00" . $data);
    foreach ($words as $idx => $word) {
        $term = zs_edge_mul32($word, ($idx % 2 === 0) ? $keyA : $keyB);
        $offset = zs_edge_mul32(zs_edge_rol16($word), ($idx % 2 === 0) ? 0xEF0569FB : 0xC31713DB);
        if ($idx === 0) {
            $term = ($term + zs_edge_mul32(0xF2F90B1A, $factors[0])) & 0xFFFFFFFF;
            $offset = ($offset + 0x0B1A0000) & 0xFFFFFFFF;
        }
        $terms[] = $term; $offsets[] = $offset;
    }
    if (count($terms) % 2 === 1) { $terms[] = 0; $offsets[] = 0; }
    $swapAcc = 0; $swapLast = 0; $state = 0; $acc = 0;
    $count = count($terms);
    for ($i = 0; $i < $count; $i += 2) {
        $x = $terms[$i]; $y = $terms[$i + 1];
        $t = zs_edge_rol16(($offsets[$i] + $x) & 0xFFFFFFFF);
        $q = zs_edge_mul32($t, 0x76F50F34);
        $swapAcc = ($swapAcc + zs_edge_mul32(zs_edge_rol16($q), 0xC3EFEA97) + $q) & 0xFFFFFFFF;
        $t = zs_edge_rol16(($offsets[$i + 1] + $y) & 0xFFFFFFFF);
        $q = zs_edge_mul32($t, 0x1881CE3C);
        $swapLast = (zs_edge_mul32(zs_edge_rol16($q), 0x35BD1EC9) + $q) & 0xFFFFFFFF;
        $swapAcc = ($swapAcc + $swapLast) & 0xFFFFFFFF;

        $state = (zs_edge_mul32($state, $keyA) + $x) & 0xFFFFFFFF;
        $state = zs_edge_mul32(zs_edge_rol16($state), 0xCF98B111);
        $state = zs_edge_mul32(zs_edge_rol16($state), 0x87085B9F);
        $state = zs_edge_mul32(zs_edge_rol16($state), 0x12CEB96D);
        $state = zs_edge_mul32(zs_edge_rol16($state), 0x257E1D83);
        $acc = ($acc + $state) & 0xFFFFFFFF;
        $t = (zs_edge_mul32($state, $keyB) + $y) & 0xFFFFFFFF;
        $t = zs_edge_mul32(zs_edge_rol16($t), 0xA27416F5);
        $t = zs_edge_mul32(zs_edge_rol16($t), 0xD38396FF);
        $inner = zs_edge_mul32(zs_edge_rol16($t), 0x7C932B89);
        $state = zs_edge_mul32(zs_edge_rol16($inner), 0xBFA49F69);
        $acc = ($acc + $state) & 0xFFFFFFFF;
    }
    return array($swapLast ^ $state, $swapAcc ^ $acc);
}

function zs_edge_sec_ms_gec($unix = null) {
    $TOKEN = '6A5AA1D4EAFF4E9FB37E23D68491D6F4';
    $t = ($unix === null) ? microtime(true) : (float)$unix;
    $ticks = $t + 11644473600.0;
    $ticks -= fmod($ticks, 300.0);
    $ticks *= 1e7; // 100ns ticks
    $s = sprintf('%.0f', $ticks) . $TOKEN;
    $digest = zs_edge_sha256_digest($s);
    $cs = zs_edge_cs64_digest($s, $digest);
    return strtoupper(bin2hex(pack('V2', $cs[0], $cs[1])) . '-' . bin2hex($digest));
}

/** 音色配置：前端传 profile id + lang，服务端只接受白名单 */
function zs_edge_voices() {
    return array(
        'xiaoxiao' => array('zh-CN' => 'zh-CN-XiaoxiaoNeural', 'zh-TW' => 'zh-TW-HsiaoChenNeural', 'en' => 'en-US-AvaNeural'),
        'xiaoyi'   => array('zh-CN' => 'zh-CN-XiaoyiNeural', 'zh-TW' => 'zh-TW-HsiaoYuNeural', 'en' => 'en-US-JennyNeural'),
        'yunxi'    => array('zh-CN' => 'zh-CN-YunxiNeural', 'zh-TW' => 'zh-TW-YunJheNeural', 'en' => 'en-US-AndrewNeural'),
        'yunyang'  => array('zh-CN' => 'zh-CN-YunyangNeural', 'zh-TW' => 'zh-TW-YunJheNeural', 'en' => 'en-US-BrianNeural')
    );
}
function zs_edge_resolve_voice($profile, $lang) {
    $v = zs_edge_voices();
    if (!isset($v[$profile])) $profile = 'xiaoxiao';
    if (!isset($v[$profile][$lang])) $lang = 'zh-CN';
    return array($v[$profile][$lang], $profile);
}
function zs_edge_ssml_voice_name($short) {
    $p = explode('-', (string)$short);
    if (count($p) === 3) return 'Microsoft Server Speech Text to Speech Voice (' . $p[0] . '-' . $p[1] . ', ' . $p[2] . ')';
    if (count($p) >= 4) {
        $name = array_pop($p);
        return 'Microsoft Server Speech Text to Speech Voice (' . implode('-', $p) . ', ' . $name . ')';
    }
    return 'Microsoft Server Speech Text to Speech Voice (zh-CN, XiaoxiaoNeural)';
}

/* ---------------- 最小 WebSocket 客户端（RFC6455，文本/二进制帧） ---------------- */
function zs_edge_ws_write($fp, $opcode, $payload) {
    $len = strlen($payload);
    $head = chr(0x80 | ($opcode & 0x0F));
    $mask = random_bytes(4);
    if ($len <= 125) $head .= chr(0x80 | $len);
    elseif ($len <= 65535) $head .= chr(0x80 | 126) . pack('n', $len);
    else $head .= chr(0x80 | 127) . pack('J', $len);
    $head .= $mask;
    $masked = '';
    for ($i = 0; $i < $len; $i++) $masked .= $payload[$i] ^ $mask[$i % 4];
    $data = $head . $masked;
    $total = 0; $n = strlen($data);
    while ($total < $n) {
        $w = @fwrite($fp, substr($data, $total));
        if ($w === false || $w === 0) return false;
        $total += $w;
    }
    return true;
}
function zs_edge_ws_read($fp, &$buf) {
    while (strlen($buf) < 2) {
        $chunk = @fread($fp, 8192);
        if ($chunk === false || $chunk === '') return false;
        $buf .= $chunk;
    }
    $b1 = ord($buf[0]); $b2 = ord($buf[1]);
    $fin = ($b1 & 0x80) !== 0; $opcode = $b1 & 0x0F; $masked = ($b2 & 0x80) !== 0; $len = $b2 & 0x7F;
    $need = 2;
    if ($len === 126) { $need = 4; while (strlen($buf) < $need) { $c = @fread($fp, 8192); if ($c === false || $c === '') return false; $buf .= $c; } $len = unpack('n', substr($buf, 2, 2)); $len = $len[1]; }
    elseif ($len === 127) { $need = 10; while (strlen($buf) < $need) { $c = @fread($fp, 8192); if ($c === false || $c === '') return false; $buf .= $c; } $u = unpack('J', substr($buf, 2, 8)); $len = $u[1]; }
    $maskKey = '';
    if ($masked) { $need += 4; while (strlen($buf) < $need) { $c = @fread($fp, 8192); if ($c === false || $c === '') return false; $buf .= $c; } $maskKey = substr($buf, $need - 4, 4); }
    while (strlen($buf) < $need + $len) {
        $c = @fread($fp, 65536);
        if ($c === false || $c === '') return false;
        $buf .= $c;
    }
    $payload = substr($buf, $need, $len);
    $buf = substr($buf, $need + $len);
    if ($masked) { for ($i = 0; $i < $len; $i++) $payload[$i] = $payload[$i] ^ $maskKey[$i % 4]; }
    return array('fin' => $fin, 'opcode' => $opcode, 'payload' => $payload);
}

/**
 * 合成一段文本为 MP3；成功返回二进制字符串，失败返回 false 并写 $err。
 * $voiceShort 例如 zh-CN-XiaoxiaoNeural；$pitchHz 为 -12..12 的整数（Hz）。
 */
function zs_edge_synthesize($text, $voiceShort, $pitchHz = 0, &$err = '') {
    $err = '';
    if (!function_exists('stream_socket_client')) { $err = 'openssl/stream 不可用'; return false; }
    $TOKEN = '6A5AA1D4EAFF4E9FB37E23D68491D6F4';
    $connId = bin2hex(random_bytes(16));
    $gec = zs_edge_sec_ms_gec();
    $version = '2-143.0.3650.75';
    $path = '/consumer/speech/synthesize/readaloud/edge/v1?TrustedClientToken=' . $TOKEN
        . '&ConnectionId=' . $connId
        . '&Sec-MS-GEC=' . rawurlencode($gec)
        . '&Sec-MS-GEC-Version=' . rawurlencode($version);
    $ctx = stream_context_create(array('ssl' => array(
        'verify_peer' => true, 'verify_peer_name' => true, 'peer_name' => 'speech.platform.bing.com',
        'SNI_enabled' => true, 'ciphers' => 'DEFAULT'
    )));
    $fp = @stream_socket_client('ssl://speech.platform.bing.com:443', $errno, $errstr, 12, STREAM_CLIENT_CONNECT, $ctx);
    if (!$fp) { $err = '连接语音服务失败: ' . $errstr; return false; }
    stream_set_timeout($fp, 25);
    $key = base64_encode(random_bytes(16));
    $ua = 'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/143.0.0.0 Safari/537.36 Edg/143.0.0.0';
    $req = "GET $path HTTP/1.1\r\n"
        . "Host: speech.platform.bing.com\r\n"
        . "Connection: Upgrade\r\n"
        . "Upgrade: websocket\r\n"
        . "Sec-WebSocket-Version: 13\r\n"
        . "Sec-WebSocket-Key: $key\r\n"
        . "Origin: chrome-extension://jdiccldimpdaibmpdkjnbmckianbfold\r\n"
        . "Pragma: no-cache\r\n"
        . "Cache-Control: no-cache\r\n"
        . "User-Agent: $ua\r\n"
        . "Accept-Language: en-US,en;q=0.9\r\n"
        . "Cookie: muid=" . strtoupper(bin2hex(random_bytes(16))) . ";\r\n\r\n";
    @fwrite($fp, $req);
    $resp = '';
    while (strpos($resp, "\r\n\r\n") === false) {
        $chunk = @fread($fp, 4096);
        if ($chunk === false || $chunk === '') break;
        $resp .= $chunk;
        if (strlen($resp) > 16384) break;
    }
    if (strpos($resp, ' 101 ') === false) {
        $line = strtok($resp, "\r\n");
        $err = '语音服务握手失败: ' . trim((string)$line);
        @fclose($fp);
        return false;
    }
    $buf = substr($resp, strpos($resp, "\r\n\r\n") + 4);
    $ts = gmdate('D M d Y H:i:s') . ' GMT+0000 (Coordinated Universal Time)';
    $cfg = '{"context":{"synthesis":{"audio":{"metadataoptions":{"sentenceBoundaryEnabled":"false","wordBoundaryEnabled":"false"},"outputFormat":"audio-24khz-48kbitrate-mono-mp3"}}}}';
    $cfgMsg = "X-Timestamp:$ts\r\nContent-Type:application/json; charset=utf-8\r\nPath:speech.config\r\n\r\n" . $cfg;
    if (!zs_edge_ws_write($fp, 0x1, $cfgMsg)) { $err = '发送配置失败'; @fclose($fp); return false; }

    $pitch = (int)$pitchHz;
    if ($pitch < -12) $pitch = -12; if ($pitch > 12) $pitch = 12;
    $pitchStr = ($pitch >= 0 ? '+' : '') . $pitch . 'Hz';
    $name = zs_edge_ssml_voice_name($voiceShort);
    $safe = htmlspecialchars($text, ENT_XML1 | ENT_QUOTES, 'UTF-8');
    $ssml = "<speak version='1.0' xmlns='http://www.w3.org/2001/10/synthesis' xml:lang='en-US'>"
        . "<voice name='$name'><prosody pitch='$pitchStr' rate='+0%' volume='+0%'>$safe</prosody></voice></speak>";
    $reqId = bin2hex(random_bytes(16));
    $msg = "X-RequestId:$reqId\r\nContent-Type:application/ssml+xml\r\nX-Timestamp:{$ts}Z\r\nPath:ssml\r\n\r\n" . $ssml;
    if (!zs_edge_ws_write($fp, 0x1, $msg)) { $err = '发送文本失败'; @fclose($fp); return false; }

    $audio = '';
    $done = false; $deadline = microtime(true) + 30;
    while (!$done && microtime(true) < $deadline) {
        $frame = zs_edge_ws_read($fp, $buf);
        if ($frame === false) { $err = '读取语音流超时或中断'; break; }
        $op = $frame['opcode']; $payload = $frame['payload'];
        if ($op === 0x9) { zs_edge_ws_write($fp, 0xA, $payload); continue; }
        if ($op === 0x8) { $err = '语音服务关闭连接'; break; }
        if ($op === 0x1) {
            if (strpos($payload, 'Path:turn.end') !== false) $done = true;
        } elseif ($op === 0x2) {
            if (strlen($payload) >= 2) {
                $hl = unpack('n', substr($payload, 0, 2)); $hl = $hl[1];
                if (strlen($payload) >= 2 + $hl) $audio .= substr($payload, 2 + $hl);
            }
        }
    }
    @fclose($fp);
    if (!$done || strlen($audio) < 400) {
        if ($err === '') $err = '语音服务没有返回完整音频';
        return false;
    }
    return $audio;
}