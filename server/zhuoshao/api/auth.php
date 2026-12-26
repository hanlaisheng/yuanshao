<?php
/**
 * 源勺账号接口（可选功能：不登录也能完整使用 App）
 * POST /zhuoshao/api/auth.php   JSON 或表单
 *   {action:'send_code', email, purpose:'register'|'reset'}  → 发送 6 位邮箱验证码
 *   {action:'register', username, email, code, password, password2} → {ok, token, exp, user}
 *   {action:'login', account, password}              → {ok, token, exp, user}
 *   {action:'reset_password', email, code, password, password2} → 重置密码并撤销全部旧登录
 *   {action:'logout'}  (Authorization: Bearer token)
 *   {action:'me'}      (Authorization: Bearer token)
 *   {action:'delete', password}  (Bearer)            → 注销账号并删除云端数据
 * 2.4.0：注册必须邮箱验证码；找回密码走邮箱验证码；密码两次输入不一致前后端都会拦截。
 */
require_once __DIR__ . '/lib.php';
require_once __DIR__ . '/mailer.php';
zs_cors();

$in = zs_in();
$action = isset($in['action']) ? (string)$in['action'] : '';
if ($action === '' && isset($_GET['action'])) $action = (string)$_GET['action'];

try {
    $db = zs_db();
} catch (Throwable $e) {
    zs_json(array('ok' => false, 'error' => '服务器数据库暂时不可用，请稍后再试。'), 500);
}

function zs_check_password_pair($password, $password2, &$err) {
    $err = '';
    if (!is_string($password) || mb_strlen($password, 'UTF-8') < 6 || mb_strlen($password, 'UTF-8') > 64) {
        $err = '密码长度需为 6–64 位（按字符计）。';
        return false;
    }
    if ((string)$password !== (string)$password2) {
        $err = '两次输入的密码不一致。';
        return false;
    }
    return true;
}

function zs_mail_template($purpose, $code) {
    $title = $purpose === 'reset' ? '重置源勺账号密码' : '注册源勺账号';
    $actionText = $purpose === 'reset' ? '重置密码' : '完成注册';
    $subject = '源勺 Yuanshao · ' . $title . '验证码';
    $text = "你好：\n\n你正在{$actionText}，验证码是：{$code}\n\n验证码 10 分钟内有效，只能使用一次。请勿转发给他人。\n如果这不是你本人的操作，忽略这封邮件即可，你的账号不会发生变化。\n\n—— 源勺 Yuanshao";
    $safeCode = htmlspecialchars($code, ENT_QUOTES, 'UTF-8');
    $safeAction = htmlspecialchars($actionText, ENT_QUOTES, 'UTF-8');
    $html = '<div style="margin:0;padding:28px 12px;background:#F6F0E7;font-family:-apple-system,BlinkMacSystemFont,\'PingFang SC\',\'Microsoft YaHei\',sans-serif;color:#2A1F19">'
        . '<div style="max-width:480px;margin:0 auto;background:#FFFDF9;border-radius:18px;padding:30px 28px;border:1px solid rgba(42,31,25,.08)">'
        . '<div style="font-size:13px;letter-spacing:3px;color:#B4863B;font-weight:700">源勺 · YUANSHAO</div>'
        . '<h1 style="font-size:22px;margin:14px 0 8px;font-weight:600">' . htmlspecialchars($title, ENT_QUOTES, 'UTF-8') . '</h1>'
        . '<p style="font-size:14px;line-height:1.8;color:#6B5849;margin:0 0 18px">你正在' . $safeAction . '，请在页面中输入下面的 6 位验证码：</p>'
        . '<div style="background:#F9E6DF;border-radius:14px;padding:18px;text-align:center;font-size:34px;letter-spacing:10px;font-weight:700;color:#BC3F26;font-variant-numeric:tabular-nums">' . $safeCode . '</div>'
        . '<p style="font-size:13px;line-height:1.8;color:#9E8A79;margin:18px 0 0">验证码 <b>10 分钟内有效</b>，只能使用一次，请勿转发给他人。<br>如果这不是你本人的操作，忽略这封邮件即可，账号不会发生变化。</p>'
        . '<p style="font-size:13px;color:#9E8A79;margin:22px 0 0;padding-top:14px;border-top:1px solid rgba(42,31,25,.08)">—— 源勺 Yuanshao</p>'
        . '</div></div>';
    return array($subject, $html, $text);
}

