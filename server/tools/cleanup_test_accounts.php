<?php
/**
 * 源勺服务端 · 清理测试残留账号（2.1.1 新增）
 *
 * 作用：删除 username 以 zs_test_ 开头的测试账号，以及它们在 tokens、sync 表里的记录。
 * 默认只统计不删除（dry-run）；确认后加 --apply 才真正删除。
 *
 * 用法（仅命令行）：
 *   php cleanup_test_accounts.php --db=/站点/zhuoshao/data/zhuoshao.sqlite
 *   php cleanup_test_accounts.php --db=/站点/zhuoshao/data/zhuoshao.sqlite --apply
 *
 * ★ 执行 --apply 之前请先用 backup.php 备份一份数据库！
 *   例：php /私有路径/backup.php --db=/站点/zhuoshao/data/zhuoshao.sqlite --out=/私有路径/源勺备份 --keep=30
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
$apply = false;
foreach ($argv as $a) { if ($a === '--apply') $apply = true; }

if (!is_file($dbPath)) {
    fwrite(STDERR, "找不到数据库：{$dbPath}\n可用 --db=<路径> 指定。\n");
    exit(2);
}

try {
    $pdo = new PDO('sqlite:' . realpath($dbPath));
    $pdo->setAttribute(PDO::ATTR_ERRMODE, PDO::ERRMODE_EXCEPTION);
    $pdo->exec('PRAGMA busy_timeout=8000');

    /* GLOB 区分大小写，下划线 _ 在 GLOB 里是字面量，正好匹配 zs_test_ 开头的用户名 */
    $st = $pdo->query("SELECT id, username, email, created FROM users WHERE username GLOB 'zs_test_*' ORDER BY id");
    $rows = $st->fetchAll(PDO::FETCH_ASSOC);
    $ids = array();
    foreach ($rows as $r) $ids[] = (int)$r['id'];

    echo "数据库：{$dbPath}\n";
    echo "匹配到 " . count($ids) . " 个测试账号（username 以 zs_test_ 开头）：\n";
    foreach ($rows as $r) {
        echo "  id={$r['id']}  username={$r['username']}  email=" . ($r['email'] !== '' ? $r['email'] : '(空)') . "  created=" . date('Y-m-d H:i:s', (int)$r['created']) . "\n";
    }
    if (!$ids) { echo "没有需要清理的测试账号。\n"; exit(0); }

    $in = implode(',', array_fill(0, count($ids), '?'));
    $st = $pdo->prepare("SELECT COUNT(*) FROM tokens WHERE uid IN ($in)");
    $st->execute($ids);
    $nTok = (int)$st->fetchColumn();
    $st = $pdo->prepare("SELECT COUNT(*) FROM sync WHERE uid IN ($in)");
    $st->execute($ids);
    $nSync = (int)$st->fetchColumn();
    echo "关联记录：tokens {$nTok} 条，sync {$nSync} 条。\n";

    if (!$apply) {
        echo "\n[试运行] 未删除任何数据。确认无误后，请先备份，再加 --apply 真正执行：\n";
        echo "  php backup.php --db={$dbPath} --out=<私有备份目录> --keep=30\n";
        echo "  php cleanup_test_accounts.php --db={$dbPath} --apply\n";
        exit(0);
    }

    $pdo->beginTransaction();
    try {
        $q = $pdo->prepare("DELETE FROM tokens WHERE uid IN ($in)"); $q->execute($ids); $dTok = $q->rowCount();
        $q = $pdo->prepare("DELETE FROM sync WHERE uid IN ($in)"); $q->execute($ids); $dSync = $q->rowCount();
        $q = $pdo->prepare("DELETE FROM users WHERE id IN ($in)"); $q->execute($ids); $dUsers = $q->rowCount();
        $pdo->commit();
    } catch (Throwable $e) {
        if ($pdo->inTransaction()) $pdo->rollBack();
        throw $e;
    }
    echo "已删除：users {$dUsers} 条、tokens {$dTok} 条、sync {$dSync} 条（预期 users " . count($ids) . "、tokens {$nTok}、sync {$nSync}）。\n";
    exit(0);
} catch (Throwable $e) {
    fwrite(STDERR, "清理失败（已回滚或未改动）：" . $e->getMessage() . "\n");
    exit(1);
}