<?php
/**
 * 源勺在线内容包接口（2.4.0：无需重装 APK 即可更新新菜谱 / 步骤图解 / 配音）
 *   GET content.php                          → 清单 {ok, schema, version, updated, packs:[...]}
 *   GET content.php?action=manifest          → 同上
 *   GET content.php?action=file&pack=ID&path=recipes.json → 下载文件（仅允许清单里登记过的文件）
 *   GET content.php?action=probe             → 探活
 * 内容目录：zhuoshao/content/（与 api/ 同级）
 *   manifest.json + packs/<packId>/recipes.json + img/* + audio/*
 * 清单由 server/tools/build_content_pack.php 生成（自动算每个文件的 SHA-256 与大小）。
 * 安全：pack/path 白名单匹配 manifest；realpath 必须仍在 content/packs 之内；只允许 json/jpg/jpeg/png/webp/mp3/m4a。
 */
require_once __DIR__ . '/lib.php';
zs_cors();

$contentRoot = dirname(__DIR__) . '/content';
$manifestFile = $contentRoot . '/manifest.json';

function zs_content_load_manifest($manifestFile) {
    if (!is_file($manifestFile)) return array('schema' => 1, 'version' => '', 'updated' => 0, 'packs' => array());
    $raw = @file_get_contents($manifestFile);
    $j = $raw !== false ? json_decode($raw, true) : null;
    if (!is_array($j)) return array('schema' => 1, 'version' => '', 'updated' => 0, 'packs' => array());
    $packs = (isset($j['packs']) && is_array($j['packs'])) ? $j['packs'] : array();
    return array(
        'schema' => isset($j['schema']) ? (int)$j['schema'] : 1,
        'version' => isset($j['version']) ? (string)$j['version'] : '',
        'updated' => isset($j['updated']) ? (int)$j['updated'] : 0,
        'packs' => $packs,
    );
}

function zs_content_find_pack($manifest, $id) {
    foreach ($manifest['packs'] as $p) {
        if (isset($p['id']) && (string)$p['id'] === (string)$id) return $p;
    }
    return null;
}

$action = isset($_GET['action']) ? (string)$_GET['action'] : 'manifest';

if ($action === 'probe') {
    zs_json(array('ok' => true, 'service' => 'content', 'version' => '1.0', 'ts' => time()));
}

if ($action === 'manifest' || $action === '') {
    $m = zs_content_load_manifest($manifestFile);
    $packs = array();
    foreach ($m['packs'] as $p) {
        if (!isset($p['id']) || !preg_match('/^[a-z0-9][a-z0-9._-]{1,60}$/i', (string)$p['id'])) continue;
        $p['base'] = 'packs/' . $p['id'] . '/';
        $packs[] = $p;
    }
    header('Cache-Control: no-cache, must-revalidate');
    zs_json(array('ok' => true, 'schema' => $m['schema'], 'version' => $m['version'], 'updated' => $m['updated'], 'packs' => $packs));
}

if ($action === 'file') {
    $packId = isset($_GET['pack']) ? (string)$_GET['pack'] : '';
    $rel = isset($_GET['path']) ? (string)$_GET['path'] : '';
    if (!preg_match('/^[a-z0-9][a-z0-9._-]{1,60}$/i', $packId)) zs_json(array('ok' => false, 'error' => '内容包编号不合法。'), 400);
    if ($rel === '' || strlen($rel) > 200 || strpos($rel, "\0") !== false || strpos($rel, '\\') !== false || strpos($rel, '..') !== false || $rel[0] === '/') {
        zs_json(array('ok' => false, 'error' => '文件路径不合法。'), 400);
    }
    if (!preg_match('/^[A-Za-z0-9._\-\/]+$/', $rel)) zs_json(array('ok' => false, 'error' => '文件路径不合法。'), 400);
    $ext = strtolower(pathinfo($rel, PATHINFO_EXTENSION));
    if (!in_array($ext, array('json', 'jpg', 'jpeg', 'png', 'webp', 'mp3', 'm4a'), true)) {
        zs_json(array('ok' => false, 'error' => '不允许下载这种类型的文件。'), 400);
    }
    $m = zs_content_load_manifest($manifestFile);
    $pack = zs_content_find_pack($m, $packId);
    if (!$pack) zs_json(array('ok' => false, 'error' => '内容包不存在。'), 404);
    $listed = false;
    if (!empty($pack['files']) && is_array($pack['files'])) {
        foreach ($pack['files'] as $f) {
            if (isset($f['path']) && (string)$f['path'] === $rel) { $listed = true; break; }
        }
    }
    if (!$listed) zs_json(array('ok' => false, 'error' => '这个文件不在内容包清单里。'), 404);
    $baseDir = realpath($contentRoot . '/packs/' . $packId);
    $full = realpath($contentRoot . '/packs/' . $packId . '/' . $rel);
    if ($baseDir === false || $full === false || strpos($full, $baseDir . DIRECTORY_SEPARATOR) !== 0 || !is_file($full)) {
        zs_json(array('ok' => false, 'error' => '内容文件不存在。'), 404);
    }
    $types = array('json' => 'application/json; charset=utf-8', 'jpg' => 'image/jpeg', 'jpeg' => 'image/jpeg',
        'png' => 'image/png', 'webp' => 'image/webp', 'mp3' => 'audio/mpeg', 'm4a' => 'audio/mp4');
    header('Content-Type: ' . $types[$ext]);
    header('Content-Length: ' . filesize($full));
    header('Cache-Control: public, max-age=31536000, immutable');
    header('X-Content-Type-Options: nosniff');
    if (isset($_SERVER['REQUEST_METHOD']) && $_SERVER['REQUEST_METHOD'] === 'HEAD') exit;
    readfile($full);
    exit;
}

zs_json(array('ok' => false, 'error' => '不支持的操作。'), 400);