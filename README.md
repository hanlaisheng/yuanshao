# 掌勺 · 家常菜谱（默认离线，联网可选）

> 把菜谱、步骤图、计时器和**离线语音**一起装进手机：不联网也能看、能听、能计时，连系统语音包都不用装。**乐意用离线就离线，乐意用联网就联网，乐意注册登录就用账号云同步——全部由你选。**

- 版本：**2.1.1**（2.0 起内置 Matcha-TTS 中文语音引擎；2.0.2 补全 231 步图解、三语言与新版设置页；2.1.0 新增可切换的在线联网语音、可选账号注册登录与云同步、检查更新；**2.1.1 新增注销账号并删除云端数据、隐私政策、登录令牌哈希存库、双通道检查更新、在线语音失败不播半句与 7 天缓存**）
- 内置 51 道家常菜，231 个步骤**每一步都有步骤图**（`assets/` 共 282 张 jpg：51 张封面 + 231 张步骤图）
- 同时提供两种形态：**安卓 App**（`android/`）和**网页版 / PWA**（根目录的 `index.html`）
- 开源但**非商业免费使用，任何商业用途须事先取得作者书面授权**（详见 [`LICENSE`](./LICENSE) 与下文「许可与商用授权」）
- 配套服务端源码在 [`server/`](./server)（PHP + SQLite，可选部署，不部署也不影响离线功能）

## 功能

| 模块 | 说明 |
|---|---|
| 菜谱 | 51 道内置菜谱，按分类/关键词查找；支持导入自己的菜谱，导出/导入 JSON 备份 |
| 步骤 | 一步一屏，每步配图；长文本自动排版，不横向溢出 |
| 做菜模式 | 全屏大字 + 屏幕常亮；翻到哪一步念到哪一步；步骤倒计时到点响铃 + 震动 |
| 计时 | 多个计时器并行；App 里交给系统闹钟排程，切后台/锁屏也准点响 |
| 食材图谱 | 看这道菜和别的菜共用哪些食材 |
| 语音朗读（可选两种方式） | **离线内置**（默认）：Matcha-TTS + Vocos 约 125MB 模型，纯本地推理、不联网；**在线联网**：经掌勺服务器获取更自然清晰的女声 mp3 并缓存到手机，首次约 1 秒、之后几乎秒出；没网或连不上**自动切回离线**并从当前句接着念 |
| 多语言 | 简体中文 / 繁體中文 / English 随时切换，单选即生效并记住；切回中文时所有界面文字完整还原（2.1.0 修复了英文切回中文后个别静态文字残留英文的问题） |
| 外观与适老 | 跟随系统 / 浅色 / 深色三档主题；三档字号、高对比度、语速三档（慢 / 正常 / 快）、试试听 |
| 设置页 | 六大分组：语言与显示、语音朗读（含「朗读方式：离线内置 / 在线联网」）、做菜与提醒、账号与云同步（可选）、数据与存储、关于与更新日志 |
| 账号与云同步（可选） | 不注册不登录也完全能用。乐意注册的可用用户名 / 邮箱 + 密码注册登录；登录后在设置页手动「上传本机到云端 / 从云端恢复」，同步收藏、采购清单、自建菜谱、设置与做菜进度；可随时退出登录；**2.1.1 起可在 App 内「注销账号并删除云端数据」（两次确认 + 密码校验，云端数据永久删除，本机数据保留）** |
| 检查更新（可选） | 关于页点「检查更新」才联网：**2.1.1 起先查官方版本接口 `api.hls.gt.tc/zhuoshao/version.json`，连不上再兜底查 GitHub Releases**；支持 `force_update` 强制更新（不可取消，仍可去下载页）；下载支持主/备两条地址并校验 SHA-256，通过后调起系统安装器；平时完全不联网 |
| 隐私与安全 | 2.1.1：新增 [`PRIVACY.md`](./PRIVACY.md) 与在线版 <https://hls.gt.tc/zhuoshao/privacy.html>（App 关于页有「隐私政策」按钮）；登录令牌在服务器上只存 SHA-256 哈希（旧登录会失效，重新登录即可）；密码长度按字符计 6–64 位；同步接口逐字段类型校验 |
| 默认离线 | 菜谱、图片、离线语音全部打包在 App 内；只有你主动选择在线语音、登录账号或点检查更新时才会联网 |

