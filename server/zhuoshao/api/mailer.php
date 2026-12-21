<?php
/**
 * 掌勺 · 邮件发送（2.4.0 注册验证码 / 找回密码）
 * 支持三种通道，由 api/config.php 决定（config.sample.php 有完整示例）：
 *   1) mail_mode='smtp'   自建/第三方 SMTP（推荐；支持 ssl / tls(STARTTLS) / none）
 *   2) mail_mode='resend' Resend HTTPS API（只需 resend_api_key，适合不方便开 SMTP 端口的服务器）
 *   3) mail_mode='mail'   PHP mail()（依赖主机 sendmail；部分虚拟主机可用）
 *   4) mail_mode='log'    仅本地联调：把邮件写进 data/mail.log，不发真实邮件
 *   留空/auto：按 smtp_host → resend_api_key → mail() 顺序自动选择。
 */
if (!defined('ZS_MAILER')) define('ZS_MAILER', 1);

function zs_mail_cfg($key, $default = '') {
    return (isset($GLOBALS['ZS_CONFIG'][$key]) && $GLOBALS['ZS_CONFIG'][$key] !== '') ? $GLOBALS['ZS_CONFIG'][$key] : $default;
}

function zs_mail_mode() {
    $m = strtolower((string)zs_mail_cfg('mail_mode', 'auto'));
    if ($m === 'auto' || $m === '') {
        if (zs_mail_cfg('smtp_host', '') !== '') return 'smtp';
        if (zs_mail_cfg('resend_api_key', '') !== '') return 'resend';
        return 'mail';
    }
    return $m;
}

function zs_mail_encode_header($s) {
    $s = str_replace(array("\r", "\n"), '', (string)$s);
    if (preg_match('/[^\x20-\x7E]/', $s)) return '=?UTF-8?B?' . base64_encode($s) . '?=';
    return $s;
}

/** 发送邮件；成功返回 true，失败返回 false 并写 $err */
function zs_send_mail($to, $subject, $html, $text, &$err = '') {
    $err = '';
    $to = trim((string)$to);
    if (!filter_var($to, FILTER_VALIDATE_EMAIL)) { $err = '收件邮箱格式不对'; return false; }
    $from = zs_mail_cfg('mail_from', 'no-reply@' . (isset($_SERVER['HTTP_HOST']) ? preg_replace('/[^a-z0-9.\-]/i', '', $_SERVER['HTTP_HOST']) : 'localhost'));
    $fromName = zs_mail_cfg('mail_from_name', '掌勺 Zhangshao');
    $mode = zs_mail_mode();

    if ($mode === 'log') {
        global $ZS_DATA_DIR;
        @file_put_contents($ZS_DATA_DIR . '/mail.log', '[' . date('c') . '] TO:' . $to . ' SUBJECT:' . $subject . "\n" . $text . "\n---\n", FILE_APPEND);
        return true;
    }

    if ($mode === 'smtp') return zs_mail_smtp($to, $subject, $html, $text, $from, $fromName, $err);
    if ($mode === 'resend') return zs_mail_resend($to, $subject, $html, $text, $from, $fromName, $err);

    /* PHP mail() 兜底 */
    $headers = array(
        'MIME-Version: 1.0',
        'From: ' . zs_mail_encode_header($fromName) . ' <' . $from . '>',
        'Content-Type: text/plain; charset=UTF-8',
        'Content-Transfer-Encoding: base64',
    );
    $body = chunk_split(base64_encode($text), 76, "\r\n");
    $ok = @mail($to, zs_mail_encode_header($subject), $body, implode("\r\n", $headers));
    if (!$ok) { $err = '服务器未配置发信邮箱（PHP mail() 不可用），请在 api/config.php 配置 SMTP'; return false; }
    return true;
}

function zs_mail_resend($to, $subject, $html, $text, $from, $fromName, &$err) {
    $key = (string)zs_mail_cfg('resend_api_key', '');
    if ($key === '') { $err = '缺少 resend_api_key'; return false; }
    $payload = array(
        'from' => $fromName . ' <' . $from . '>',
        'to' => array($to),
        'subject' => $subject,
        'html' => $html,
        'text' => $text,
    );
    $ch = curl_init('https://api.resend.com/emails');
    curl_setopt($ch, CURLOPT_RETURNTRANSFER, true);
    curl_setopt($ch, CURLOPT_POST, true);
    curl_setopt($ch, CURLOPT_POSTFIELDS, json_encode($payload, JSON_UNESCAPED_UNICODE));
    curl_setopt($ch, CURLOPT_CONNECTTIMEOUT, 8);
    curl_setopt($ch, CURLOPT_TIMEOUT, 15);
    curl_setopt($ch, CURLOPT_HTTPHEADER, array('Authorization: Bearer ' . $key, 'Content-Type: application/json'));
    $res = curl_exec($ch);
    $code = (int)curl_getinfo($ch, CURLINFO_RESPONSE_CODE);
    curl_close($ch);
    if ($code < 200 || $code >= 300) { $err = 'Resend 发信失败（HTTP ' . $code . '）'; return false; }
    return true;
}

