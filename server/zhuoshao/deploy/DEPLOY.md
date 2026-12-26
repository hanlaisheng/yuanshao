# 源勺服务端 · 部署与迁移指南（2.4.0）

> 目标：服务端可以整包搬到项目方自控的服务器（例如 Hoody VM / `slyfz.eu.org`），不依赖 Site.pro 免费主机；配置与数据目录分离；Apache / Nginx 都有明确的拒绝外网访问规则；客户端只改 `AppConfig.java` 一处地址。
>
> **2.4.0 新增**：邮箱验证码（SMTP / Resend）、找回密码、Edge 神经语音、云同步含打卡、在线内容包（`content/`）。所有新增能力都在同一个 `server/zhuoshao/` 目录内，整包上传即可。

## 1. 目录结构

```
zhuoshao/                          放到 Web 根（或子目录）下，对外暴露的只有：
  api/
    lib.php                        公共库（读取同目录 config.php；建表 users/tokens/sync/email_codes；secret.key 自动生成）
    auth.php                       注册（需邮箱验证码）/ 登录 / 退出 / 当前用户 / 注销账号 / send_code / reset_password
    sync.php                       云同步 GET/POST（含 checkins 打卡，整包 ≤4MB）
media.php                      2.7.0：成果打卡照片/短视频存储（登录上传，单文件 30MB、每用户 512MB，随机编号公开读取，本人可删）
    tts.php                        在线语音入口与缓存（Edge 主通道 + Google 兜底，透传 voice / pitch）
    edge_tts.php                   内部库：Edge Read Aloud WebSocket 客户端（禁止外网直接访问；2.4.2 起仅在 config.php 显式登记 edge 模型时启用）
    tts_lib.php                    内部库（2.4.2）：读取 tts_models 目录、校验模型/音色与三引擎合成（禁止外网直接访问）
    mailer.php                     内部库：验证码邮件发送 smtp / resend / mail / log / auto（禁止外网直接访问）
    content.php                    在线内容包：manifest 清单与白名单文件下载（公开）
    config.sample.php              配置示例（复制为 config.php 后生效；config.php 不提交）
    .htaccess                      拒绝外网直接访问 lib / config / edge_tts / mailer
  content/                         在线内容包目录（公开，可被客户端读取）
    manifest.json                  内容清单（默认空：{"schema":1,"version":"","updated":0,"packs":[]}）
    packs/                         打包好的内容包（packs/<packId>/...）
    README.md                      内容包制作、发布与接口说明
  data/                            默认数据目录（可被 config.php 的 data_dir 改到 Web 根之外）
    .htaccess                      Apache：拒绝访问 data 下一切文件（Nginx 用下方规则）
    zhuoshao.sqlite                SQLite 数据库
    secret.key                     验证码 HMAC 密钥（首次使用时自动生成，勿外泄、勿提交）
    tts-cache/ | ratelimit/        在线语音缓存 / 限流计数
  privacy.html                     隐私政策网页（公开，2.4.0）
  deploy/nginx-zhuoshao.conf.example  Nginx 规则示例
  deploy/DEPLOY.md                 本文件
server 侧辅助脚本（不在 Web 根内，或放 zhuoshao/backup、zhuoshao/tools 并由服务器规则拒绝访问）：
  backup/backup.php                仅 CLI：VACUUM INTO 一致性备份 + integrity_check + 轮转（默认保留 30 份，范围 7–90）
  backup/RESTORE.md                备份 / cron / 恢复演练 / 真实恢复步骤
  tools/cleanup_test_accounts.php  仅 CLI：清理 zs_test_* 测试账号（默认 dry-run，--apply 才删）
  tools/verify_token_hashes.php    仅 CLI：只读核对 tokens 表是否全部为 64 位 SHA-256 哈希
  tools/build_content_pack.php     仅 CLI：打包新菜谱/图解/配音并更新 content/manifest.json
```

## 2. 环境依赖

- PHP **7.4+ / 8.x**，必需扩展：`pdo_sqlite`、`curl`、`openssl`、`mbstring`、`json`（PHP 8 内置）。
  - `pdo_sqlite`：SQLite 数据库；`curl`：在线语音 / Resend 取上游数据（`mail()` 与原生 socket SMTP 不需要 curl）；`openssl`：`password_hash`、随机令牌、TLS、验证码 HMAC；`mbstring`：按字符计密码与文本长度。
  - 2.4.0 新增：`edge_tts.php` 使用 `openssl` 的 `stream_socket_client` + `tls://`（或 `ssl://`）直连 `speech.platform.bing.com:443`，`mailer.php` 的 `smtp` 模式使用 `stream_socket_client`（`tls://` / `ssl://`），**不需要**安装 Composer 或额外扩展。