## 2.1.1 新增与修复（按《掌勺改进综述》P0 + P1 落地）

**P0（发版前必做）**

1. **注销账号并删除云端数据**：设置 → 账号与云同步 → 已登录时点红色「注销账号并删除云端数据」→ 第一次确认说明 → 输入登录密码二次确认。服务端 `auth.php?action=delete` 校验 Bearer 令牌 + 密码（`password_verify`，10 次 / 10 分钟限流）后，在同一事务内删除该账号的 `users` 行、全部 `tokens`、`sync` 快照，并清理该账号相关限流文件；成功后 App 清空本机登录态并提示「账号已注销，云端数据已删除」，本机收藏 / 清单 / 自建菜谱 / 设置 / 进度保留。
2. **隐私政策**：仓库根目录 [`PRIVACY.md`](./PRIVACY.md)（完整条款）与 [`privacy.html`](./privacy.html)（已发布到 <https://hls.gt.tc/zhuoshao/privacy.html>）；App「关于掌勺」新增「隐私政策」按钮。写明收集什么、存在哪里、保留多久（令牌 30 天；同步快照至覆盖或删号；语音缓存 7 天、上限约 300 清到约 220；限流文件仅窗口期）、共享方（Google 翻译 TTS、GitHub、托管商）与删除方式。
3. **登录令牌改为哈希存库**：`lib.php` 新增 `zs_token_key($tok)=hash('sha256',$tok)`，发令牌与校验令牌都用哈希；旧明文令牌自然失效，重新登录即可（更新说明已写明）。运维可用 `server/tools/verify_token_hashes.php` 只读核对数据库内令牌是否全部为 64 位哈希（PASS/FAIL，不打印令牌）。
4. **备份脚本与恢复文档**：`server/backup/backup.php`（仅 CLI，`VACUUM INTO` 一致性备份 + `integrity_check`，轮转保留默认 30 份，拒绝写进 `data/`）；`server/backup/RESTORE.md`（备份、cron 定时示例、恢复演练、真实恢复步骤、敏感提示）。
5. **清理线上测试残留**：`server/tools/cleanup_test_accounts.php`（仅 CLI，默认 dry-run，`--apply` 才删除 `zs_test_*` 账号及其 tokens / sync，事务执行；提示先跑 `backup.php`）与等价 SQL `cleanup_test_accounts.sql`。**由运维执行，豆不改线上运维。**

**P1（同版落地）**

6. **检查更新双通道**：`UpdateManager.java` 先查 `https://api.hls.gt.tc/zhuoshao/version.json`（`latest_version / version_code / download_url / download_url_backup / sha256 / size / notes / force_update`），失败回退 GitHub Releases API；优先用 `version_code` 比较；`force_update=true` 时标题「重要更新」、不可取消（无「以后再说」、返回键/点外部不关闭），仍保留「去下载页」；下载先主地址失败自动换备用地址，进度百分比，下载后校验 SHA-256（支持 `sha256:` 前缀或裸 64 位 hex）或大小，通过才调起安装器。
7. **在线语音**：`tts.php` 任意一段上游失败直接返回 502，不再返回前半段残缺音频（前端收到失败自动切回离线并从当前句续播）；缓存加 7 天 TTL，写入后 1/10 概率清理过期文件，存活超过 300 条时按修改时间清理到约 220 条。
8. **同步接口加固**：`sync.php` GET 增加限流 120 次 / 5 分钟 / 账号；POST 逐字段类型与大小校验（收藏 ≤2000 个字符串各 ≤80 字节；采购清单 ≤1000 项；自建菜谱 ≤500 道、每道 JSON ≤60KB；设置必须是对象 ≤80 键且值为标量 ≤200 字符；进度 ≤500 项、JSON ≤80KB；错误返回 400 具体原因并保持 rev 不变）；总大小 ≤300KB、剔除 cloud 字段、rev+1 覆盖不变。
9. **注册密码长度按字符计**：服务端改用 `mb_strlen`（6–64 位，错误文案「密码长度需为 6–64 位（按字符计）。」）；前端 `maxlength=128` 并按 `Array.from(pw).length` 校验，支持中文等多字节密码。
10. **中文文案与英文 / 繁体**：2.1.1 新增所有界面与弹窗均已补英文词条并重建繁体数据（繁体将「注销」译为「註銷」而非「登出」）；`sw.js` 缓存版本升到 `zhuoshao-v8`。
11. **可移植性（为迁移做准备，本版不迁移）**：服务端新增可选 `api/config.php`（`config.sample.php` 示例），把 `data_dir` 与 `tts_ttl` / `tts_cache_max` 从代码中分离；`deploy/DEPLOY.md` 写清 PHP 扩展依赖（pdo_sqlite / curl / openssl / mbstring / json）、Apache（`data/.htaccess` + `api/.htaccess`）与 Nginx（`deploy/nginx-zhuoshao.conf.example`）两套拒绝外网规则、验证清单与迁移步骤；客户端地址收敛到 `AppConfig.java`（`API_BASE`、`VERSION_JSON_URL`）与网页版 `ZS_SERVER_CFG`；新增 `server/tools/verify_token_hashes.php` 供运维只读核对令牌哈希。

