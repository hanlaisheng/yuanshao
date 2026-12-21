<?php
/**
 * 掌勺服务端 · 部署配置示例（2.4.2）
 *
 * 用法：复制本文件为同目录的 config.php 并按需修改；不存在 config.php 时全部使用默认值。
 * config.php 含邮箱授权码、语音服务密钥等敏感信息，切勿提交到 Git / 发给他人；建议权限 0640。
 */
return array(

    /** 数据目录（SQLite、tts-cache、ratelimit、secret.key、mail.log 都在这里） */
    'data_dir' => '',

    /** 在线语音缓存保留秒数（默认 7 天）与有效缓存上限 */
    'tts_ttl' => 7 * 86400,
    'tts_cache_max' => 300,

    /* ================= 2.4.2 在线语音模型（由服务器主人选择并安装） =================
     *
     * 在线语音只使用下面 `tts_models` 里登记的模型：客户端设置页会通过 tts.php 的 probe 读取这份目录，
     * 真实展示「服务器已安装」的模型与音色，并在朗读时把 model + voice 一起传给本接口。
     * 没有登记任何模型（或全部 disabled）时，接口明确返回 installed:false / models:[]，合成请求返回 503，
     * 客户端会提示「服务器未安装语音模型」——不会偷偷改用浏览器语音、离线语音或 Google/Edge 兜底。
     *
     * 每个模型的结构：
     *   '模型ID' => array(
     *       'name'     => '客户端显示的模型名',
     *       'engine'   => 'openai' | 'command' | 'edge',
     *       'enabled'  => true,            // 设为 false 可临时停用但不删除
     *       'pitch'    => true,            // 该模型是否支持音调（-50 ~ +50）；不支持时服务端忽略音调
     *       'speed'    => false,           // 仅用于目录展示，语速由客户端播放端调整
     *       'voices'   => array(
     *           '音色ID' => array('name' => '显示名', 'desc' => '风格描述', 'gender' => 'f|m', 'langs' => array('zh-CN', 'en')),
     *       ),
     *       // 各引擎专属字段见下面的示例
     *   )
     *
     * 选择建议（轻量、中文自然、可离线/内网部署）：
     *   - Kokoro（82M，中文/英文，轻快自然，CPU 可跑）     → 用 Kokoro-FastAPI 起 OpenAI 兼容服务，engine=openai
     *   - CosyVoice2 / GPT-SoVITS / IndexTTS（音质更细腻） → 用它们自带的 API 或包一层 OpenAI 兼容接口，engine=openai
     *   - Piper / sherpa-onnx VITS / MeloTTS（最轻量）     → 本机命令行直接输出 wav，engine=command
     *   - 微软 Edge 神经语音（在线第三方，非自建）         → 即使用也需在这里显式登记为一个模型，engine=edge
     */
    'tts_models' => array(

        /*
        // —— 示例一：OpenAI 兼容语音服务（推荐；Kokoro-FastAPI 默认端口 8880）——
        'kokoro' => array(
            'name' => 'Kokoro 本地语音（82M）',
            'engine' => 'openai',
            'endpoint' => 'http://127.0.0.1:8880/v1/audio/speech',
            'model' => 'kokoro',               // 发给语音服务的 model 字段；留空则用这里的模型ID
            'api_key' => '',                   // 本地服务一般不需要；若服务设了密钥就填
            'format' => 'mp3',                 // mp3 或 wav（看该服务支持哪种；Kokoro-FastAPI 两者都行）
            'pitch' => false,                  // OpenAI 兼容接口通常没有音调；客户端会自动隐藏/禁用音调调节
            'send_lang' => false,              // 是否把 lang 字段一并发给服务（部分适配层支持）
            'send_speed' => false,             // 是否发 speed=1.0
            'timeout' => 45,                   // 合成超时秒数
            'voices' => array(
                'zf_xiaobei' => array('name' => '晓蓓', 'desc' => '温柔女声', 'gender' => 'f', 'langs' => array('zh-CN')),
                'zf_xiaoni' => array('name' => '晓妮', 'desc' => '明亮女声', 'gender' => 'f', 'langs' => array('zh-CN')),
                'zm_yunjian' => array('name' => '云健', 'desc' => '沉稳男声', 'gender' => 'm', 'langs' => array('zh-CN')),
                'af_heart' => array('name' => 'Heart', 'desc' => '英文女声', 'gender' => 'f', 'langs' => array('en')),
            ),
        ),
        */

        /*
        // —— 示例二：本机命令行模型（以 Piper 为例；输出 wav；程序与参数按实际安装路径修改）——
        'piper_zh' => array(
            'name' => 'Piper 中文（本机）',
            'engine' => 'command',
            'command' => '/usr/local/bin/piper',   // 可执行文件的绝对路径；Windows 例：'C:\\tts\\piper\\piper.exe'
            'args' => array(
                '--model', '/opt/piper/zh_CN-huayan-medium.onnx',
                '--output_file', '{out_file}',
            ),
            // 命令行从 stdin 读文本；args 里没有 {text_file} 时，程序自动把待朗读文本写进 stdin。
            // 若模型需要文件参数，可用占位符：{text_file} 文本文件路径、{out_file} 输出音频路径、
            // {voice} 音色ID、{model} 模型ID、{lang} 语言、{pitch} 音调、{speed} 语速。
            'format' => 'wav',                     // 模型输出 wav 或 mp3
            'pitch' => false,
            'timeout' => 60,
            'voices' => array(
                'huayan' => array('name' => '华研', 'desc' => '中文女声', 'gender' => 'f', 'langs' => array('zh-CN')),
            ),
        ),
        */

        /*
        // —— 示例三：微软 Edge 神经语音（第三方在线接口；只有显式登记才会启用）——
        'edge_neural' => array(
            'name' => '微软 Edge 神经语音',
            'engine' => 'edge',
            'pitch' => true,
            'voices' => array(
                'xiaoxiao' => array('name' => '晓晓', 'desc' => '温柔治愈 · 推荐', 'gender' => 'f', 'langs' => array('zh-CN', 'zh-TW', 'en')),
                'xiaoyi'   => array('name' => '晓伊', 'desc' => '细腻灵动', 'gender' => 'f', 'langs' => array('zh-CN', 'en')),
                'yunxi'    => array('name' => '云希', 'desc' => '温润男声', 'gender' => 'm', 'langs' => array('zh-CN', 'en')),
                'yunyang'  => array('name' => '云扬', 'desc' => '沉稳舒展', 'gender' => 'm', 'langs' => array('zh-CN', 'zh-TW', 'en')),
            ),
        ),
        */

    ),

    /** 默认使用的模型ID / 音色ID（留空则取 tts_models 里第一个可用模型及其第一个音色） */
    'tts_default_model' => '',
    'tts_default_voice' => '',

    /* ================= 2.4.0 邮箱验证码 / 找回密码 =================
     * mail_mode 可选：smtp（推荐）| resend | mail | log | auto（默认）
     *  - auto：配了 smtp_host 走 SMTP；否则配了 resend_api_key 走 Resend；否则走 PHP mail()
     *  - log：仅本地联调，把验证码写到 data/mail.log，不真正发邮件（生产勿用）
     */
    'mail_mode' => 'auto',
    'mail_from' => 'no-reply@example.com',       // 发件邮箱（需与 SMTP 账号/域名一致）
    'mail_from_name' => '掌勺 Zhangshao',

    // 方式一：SMTP（QQ 邮箱 / 163 / 阿里云邮件推送 / 自建 Postfix 等）
    'smtp_host' => '',                           // 例：smtp.qq.com
    'smtp_port' => 465,                          // 465=ssl；587=tls（STARTTLS）；25=none
    'smtp_secure' => 'ssl',                      // ssl | tls | none
    'smtp_user' => '',                           // 例：yourname@qq.com
    'smtp_pass' => '',                           // QQ/163 等为「授权码」，不是登录密码

    // 方式二：Resend（HTTPS API，无需开 SMTP 端口；域名需在 Resend 验证）
    'resend_api_key' => '',

    // 仅本地测试：mail_mode=log 时把验证码一并返回给客户端，方便自动化测试（生产必须 false/不填）
    'expose_dev_code' => false,
);