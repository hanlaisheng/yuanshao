package com.zhuoshao.app;

/**
 * 掌勺客户端 · 服务端地址与更新源统一配置（2.1.1 收敛，2.2.0 增加默认镜像源）。
 *
 * 迁移服务器（例如迁到自控的 Hoody VM / slyfz.eu.org）时：
 *   1) 改 {@link #API_BASE}（在线语音 / 注册登录 / 云同步 / 注销 共用这一个前缀，末尾保留 /）；
 *   2) 若版本接口也迁走，改 {@link #VERSION_JSON_URL}（仍是单个配置项，UpdateManager 不再写死地址）；
 *   3) 如仓库不是 hanlaisheng/zhangshao，再改 {@link #GITHUB_LATEST_API} 与 {@link #RELEASE_PAGE}；
 *   4) 镜像源默认列表在 {@link #DEFAULT_MIRROR_PREFIXES}（version.json 可用 mirror_prefixes / download_urls 远程覆盖）。
 * 其余 Java 文件不再出现任何业务服务端 URL。
 */
public final class AppConfig {
    private AppConfig() {}

    /** 掌勺 API 根地址（auth.php / sync.php / tts.php 都在它下面）；2.4.1 起迁至 Altare：api.hls.gt.tc */
    public static final String API_BASE = "https://api.hls.gt.tc/zhuoshao/api/";

    /** 检查更新的官方版本接口（先查它，失败再回退 GitHub Releases） */
    public static final String VERSION_JSON_URL = "https://api.hls.gt.tc/zhuoshao/version.json";

    /** 检查更新兜底：GitHub 最新 Release API 与发布页 */
    public static final String GITHUB_LATEST_API =
            "https://api.github.com/repos/hanlaisheng/zhangshao/releases/latest";
    public static final String RELEASE_PAGE =
            "https://github.com/hanlaisheng/zhangshao/releases/latest";

    /** GitHub 仓库主页根（用于在 version.json 未给下载地址时拼出 Release 直链） */
    public static final String GITHUB_REPO = "https://github.com/hanlaisheng/zhangshao";

    /**
     * 内置默认国内镜像前缀（2.2.0 实测可用，见 README「多源下载与镜像实测」）。
     * 用法：前缀 + 原始 GitHub Release 直链。镜像只解决下载可用性，不作信任根——
     * 无论从哪个源下载，最终都以 version.json / GitHub digest 给出的 SHA-256 校验通过才安装。
     * 清华 TUNA / 北外 BFSU / 中科大 USTC 的 github-release 镜像只收录精选仓库，不代理任意仓库，已实测排除。
     * 可通过 version.json 的 mirror_prefixes 或 download_urls 远程调整，无需发版。
     */
    public static final String[] DEFAULT_MIRROR_PREFIXES = new String[]{
            "https://gh.monlor.com/",
            "https://gh-proxy.org/",
            "https://gh-proxy.com/"
    };

    /** 自动检查更新节流：24 小时 */
    public static final long AUTO_CHECK_INTERVAL_MS = 24L * 3600L * 1000L;
}