> 详细交接（含 P2 评估、实测记录、验收清单）以《掌勺-2.1.1-给灵月的交接信息》单独交付，不放入仓库。

## 2.1.0 新增：三种「可选联网」能力

所有联网功能默认关闭 / 不触发，不选就 100% 照旧离线使用。

1. **朗读方式切换**：「我的 → 设置 → 语音朗读 → 朗读方式：离线内置 / 在线联网」
   - 离线内置：与原 2.0 完全一致（整句合成、不截断）。
   - 在线联网：App 调 `GET https://hls.gt.tc/zhuoshao/api/tts.php?lang=&text=` 拿 mp3（服务端按标点切句、缓存），手机端缓存到 `cacheDir/tts_online/`，MediaPlayer 按语速播放；念当前句时预取下一句。
   - 降级：超时 / 无网 / 服务异常时提示「在线语音连不上…已自动切回离线语音」，把设置改回离线并从当前句继续念。
   - 网页版没有原生桥时用 `<audio>` 播放同一接口（可能受浏览器跨站限制，App 内最稳）。
2. **账号与云同步（可选）**：设置页「账号与云同步（可选）」
   - 注册：用户名 2–20 字（中英文、数字、下划线、点、横线），密码 6–64 位，邮箱选填且唯一。
   - 登录态保存在本机（30 天有效），过期自动视为未登录。
   - 「上传本机到云端」把收藏、采购清单、自建菜谱、设置（剔除登录令牌等敏感字段）、做菜进度覆盖保存到服务器；「从云端恢复」二次确认后用云端数据覆盖本机（保留本机登录态）。
   - 全部手动触发，不会在后台偷偷同步。
3. **检查更新（可选）**：关于页「检查更新」→ 读取 GitHub Releases 最新版（`hanlaisheng/zhuoshao`），有新版下载 APK 到应用缓存、校验 SHA-256 后通过 `ApkProvider` 调起系统安装器（需用户授权「安装未知应用」）。网页版只提示刷新页面。

### 权限与隐私（2.1.1 更新）

| 权限 | 用途 | 不授权 / 不用时的影响 |
|---|---|---|
| `INTERNET` | 仅用于：① 你切到「在线联网语音」时下载朗读音频；② 你注册/登录并点上传/恢复/注销账号时联网；③ 你点「检查更新」 | 不主动联网；不选这些功能时与离线版无差别 |
| `REQUEST_INSTALL_PACKAGES` | 仅「检查更新」下载新版 APK 后调起系统安装界面 | 不影响任何其他功能 |
| 通知 / 精确闹钟 / 忽略电池优化 / 震动 | 2.0.2 已有：计时到点响铃震动 | 见设置页「做菜与提醒 → 权限」 |

