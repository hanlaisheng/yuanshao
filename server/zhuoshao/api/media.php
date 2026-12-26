<?php
/**
 * 源勺 · 成果打卡媒体存储（2.7.0）
 *
 * 上传（需登录）：
 *   POST media.php?id=<6~64位安全编号>&kind=photo|video
 *   Authorization: Bearer <token>
 *   Content-Type: image/jpeg（照片）或 video/mp4、video/webm、video/3gpp（视频）
 *   Body：原始二进制
 *   → {ok:true, id:"u12_xxx.mp4", kind:"video", bytes:...}
 *
 * 读取（公开但编号不可猜测；每条记录 6~64 位随机编号）：
 *   GET media.php?id=u12_xxx.mp4
 *
 * 删除（需登录，只能删自己的）：
 *   POST media.php  {"action":"delete","id":"u12_xxx.mp4"}
 *
 * 单文件固定上限 30MB；数据目录在 data/media/，已由 data/.htaccess 禁止直接访问。
 */
require_once __DIR__ . '/lib.php';
zs_cors();

global $ZS_DATA_DIR;
$MAX_BYTES = 30 * 1024 * 1024;
$mediaDir = rtrim($ZS_DATA_DIR, '/\\') . '/media';
if (!is_dir($mediaDir)) @mkdir($mediaDir, 0775, true);

$method = isset($_SERVER['REQUEST_METHOD']) ? $_SERVER['REQUEST_METHOD'] : 'GET';
$ctype = isset($_SERVER['CONTENT_TYPE']) ? strtolower(trim((string)$_SERVER['CONTENT_TYPE'])) : '';

function zs_media_path($mediaDir, $id) {
    if (!preg_match('/^u(\d+)_([A-Za-z0-9_-]{6,64})\.(jpg|mp4|webm|3gp)$/', (string)$id, $m)) return null;
    return array('uid' => (int)$m[1], 'ext' => $m[3], 'path' => $mediaDir . '/' . $m[0]);
}

function zs_media_mime($ext) {
    if ($ext === 'jpg') return 'image/jpeg';
    if ($ext === 'webm') return 'video/webm';
    if ($ext === '3gp') return 'video/3gpp';
    return 'video/mp4';
}

if ($method === 'GET' || $method === 'HEAD') {
    $id = isset($_GET['id']) && is_scalar($_GET['id']) ? (string)$_GET['id'] : '';
    $info = zs_media_path($mediaDir, $id);
    if (!$info || !is_file($info['path'])) zs_json(array('ok' => false, 'error' => '媒体不存在'), 404);
    $size = filesize($info['path']);
    header('Content-Type: ' . zs_media_mime($info['ext']));
    header('Content-Length: ' . $size);
    header('Content-Disposition: inline; filename="' . $id . '"');
    header('X-Content-Type-Options: nosniff');
    header('Content-Security-Policy: default-src \'none\'');
    header('Cache-Control: private, max-age=2592000');
    if ($method === 'HEAD') exit;
    $fp = fopen($info['path'], 'rb');
    if ($fp) {
        while (!feof($fp)) { echo fread($fp, 65536); }
        fclose($fp);
    }
    exit;
}