function zs_smtp_read($fp, &$err) {
    $data = '';
    while (($line = fgets($fp, 1024)) !== false) {
        $data .= $line;
        if (strlen($line) < 4 || $line[3] !== '-') break;
    }
    if ($data === '') { $err = 'SMTP 无响应'; return -1; }
    $code = (int)substr($data, 0, 3);
    if (substr($data, 0, 4) === '421') { $err = 'SMTP: ' . trim($data); }
    return $code;
}
function zs_smtp_cmd($fp, $cmd, $expect, &$err) {
    if ($cmd !== null) @fwrite($fp, $cmd . "\r\n");
    $code = zs_smtp_read($fp, $err);
    if ($code !== $expect) {
        if ($err === '') $err = 'SMTP 返回 ' . $code . '（预期 ' . $expect . '）';
        return false;
    }
    return true;
}

function zs_mail_smtp($to, $subject, $html, $text, $from, $fromName, &$err) {
    $host = (string)zs_mail_cfg('smtp_host', '');
    $port = (int)zs_mail_cfg('smtp_port', 465);
    $secure = strtolower((string)zs_mail_cfg('smtp_secure', 'ssl'));
    $user = (string)zs_mail_cfg('smtp_user', '');
    $pass = (string)zs_mail_cfg('smtp_pass', '');
    if ($port <= 0) $port = ($secure === 'ssl') ? 465 : 587;
    $remote = ($secure === 'ssl' ? 'ssl://' : 'tcp://') . $host . ':' . $port;
    $ctx = stream_context_create(array('ssl' => array('verify_peer' => true, 'verify_peer_name' => true, 'SNI_enabled' => true)));
    $fp = @stream_socket_client($remote, $errno, $errstr, 12, STREAM_CLIENT_CONNECT, $ctx);
    if (!$fp) { $err = '连接 SMTP 失败: ' . $errstr; return false; }
    stream_set_timeout($fp, 15);
    $e = '';
    if (!zs_smtp_cmd($fp, null, 220, $e)) { $err = $e; @fclose($fp); return false; }
    $ehloHost = 'localhost';
    if (!zs_smtp_cmd($fp, 'EHLO ' . $ehloHost, 250, $e)) {
        if (!zs_smtp_cmd($fp, 'HELO ' . $ehloHost, 250, $e)) { $err = $e; @fclose($fp); return false; }
    }
    if ($secure === 'tls') {
        if (!zs_smtp_cmd($fp, 'STARTTLS', 220, $e)) { $err = $e; @fclose($fp); return false; }
        $ok = @stream_socket_enable_crypto($fp, true, STREAM_CRYPTO_METHOD_TLS_CLIENT);
        if (!$ok) { $err = 'STARTTLS 握手失败'; @fclose($fp); return false; }
        if (!zs_smtp_cmd($fp, 'EHLO ' . $ehloHost, 250, $e)) { $err = $e; @fclose($fp); return false; }
    }
    if ($user !== '') {
        if (!zs_smtp_cmd($fp, 'AUTH LOGIN', 334, $e)) { $err = $e; @fclose($fp); return false; }
        if (!zs_smtp_cmd($fp, base64_encode($user), 334, $e)) { $err = $e; @fclose($fp); return false; }
        if (!zs_smtp_cmd($fp, base64_encode($pass), 235, $e)) { $err = 'SMTP 登录失败，请检查邮箱账号与授权码'; @fclose($fp); return false; }
    }
    if (!zs_smtp_cmd($fp, 'MAIL FROM:<' . $from . '>', 250, $e)) { $err = $e; @fclose($fp); return false; }
    @fwrite($fp, 'RCPT TO:<' . $to . ">\r\n");
    $rc = zs_smtp_read($fp, $e);
    if ($rc !== 250 && $rc !== 251) { $err = ($e !== '' ? $e : '收件人被 SMTP 拒收（' . $rc . '）'); @fclose($fp); return false; }
    if (!zs_smtp_cmd($fp, 'DATA', 354, $e)) { $err = $e; @fclose($fp); return false; }

    $boundary = 'zs_' . bin2hex(random_bytes(8));
    $headers = array(
        'Date: ' . date('r'),
        'From: ' . zs_mail_encode_header($fromName) . ' <' . $from . '>',
        'To: <' . $to . '>',
        'Subject: ' . zs_mail_encode_header($subject),
        'Message-ID: <' . bin2hex(random_bytes(8)) . '@' . preg_replace('/[^a-z0-9.\-]/i', '', $host) . '>',
        'MIME-Version: 1.0',
        'Content-Type: multipart/alternative; boundary="' . $boundary . '"',
    );
    $body = implode("\r\n", $headers) . "\r\n\r\n"
        . '--' . $boundary . "\r\nContent-Type: text/plain; charset=UTF-8\r\nContent-Transfer-Encoding: base64\r\n\r\n"
        . chunk_split(base64_encode($text), 76, "\r\n")
        . '--' . $boundary . "\r\nContent-Type: text/html; charset=UTF-8\r\nContent-Transfer-Encoding: base64\r\n\r\n"
        . chunk_split(base64_encode($html), 76, "\r\n")
        . '--' . $boundary . "--\r\n";
    $body = preg_replace('/^\./m', '..', $body);
    @fwrite($fp, $body . "\r\n.\r\n");
    $code = zs_smtp_read($fp, $e);
    if ($code !== 250) { $err = ($e !== '' ? $e : 'SMTP 拒收邮件（' . $code . '）'); @fclose($fp); return false; }
    @fwrite($fp, "QUIT\r\n");
    @fclose($fp);
    return true;
}