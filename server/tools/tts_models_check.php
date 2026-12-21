<?php
/**
 * 掌勺 · 服务器语音模型检测工具（2.4.2）
 *
 * 用法（在服务器上，用 PHP CLI 运行）：
 *   php server/tools/tts_models_check.php                 # 只读目录：列出已在 config.php 登记的模型/音色
 *   php server/tools/tts_models_check.php --test          # 逐个模型试合成一句，确认引擎能真正出声
 *   php server/tools/tts_models_check.php --test --model=kokoro --voice=zf_xiaobei --text="你好，欢迎使用掌勺"
 *   php server/tools/tts_models_check.php --test --out=/tmp/zhangshao-tts-sample.mp3
 *
 * 说明：
 *  - 读取的是 zhuoshao/api/config.php 的 tts_models（与线上 tts.php 完全相同的一份配置）；
 *  - 只做本机检测，不经过 HTTP、不写缓存、不消耗线上限流额度；
 *  - 退出码 0 表示检测通过；1 表示未安装模型或某个模型试合成失败。
 *  - 不会打印 api_key / smtp_pass 等密钥。
 */
if (PHP_SAPI !== 'cli') {
    http_response_code(403);
    echo "仅限命令行运行\n";
    exit(1);
}

$apiDir = dirname(__DIR__) . '/zhuoshao/api';
require_once $apiDir . '/lib.php';
require_once $apiDir . '/edge_tts.php';
require_once $apiDir . '/tts_lib.php';

$opts = array('test' => false, 'model' => '', 'voice' => '', 'text' => '欢迎使用掌勺，今天也要好好吃饭。', 'out' => '');
foreach (array_slice($argv, 1) as $arg) {
    if ($arg === '--test') { $opts['test'] = true; continue; }
    if (preg_match('/^--(model|voice|text|out)=(.*)$/su', $arg, $m)) { $opts[$m[1]] = $m[2]; }
}

$catalog = zs_tts_catalog();
echo "掌勺语音模型检测（" . date('Y-m-d H:i:s') . "）\n";
echo "配置文件：api/config.php " . (is_file($apiDir . '/config.php') ? "[已存在]\n" : "[不存在，使用默认空配置]\n");
echo "数据目录：{$ZS_DATA_DIR}\n\n";

if (empty($catalog['models'])) {
    echo "结果：尚未安装任何语音模型。\n";
    if (!empty($catalog['issues'])) {
        echo "配置问题：\n";
        foreach ($catalog['issues'] as $it) echo "  - {$it}\n";
    }
    echo "请参考 api/config.sample.php 的「2.4.2 在线语音模型」一节登记已安装的模型，然后重新运行本工具。\n";
    exit(1);
}

echo "已登记模型（{$catalog['provider']}），默认：{$catalog['default_model']} / {$catalog['default_voice']}\n";
foreach ($catalog['models'] as $m) {
    $caps = array();
    if (!empty($m['capabilities']['pitch'])) $caps[] = '音调可调';
    if (!empty($m['capabilities']['speed'])) $caps[] = '语速可调';
    echo "  - {$m['id']}（{$m['name']}）引擎={$m['engine']}" . ($caps ? ' [' . implode('/', $caps) . ']' : '') . "\n";
    foreach ($m['voices'] as $v) {
        echo "      · {$v['id']} — {$v['name']}" . ($v['desc'] !== '' ? "（{$v['desc']}）" : '') . " 语言=" . implode(',', $v['langs']) . "\n";
    }
}
echo "\n";

if (!$opts['test']) {
    echo "目录检查通过。加 --test 可试合成一句，确认模型能真正出声。\n";
    exit(0);
}

$rawAll = zs_tts_models_raw();
$fail = 0;
$tested = 0;
foreach ($catalog['models'] as $m) {
    if ($opts['model'] !== '' && $m['id'] !== $opts['model']) continue;
    $voiceId = $opts['voice'] !== '' ? $opts['voice'] : (($m['id'] === $catalog['default_model'] && $catalog['default_voice'] !== '') ? $catalog['default_voice'] : $m['voices'][0]['id']);
    $ok = false;
    foreach ($m['voices'] as $v) if ($v['id'] === $voiceId) $ok = true;
    if (!$ok) {
        echo "[跳过] {$m['id']}：音色 {$voiceId} 不在该模型的音色列表里\n";
        $fail++;
        continue;
    }
    $tested++;
    $t0 = microtime(true);
    $err = '';
    $res = zs_tts_synthesize($rawAll[$m['id']], $m['id'], $m['engine'], $voiceId, $opts['text'], 'zh-CN', 0, $err);
    $ms = (int)round((microtime(true) - $t0) * 1000);
    if ($res === false) {
        echo "[失败] {$m['id']} / {$voiceId}（{$ms}ms）：{$err}\n";
        $fail++;
        continue;
    }
    $kind = zs_tts_audio_kind($res['data'], $res['mime']);
    if (!$kind) {
        echo "[失败] {$m['id']} / {$voiceId}：返回内容不是有效 mp3/wav\n";
        $fail++;
        continue;
    }
    echo "[通过] {$m['id']} / {$voiceId}：{$kind[0]} / {$res['mime']}，" . strlen($res['data']) . " 字节，{$ms}ms\n";
    if ($opts['out'] !== '') {
        if (@file_put_contents($opts['out'], $res['data']) !== false) echo "        样本已写入：{$opts['out']}\n";
        else echo "        样本写入失败：{$opts['out']}\n";
    }
}
if ($tested === 0) {
    echo "没有匹配的模型可测试（--model={$opts['model']}）。\n";
    exit(1);
}
echo "\n共测试 {$tested} 个模型，失败 {$fail} 个。\n";
exit($fail ? 1 : 0);