# 掌勺服务端 · 部署与迁移指南（2.1.1）

> 目标：服务端可以整包搬到韩赉圣自控的服务器（例如 Hoody VM / `slyfz.eu.org`），不依赖 Site.pro 免费主机；配置与数据目录分离；Apache / Nginx 都有明确的拒绝外网访问规则；客户端只改 `AppConfig.java` 一处地址。

## 1. 目录结构

```
zhuoshao/                          放到 Web 根（或子目录）下，对外暴露的只有：
  api/
    lib.php                        公共库（可选读取同目录 config.php）
    auth.php                       注册 / 登录 / 退出 / 当前用户 / 注销账号
    sync.php                       云同步 GET/POST
    tts.php                        在线语音代理与缓存
    config.sample.php              配置示例（复制为 config.php 后生效；config.php 不强制提交）
    .htaccess                      拒绝外网直接访问 lib.php / config*.php
  data/                            默认数据目录（可被 config.php 的 data_dir 改到 Web 根之外）
    .htaccess                      Apache：拒绝访问 data 下一切文件（Nginx 用下方规则）
  privacy.html                     隐私政策网页（公开）
  deploy/nginx-zhuoshao.conf.example  Nginx 规则示例（含 data / backup / tools / config 拒绝）
server 侧辅助脚本（不在 Web 根内，或放 zhuoshao/backup、zhuoshao/tools 并由服务器规则拒绝访问）：
  backup/backup.php                仅 CLI：VACUUM INTO 一致性备份 + integrity_check + 轮转（默认保留 30 份，范围 7–90）
  backup/RESTORE.md                备份 / cron / 恢复演练 / 真实恢复步骤
  tools/cleanup_test_accounts.php  仅 CLI：清理 zs_test_* 测试账号（默认 dry-run，--apply 才删）
  tools/verify_token_hashes.php    仅 CLI：只读核对 tokens 表是否全部为 64 位 SHA-256 哈希
```

## 2. 环境依赖

- PHP **7.4+ / 8.x**，必需扩展：`pdo_sqlite`、`curl`、`openssl`、`mbstring`、`json`（PHP 8 内置）。
  - `pdo_sqlite`：SQLite 数据库；`curl`：在线语音取上游音频；`openssl`：`password_hash` / 随机令牌（`random_bytes`）；`mbstring`：注册密码 `mb_strlen` 按字符计长度。
- Web 服务器：Apache 2.4（支持 `.htaccess`）或 Nginx + PHP-FPM 均可。
- 目录权限：数据目录需 PHP 进程可读写（建议 `0750`，属主为 Web 用户；SQLite 文件 `0640`）。备份目录建议 `0700` 且位于 **Web 根目录之外**。
- 时区：PHP 使用 UTC 时间戳即可，无需额外设置。

## 3. 配置与数据目录分离（api/config.php）

1. 把 `zhuoshao/api/config.sample.php` 复制为 `zhuoshao/api/config.php`（没有 `config.php` 时全部用默认值，和 2.1.1 之前等价）。
2. 按需修改：

```php
return array(
    // 留空 = zhuoshao/data；迁移后建议放 Web 根之外的私有目录（写绝对路径）
    'data_dir' => '/var/lib/zhuoshao/data',
    'tts_ttl' => 7 * 86400,     // 在线语音缓存 TTL（默认 7 天，与隐私政策一致）
    'tts_cache_max' => 300,     // 在线语音有效缓存上限（默认 300）
);
```

3. **相对路径**相对 `zhuoshao/` 目录解析（如 `'data'`、`'private-data'`）；`/` 或 Windows 盘符开头视为绝对路径。`lib.php`、`backup.php`、`cleanup_test_accounts.php`、`verify_token_hashes.php` 都会自动读取同一个 `config.php`。
4. 若把 `data_dir` 改到新目录：先停写（或低峰期）把原 `zhuoshao/data/` 下 `zhuoshao.sqlite`（以及同目录的 `-wal` / `-shm` 文件，如有）迁到新目录，确保属主/权限正确，再切 `config.php`；`tts-cache/` 与 `ratelimit/` 可不迁（自动重建）。
5. 迁移后建议把 `data/` 目录仍用规则拒绝访问（纵深防御）。

## 4. 拒绝外网访问：Apache 与 Nginx 两套规则

### Apache（已随仓库提供两个 `.htaccess`）

`zhuoshao/data/.htaccess`（仓库自带）：

```apache
<IfModule mod_authz_core.c>
    Require all denied
</IfModule>
<IfModule !mod_authz_core.c>
    Order allow,deny
    Deny from all
</IfModule>
Options -Indexes
```

