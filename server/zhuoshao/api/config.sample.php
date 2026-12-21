<?php
/**
 * 掌勺服务端 · 部署配置示例（2.4.0）
 *
 * 用法：复制本文件为同目录的 config.php 并按需修改；不存在 config.php 时全部使用默认值。
 * config.php 含邮箱授权码等敏感信息，切勿提交到 Git / 发给他人；建议权限 0640。
 */
return array(

    /** 数据目录（SQLite、tts-cache、ratelimit、secret.key、mail.log 都在这里） */
    'data_dir' => '',

    /** 在线语音缓存保留秒数（默认 7 天）与有效缓存上限 */
    'tts_ttl' => 7 * 86400,
    'tts_cache_max' => 300,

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