<?php
/**
 * 掌勺云同步接口（可选功能）
 * 需要 Authorization: Bearer <token>
 *   GET  sync.php                     → {ok, rev, updated, data}   data 为 JSON 对象或 null
 *   POST sync.php  {data:{...}}       → 覆盖保存，返回 {ok, rev, updated}
 * 每个账号只保存一份最新快照（收藏、采购清单、自建菜谱、设置、做菜进度）。
 */
require_once __DIR__ . '/lib.php';
zs_cors();

$user = zs_auth_user();
if (!$user) zs_json(array('ok' => false, 'error' => '登录已过期，请重新登录。'), 401);
$uid = (int)$user['id'];
$db = zs_db();
$method = isset($_SERVER['REQUEST_METHOD']) ? $_SERVER['REQUEST_METHOD'] : 'GET';

if ($method === 'GET') {
    $st = $db->prepare('SELECT data, rev, updated FROM sync WHERE uid = ?');
    $st->execute(array($uid));
    $row = $st->fetch(PDO::FETCH_ASSOC);
    if (!$row) zs_json(array('ok' => true, 'rev' => 0, 'updated' => 0, 'data' => null));
    $data = json_decode($row['data'], true);
    zs_json(array('ok' => true, 'rev' => (int)$row['rev'], 'updated' => (int)$row['updated'], 'data' => $data));
}

if ($method === 'POST') {
    if (!zs_rate_hit('sync:' . $uid, 60, 300)) zs_json(array('ok' => false, 'error' => '同步太频繁了，稍等一下。'), 429);
    $in = zs_in();
    $data = isset($in['data']) ? $in['data'] : null;
    if (!is_array($data)) zs_json(array('ok' => false, 'error' => '没有收到要保存的数据。'), 400);
    /* 白名单：只收这几类字段，避免塞垃圾 */
    $clean = array();
    foreach (array('fav', 'shop', 'custom', 'settings', 'prog') as $k) {
        if (array_key_exists($k, $data)) $clean[$k] = $data[$k];
    }
    if (!isset($clean['fav']) && !isset($clean['shop']) && !isset($clean['custom']) && !isset($clean['settings']) && !isset($clean['prog'])) {
        zs_json(array('ok' => false, 'error' => '数据是空的，没有可同步的内容。'), 400);
    }
    if (isset($clean['settings']) && is_array($clean['settings'])) {
        /* 永远不要把登录令牌/密码同步到云端 */
        foreach (array('cloudToken', 'cloudUser', 'cloudEmail', 'cloudExp', 'cloudLast') as $k) unset($clean['settings'][$k]);
    }
    $json = json_encode($clean, JSON_UNESCAPED_UNICODE | JSON_UNESCAPED_SLASHES);
    if ($json === false || strlen($json) > 300000) zs_json(array('ok' => false, 'error' => '数据太大（上限约 300KB），请精简自建菜谱或封面后再试。'), 413);
    $now = time();
    $st = $db->prepare('SELECT rev FROM sync WHERE uid = ?');
    $st->execute(array($uid));
    $old = $st->fetch(PDO::FETCH_ASSOC);
    $rev = $old ? ((int)$old['rev'] + 1) : 1;
    $st = $db->prepare('INSERT INTO sync(uid, data, rev, updated) VALUES(?,?,?,?)
        ON CONFLICT(uid) DO UPDATE SET data = excluded.data, rev = excluded.rev, updated = excluded.updated');
    $st->execute(array($uid, $json, $rev, $now));
    zs_json(array('ok' => true, 'rev' => $rev, 'updated' => $now, 'bytes' => strlen($json)));
}

zs_json(array('ok' => false, 'error' => '不支持的请求方式。'), 405);