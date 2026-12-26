<?php
/**
 * 源勺云同步接口（可选功能）
 * 需要 Authorization: Bearer <token>
 *   GET  sync.php                     → {ok, rev, updated, data}   data 为 JSON 对象或 null
 *   POST sync.php  {data:{...}}       → 覆盖保存，返回 {ok, rev, updated}
 * 每个账号只保存一份最新快照（收藏、采购清单、自建菜谱、设置、做菜进度、成果打卡）。
 * 2.1.1：GET 也限流；POST 逐字段校验类型与嵌套大小；settings 只允许标量字段。
 * 2.4.0：新增 checkins（成果打卡，最多 1000 条）；整包上限提高到约 4MB，避免长期打卡后同步失败。
 */
require_once __DIR__ . '/lib.php';
zs_cors();

$user = zs_auth_user();
if (!$user) zs_json(array('ok' => false, 'error' => '登录已过期，请重新登录。'), 401);
$uid = (int)$user['id'];
$db = zs_db();
$method = isset($_SERVER['REQUEST_METHOD']) ? $_SERVER['REQUEST_METHOD'] : 'GET';

if ($method === 'GET') {
    if (!zs_rate_hit('syncget:' . $uid, 120, 300)) zs_json(array('ok' => false, 'error' => '同步太频繁了，稍等一下。'), 429);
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
    foreach (array('fav', 'shop', 'custom', 'settings', 'prog', 'checkins') as $k) {
        if (array_key_exists($k, $data)) $clean[$k] = $data[$k];
    }
    if (!$clean) zs_json(array('ok' => false, 'error' => '数据是空的，没有可同步的内容。'), 400);

    /* ---------- 2.1.1 逐字段类型与大小校验 ---------- */
    if (!function_exists('zs_is_list')) {
        function zs_is_list($a) {
            if (!is_array($a)) return false;
            if (!$a) return true;
            return array_keys($a) === range(0, count($a) - 1);
        }
        /** 标量或最多 $depth 层的嵌套数组；字符串长度受限 */
        function zs_scalar_tree($v, $depth, $maxStr) {
            if (is_string($v)) return mb_strlen($v, 'UTF-8') <= $maxStr;
            if (is_int($v) || is_float($v) || is_bool($v) || $v === null) return true;
            if (!is_array($v) || $depth <= 0) return false;
            if (count($v) > 200) return false;
            foreach ($v as $x) { if (!zs_scalar_tree($x, $depth - 1, $maxStr)) return false; }
            return true;
        }
    }
    $bad = '';

    if (array_key_exists('fav', $clean)) {
        $v = $clean['fav'];
        if (!zs_is_list($v)) $bad = '收藏（fav）应为列表';
        elseif (count($v) > 2000) $bad = '收藏（fav）数量超过上限';
        else {
            foreach ($v as $x) {
                if (!is_string($x) || strlen($x) > 80) { $bad = '收藏（fav）里只能是不超过 80 字节的菜谱编号文本'; break; }
            }
        }
    }
    if ($bad === '' && array_key_exists('shop', $clean)) {
        $v = $clean['shop'];
        if (!zs_is_list($v)) $bad = '采购清单（shop）应为列表';
        elseif (count($v) > 1000) $bad = '采购清单（shop）数量超过上限';
        else {
            foreach ($v as $it) {
                if (is_string($it)) {
                    if (mb_strlen($it, 'UTF-8') > 200) { $bad = '采购清单（shop）单条文字过长'; break; }
                } elseif (is_array($it)) {
                    if (!zs_scalar_tree($it, 2, 200)) { $bad = '采购清单（shop）条目格式不对'; break; }
                    $enc = json_encode($it, JSON_UNESCAPED_UNICODE | JSON_UNESCAPED_SLASHES);
                    if ($enc === false || strlen($enc) > 2000) { $bad = '采购清单（shop）单条数据过长'; break; }
                    if (isset($it['name']) && !is_string($it['name'])) { $bad = '采购清单（shop）条目的 name 应为文字'; break; }
                    if (isset($it['qty']) && !is_string($it['qty']) && !is_int($it['qty']) && !is_float($it['qty'])) { $bad = '采购清单（shop）条目的 qty 格式不对'; break; }
                    if (isset($it['done']) && !is_bool($it['done'])) { $bad = '采购清单（shop）条目的 done 应为布尔值'; break; }
                } else { $bad = '采购清单（shop）条目格式不对'; break; }
            }
        }
    }
    if ($bad === '' && array_key_exists('custom', $clean)) {
        $v = $clean['custom'];
        if (!zs_is_list($v)) $bad = '自建菜谱（custom）应为列表';
        elseif (count($v) > 500) $bad = '自建菜谱（custom）数量超过上限';
        else {
            foreach ($v as $it) {
                if (!is_array($it) || zs_is_list($it)) { $bad = '自建菜谱（custom）条目应为对象'; break; }
                $enc = json_encode($it, JSON_UNESCAPED_UNICODE | JSON_UNESCAPED_SLASHES);
                if ($enc === false || strlen($enc) > 60000) { $bad = '单道自建菜谱超过 60KB 上限'; break; }
                if (!zs_scalar_tree($it, 6, 60000)) { $bad = '自建菜谱（custom）条目格式不对'; break; }
            }
        }
    }
    if ($bad === '' && array_key_exists('settings', $clean)) {
        $v = $clean['settings'];
        if (!is_array($v)) $bad = '设置（settings）应为对象';
        elseif ($v && zs_is_list($v)) $bad = '设置（settings）应为对象';
        elseif (count($v) > 80) $bad = '设置（settings）字段过多';
        else {
            foreach ($v as $sk => $sv) {
                if (!is_string($sk) || strlen($sk) > 40) { $bad = '设置（settings）字段名不合法'; break; }
                if (is_string($sv)) { if (mb_strlen($sv, 'UTF-8') > 200) { $bad = '设置（settings）字段过长'; break; } }
                elseif (!(is_int($sv) || is_float($sv) || is_bool($sv) || $sv === null)) { $bad = '设置（settings）只允许数字、文字或开关值'; break; }
            }
        }
    }
    if ($bad === '' && array_key_exists('prog', $clean)) {
        $v = $clean['prog'];
        if (!is_array($v)) $bad = '做菜进度（prog）应为对象或列表';
        else {
            $enc = json_encode($v, JSON_UNESCAPED_UNICODE | JSON_UNESCAPED_SLASHES);
            if ($enc === false || strlen($enc) > 81920) $bad = '做菜进度（prog）超过 80KB 上限';
            elseif (!zs_scalar_tree($v, 4, 200)) $bad = '做菜进度（prog）格式不对';
            elseif (count($v) > 500) $bad = '做菜进度（prog）条目过多';
        }
    }
    if ($bad === '' && array_key_exists('checkins', $clean)) {
        /* 2.4.0：源勺成果打卡记录（登录后单开一页记录；自动时间 + 自定义备注/感悟） */
        $v = $clean['checkins'];
        if (!zs_is_list($v)) $bad = '成果打卡（checkins）应为列表';
        elseif (count($v) > 1000) $bad = '成果打卡（checkins）数量超过上限';
        else {
            foreach ($v as $it) {
                if (!is_array($it) || zs_is_list($it)) { $bad = '成果打卡（checkins）条目应为对象'; break; }
                $enc = json_encode($it, JSON_UNESCAPED_UNICODE | JSON_UNESCAPED_SLASHES);
                if ($enc === false || strlen($enc) > 16000) { $bad = '单条打卡记录超过 16KB 上限'; break; }
                if (!zs_scalar_tree($it, 3, 12000)) { $bad = '成果打卡（checkins）条目格式不对'; break; }
                foreach (array('id', 'dishId', 'dishName', 'note', 'insight', 'cover', 'photo', 'photoId', 'videoId', 'videoPoster') as $fk) {
                    if (isset($it[$fk]) && !is_string($it[$fk])) { $bad = '成果打卡（checkins）字段 ' . $fk . ' 应为文字'; break 2; }
                }
                if (isset($it['videoDur']) && !(is_int($it['videoDur']) || is_float($it['videoDur']))) { $bad = '成果打卡（checkins）字段 videoDur 应为数字'; break; }
                if (!isset($it['at']) || !(is_int($it['at']) || is_float($it['at']))) { $bad = '成果打卡（checkins）缺少有效时间 at'; break; }
                if (isset($it['note']) && mb_strlen($it['note'], 'UTF-8') > 1000) { $bad = '打卡备注过长（上限 1000 字）'; break; }
                if (isset($it['insight']) && mb_strlen($it['insight'], 'UTF-8') > 2000) { $bad = '打卡感悟过长（上限 2000 字）'; break; }
            }
        }
    }
    if ($bad !== '') zs_json(array('ok' => false, 'error' => '同步数据格式不对：' . $bad . '。'), 400);

    if (isset($clean['settings']) && is_array($clean['settings'])) {
        /* 永远不要把登录令牌/密码同步到云端 */
        foreach (array('cloudToken', 'cloudUser', 'cloudEmail', 'cloudExp', 'cloudLast') as $k) unset($clean['settings'][$k]);
    }
    $json = json_encode($clean, JSON_UNESCAPED_UNICODE | JSON_UNESCAPED_SLASHES);
    if ($json === false || strlen($json) > 4000000) zs_json(array('ok' => false, 'error' => '数据太大（上限约 4MB），请精简自建菜谱或打卡内容后再试。'), 413);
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