- **完整隐私政策见 [`PRIVACY.md`](./PRIVACY.md)（在线版 <https://hls.gt.tc/zhuoshao/privacy.html>，App 关于页有入口）。**
- 默认**不上传**任何数据；在线语音只把**正在朗读的那句步骤文本**发给服务器换取音频（服务器转发给 Google 翻译 TTS 接口并缓存 mp3，不记录账号关联）；只有你主动注册登录并点上传，才会把收藏 / 清单 / 自建菜谱 / 设置 / 进度存到服务器。
- 服务器地址统一配置（2.1.1 收敛）：客户端只需改 `android/java/com/zhuoshao/app/AppConfig.java` 里的 `API_BASE`（在线语音 / 账号 / 同步 / 注销共用）与 `VERSION_JSON_URL`（检查更新官方版本接口，单个配置项）；网页版改根目录 `index.html` 的 `ZS_SERVER_CFG`（`apiBase` / `privacyUrl`）。Java 其他文件与 `UpdateManager` 不再写死业务地址。
- 密码用 PHP `password_hash`（bcrypt）加盐存储，不存明文；登录令牌为 256 位随机数、有效期 30 天，**服务器只保存令牌的 SHA-256 哈希**（2.1.1 起），退出登录删除当前令牌哈希，注销账号删除全部令牌、同步快照与账号行。
- 服务器端数据：SQLite（`server/zhuoshao/data/zhuoshao.sqlite`，目录用 `.htaccess` 禁止外网访问）+ 语音缓存 `data/tts-cache/`（7 天 TTL，上限约 300 清到约 220）+ 限流计数 `data/ratelimit/`（只存 `md5(键)`、时间戳与次数）。备份与恢复见 `server/backup/RESTORE.md`。

## 多语言说明（2.0.2）

- **简体中文**：原文。
- **繁體中文**：**全量转换**——菜名、简介、食材、步骤、贴士、界面菜单全部转为繁体（用 OpenCC 在构建时生成，常用台湾用语如「介面」「資料與儲存」「帳號」）。
- **English**：界面菜单、设置页、按钮、提示气泡、分类、51 道菜的英文名与简介均为英文，并支持用英文名搜索；**食材名与步骤正文暂保留中文**（离线语音模型只有中文，在线语音也读中文原文；保留可避免「界面英文、朗读中文」的割裂）。此限制已写在设置页语言说明与更新日志里。
- 切换方式：「我的 → 设置 → 语言与显示 → 界面语言」，点选即时生效并持久保存。**2.1.0 修复**：此前从 English 切回简体 / 繁體时，部分静态节点（对话框按钮、大图提示等）会残留英文，现已记住每个文本节点的原始中文、每次切换从原文重新翻译，简中 → 繁中 → English → 简中任意来回都正确。

## 图解补全（2.0.2）

- 审计发现 231 个步骤中仅 99 步有图。本轮把仓库里已存在但未引用的 85 张步骤图（20 道菜）接入数据，又为剩余 14 道菜的 47 个缺图步骤新画了写实风格步骤照。
- 结果：**231 / 231 步全部有图**，`assets/` 共 282 张图片，统一压缩为 960 宽渐进式 JPEG（quality 84），并同步进安卓 `assets`。

## 语音引擎（2.0 重做离线引擎 + 2.1.0 可选在线引擎）

离线引擎（默认）——1.9 的 Piper 小模型 + 82 段预录 mp3 + 系统 TTS 已全部删除，换成：

- **模型**：Matcha-TTS 中文（`model-steps-3.onnx`，72MB）+ Vocos 22kHz 声码器（51MB），sherpa-onnx 在手机上 CPU 推理
- **断句**：只在标点处断；第一段在第一个逗号（≥8 字）就断开抢先出声，之后逗号攒够 12 字再断；每段 ≤46 字并强制补句末标点，不吞尾字
- **不裁静音**：只做 1.2 倍增量和段首尾 3ms 淡入淡出，保留字头气声（"听不清"的主因）
- **流式播放**：AudioTrack 边算边播；非阻塞写入 + 卡死检测，停止/打断下一轮立刻生效
- **单线程合成队列**：朗读分段与下一步预取排同一条队（native 引擎不可并发），停止时取消未开始的分段
- **预取**：念当前步时顺手把下一步合成好，翻页首音 ~14ms（命中缓存）
- **厨房词表**：在 6.6 万条基础词表上补了 1736 条菜谱词（焯水、爆香、蛤蜊…），多音字更准