`zhuoshao/api/.htaccess`（仓库自带，2.1.1 新增）：

```apache
<IfModule mod_authz_core.c>
    <FilesMatch "^(lib|config|config\.sample)\.php$">
        Require all denied
    </FilesMatch>
</IfModule>
<IfModule !mod_authz_core.c>
    <FilesMatch "^(lib|config|config\.sample)\.php$">
        Order allow,deny
        Deny from all
    </FilesMatch>
</IfModule>
```

> 若主机不允许 `.htaccess`（`AllowOverride None`），把这些规则写进 VirtualHost 的 `<Directory>` 段；另外 `backup/`、`tools/` 目录若放在 Web 根内，也必须拒绝访问（脚本自身虽然强制 CLI，仍建议双保险）。

### Nginx（完整示例见 `deploy/nginx-zhuoshao.conf.example`）

```nginx
location ^~ /zhuoshao/data/  { deny all; return 403; }
location ^~ /zhuoshao/backup/ { deny all; return 403; }
location ^~ /zhuoshao/tools/ { deny all; return 403; }
location = /zhuoshao/api/config.php { deny all; return 403; }
location = /zhuoshao/api/lib.php { deny all; return 403; }
location ~ ^/zhuoshao/api/config\.sample\.php$ { deny all; return 403; }
```

允许执行/访问的只有：`api/auth.php`、`api/sync.php`、`api/tts.php`（PHP-FPM），`privacy.html`、`version.json` 等静态文件。

## 5. 验证清单（部署后）

```bash
# 1) 探活
curl -s https://<域名>/zhuoshao/api/tts.php?probe=1          # {"ok":true,"service":"online-tts",...}

# 2) 数据目录必须 403/404（不能下载到 sqlite）
curl -s -o /dev/null -w "%{http_code}\n" https://<域名>/zhuoshao/data/zhuoshao.sqlite   # 403/404
curl -s -o /dev/null -w "%{http_code}\n" https://<域名>/zhuoshao/data/.htaccess          # 403/404

# 3) 内部文件不可直接访问
curl -s -o /dev/null -w "%{http_code}\n" https://<域名>/zhuoshao/api/config.php          # 403/404
curl -s -o /dev/null -w "%{http_code}\n" https://<域名>/zhuoshao/api/lib.php             # 403/404

# 4) 令牌哈希核对（CLI，只读；不打印令牌）
php tools/verify_token_hashes.php            # 期望 PASS，non_hash=0
```

再用测试账号跑一遍：注册 → 登录 → 上传同步 → 拉取 → 退出 → 重登 → 注销 → 同名重注册为空（可复用交接文档里的端到端脚本）。

## 6. 迁移到自控服务器（步骤提纲）

1. 新服务器装好 PHP 8 + 扩展（pdo_sqlite / curl / openssl / mbstring）+ Nginx 或 Apache + HTTPS 证书。
2. 把仓库 `server/zhuoshao/` 整包上传到新站点（建议保持 `/zhuoshao/` 路径，或自定义但保持 `api/` 子路径）；按第 3、4 节建 `config.php` 与拒绝规则。
3. 用 `backup.php` 在旧主机生成一份最新 SQLite 备份，下载后上传到新主机的数据目录（如 `/var/lib/zhuoshao/data/zhuoshao.sqlite`），属主/权限设为 Web 用户可写；按第 5 节验证。
4. `privacy.html` 一并迁移，更新隐私政策内「服务器位置」表述（**最终措辞由韩赉圣确认**）。
5. 客户端（只改 `android/java/com/zhuoshao/app/AppConfig.java`）：
   - `API_BASE = "https://<新域名>/zhuoshao/api/"`；
   - `VERSION_JSON_URL = "https://<新域名>/zhuoshao/version.json"`（若版本接口仍在原服务台则不改；`UpdateManager` 先查它，失败会回退 GitHub Releases）；
   - 若仓库地址不变，GitHub 兜底两个地址不用改。
   网页版改根目录 `index.html` 里的 `ZS_SERVER_CFG`（`apiBase` / `privacyUrl`）即可。
   改完重新打包 → 按发版五项信息发布。
6. 若新服务器同时承载 `version.json`：按交接文档中的 JSON 模板放置（`download_url` / `download_url_backup` / `sha256` / `size` / `version_code` / `force_update`）。
7. 旧主机保留一段时间只读（或 301 到新域名）供老版本客户端过渡；2.1.1 客户端通过发版更新 `AppConfig` 即可切换。