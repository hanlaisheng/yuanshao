<?php
/**
 * 源勺服务端 · SQLite 一致性备份脚本（2.1.1 新增）
 *
 * 用法（只能在命令行 / CLI 运行，不能通过浏览器访问）：
 *   php backup.php --out=/私有目录/源勺备份 --keep=30
 *   php backup.php --db=/可选/自定义/zhuoshao.sqlite --out=/私有目录/源勺备份 --keep=30
 *
 * 说明：
 *  - 用 SQLite 的 VACUUM INTO 生成一致快照，不会拷贝到"正在写一半"的库；不需要 sqlite3 命令行工具，只要有 pdo_sqlite。
 *  - 生成文件名 zhuoshao-YYYYmmdd-HHMMSS.sqlite，写完立刻做 PRAGMA integrity_check，不通过则删除并报错退出。
 *  - 自动轮转：只保留最新的 --keep 份（默认 30，范围 7–90）。
 *  - tts-cache / ratelimit 不需要备份，本脚本不碰它们。
 *  - ★ --out 必须放在 Web 根目录之外（或你确认该目录被 .htaccess/服务器规则拒绝外网访问）；
 *    脚本无法可靠判断 Web 根，所以请运维自己选好目录。默认拒绝写入 data/ 同级以下的可疑路径时会给出警告。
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
    dirname(__DIR__) . '/api/config.php',          // 部署布局：站点/zhuoshao/backup → 站点/zhuoshao/api/config.php
    dirname(__DIR__) . '/zhuoshao/api/config.php', // 仓库布局：server/backup → server/zhuoshao/api/config.php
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
$outDir = argval($argv, 'out', getenv('ZS_BACKUP_DIR') ?: '');
$keep = (int)argval($argv, 'keep', '30');
if ($keep < 7) $keep = 7;
if ($keep > 90) $keep = 90;

if ($outDir === '') {
    fwrite(STDERR, "缺少 --out=<备份目录>（必须放在 Web 根目录之外的私有目录）\n");
    exit(2);
}
if (!is_file($dbPath)) {
    fwrite(STDERR, "找不到数据库：{$dbPath}\n可用 --db=<路径> 指定。\n");
    exit(2);
}
if (!is_dir($outDir) && !@mkdir($outDir, 0700, true)) {
    fwrite(STDERR, "无法创建备份目录：{$outDir}\n");
    exit(2);
}
$outReal = realpath($outDir);
$dbReal = realpath($dbPath);
$dataDir = realpath(dirname($dbPath));
if ($outReal === false) { fwrite(STDERR, "备份目录不可用\n"); exit(2); }
if (stripos($outReal, $dataDir) === 0) {
    fwrite(STDERR, "拒绝：备份目录不能放在 data/ 目录里面（{$dataDir}）。请换到 Web 根之外的私有目录。\n");
    exit(2);
}

$stamp = date('Ymd-His');
$target = rtrim($outReal, '/\\') . DIRECTORY_SEPARATOR . 'zhuoshao-' . $stamp . '.sqlite';
if (file_exists($target)) {
    fwrite(STDERR, "目标文件已存在：{$target}（同一秒内重复运行？稍后再试）\n");
    exit(1);
}

try {
    $pdo = new PDO('sqlite:' . $dbReal);
    $pdo->setAttribute(PDO::ATTR_ERRMODE, PDO::ERRMODE_EXCEPTION);
    $pdo->exec('PRAGMA busy_timeout=8000');
    $q = $pdo->quote($target);
    $pdo->exec('VACUUM INTO ' . $q);
    $pdo = null;

    /* 校验备份完整性 */
    $chk = new PDO('sqlite:' . $target);
    $chk->setAttribute(PDO::ATTR_ERRMODE, PDO::ERRMODE_EXCEPTION);
    $ok = $chk->query('PRAGMA integrity_check')->fetchColumn();
    if ($ok !== 'ok') throw new RuntimeException('integrity_check 未通过：' . var_export($ok, true));
    $users = (int)$chk->query('SELECT COUNT(*) FROM users')->fetchColumn();
    $syncs = (int)$chk->query('SELECT COUNT(*) FROM sync')->fetchColumn();
    $chk = null;
    @chmod($target, 0600);

    /* 轮转：只保留最新 $keep 份 */
    $all = glob(rtrim($outReal, '/\\') . DIRECTORY_SEPARATOR . 'zhuoshao-*.sqlite');
    if (!is_array($all)) $all = array();
    rsort($all);
    $removed = 0;
    for ($i = $keep; $i < count($all); $i++) {
        if (is_file($all[$i]) && @unlink($all[$i])) $removed++;
    }
    $size = filesize($target);
    echo "OK 备份完成：{$target}\n";
    echo "   大小 {$size} 字节；integrity_check=ok；users={$users}，sync={$syncs}；当前保留 " . min(count($all), $keep) . " 份；本次轮转删除 {$removed} 份\n";
    echo "   提醒：请确认该目录在 Web 根之外，且不要把备份放进 zhuoshao/data/ 或任何可被公网访问的目录。\n";
    exit(0);
} catch (Throwable $e) {
    if (isset($target) && is_file($target)) @unlink($target);
    fwrite(STDERR, "备份失败：" . $e->getMessage() . "\n");
    exit(1);
}