- Web 服务器：Apache 2.4（支持 `.htaccess`）或 Nginx + PHP-FPM 均可。
- 目录权限：数据目录需 PHP 进程可读写（建议 `0750`，属主为 Web 用户；SQLite 文件 `0640`）；`content/` 仅需可读；备份目录建议 `0700` 且位于 **Web 根目录之外**。
- 时区：PHP 使用 UTC 时间戳即可，无需额外设置。
- **外网访问（2.4.0 必须确认）**：
  | 用途 | 目标 | 说明 |
  |---|---|---|
  | 在线语音主通道（Edge 神经语音） | `speech.platform.bing.com:443`（wss） | 不通时 `tts.php` 自动回退 Google（`translate.googleapis.com:443` / `translate.google.com:443`），但音色与音调仅 Edge 支持；部分免费虚拟主机会禁用外连 socket，需实测 |
  | 邮件 SMTP | 你的 SMTP 主机与端口（如 `smtp.qq.com:465` SSL / `587` STARTTLS） | 用于发送 6 位验证码 |
  | 邮件 Resend | `api.resend.com:443` | 使用 `mail_mode=resend` 时需要 |
  | 在线内容包 | 无外连需求 | 仅读取本机 `content/` 目录并向客户端返回文件 |
  | 更新检查（仅当本机也放 `version.json`） | 无外连需求 | 静态文件 |

## 3. 配置与数据目录分离（api/config.php）

1. 把 `zhuoshao/api/config.sample.php` 复制为 `zhuoshao/api/config.php`（没有 `config.php` 时全部用默认值；**但 2.4.0 生产环境必须配置邮件通道，否则注册和找回密码收不到验证码**）。
2. 按需修改：

```php
return array(
    // 留空 = zhuoshao/data；迁移后建议放 Web 根之外的私有目录（写绝对路径）
    'data_dir' => '/var/lib/zhuoshao/data',
    'tts_ttl' => 7 * 86400,     // 在线语音缓存 TTL（默认 7 天，与隐私政策一致）
    'tts_cache_max' => 300,     // 在线语音有效缓存上限（默认 300）

    // ===== 2.4.0 邮件验证码（以下为全部受支持的键，多余键不会被读取） =====
    // auto：配了 smtp_host 走 smtp；否则配了 resend_api_key 走 resend；否则走 PHP mail()
    'mail_mode' => 'smtp',      // smtp | resend | mail | log | auto
    'mail_from' => 'no-reply@example.com', // 发件邮箱（SMTP 通常必须与 smtp_user 一致）
    'mail_from_name' => '源勺 Yuanshao',
    // --- SMTP ---
    'smtp_host' => 'smtp.qq.com',
    'smtp_port' => 465,         // 465=ssl；587=tls（STARTTLS）；25=none（不推荐）
    'smtp_secure' => 'ssl',     // ssl | tls | none
    'smtp_user' => 'yourname@qq.com',
    'smtp_pass' => '邮箱 SMTP 授权码（不是登录密码）',
    // --- Resend（可选） ---
    'resend_api_key' => '',
    // 仅本地联调可 true：仅当 mail_mode=log 时在 send_code 响应里回传 dev_code；生产必须 false
    'expose_dev_code' => false,
);
```

> 验证码策略为代码内置常量：6 位数字、10 分钟有效、一次性使用、最多输错 5 次、同一邮箱 60 秒冷却；限流为发送验证码 20 次/小时/IP、6 次/小时/邮箱，注册 10 次/小时/IP，登录 30 次/10 分钟/IP，重置密码 15 次/小时/IP。这些不需要也不要写进 `config.php`。