/* ---------------- 发送邮箱验证码 ---------------- */
if ($action === 'send_code') {
    $ip = zs_client_ip();
    $email = zs_norm_email(isset($in['email']) ? $in['email'] : '');
    $purpose = isset($in['purpose']) ? (string)$in['purpose'] : 'register';
    if (!in_array($purpose, array('register', 'reset'), true)) zs_json(array('ok' => false, 'error' => '不支持的验证码用途。'), 400);
    if ($email === '' || !filter_var($email, FILTER_VALIDATE_EMAIL) || strlen($email) > 120) {
        zs_json(array('ok' => false, 'error' => '请填写正确的邮箱地址。'), 400);
    }
    if (!zs_rate_hit('codeip:' . $ip, 20, 3600)) zs_json(array('ok' => false, 'error' => '验证码请求太频繁，请过一会儿再试。'), 429);
    if (!zs_rate_hit('codeem:' . $email, 6, 3600)) zs_json(array('ok' => false, 'error' => '这个邮箱今天获取验证码的次数太多了，请稍后再试。'), 429);

    $st = $db->prepare('SELECT id FROM users WHERE email = ? COLLATE NOCASE');
    $st->execute(array($email));
    $exists = (bool)$st->fetch();
    if ($purpose === 'register' && $exists) zs_json(array('ok' => false, 'error' => '这个邮箱已经注册过了，直接登录就行；忘记密码可以点“找回密码”。'), 409);
    if ($purpose === 'reset' && !$exists) zs_json(array('ok' => false, 'error' => '这个邮箱还没有注册，请先注册账号。'), 404);

    $st = $db->prepare('SELECT created FROM email_codes WHERE email = ? AND purpose = ? ORDER BY id DESC LIMIT 1');
    $st->execute(array($email, $purpose));
    $last = $st->fetch(PDO::FETCH_ASSOC);
    if ($last && (time() - (int)$last['created']) < 60) {
        $wait = 60 - (time() - (int)$last['created']);
        zs_json(array('ok' => false, 'error' => '验证码发送太快了，请 ' . $wait . ' 秒后再试。', 'cooldown' => $wait), 429);
    }

    $code = (string)random_int(100000, 999999);
    $now = time();
    try {
        $db->prepare('UPDATE email_codes SET used = 1 WHERE email = ? AND purpose = ? AND used = 0')->execute(array($email, $purpose));
        $db->prepare('INSERT INTO email_codes(email, purpose, code_hash, exp, attempts, used, created, ip) VALUES(?,?,?,?,0,0,?,?)')
            ->execute(array($email, $purpose, zs_code_hash($email, $purpose, $code), $now + 600, $now, $ip));
        $cid = (int)$db->lastInsertId();
    } catch (Throwable $e) {
        zs_json(array('ok' => false, 'error' => '服务器数据库暂时不可用，请稍后再试。'), 500);
    }

    list($subject, $html, $text) = zs_mail_template($purpose, $code);
    $err = '';
    if (!zs_send_mail($email, $subject, $html, $text, $err)) {
        try { $db->prepare('DELETE FROM email_codes WHERE id = ?')->execute(array($cid)); } catch (Exception $e) {}
        zs_json(array('ok' => false, 'error' => '验证码邮件发送失败，请稍后再试；若持续失败，请联系管理员检查发信配置。'), 502);
    }
    zs_cleanup_codes($db);
    $resp = array('ok' => true, 'sent' => true, 'cooldown' => 60, 'expires' => 600,
        'message' => '验证码已发送到 ' . $email . '，10 分钟内有效。');
    if (zs_mail_mode() === 'log' && !empty($ZS_CONFIG['expose_dev_code'])) $resp['dev_code'] = $code;
    zs_json($resp);
}

/* ---------------- 注册（必须邮箱验证码 + 两次密码一致） ---------------- */
if ($action === 'register') {
    if (!zs_rate_hit('reg:' . zs_client_ip(), 10, 3600)) zs_json(array('ok' => false, 'error' => '注册太频繁了，过一会儿再试。'), 429);
    $username = trim(isset($in['username']) ? (string)$in['username'] : (isset($in['user']) ? (string)$in['user'] : ''));
    $password = isset($in['password']) ? (string)$in['password'] : '';
    $password2 = isset($in['password2']) ? (string)$in['password2'] : (isset($in['password_confirm']) ? (string)$in['password_confirm'] : '');
    $email = zs_norm_email(isset($in['email']) ? $in['email'] : '');
    $code = isset($in['code']) ? trim((string)$in['code']) : '';
    if (!preg_match('/^[\w\x{4e00}-\x{9fa5}.\-]{2,20}$/u', $username)) {
        zs_json(array('ok' => false, 'error' => '用户名需为 2–20 位，可用中文、字母、数字、下划线、点或横线。'), 400);
    }
    if ($email === '' || !filter_var($email, FILTER_VALIDATE_EMAIL)) zs_json(array('ok' => false, 'error' => '请填写正确的邮箱地址（注册需要接收验证码）。'), 400);
    if (strlen($email) > 120) zs_json(array('ok' => false, 'error' => '邮箱太长了。'), 400);
    $perr = '';
    if (!zs_check_password_pair($password, $password2, $perr)) zs_json(array('ok' => false, 'error' => $perr), 400);

    $st = $db->prepare('SELECT id FROM users WHERE username = ? COLLATE NOCASE');
    $st->execute(array($username));
    if ($st->fetch()) zs_json(array('ok' => false, 'error' => '这个用户名已经被注册了，换一个或直接登录。'), 409);
    $st = $db->prepare('SELECT id FROM users WHERE email = ? COLLATE NOCASE');
    $st->execute(array($email));
    if ($st->fetch()) zs_json(array('ok' => false, 'error' => '这个邮箱已经注册过了，直接登录就行。'), 409);

    if (!zs_rate_hit('regcode:' . $email, 10, 3600)) zs_json(array('ok' => false, 'error' => '验证码尝试次数太多，请稍后再试。'), 429);
    $cerr = '';
    if (!zs_verify_code($db, $email, 'register', $code, $cerr)) zs_json(array('ok' => false, 'error' => $cerr), 400);

    $hash = password_hash($password, PASSWORD_DEFAULT);
    try {
        $st = $db->prepare('INSERT INTO users(username, email, pass, created) VALUES(?,?,?,?)');
        $st->execute(array($username, $email, $hash, time()));
    } catch (PDOException $e) {
        zs_json(array('ok' => false, 'error' => '这个用户名或邮箱已经被注册了，换一个或直接登录。'), 409);
    }
    $uid = (int)$db->lastInsertId();
    list($tok, $exp) = zs_issue_token($uid);
    zs_json(array('ok' => true, 'token' => $tok, 'exp' => $exp, 'user' => array('name' => $username, 'email' => $email)));
}