在线引擎（2.1.0 可选 / 2.1.1 加固，默认关闭）——`https://hls.gt.tc/zhuoshao/api/tts.php`（源码 `server/zhuoshao/api/tts.php`）：

- 按标点把长句切成 ≤95 字的小段，逐段调用 Google 翻译 TTS 接口取 mp3（失败自动换备用端点），按 `md5(文本)` 缓存到服务器 `data/tts-cache/`，重复朗读同一句秒出。
- **2.1.1**：任意一段上游失败直接返回 HTTP 502，不再返回前半段残缺音频；缓存 7 天 TTL，写入后 1/10 概率清理过期文件，有效缓存超过约 300 条时按修改时间从最旧清到约 220 条。
- 手机端 `OnlineTtsPlayer` 用原生 HTTP 下载（自动处理站点反爬校验 Cookie），缓存到 `cacheDir/tts_online/`，主线程 MediaPlayer 播放并按语速调节；播完回调前端自动念下一句，同时预取下一句。
- 失败（超时 9 秒 / 连不上 / 返回异常，含 502）回调前端：自动把朗读方式改回「离线内置」、提示原因并**从当前这句**用离线引擎接着念，不会卡住也不会半句截断。

详细调研、根因和实测见 [`语音引擎说明.md`](./语音引擎说明.md)，压测结果见 [`压力测试报告.md`](./压力测试报告.md)。

## 服务端部署（可选，供自建）

`server/zhuoshao/` 是线上 `https://hls.gt.tc/zhuoshao/` 的完整源码，放到任意支持 PHP 8+ 的虚拟主机即可：

```
server/zhuoshao/
  api/lib.php    公共库：CORS、JSON、SQLite 连接（自动建表 users/tokens/sync）、Bearer 解析、令牌 SHA-256 哈希（zs_token_key）、IP 限流；可选读取同目录 config.php（data_dir / tts_ttl / tts_cache_max）
  api/auth.php   注册 / 登录 / 退出 / 当前用户 / 注销账号并删除云端数据（password_hash 30 天令牌；注销需 Bearer + 密码二次校验，事务删 users/tokens/sync 并清限流文件）
  api/sync.php   GET 拉取（120 次/5 分钟/账号）/ POST 覆盖保存（逐字段类型与大小校验：fav/shop/custom/settings/prog，剔除 settings 中的 cloudToken 等、总 ≤300KB、rev+1）
  api/tts.php    GET/POST 在线语音：?probe=1 探活；?text=&lang= 返回 audio/mpeg；180 次/5 分钟/IP；任一段失败 502；缓存默认 7 天 TTL、上限约 300（可由 config.php 调整）
  api/config.sample.php  部署配置示例（复制为 config.php 可把 data_dir 指向 Web 根外私有目录；不提交 config.php 也能用默认值）
  api/.htaccess  拒绝外网直接访问 lib.php / config*.php
  data/.htaccess 拒绝外网访问 data 目录（SQLite、语音缓存与限流计数）
  privacy.html   在线版隐私政策（与仓库根目录 PRIVACY.md 内容一致，可放到同目录对外访问）
  deploy/DEPLOY.md               部署与迁移指南（环境依赖、Apache / Nginx 两套规则、验证清单、迁移步骤）
  deploy/nginx-zhuoshao.conf.example  Nginx 规则示例
server/backup/
  backup.php     仅 CLI：SQLite VACUUM INTO 一致性备份 + integrity_check + 轮转保留（默认 30 份，可 --db/--out/--keep 或 ZS_BACKUP_DIR；自动读取 api/config.php 的 data_dir）
  RESTORE.md     备份 / cron 定时示例 / 恢复演练 / 真实恢复步骤 / 敏感注意
server/tools/
  cleanup_test_accounts.php  仅 CLI：清理 zs_test_* 测试账号（默认 dry-run，--apply 才删除，事务执行；先跑 backup.php）
  cleanup_test_accounts.sql  等价纯 SQL 与复核查询
  verify_token_hashes.php    仅 CLI：只读核对 tokens 表是否全部为 64 位 SHA-256 哈希（PASS/FAIL，不打印令牌），供 P0 验收
```