3. **相对路径**相对 `zhuoshao/` 目录解析（如 `'data'`、`'private-data'`）；`/` 或 Windows 盘符开头视为绝对路径。`lib.php`、`backup.php`、`cleanup_test_accounts.php`、`verify_token_hashes.php` 都会自动读取同一个 `config.php`。
4. 若把 `data_dir` 改到新目录：先停写（或低峰期）把原 `zhuoshao/data/` 下 `zhuoshao.sqlite`（以及同目录的 `-wal` / `-shm` 文件，如有）迁到新目录，确保属主/权限正确，再切 `config.php`；`tts-cache/`、`ratelimit/` 可不迁（自动重建）；**`secret.key` 建议一并迁移**（否则旧验证码哈希无法再校验，但验证码本身 10 分钟过期，影响很小）。
5. 迁移后建议把 `data/` 目录仍用规则拒绝访问（纵深防御）。**`config.php` 与 `data/`、`secret.key` 一律不要提交到 Git**（仓库 `.gitignore` 已忽略）。

### 3.1 邮箱验证码的常见配置

| 场景 | 配置 |
|---|---|
| QQ 邮箱 SMTP | `mail_mode=smtp`，`smtp_host=smtp.qq.com`，`smtp_port=465`，`smtp_secure=ssl`，`smtp_user=你的QQ邮箱`，`smtp_pass=QQ邮箱设置→账号→POP3/SMTP服务里生成的授权码`，`mail_from` 与 `smtp_user` 相同 |
| 163 邮箱 SMTP | `smtp_host=smtp.163.com`，`465` / `ssl`，`smtp_pass=客户端授权密码` |
| 阿里云 / 腾讯云企业邮 / 其他 | 按服务商给的 SMTP 主机、端口、加密方式填写；587 端口通常用 `smtp_secure=tls`（STARTTLS） |
| Resend | `mail_mode=resend`，`resend_api_key=re_xxx`，`mail_from=no-reply@你的已验证域名`（发件人固定为 `mail_from_name <mail_from>`，已验证域名外的发件地址会被 Resend 拒绝） |
| 仅本地联调 | `mail_mode=log` + `expose_dev_code=true`：验证码写入 `data/mail.log`（不真正发信），并在 `send_code` 响应返回 `dev_code`。**上线前务必改回 smtp / resend 并把 `expose_dev_code` 设为 false** |
| 主机禁用 `mail()` 且无 SMTP 外连 | 改用 `resend`（走 HTTPS 443，通常不被封） |

> 真实外网发信未在本仓库测试环境中实测（无真实邮箱凭据）；上线后请用自己的邮箱分别在「注册 → 获取验证码」和「忘记密码 → 获取验证码」各试一次，确认能收到邮件、10 分钟内有效、60 秒内不能重发。

### 3.2 在线内容包（content/）

- 默认仓库自带空清单 `content/manifest.json`，客户端点「检查内容更新」会显示「暂时没有可用的新内容」之类的空态，不影响内置 60 道菜。
- 发布新内容：在任意机器上用 PHP CLI 运行 `php server/tools/build_content_pack.php --help` 查看参数，把打包好的 `packs/<id>/` 目录与更新后的 `manifest.json` 上传到服务器的 `zhuoshao/content/` 即可，**无需重新打包 APK**。
- 打包工具会为每个文件计算 SHA-256 并登记到清单，客户端只下载清单里的文件并逐个校验；`content.php` 也会校验 `pack` 与 `path` 防止目录穿越。
- `content/` 必须可被外网读取（manifest 与 packs 文件），但不要放任何敏感内容；完整说明见 `server/zhuoshao/content/README.md`。

### 3.3 在线语音（Edge 神经语音）

- 客户端请求：`GET /zhuoshao/api/tts.php?text=<≤500字>&lang=zh-CN&voice=xiaoxiao&pitch=0`（`voice` 可选 `xiaoxiao | xiaoyi | yunxi | yunyang`，`pitch` 为 -3..+3 的整数或 0；不带 `voice` 默认 `xiaoxiao`，不影响旧客户端）。
- 服务端先尝试 `edge_tts.php`（微软 Edge Read Aloud 神经语音，输出 24kHz 48kbps mp3，按标点切成 ≤420 字小段逐段取音后拼接）；任一段失败则整句回退 Google 翻译 TTS（切成 ≤95 字小段）；仍失败返回 502，客户端不播半句并自动切回离线语音从当前句续念。
- 缓存键为 `md5(语言|音色|音调|文本)`（缓存文件名因此随音色/音调不同而不同，默认音色为 `xiaoxiao`、默认音调 `0`，旧客户端请求仍命中各自缓存），默认 7 天过期、有效缓存超过约 300 条时清到约 220 条；限流 180 次 / 5 分钟 / IP。
- 若你的服务器无法访问 `speech.platform.bing.com:443`，在线语音会退化为 Google 音色（无音色/音调变化）；建议在自控服务器上放行该域名，或后续替换 `tts.php` 内的上游实现。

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

