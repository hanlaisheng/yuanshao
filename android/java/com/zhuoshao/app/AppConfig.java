package com.zhuoshao.app;

/**
 * 掌勺客户端 · 服务端地址统一配置（2.1.1 收敛）。
 *
 * 迁移服务器（例如迁到自控的 Hoody VM / slyfz.eu.org）时：
 *   1) 改 {@link #API_BASE}（在线语音 / 注册登录 / 云同步 / 注销 共用这一个前缀，末尾保留 /）；
 *   2) 若版本接口也迁走，改 {@link #VERSION_JSON_URL}（仍是单个配置项，UpdateManager 不再写死地址）；
 *   3) 如仓库不是 hanlaisheng/zhuoshao，再改 {@link #GITHUB_LATEST_API} 与 {@link #RELEASE_PAGE}。
 * 其余 Java 文件不再出现任何业务服务端 URL。
 */
public final class AppConfig {
    private AppConfig() {}

    /** 掌勺 API 根地址（auth.php / sync.php / tts.php 都在它下面） */
    public static final String API_BASE = "https://hls.gt.tc/zhuoshao/api/";

    /** 检查更新的官方版本接口（先查它，失败再回退 GitHub Releases） */
    public static final String VERSION_JSON_URL = "https://api.hls.gt.tc/zhuoshao/version.json";

    /** 检查更新兜底：GitHub 最新 Release API 与发布页 */
    public static final String GITHUB_LATEST_API =
            "https://api.github.com/repos/hanlaisheng/zhuoshao/releases/latest";
    public static final String RELEASE_PAGE =
            "https://github.com/hanlaisheng/zhuoshao/releases/latest";
}