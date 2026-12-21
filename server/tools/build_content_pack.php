<?php
/**
 * 掌勺内容包打包工具（CLI，2.4.0）
 * 用法：
 *   php server/tools/build_content_pack.php [--version=2026.12.21-1] [--title=...] [--summary=...]
 *   php server/tools/build_content_pack.php --disable=<packId>     # 从清单下线某个内容包（保留文件）
 *
 * 目录约定：
 *   server/zhuoshao/content/
 *     manifest.json
 *     packs/<packId>/
 *       pack.json        （可选：{id,title,version,summary,minApp}）
 *       recipes.json     （必需：与 App 内置菜谱结构一致的对象数组；cover/img/audio 用包内相对路径）
 *       img/*.jpg|png|webp
 *       audio/*.mp3|m4a  （可选：步骤里写 audio:"audio/xxx.mp3"）
 *
 * 流程：把新菜谱放进 packs/<packId>/（菜谱 JSON、图解、配音）→ 跑本脚本 → 清单与 SHA-256 自动生成。
 * App 端「设置 → 更新与关于 → 菜谱与配音在线更新」即可拉取，不用重新打包 APK。
 */
if (PHP_SAPI !== 'cli') { fwrite(STDERR, "仅限命令行运行\n"); exit(1); }

$opts = array();
foreach (array_slice($argv, 1) as $arg) {
    if (preg_match('/^--([a-zA-Z0-9_-]+)(?:=(.*))?$/', $arg, $m)) $opts[$m[1]] = isset($m[2]) ? $m[2] : '1';
}
$contentRoot = dirname(__DIR__) . '/zhuoshao/content';
$packsDir = $contentRoot . '/packs';
$manifestFile = $contentRoot . '/manifest.json';
if (!is_dir($packsDir)) { @mkdir($packsDir, 0775, true); }

function out($s) { fwrite(STDOUT, $s . "\n"); }
function fail($s) { fwrite(STDERR, "错误：" . $s . "\n"); exit(1); }

function list_files_recursive($dir, $base = '') {
    $out = array();
    $items = @scandir($dir);
    if (!is_array($items)) return $out;
    foreach ($items as $it) {
        if ($it === '.' || $it === '..' || $it === '.DS_Store' || $it === 'Thumbs.db' || $it === 'pack.json') continue;
        $full = $dir . '/' . $it;
        $rel = ($base === '') ? $it : $base . '/' . $it;
        if (is_dir($full)) $out = array_merge($out, list_files_recursive($full, $rel));
        elseif (is_file($full)) $out[] = $rel;
    }
    sort($out);
    return $out;
}

$oldManifest = array('schema' => 1, 'version' => '', 'updated' => 0, 'packs' => array());
if (is_file($manifestFile)) {
    $j = json_decode((string)file_get_contents($manifestFile), true);
    if (is_array($j)) $oldManifest = array_merge($oldManifest, $j);
}
$oldById = array();
foreach ($oldManifest['packs'] as $p) if (isset($p['id'])) $oldById[(string)$p['id']] = $p;

$disabled = array();
if (isset($opts['disable'])) {
    $disabled[(string)$opts['disable']] = true;
    out('将从清单移除内容包：' . $opts['disable'] . '（文件保留；之后不带 --disable 重新运行即可恢复上线）');
}
$enabled = array();
if (isset($opts['enable'])) $enabled[(string)$opts['enable']] = true;