/* ---------------- 登录 ---------------- */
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

/* ---------------- 找回密码（邮箱验证码 + 两次新密码一致） ---------------- */
if ($action === 'reset_password') {
    if (!zs_rate_hit('reset:' . zs_client_ip(), 15, 3600)) zs_json(array('ok' => false, 'error' => '操作太频繁了，请过一会儿再试。'), 429);
    $email = zs_norm_email(isset($in['email']) ? $in['email'] : '');
    $code = isset($in['code']) ? trim((string)$in['code']) : '';
    $password = isset($in['password']) ? (string)$in['password'] : '';
    $password2 = isset($in['password2']) ? (string)$in['password2'] : (isset($in['password_confirm']) ? (string)$in['password_confirm'] : '');
    if ($email === '' || !filter_var($email, FILTER_VALIDATE_EMAIL)) zs_json(array('ok' => false, 'error' => '请填写正确的邮箱地址。'), 400);
    $perr = '';
    if (!zs_check_password_pair($password, $password2, $perr)) zs_json(array('ok' => false, 'error' => $perr), 400);
    $st = $db->prepare('SELECT id FROM users WHERE email = ? COLLATE NOCASE');
    $st->execute(array($email));
    $u = $st->fetch(PDO::FETCH_ASSOC);
    if (!$u) zs_json(array('ok' => false, 'error' => '这个邮箱还没有注册，请先注册账号。'), 404);
    if (!zs_rate_hit('resetcode:' . $email, 10, 3600)) zs_json(array('ok' => false, 'error' => '验证码尝试次数太多，请稍后再试。'), 429);
    $cerr = '';
    if (!zs_verify_code($db, $email, 'reset', $code, $cerr)) zs_json(array('ok' => false, 'error' => $cerr), 400);
    $uid = (int)$u['id'];
    try {
        $db->beginTransaction();
        $db->prepare('UPDATE users SET pass = ? WHERE id = ?')->execute(array(password_hash($password, PASSWORD_DEFAULT), $uid));
        $db->prepare('DELETE FROM tokens WHERE uid = ?')->execute(array($uid));
        $db->commit();
    } catch (Throwable $e) {
        if ($db->inTransaction()) $db->rollBack();
        zs_json(array('ok' => false, 'error' => '密码重置没有完成，请稍后再试。'), 500);
    }
    zs_json(array('ok' => true, 'reset' => true, 'message' => '密码已重置，请用新密码登录。'));
}

$u = zs_auth_user();
if ($action === 'delete') {
    /* 注销账号并删除云端数据（Bearer + 密码二次校验） */
    if (!$u) zs_json(array('ok' => false, 'error' => '登录已过期，请重新登录。'), 401);
    $uid = (int)$u['id'];
    if (!zs_rate_hit('del:' . $uid, 10, 600)) zs_json(array('ok' => false, 'error' => '尝试次数太多，等 10 分钟再试。'), 429);
    $password = isset($in['password']) ? (string)$in['password'] : '';
    if ($password === '') zs_json(array('ok' => false, 'error' => '请输入密码确认注销。'), 400);
    $st = $db->prepare('SELECT pass, email FROM users WHERE id = ?');
    $st->execute(array($uid));
    $row = $st->fetch(PDO::FETCH_ASSOC);
    if (!$row || !password_verify($password, $row['pass'])) {
        zs_json(array('ok' => false, 'error' => '密码不对，账号没有注销。'), 401);
    }
    try {
        $db->beginTransaction();
        $db->prepare('DELETE FROM tokens WHERE uid = ?')->execute(array($uid));
        $db->prepare('DELETE FROM sync WHERE uid = ?')->execute(array($uid));
        if (!empty($row['email'])) $db->prepare('DELETE FROM email_codes WHERE email = ?')->execute(array(zs_norm_email($row['email'])));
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
    /* 2.7.0：一并清掉该账号名下的打卡照片/视频（media/u<uid>_*），注销后不再保留任何媒体 */
    foreach ((array)glob($ZS_DATA_DIR . '/media/u' . $uid . '_*') as $mf) {
        if (is_file($mf)) @unlink($mf);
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