`zhuoshao/api/.htaccess`（仓库自带，2.4.0 更新）：

```apache
<IfModule mod_authz_core.c>
    <FilesMatch "^(lib|config|config\.sample|edge_tts|mailer)\.php$">
        Require all denied
    </FilesMatch>
</IfModule>
<IfModule !mod_authz_core.c>
    <FilesMatch "^(lib|config|config\.sample|edge_tts|mailer)\.php$">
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
location = /zhuoshao/api/tts_lib.php { deny all; return 403; }
location = /zhuoshao/api/edge_tts.php { deny all; return 403; }
location = /zhuoshao/api/mailer.php { deny all; return 403; }
location ~ ^/zhuoshao/api/config\.sample\.php$ { deny all; return 403; }
```

允许执行/访问的有：`api/auth.php`、`api/sync.php`、`api/tts.php`、`api/content.php`、`api/media.php`（PHP-FPM），`content/manifest.json`、`content/packs/...`、`privacy.html`、`version.json` 等静态文件。注意给 `content/manifest.json` 配 `Cache-Control: no-cache`（或短缓存），否则客户端可能读到旧清单。

## 5. 验证清单（部署后）

```bash
# 1) 探活（在线语音）
curl -s https://<域名>/zhuoshao/api/tts.php?probe=1          # {"ok":true,"service":"online-tts",...}

# 2) 数据目录必须 403/404（不能下载到 sqlite / secret.key）
curl -s -o /dev/null -w "%{http_code}\n" https://<域名>/zhuoshao/data/zhuoshao.sqlite   # 403/404
curl -s -o /dev/null -w "%{http_code}\n" https://<域名>/zhuoshao/data/secret.key        # 403/404

# 3) 内部文件不可直接访问
curl -s -o /dev/null -w "%{http_code}\n" https://<域名>/zhuoshao/api/config.php         # 403/404
curl -s -o /dev/null -w "%{http_code}\n" https://<域名>/zhuoshao/api/lib.php            # 403/404
curl -s -o /dev/null -w "%{http_code}\n" https://<域名>/zhuoshao/api/tts_lib.php        # 403/404
curl -s -o /dev/null -w "%{http_code}\n" https://<域名>/zhuoshao/api/edge_tts.php       # 403/404
curl -s -o /dev/null -w "%{http_code}\n" https://<域名>/zhuoshao/api/mailer.php         # 403/404

# 4) 在线语音（2.4.2 起由 config.php 的 tts_models 自行登记模型；未登记任何模型时 probe 返回 installed:false、合成返回 503）
curl -s -X POST https://<域名>/zhuoshao/api/tts.php -H "Content-Type: application/json" -d '{"action":"probe","probe":1}'
# 安装并登记模型后（示例 kokoro / zf_xiaobei），应返回 audio/mpeg 或 audio/wav 且体积 > 几 KB：
curl -s -D - -o /tmp/zs_tts.bin -X POST https://<域名>/zhuoshao/api/tts.php -H "Content-Type: application/json" -d '{"text":"盐少许","model":"kokoro","voice":"zf_xiaobei","lang":"zh-CN","pitch":0}' | head -20
file /tmp/zs_tts.bin
php tools/tts_models_check.php --test --model=kokoro --out=/tmp/zs_check.mp3   # 需把 tools 放在能读取 api/config.php 的位置

# 5) 在线内容包清单（空清单）
curl -s https://<域名>/zhuoshao/api/content.php?action=manifest

# 6) 注册验证码（需先在 config.php 配好真实邮件；测完用 cleanup 脚本清理测试账号）
curl -s -X POST https://<域名>/zhuoshao/api/auth.php -H "Content-Type: application/json" \
  -d '{"action":"send_code","email":"you@example.com","purpose":"register"}'

# 7) 令牌哈希核对（CLI，只读；不打印令牌）
php tools/verify_token_hashes.php            # 期望 PASS，non_hash=0
```