$allowedExt = array('json', 'jpg', 'jpeg', 'png', 'webp', 'mp3', 'm4a');
$packs = array();
$dirs = @scandir($packsDir);
foreach ($dirs as $id) {
    if ($id === '.' || $id === '..' || !is_dir($packsDir . '/' . $id)) continue;
    if (!preg_match('/^[a-z0-9][a-z0-9._-]{1,60}$/i', $id)) fail('内容包目录名不合法：' . $id . '（仅字母数字点横线下划线，2–61 位）');
    if (isset($disabled[$id])) continue;
    $dir = $packsDir . '/' . $id;
    $recipesFile = $dir . '/recipes.json';
    if (!is_file($recipesFile)) fail('内容包 ' . $id . ' 缺少 recipes.json');
    $recipes = json_decode((string)file_get_contents($recipesFile), true);
    if (!is_array($recipes) || ($recipes && array_keys($recipes) !== range(0, count($recipes) - 1))) fail($id . '/recipes.json 应为菜谱对象数组');
    $seen = array();
    foreach ($recipes as $idx => $r) {
        if (!is_array($r) || empty($r['id']) || empty($r['name']) || empty($r['steps']) || !is_array($r['steps'])) fail($id . ' 第 ' . ($idx + 1) . ' 道菜缺 id/name/steps');
        $rid = (string)$r['id'];
        if (!preg_match('/^[a-z0-9][a-z0-9_-]{1,60}$/i', $rid)) fail($id . ' 菜谱 id 不合法：' . $rid);
        if (isset($seen[$rid])) fail($id . ' 菜谱 id 重复：' . $rid);
        $seen[$rid] = true;
        if (!empty($r['cover'])) {
            $c = (string)$r['cover'];
            if (strpos($c, '..') !== false || $c[0] === '/' || !is_file($dir . '/' . $c)) fail($id . '/' . $rid . ' 的封面文件不存在：' . $c);
        }
        foreach ($r['steps'] as $si => $s) {
            if (!empty($s['img'])) {
                $im = (string)$s['img'];
                if (strpos($im, '..') !== false || $im[0] === '/' || !is_file($dir . '/' . $im)) fail($id . '/' . $rid . ' 第 ' . ($si + 1) . ' 步图解不存在：' . $im);
            }
            if (!empty($s['audio'])) {
                $au = (string)$s['audio'];
                if (strpos($au, '..') !== false || $au[0] === '/' || !is_file($dir . '/' . $au)) fail($id . '/' . $rid . ' 第 ' . ($si + 1) . ' 步配音不存在：' . $au);
            }
        }
    }
    $meta = array();
    if (is_file($dir . '/pack.json')) {
        $mj = json_decode((string)file_get_contents($dir . '/pack.json'), true);
        if (is_array($mj)) $meta = $mj;
    }
    $old = isset($oldById[$id]) ? $oldById[$id] : array();
    $files = array();
    $totalBytes = 0;
    foreach (list_files_recursive($dir) as $rel) {
        if (strpos($rel, '..') !== false) fail($id . ' 含非法路径：' . $rel);
        $ext = strtolower(pathinfo($rel, PATHINFO_EXTENSION));
        if (!in_array($ext, $allowedExt, true)) fail($id . ' 含不支持的文件类型：' . $rel . '（允许 ' . implode('/', $allowedExt) . '）');
        $full = $dir . '/' . $rel;
        $size = filesize($full);
        $files[] = array('path' => $rel, 'size' => $size, 'sha256' => hash_file('sha256', $full));
        $totalBytes += $size;
    }
    $title = isset($opts['title']) ? $opts['title'] : (isset($meta['title']) ? $meta['title'] : (isset($old['title']) ? $old['title'] : $id));
    $summary = isset($opts['summary']) ? $opts['summary'] : (isset($meta['summary']) ? $meta['summary'] : (isset($old['summary']) ? $old['summary'] : ''));
    $packVer = isset($meta['version']) ? (int)$meta['version'] : (isset($old['version']) ? (int)$old['version'] : 1);
    $packs[] = array(
        'id' => $id,
        'title' => $title,
        'version' => $packVer,
        'summary' => $summary,
        'minApp' => isset($meta['minApp']) ? (string)$meta['minApp'] : (isset($old['minApp']) ? (string)$old['minApp'] : '2.4.0'),
        'recipeCount' => count($recipes),
        'bytes' => $totalBytes,
        'files' => $files,
    );
    out('已登记内容包 ' . $id . '：' . count($recipes) . ' 道菜，' . count($files) . ' 个文件，' . round($totalBytes / 1024) . ' KB');
}

$manifest = array(
    'schema' => 1,
    'version' => isset($opts['version']) ? (string)$opts['version'] : date('Y.m.d-Hi'),
    'updated' => time(),
    'packs' => $packs,
);
$json = json_encode($manifest, JSON_UNESCAPED_UNICODE | JSON_UNESCAPED_SLASHES | JSON_PRETTY_PRINT);
if ($json === false || @file_put_contents($manifestFile, $json . "\n") === false) fail('无法写入 manifest.json');
out('清单已写入：' . $manifestFile . '（version=' . $manifest['version'] . '，共 ' . count($packs) . ' 个内容包）');