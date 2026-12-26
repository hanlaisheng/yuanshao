<?php
/**
 * 源勺在线服务 · 公共库（PHP 7.4+ / 8.x）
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
    header('Access-Control-Allow-Methods: GET, POST, DELETE, OPTIONS');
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
    /* 2.4.0：邮箱验证码（注册 / 找回密码），只存 HMAC 哈希，不存明文验证码 */
    $db->exec('CREATE TABLE IF NOT EXISTS email_codes (
        id INTEGER PRIMARY KEY AUTOINCREMENT,
        email TEXT NOT NULL,
        purpose TEXT NOT NULL,
        code_hash TEXT NOT NULL,
        exp INTEGER NOT NULL,
        attempts INTEGER NOT NULL DEFAULT 0,
        used INTEGER NOT NULL DEFAULT 0,
        created INTEGER NOT NULL,
        ip TEXT DEFAULT ""
    )');
    try { $db->exec('CREATE INDEX IF NOT EXISTS idx_email_codes ON email_codes(email, purpose, created)'); } catch (Exception $e) {}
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

/* ---------------- 2.4.0 邮箱验证码公共函数 ---------------- */
function zs_norm_email($email) {
    return strtolower(trim((string)$email));
}

/** 验证码哈希密钥：首次使用时生成到 data/secret.key（0640），不写进代码库 */
function zs_secret_key() {
    global $ZS_DATA_DIR;
    $f = $ZS_DATA_DIR . '/secret.key';
    if (is_file($f)) {
        $k = trim((string)@file_get_contents($f));
        if (strlen($k) >= 32) return $k;
    }
    $k = bin2hex(random_bytes(32));
    @file_put_contents($f, $k);
    @chmod($f, 0640);
    return $k;
}
function zs_code_hash($email, $purpose, $code) {
    return hash_hmac('sha256', zs_norm_email($email) . '|' . $purpose . '|' . (string)$code, zs_secret_key());
}

/** 校验验证码：成功返回 true 并把该码标记为已用；失败写 $err */
function zs_verify_code($db, $email, $purpose, $code, &$err = '') {
    $err = '';
    $email = zs_norm_email($email);
    $code = trim((string)$code);
    if (!preg_match('/^\d{6}$/', $code)) { $err = '请输入邮件里的 6 位数字验证码。'; return false; }
    $st = $db->prepare('SELECT id, code_hash, exp, attempts, used FROM email_codes WHERE email = ? AND purpose = ? ORDER BY id DESC LIMIT 1');
    $st->execute(array($email, $purpose));
    $row = $st->fetch(PDO::FETCH_ASSOC);
    if (!$row || (int)$row['used'] === 1) { $err = '验证码不存在或已使用，请重新获取。'; return false; }
    if ((int)$row['exp'] < time()) { $err = '验证码已过期，请重新获取。'; return false; }
    if ((int)$row['attempts'] >= 5) { $err = '验证码错误次数过多，请重新获取。'; return false; }
    if (!hash_equals($row['code_hash'], zs_code_hash($email, $purpose, $code))) {
        $db->prepare('UPDATE email_codes SET attempts = attempts + 1 WHERE id = ?')->execute(array((int)$row['id']));
        $err = '验证码不对，请检查邮件里的 6 位数字。';
        return false;
    }
    $db->prepare('UPDATE email_codes SET used = 1 WHERE id = ?')->execute(array((int)$row['id']));
    return true;
}

function zs_cleanup_codes($db) {
    try { $db->prepare('DELETE FROM email_codes WHERE exp < ? OR used = 1')->execute(array(time() - 86400)); } catch (Exception $e) {}
}