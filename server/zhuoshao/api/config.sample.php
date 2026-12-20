<?php
/**
 * 掌勺服务端 · 部署配置示例（2.1.1 配置与数据目录分离）
 *
 * 用法：复制本文件为同目录的 config.php 并按需修改；不存在 config.php 时全部使用下面的默认值。
 * config.php 只包含路径/阈值，不含任何密钥或口令。
 */
return array(

    /**
     * 数据目录（SQLite、tts-cache、ratelimit 都在这里）。
     * - 留空：默认 zhuoshao/data（随源码同级；data/.htaccess 与 deploy/nginx 规则拒绝外网访问）
     * - 相对路径：相对 zhuoshao/ 目录解析，例如 'data'、'private-data'
     * - 绝对路径（推荐迁移后用，放在 Web 根目录之外）：
     *     'data_dir' => '/var/lib/zhuoshao/data',
     *   PHP-FPM / Web 用户必须对该目录有读写权限；此时应把原 data/ 下的
     *   zhuoshao.sqlite（及 -wal/-shm，如有）迁到新目录再切配置；
     *   Nginx / Apache 的 deny 规则可保留作为纵深防御。
     */
    'data_dir' => '',

    /** 在线语音缓存保留秒数（默认 7 天；隐私政策写的是 7 天，改大需同步更新隐私政策） */
    'tts_ttl' => 7 * 86400,

    /** 在线语音缓存有效文件上限（默认 300；超过后按修改时间从最旧清理到约 220 条） */
    'tts_cache_max' => 300,
);