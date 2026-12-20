<?php
/**
 * 掌勺在线服务 · 公共库（PHP 7.4+ / 8.x）
 * 放在站点 zhuoshao/api/ 下；数据（SQLite、缓存、限流）默认在 zhuoshao/data/，该目录由 .htaccess / Nginx 规则禁止外网访问。
 * 2.1.1：配置与数据目录分离——可选 api/config.php（复制 config.sample.php 为 config.php）返回配置数组：
 *   data_dir       数据目录（默认 ../data；可指向 Web 根外的私有目录）
 *   tts_ttl        在线语音缓存保留秒数（默认 7 天）
 *   tts_cache_max  在线语音缓存上限（默认 300）
 */
if (!defined('ZS_SERVER')) define('ZS_SERVER', 1);

$ZS_CONFIG = array();
$zsCfgFile = __DIR__ . '/config.php';
if (is_file($zsCfgFile)) {
    $zsCfg = include $zsCfgFile;
    if (is_array($zsCfg)) $ZS_CONFIG = $zsCfg;
}
if (!empty($ZS_CONFIG['data_dir'])) {
    $zsDataDir = (string)$ZS_CONFIG['data_dir'];
    $zsAbs = (strlen($zsDataDir) > 0 && ($zsDataDir[0] === '/' || $zsDataDir[0] === '\\' || preg_match('#^[A-Za-z]:[\\\\/]#', $zsDataDir)));
    if (!$zsAbs) $zsDataDir = dirname(__DIR__) . '/' . $zsDataDir;
    $ZS_DATA_DIR = rtrim($zsDataDir, '/\\');
} else {
    $ZS_DATA_DIR = dirname(__DIR__) . '/data';
}
if (!is_dir($ZS_DATA_DIR)) @mkdir($ZS_DATA_DIR, 0775, true);

function zs_cors() {
    header('Access-Control-Allow-Origin: *');
    header('Access-Control-Allow-Methods: GET, POST, OPTIONS');
    header('Access-Control-Allow-Headers: Content-Type, Authorization');
    header('Access-Control-Max-Age: 86400');
    header('X-Content-Type-Options: nosniff');
    header('Referrer-Policy: no-referrer');
    if (isset($_SERVER['REQUEST_METHOD']) && $_SERVER['REQUEST_METHOD'] === 'OPTIONS') {
        http_response_code(204);
        exit;
    }
}

function zs_json($data, $status = 200) {
    http_response_code($status);
    if (!headers_sent()) header('Content-Type: application/json; charset=utf-8');
    echo json_encode($data, JSON_UNESCAPED_UNICODE | JSON_UNESCAPED_SLASHES);
    exit;
}

function zs_in() {
    $raw = file_get_contents('php://input');
    if ($raw !== '' && $raw !== false) {
        $j = json_decode($raw, true);
        if (is_array($j)) return $j;
    }
    return $_POST;
}

function zs_client_ip() {
    $ip = isset($_SERVER['REMOTE_ADDR']) ? $_SERVER['REMOTE_ADDR'] : '';
    return $ip !== '' ? $ip : '0.0.0.0';
}

/** 简易文件限流：$key 维度，$max 次 / $window 秒 */
function zs_rate_hit($key, $max, $window) {
    global $ZS_DATA_DIR;
    $dir = $ZS_DATA_DIR . '/ratelimit';
    if (!is_dir($dir)) @mkdir($dir, 0775, true);
    $f = $dir . '/' . md5($key) . '.json';
    $now = time();
    $fp = @fopen($f, 'c+');
    if (!$fp) return true;
    @flock($fp, LOCK_EX);
    $raw = stream_get_contents($fp);
    $arr = $raw ? json_decode($raw, true) : null;
    if (!is_array($arr) || !isset($arr['t']) || $now - $arr['t'] > $window) $arr = array('t' => $now, 'n' => 0);
    $arr['n']++;
    $ok = $arr['n'] <= $max;
    ftruncate($fp, 0);
    rewind($fp);
    fwrite($fp, json_encode($arr));
    @fflush($fp);
    @flock($fp, LOCK_UN);
    fclose($fp);
    return $ok;
}

function zs_db() {
    global $ZS_DATA_DIR;
    static $db = null;
    if ($db) return $db;
    $db = new PDO('sqlite:' . $ZS_DATA_DIR . '/zhuoshao.sqlite');
    $db->setAttribute(PDO::ATTR_ERRMODE, PDO::ERRMODE_EXCEPTION);
    $db->exec('PRAGMA busy_timeout=5000');
    $db->exec('CREATE TABLE IF NOT EXISTS users (
        id INTEGER PRIMARY KEY AUTOINCREMENT,
        username TEXT NOT NULL UNIQUE COLLATE NOCASE,
        email TEXT DEFAULT "",
        pass TEXT NOT NULL,
        created INTEGER NOT NULL
    )');
    $db->exec('CREATE TABLE IF NOT EXISTS tokens (
        token TEXT PRIMARY KEY,
        uid INTEGER NOT NULL,
        exp INTEGER NOT NULL,
        created INTEGER NOT NULL
    )');
    $db->exec('CREATE TABLE IF NOT EXISTS sync (
        uid INTEGER PRIMARY KEY,
        data TEXT NOT NULL,
        rev INTEGER NOT NULL DEFAULT 1,
        updated INTEGER NOT NULL
    )');
    return $db;
}

function zs_bearer() {
    $h = '';
    if (isset($_SERVER['HTTP_AUTHORIZATION'])) $h = $_SERVER['HTTP_AUTHORIZATION'];
    elseif (isset($_SERVER['REDIRECT_HTTP_AUTHORIZATION'])) $h = $_SERVER['REDIRECT_HTTP_AUTHORIZATION'];
    elseif (function_exists('getallheaders')) {
        foreach (getallheaders() as $k => $v) {
            if (strtolower($k) === 'authorization') { $h = $v; break; }
        }
    }
    if (preg_match('/Bearer\s+([0-9a-fA-F]{32,128})/', $h, $m)) return $m[1];
    return '';
}

/** 2.1.1：数据库只存令牌的 SHA-256，明文令牌只在发放时返回给客户端一次 */
function zs_token_key($tok) {
    return hash('sha256', (string)$tok);
}

/** 根据 token 取用户；失效返回 null */
function zs_auth_user() {
    $tok = zs_bearer();
    if ($tok === '') return null;
    $key = zs_token_key($tok);
    $db = zs_db();
    $st = $db->prepare('SELECT u.id, u.username, u.email, u.created, t.exp FROM tokens t JOIN users u ON u.id = t.uid WHERE t.token = ?');
    $st->execute(array($key));
    $row = $st->fetch(PDO::FETCH_ASSOC);
    if (!$row) return null;
    if ((int)$row['exp'] < time()) {
        $db->prepare('DELETE FROM tokens WHERE token = ?')->execute(array($key));
        return null;
    }
    return $row;
}

function zs_issue_token($uid) {
    $db = zs_db();
    $tok = bin2hex(random_bytes(32));
    $exp = time() + 30 * 86400;
    $db->prepare('INSERT INTO tokens(token, uid, exp, created) VALUES(?,?,?,?)')->execute(array(zs_token_key($tok), $uid, $exp, time()));
    /* 顺手清掉过期 token（2.1.1 之前的旧明文令牌永远不会再匹配，等于自然失效） */
    try { $db->prepare('DELETE FROM tokens WHERE exp < ?')->execute(array(time())); } catch (Exception $e) {}
    return array($tok, $exp);
}