if ($method === 'POST') {
    $user = zs_auth_user();
    if (!$user) zs_json(array('ok' => false, 'error' => '登录已过期，请重新登录。'), 401);
    $uid = (int)$user['id'];

    /* 删除自己的媒体 */
    if (strpos($ctype, 'application/json') === 0) {
        $in = zs_in();
        if (!isset($in['action']) || $in['action'] !== 'delete') zs_json(array('ok' => false, 'error' => '不支持的请求。'), 400);
        $id = isset($in['id']) && is_scalar($in['id']) ? (string)$in['id'] : '';
        $info = zs_media_path($mediaDir, $id);
        if ($info && $info['uid'] === $uid && is_file($info['path'])) @unlink($info['path']);
        zs_json(array('ok' => true));
    }

    if (!zs_rate_hit('mediaup:' . $uid, 80, 300) || !zs_rate_hit('mediaupip:' . zs_client_ip(), 200, 300)) {
        @header('Retry-After: 60');
        zs_json(array('ok' => false, 'error' => '上传太频繁了，稍后再试。'), 429);
    }

    $clientId = isset($_GET['id']) && is_scalar($_GET['id']) ? (string)$_GET['id'] : '';
    if (!preg_match('/^[A-Za-z0-9_-]{6,64}$/', $clientId)) {
        zs_json(array('ok' => false, 'error' => '媒体编号不合法'), 400);
    }
    $kind = isset($_GET['kind']) && is_scalar($_GET['kind']) ? (string)$_GET['kind'] : 'photo';
    if ($kind === 'video') {
        if (strpos($ctype, 'video/') !== 0) zs_json(array('ok' => false, 'error' => '视频格式不支持'), 400);
        if (strpos($ctype, 'webm') !== false) $ext = 'webm';
        elseif (strpos($ctype, '3gpp') !== false) $ext = '3gp';
        else $ext = 'mp4';
    } else {
        if (strpos($ctype, 'image/') !== 0) zs_json(array('ok' => false, 'error' => '图片格式不支持'), 400);
        $ext = 'jpg';
    }

    /* 30MB 固定上限（Content-Length 先行拒绝；无 Content-Length 时在写盘时再截断） */
    $declared = isset($_SERVER['CONTENT_LENGTH']) ? (int)$_SERVER['CONTENT_LENGTH'] : 0;
    if ($declared > $MAX_BYTES) zs_json(array('ok' => false, 'error' => '文件太大'), 413);

    /* 每用户总存储上限 512MB，防止被刷爆磁盘 */
    $used = 0;
    try {
        foreach (glob($mediaDir . '/u' . $uid . '_*') as $f) { if (is_file($f)) $used += filesize($f); }
    } catch (Exception $e) {}
    if ($used > 512 * 1024 * 1024) zs_json(array('ok' => false, 'error' => '云端空间已满'), 507);

    /* 读取编号由服务器随机生成（96 位），不暴露客户端打卡编号，也不可猜测 */
    try { $token = bin2hex(random_bytes(12)); } catch (Exception $e) { $token = sha1(uniqid('', true)); }
    $storeId = 'u' . $uid . '_' . substr($token, 0, 24) . '.' . $ext;
    $dst = $mediaDir . '/' . $storeId;
    $tmp = $dst . '.part';
    $in = fopen('php://input', 'rb');
    if (!$in) zs_json(array('ok' => false, 'error' => '上传失败'), 400);
    $out = fopen($tmp, 'wb');
    if (!$out) { fclose($in); zs_json(array('ok' => false, 'error' => '上传失败'), 500); }
    $total = 0;
    $tooBig = false;
    while (!feof($in)) {
        $chunk = fread($in, 65536);
        if ($chunk === false || $chunk === '') continue;
        $total += strlen($chunk);
        if ($total > $MAX_BYTES) { $tooBig = true; break; }
        fwrite($out, $chunk);
    }
    fclose($in);
    fclose($out);
    if ($tooBig) { @unlink($tmp); zs_json(array('ok' => false, 'error' => '文件太大'), 413); }
    if ($total < 16) { @unlink($tmp); zs_json(array('ok' => false, 'error' => '文件是空的'), 400); }
    if (!@rename($tmp, $dst)) { @unlink($tmp); zs_json(array('ok' => false, 'error' => '保存失败'), 500); }
    @chmod($dst, 0640);
    zs_json(array('ok' => true, 'id' => $storeId, 'kind' => $kind, 'bytes' => $total));
}

if ($method === 'DELETE') {
    $user = zs_auth_user();
    if (!$user) zs_json(array('ok' => false, 'error' => '登录已过期，请重新登录。'), 401);
    $id = isset($_GET['id']) && is_scalar($_GET['id']) ? (string)$_GET['id'] : '';
    $info = zs_media_path($mediaDir, $id);
    if ($info && $info['uid'] === (int)$user['id'] && is_file($info['path'])) @unlink($info['path']);
    zs_json(array('ok' => true));
}

zs_json(array('ok' => false, 'error' => '不支持的请求方式。'), 405);