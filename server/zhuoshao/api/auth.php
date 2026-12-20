<?php
/**
 * 掌勺账号接口（可选功能：不登录也能完整使用 App）
 * POST /zhuoshao/api/auth.php   JSON 或表单
 *   {action:'register', username, password, email?}  → {ok, token, exp, user:{name,email}}
 *   {action:'login', account, password}              → {ok, token, exp, user}
 *   {action:'logout'}  (Authorization: Bearer token)
 *   {action:'me'}      (Authorization: Bearer token)
 */
require_once __DIR__ . '/lib.php';
zs_cors();

$in = zs_in();
$action = isset($in['action']) ? (string)$in['action'] : '';
if ($action === '' && isset($_GET['action'])) $action = (string)$_GET['action'];

try {
    $db = zs_db();
} catch (Throwable $e) {
    zs_json(array('ok' => false, 'error' => '服务器数据库暂时不可用，请稍后再试。'), 500);
}

if ($action === 'register') {
    if (!zs_rate_hit('reg:' . zs_client_ip(), 10, 3600)) zs_json(array('ok' => false, 'error' => '注册太频繁了，过一会儿再试。'), 429);
    $username = trim(isset($in['username']) ? (string)$in['username'] : (isset($in['user']) ? (string)$in['user'] : ''));
    $password = isset($in['password']) ? (string)$in['password'] : '';
    $email = trim(isset($in['email']) ? (string)$in['email'] : '');
    if (!preg_match('/^[\w\x{4e00}-\x{9fa5}.\-]{2,20}$/u', $username)) {
        zs_json(array('ok' => false, 'error' => '用户名需为 2–20 位，可用中文、字母、数字、下划线、点或横线。'), 400);
    }
    if (mb_strlen($password, 'UTF-8') < 6 || mb_strlen($password, 'UTF-8') > 64) {
        zs_json(array('ok' => false, 'error' => '密码长度需为 6–64 位（按字符计）。'), 400);
    }
    if ($email !== '' && !filter_var($email, FILTER_VALIDATE_EMAIL)) {
        zs_json(array('ok' => false, 'error' => '邮箱格式不对。'), 400);
    }
    if (strlen($email) > 120) zs_json(array('ok' => false, 'error' => '邮箱太长了。'), 400);
    $st = $db->prepare('SELECT id FROM users WHERE username = ? COLLATE NOCASE');
    $st->execute(array($username));
    if ($st->fetch()) zs_json(array('ok' => false, 'error' => '这个用户名已经被注册了，换一个或直接登录。'), 409);
    if ($email !== '') {
        $st = $db->prepare('SELECT id FROM users WHERE email = ? COLLATE NOCASE');
        $st->execute(array($email));
        if ($st->fetch()) zs_json(array('ok' => false, 'error' => '这个邮箱已经注册过了，直接登录就行。'), 409);
    }
    $hash = password_hash($password, PASSWORD_DEFAULT);
    try {
        $st = $db->prepare('INSERT INTO users(username, email, pass, created) VALUES(?,?,?,?)');
        $st->execute(array($username, $email, $hash, time()));
    } catch (PDOException $e) {
        zs_json(array('ok' => false, 'error' => '这个用户名已经被注册了，换一个或直接登录。'), 409);
    }
    $uid = (int)$db->lastInsertId();
    list($tok, $exp) = zs_issue_token($uid);
    zs_json(array('ok' => true, 'token' => $tok, 'exp' => $exp, 'user' => array('name' => $username, 'email' => $email)));
}