- 要求：PHP 7.4+ / 8.x，扩展 **pdo_sqlite、curl、openssl、mbstring、json**；数据目录可写（建议 `0750`），首次访问会自动创建 `sqlite`、`tts-cache/`、`ratelimit/`。
- **配置与数据目录分离**：复制 `api/config.sample.php` 为 `api/config.php` 即可把 `data_dir` 指到 Web 根外的私有目录（迁移服务器时推荐）；改数据目录前先把原 `zhuoshao/data/zhuoshao.sqlite` 及 `-wal/-shm` 迁过去；`backup.php` / `cleanup_test_accounts.php` / `verify_token_hashes.php` 会自动读取同一份 `config.php`。
- **data 目录拒绝外网的 Apache 与 Nginx 两套规则**：
  - Apache：`data/.htaccess` 与 `api/.htaccess` 已随仓库提供（`Require all denied` / `FilesMatch`），主机允许 `.htaccess` 即生效；不允许时把规则写进 VirtualHost。
  - Nginx：使用 `deploy/nginx-zhuoshao.conf.example`（对 `/zhuoshao/data/`、`/zhuoshao/backup/`、`/zhuoshao/tools/`、`/zhuoshao/api/config.php`、`/zhuoshao/api/lib.php` 返回 403）。
- 隐私政策网页：把根目录 `privacy.html` 上传到 `zhuoshao/privacy.html` 即可（线上已发布 <https://hls.gt.tc/zhuoshao/privacy.html>）。
- 换服务器 / 迁移到自控主机：完整步骤见 [`server/zhuoshao/deploy/DEPLOY.md`](./server/zhuoshao/deploy/DEPLOY.md)——客户端只改 `AppConfig.java` 一处配置（`API_BASE`、必要时 `VERSION_JSON_URL`），网页版只改 `ZS_SERVER_CFG`；不想用在线功能可以完全忽略本目录。

## 目录结构

```
index.html                 网页版（单文件：样式、逻辑、51 道内置菜谱数据都在里面）
LICENSE                    掌勺开源许可 1.0（中英双语：非商业免费，商用须作者书面授权）
PRIVACY.md                 隐私政策（中文正式版；在线版 https://hls.gt.tc/zhuoshao/privacy.html）
privacy.html               隐私政策网页（自包含样式，可静态托管）
sw.js / manifest.webmanifest / icon-*.png   PWA 离线缓存与图标
assets/                    菜谱图片（网页版用，282 张图片 + brand.png）
assets/i18n/               多语言数据：en-data.js（英文菜名/简介/标签）、en-ui.js（英文界面词条）、hant-data.js（繁体全量菜谱与界面词表，由脚本生成）
语音引擎说明.md             TTS 选型、旧版问题根因、改动与维护
压力测试报告.md            渲染 / 大数据量 / 语音队列 / 打断风暴等压测记录
时长与热量校核表.md        菜谱时长与热量核对
android/                   安卓工程（不依赖 Gradle）
  AndroidManifest.xml      minSdk 21 / targetSdk 34；2.1.1：versionCode 17 / versionName 2.1.1；声明 INTERNET、REQUEST_INSTALL_PACKAGES（仅用户主动选用在线功能时才会联网）
  build.ps1                一键构建脚本：aapt2 → javac → d8 → 写 assets/jniLibs → zipalign → 签名
  java/com/zhuoshao/app/
    MainActivity.java      WebView + 原生桥（存文件、外链、剪贴板、常亮、做菜模式、闹钟、语音、在线语音桥 ZhuoOnline、云账号桥 ZhuoCloud、检查更新）
    OfflineTtsEngine.java  内置离线语音引擎（sherpa-onnx，流式播放）
    OnlineApi.java         在线接口客户端（HttpURLConnection，自动求解站点 JS 反爬挑战 Cookie，超时 9s/25s）
    OnlineTtsPlayer.java   在线语音播放器（下载缓存 mp3 + MediaPlayer 调速 + 播完/失败回调前端）
    CloudBridge.java       账号与云同步桥（注册/登录/退出/拉取/上传/注销 deleteAccount，全部返回 JSON 字符串）
    AppConfig.java         2.1.1：服务端地址统一配置（API_BASE / VERSION_JSON_URL / GitHub 兜底与发布页）；迁移只改这里
    UpdateManager.java     检查更新（2.1.1：先官方 version.json、GitHub 兜底；比较 version_code；force_update 不可取消；主备地址下载 + SHA-256/大小校验）
    ApkProvider.java       FileProvider 供系统安装器读取下载好的 APK
  assets/
    index.html / sw.js   与根目录同步的前端
    assets/                菜谱图片与 i18n 数据（App 内置）
    tts2/                  语音模型：model-steps-3.onnx、vocos-22khz-univ.onnx、词表、FST
  jniLibs/                 sherpa-onnx / onnxruntime 的 .so（arm64-v8a、armeabi-v7a、x86_64）
  res/                     图标、主题、字符串
  tts-tools/               厨房词表构建脚本（pinyin-pro + segmentit）与基础词表
server/zhuoshao/           可选服务端（PHP + SQLite）：在线语音代理与缓存、账号注册登录/注销、云同步、隐私政策网页、deploy/ 部署迁移文档
server/backup/             数据库备份脚本与恢复文档（backup.php、RESTORE.md）
server/tools/              测试账号残留清理与令牌哈希核对脚本（cleanup_test_accounts.php / .sql、verify_token_hashes.php）
```