再用测试账号跑一遍：获取验证码 → 注册 → 登录 → 上传同步（含打卡）→ 拉取 → 退出 → 重登 → 忘记密码（验证码重置，旧令牌失效）→ 注销 → 同名重注册为空（可复用交接文档里的端到端脚本）。

## 6. 迁移到自控服务器（步骤提纲）

1. 新服务器装好 PHP 8 + 扩展（pdo_sqlite / curl / openssl / mbstring）+ Nginx 或 Apache + HTTPS 证书，并放行外连 outbound 443（`speech.platform.bing.com`、SMTP 或 `api.resend.com`）。
2. 把仓库 `server/zhuoshao/` 整包上传到新站点（建议保持 `/zhuoshao/` 路径，或自定义但保持 `api/` 子路径）；按第 3、4 节建 `config.php`（含邮件配置）与拒绝规则。
3. 用 `backup.php` 在旧主机生成一份最新 SQLite 备份，下载后上传到新主机的数据目录（如 `/var/lib/zhuoshao/data/zhuoshao.sqlite`），属主/权限设为 Web 用户可写；按第 5 节验证。
4. `privacy.html` 一并迁移，更新隐私政策内「服务器位置」表述（**最终措辞由项目方确认**）。
5. 客户端（只改 `android/java/com/zhuoshao/app/AppConfig.java`）：
   - `API_BASE = "https://<新域名>/zhuoshao/api/"`；
   - `VERSION_JSON_URL = "https://<新域名>/zhuoshao/version.json"`（若版本接口仍在原服务台则不改；`UpdateManager` 先查它，失败会回退 GitHub Releases）；
   - 若仓库地址不变，GitHub 兜底两个地址不用改。
   网页版改根目录 `index.html` 里的 `ZS_SERVER_CFG`（`apiBase` / `privacyUrl`）即可。
   改完重新打包 → 按发版五项信息发布。
6. 若新服务器同时承载 `version.json`：按交接文档中的 JSON 模板放置（`download_url` / `download_url_backup` / `sha256` / `size` / `version_code` / `force_update`）。
7. 旧主机保留一段时间只读（或 301 到新域名）供老版本客户端过渡；2.1.1 客户端通过发版更新 `AppConfig` 即可切换。
8. **2.4.0 上线（若旧线上仍是 2.3.0 服务端）**：
   - 上传新的 `api/auth.php`、`api/lib.php`、`api/sync.php`、`api/tts.php`、`api/config.sample.php`、`api/.htaccess`、`privacy.html`，新增 `api/edge_tts.php`、`api/mailer.php`、`api/content.php`、`content/`（含空清单 `manifest.json`、`packs/.gitkeep`、`README.md`）；
   - 在**线上** `api/config.php` 里补充 `mail_mode` / `mail_from` / `smtp_*` 或 `resend_*`，并确认 `expose_dev_code` 为 false（没有 config.php 就用 `config.sample.php` 复制一份）；
   - `data/` 目录保持可写；首次请求会自动创建 `email_codes` 表与 `secret.key`，无需手工迁移数据库；
   - 用第 5 节第 4、5、6 条分别在线上验证 Edge 语音、内容包清单、验证码发送；
   - 旧版 2.3.0 客户端仍可正常使用（新增参数都有默认值），无需强制升级；2.4.0 客户端才需要新接口（注册验证码、打卡同步、音色、内容包）。
9. **2.4.2 上线（在线语音改为真实调用服务器自选模型）**：
   - 上传/覆盖 `api/tts_lib.php`（新增）、`api/tts.php`（重写）、`api/config.sample.php`、`api/.htaccess`、`privacy.html`、`../tools/tts_models_check.php`；
   - 在线上 `api/config.php` 中新增 `tts_models` 数组（参考 `config.sample.php` 三类注释示例），至少启用一个真实模型；可选 `tts_default_model` / `tts_default_voice`；**未配置任何模型时客户端会明确显示空态，合成返回 503**；
   - 部署后运行 `php server/tools/tts_models_check.php` 与 `--test --model=<模型id> --out=/tmp/sample.mp3` 验证；再按第 5 节第 4 条 `curl` POST probe/合成验证；`GET ?probe=1` 若因站点路由仍 404 不影响新版客户端（App/网页均已改 POST），但建议一并修好；
   - 同步更新 `zhuoshao/version.json` 为 2.4.2（`version_code: 22`、`download_url`/`download_url_backup`、`sha256`、`size`）与 `privacy.html` 为 2.4.2。