if ($action === 'login') {
    if (!zs_rate_hit('login:' . zs_client_ip(), 30, 600)) zs_json(array('ok' => false, 'error' => '尝试次数太多，等 10 分钟再试。'), 429);
    $account = trim(isset($in['account']) ? (string)$in['account'] : (isset($in['username']) ? (string)$in['username'] : ''));
    $password = isset($in['password']) ? (string)$in['password'] : '';
    if ($account === '' || $password === '') zs_json(array('ok' => false, 'error' => '请填写账号和密码。'), 400);
    $st = $db->prepare('SELECT id, username, email, pass FROM users WHERE username = ? COLLATE NOCASE OR (email <> "" AND email = ? COLLATE NOCASE) LIMIT 1');
    $st->execute(array($account, $account));
    $row = $st->fetch(PDO::FETCH_ASSOC);
    if (!$row || !password_verify($password, $row['pass'])) zs_json(array('ok' => false, 'error' => '账号或密码不对。'), 401);
    if (password_needs_rehash($row['pass'], PASSWORD_DEFAULT)) {
        try { $db->prepare('UPDATE users SET pass = ? WHERE id = ?')->execute(array(password_hash($password, PASSWORD_DEFAULT), $row['id'])); } catch (Exception $e) {}
    }
    list($tok, $exp) = zs_issue_token((int)$row['id']);
    zs_json(array('ok' => true, 'token' => $tok, 'exp' => $exp, 'user' => array('name' => $row['username'], 'email' => (string)$row['email'])));
}

$u = zs_auth_user();
if ($action === 'delete') {
    /* 2.1.1 新增：注销账号并删除云端数据（Bearer + 密码二次校验） */
    if (!$u) zs_json(array('ok' => false, 'error' => '登录已过期，请重新登录。'), 401);
    $uid = (int)$u['id'];
    if (!zs_rate_hit('del:' . $uid, 10, 600)) zs_json(array('ok' => false, 'error' => '尝试次数太多，等 10 分钟再试。'), 429);
    $password = isset($in['password']) ? (string)$in['password'] : '';
    if ($password === '') zs_json(array('ok' => false, 'error' => '请输入密码确认注销。'), 400);
    $st = $db->prepare('SELECT pass FROM users WHERE id = ?');
    $st->execute(array($uid));
    $row = $st->fetch(PDO::FETCH_ASSOC);
    if (!$row || !password_verify($password, $row['pass'])) {
        zs_json(array('ok' => false, 'error' => '密码不对，账号没有注销。'), 401);
    }
    try {
        $db->beginTransaction();
        $db->prepare('DELETE FROM tokens WHERE uid = ?')->execute(array($uid));
        $db->prepare('DELETE FROM sync WHERE uid = ?')->execute(array($uid));
        $db->prepare('DELETE FROM users WHERE id = ?')->execute(array($uid));
        $db->commit();
    } catch (Throwable $e) {
        if ($db->inTransaction()) $db->rollBack();
        zs_json(array('ok' => false, 'error' => '注销没有完成，请稍后再试。'), 500);
    }
    /* 清掉该账号相关的限流文件（sync POST / sync GET / delete 自身） */
    global $ZS_DATA_DIR;
    foreach (array('sync:' . $uid, 'syncget:' . $uid, 'del:' . $uid) as $rk) {
        @unlink($ZS_DATA_DIR . '/ratelimit/' . md5($rk) . '.json');
    }
    zs_json(array('ok' => true, 'deleted' => true));
}

if ($action === 'logout') {
    $tok = zs_bearer();
    if ($tok !== '') {
        try { $db->prepare('DELETE FROM tokens WHERE token = ?')->execute(array(zs_token_key($tok))); } catch (Exception $e) {}
    }
    zs_json(array('ok' => true));
}

if ($action === 'me') {
    if (!$u) zs_json(array('ok' => false, 'error' => '登录已过期，请重新登录。'), 401);
    $st = $db->prepare('SELECT rev, updated FROM sync WHERE uid = ?');
    $st->execute(array((int)$u['id']));
    $s = $st->fetch(PDO::FETCH_ASSOC);
    zs_json(array('ok' => true, 'user' => array('name' => $u['username'], 'email' => (string)$u['email']),
        'sync' => $s ? array('rev' => (int)$s['rev'], 'updated' => (int)$s['updated']) : null));
}

zs_json(array('ok' => false, 'error' => '不支持的操作。'), 400);