## 下载安装包

到 [Releases](https://github.com/hanlaisheng/zhuoshao/releases) 页面下载最新的 `zhuoshao-2.1.1.apk`（约 160MB，arm64-v8a + armeabi-v7a，安卓 5.0 及以上；2.1.0、2.0.2 等旧版也保留在同一页面）。

- 2.1.1 安装包：`zhuoshao-2.1.1.apk`，字节数 `167,903,551`，SHA-256 `2D4FA8CA6ABE3549915D023386DB7015A933C67E0EA752BE79F197F95140A7D9`（`versionCode 17` / `versionName 2.1.1`）。
- 直接下载：<https://github.com/hanlaisheng/zhuoshao/releases/download/v2.1.1/zhuoshao-2.1.1.apk>（备用：<https://api.hls.gt.tc/zhuoshao/zhuoshao-2.1.1.apk>）。

## 构建安卓 App

需要：Windows + PowerShell 7、Android SDK（build-tools 34、platforms/android-34）、JDK 17。

```powershell
cd android
.\build.ps1 -Sdk "D:\Android\Sdk" `
            -JavaHome "C:\path\to\jdk-17" `
            -OutName "掌勺-2.1.1.apk" `
            -Abis "arm64-v8a,armeabi-v7a"
```

- 输出在 `android/` 的上一级目录；`-Abis` 默认 `arm64-v8a,armeabi-v7a`（真机）；只给模拟器测速可传 `x86_64`。
- 首次构建若没有 `android/keystore/zhuoshao.jks`，脚本会自动生成一个测试签名；正式发布请换成你自己的 keystore（`android/keystore/` 已在 `.gitignore` 中）。
- 仓库不带 APK（成品约 160MB，超过 GitHub 单文件 100MB 限制），请按上面步骤自行构建，或从 Releases 下载。
- 改动 `index.html` / `assets/i18n/*` 后记得同步到 `android/assets/`：`index.html`、`sw.js` → `android/assets/`；`assets/i18n/*` → `android/assets/assets/i18n/`。

## 网页版

直接用浏览器打开 `index.html` 即可（离线朗读走浏览器自带的 `speechSynthesis`；设置里切到「在线联网」时会尝试用 `<audio>` 播放在线语音接口，浏览器可能受跨站限制，App 内最稳；账号云同步与检查更新只在 App 内可用，网页版会给出说明）。
部署到任意静态托管（如 GitHub Pages）后，首次打开会被 Service Worker（2.1.1 缓存名 `zhuoshao-v8`）缓存，之后断网也能用。

## 修改读音 / 换模型

- 改 `index.html` 文案后运行 `node android/tts-tools/build_lexicon.js` 重新生成 `android/assets/tts2/lexicon.txt`，再打包。
- 手工加词：往 `android/assets/tts2/lexicon.txt` 追加 `词 chao1 shui3`（拼音带声调数字，ü 写 v，轻声不带数字）。
- 换模型：替换 `android/assets/tts2/` 下的文件，并改 `OfflineTtsEngine.build()` 的配置。

## 第三方组件

- [sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx)（Apache-2.0）：端侧语音推理框架，`android/java/com/k2fsa/sherpa/onnx/` 为其 Java 绑定，`android/jniLibs/` 为其预编译库
- Matcha-TTS 中文模型与 Vocos 22kHz 声码器（来自 sherpa-onnx 模型库，遵循其各自开源许可）
- 词表构建用到 [pinyin-pro](https://github.com/zh-lx/pinyin-pro)（MIT）与 segmentit（MIT）
- 繁体数据用 [OpenCC](https://github.com/BYVoid/OpenCC)（Apache-2.0）的 JS 版 `opencc-js`（MIT）在构建时生成
- 步骤图中的 47 张新图为本项目用 AI 生成后人工筛选；菜谱文字、步骤图、代码均适用下方「许可与商用授权」
- 在线语音（2.1.0 可选，2.1.1 加固）：服务端 `server/zhuoshao/api/tts.php` 调用 Google 翻译 TTS 公开接口获取音频（非官方接口，若不可用可自行替换 `tts.php` 内的取音源实现）；Android 端 `org.json` 为系统自带，无额外第三方库
- 检查更新兜底接口使用 GitHub REST API（`api.github.com/repos/hanlaisheng/zhuoshao/releases/latest`）与 Release 下载，遵循 GitHub 服务条款

## 许可与商用授权

本项目**源码公开、非商业免费，但商用必须先征得作者书面同意**。完整条款见 [`LICENSE`](./LICENSE)（中文为准，附英文参考）。

| 用途 | 是否允许 |
|---|---|
| 个人学习、自用、家庭使用、修改源码 | 免费，直接可用 |
| 教学、公益、评测、技术分享等非商业分发 / 二次创作 | 免费，但须**保留署名**（LICENSE、版权声明、项目地址）并注明修改；衍生作品沿用同一许可 |
| 上架应用商店、收费下载、会员订阅、内购、广告变现、带货引流 | **须作者书面授权** |
| 企业内部分发、随硬件/套餐捆绑、预装、外包交付、商业定制、付费培训、付费托管或技术支持 | **须作者书面授权** |
| 把代码 / 菜谱文字 / 步骤图 / 语音资源用于商业产品 | **须作者书面授权** |

- 联系方式：通过 [GitHub 仓库](https://github.com/hanlaisheng/zhuoshao/issues) 联系作者 `hanlaisheng`，说明用途、范围与主体信息，拿到书面授权后再使用。
- App 与网页版内「我的 → 设置 → 关于掌勺 → 开源与商用授权」也同步写明了这一点，并附「项目主页」「许可协议」两个入口。
- 免责声明：菜谱中的食材、份量、时间与热量仅供参考，不构成健康或医疗建议；按「现状」提供，使用风险自担。

## 数据与隐私

- **默认离线**：不注册、不登录、不切在线语音、不点检查更新时，App 不发起任何网络请求，所有数据（收藏、采购清单、自定义菜谱、设置、进度）只存在本机；菜谱、图片、离线语音模型全部在安装包内。
- **可选联网**：在线语音只把当前朗读的那句文本发给掌勺服务器换取 mp3；账号密码加盐哈希后存服务器，**登录令牌只存 SHA-256 哈希**；云同步数据存服务器 SQLite（整份覆盖、不保留历史版本）。服务器源码公开在 `server/`，可自建。
- **删除数据**：App 设置 → 账号与云同步 →「注销账号并删除云端数据」（两次确认 + 密码）会永久删除云端账号、全部登录令牌与同步快照，本机数据保留；「退出登录」只清本机令牌与当前会话，不删云端快照。忘记密码可通过 GitHub Issues 联系作者协助。
- 换手机前可在「我的 → 设置 → 数据与存储」导出 JSON 备份；注册并登录后也可用「上传本机到云端 / 从云端恢复」在设备间迁移。
- 完整条款见 [`PRIVACY.md`](./PRIVACY.md)。