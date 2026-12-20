<?php
/**
 * 掌勺服务端 · 登录令牌哈希存库核对（2.1.1 新增，P0 验收辅助）
 *
 * 用法（只能 CLI 运行）：
 *   php verify_token_hashes.php
 *   php verify_token_hashes.php --db=/站点/zhuoshao/data/zhuoshao.sqlite
 *
 * 只读检查：tokens 表每一行都应是 64 位十六进制（小写 SHA-256 哈希）；
 * 若出现非 64 位 hex 的值，说明还残留 2.1.0 时代的明文令牌（应让用户重新登录而非继续使用明文）。
 * 为保护敏感信息，本脚本不输出任何令牌原文或哈希前缀，只输出统计与 PASS/FAIL。
 */
if (PHP_SAPI !== 'cli') {
    http_response_code(403);
    header('Content-Type: text/plain; charset=utf-8');
    echo "CLI only\n";
    exit;
}
function argval($argv, $name, $default = '') {
    foreach ($argv as $a) {
        if (strpos($a, '--' . $name . '=') === 0) return substr($a, strlen($name) + 3);
    }
    return $default;
}
/* 2.1.1：自动识别 api/config.php 的 data_dir（配置与数据目录分离），否则按默认目录结构找库 */
$zsCfgCandidates = array(
    dirname(__DIR__) . '/api/config.php',          // 部署布局：站点/zhuoshao/tools → 站点/zhuoshao/api/config.php
    dirname(__DIR__) . '/zhuoshao/api/config.php', // 仓库布局：server/tools → server/zhuoshao/api/config.php
);
$zsDataDir = '';
foreach ($zsCfgCandidates as $zsCf) {
    if (!is_file($zsCf)) continue;
    $zsC = include $zsCf;
    if (is_array($zsC) && !empty($zsC['data_dir'])) {
        $zsD = rtrim((string)$zsC['data_dir'], '/\\');
        $zsAbs = (strlen($zsD) > 0 && ($zsD[0] === '/' || $zsD[0] === '\\' || preg_match('#^[A-Za-z]:[\\\\/]#', $zsD)));
        $zsBase = dirname(dirname($zsCf)); // zhuoshao/ 目录
        $zsDataDir = $zsAbs ? $zsD : rtrim($zsBase . '/' . $zsD, '/\\');
    }
    break;
}
$defaultDb = ($zsDataDir !== '' ? $zsDataDir : dirname(__DIR__) . '/zhuoshao/data') . '/zhuoshao.sqlite';
if (!is_file($defaultDb) && $zsDataDir === '') $defaultDb = dirname(__DIR__) . '/data/zhuoshao.sqlite';
$dbPath = argval($argv, 'db', $defaultDb);
if (!is_file($dbPath)) {
    fwrite(STDERR, "找不到数据库：{$dbPath}\n可用 --db=<路径> 指定。\n");
    exit(2);
}
try {
    $pdo = new PDO('sqlite:' . realpath($dbPath));
    $pdo->setAttribute(PDO::ATTR_ERRMODE, PDO::ERRMODE_EXCEPTION);
    $pdo->exec('PRAGMA busy_timeout=8000');
    $now = time();
    $total = 0; $hashed = 0; $plain = 0; $expired = 0;
    foreach ($pdo->query('SELECT token, exp FROM tokens') as $r) {
        $total++;
        if (is_string($r['token']) && preg_match('/^[0-9a-f]{64}$/', $r['token'])) $hashed++;
        else $plain++;
        if ((int)$r['exp'] > 0 && (int)$r['exp'] < $now) $expired++;
    }
    $users = (int)$pdo->query('SELECT COUNT(*) FROM users')->fetchColumn();
    $syncs = (int)$pdo->query('SELECT COUNT(*) FROM sync')->fetchColumn();
    echo "数据库：{$dbPath}\n";
    echo "users={$users} sync={$syncs} tokens={$total} sha256_64hex={$hashed} non_hash={$plain} expired={$expired}\n";
    if ($plain === 0) {
        echo "PASS：tokens 表全部为 64 位十六进制 SHA-256 哈希，没有明文令牌。\n";
        exit(0);
    }
    echo "FAIL：发现 {$plain} 条非哈希令牌（疑似旧明文令牌），请让对应用户重新登录（旧令牌不应继续有效）。\n";
    exit(1);
} catch (Throwable $e) {
    fwrite(STDERR, "检查失败：" . $e->getMessage() . "\n");
    exit(2);
}