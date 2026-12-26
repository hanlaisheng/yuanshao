# 源勺（Yuanshao）· 家常菜谱（默认离线，联网可选）

<p align="center">
  <a href="https://hanlaisheng.github.io/yuanshao/"><img src="docs/assets/og-cover.png" alt="源勺 Yuanshao：把家常菜谱、步骤图、计时器和离线语音一起装进手机，60 道家常菜一步一图一语音" width="100%"></a>
</p>

<p align="center">
  <a href="https://hanlaisheng.github.io/yuanshao/"><b>🌐 项目主页</b></a>　·　
  <a href="https://github.com/hanlaisheng/yuanshao/releases/latest"><b>⬇️ 下载 Android 安装包（v2.7.0）</b></a>　·　
  <a href="https://github.com/hanlaisheng/yuanshao/releases"><b>全部版本</b></a>　·　
  <a href="#常见问题"><b>常见问题</b></a>
</p>

> **源勺（Yuanshao）**：免费开源、离线优先的中文家常菜谱 App。60 道家常菜、271 个步骤一步一图一语音，含蒸米饭、煮面条、熬粥与早午晚饭指南；内置离线语音，在线语音由服务器主人自选安装模型（客户端真实读取模型目录与音色），支持成果打卡、三语言和在线内容包。
>
> 把菜谱、步骤图、计时器和**离线语音**一起装进手机：不联网也能看、能听、能计时，连系统语音包都不用装。**乐意用离线就离线，乐意用联网就联网，乐意注册登录就用账号云同步——全部由你选。**

- 版本：**2.7.0**（**2.7.0 体验修复 + 短视频打卡**：右上角字号按钮直接显示当前档位「标准 / 大字 / 超大字」；做菜时不再占用音量键，音量键归还系统正常调音量；做完菜可勾选「做完顺便去打卡」，喜欢打卡的默认勾选，取消后只完成、不跳转；成果打卡支持拍照、录像（3 / 5 / 8 / 10 秒可选）与相册选照片/视频，照片兼容常见格式与高像素原图并自动按需采样、纠正方向、压成 1920px JPEG，不再因像素过高失败；登录后照片/短视频可在后台同步到云端媒体库，换手机也能看；成果页全面改版为暖色问候、连续下厨天数、称号成长、下厨足迹时间线和可分享的成果卡片；包名、签名、线上接口路径不变，可直接覆盖升级**；2.6.0 全面瘦身 + 重做成果打卡……；2.5.0 品牌更名为「源勺」……；其余历史见文末各版本说明）
- 内置 60 道家常菜（含新手入门 5 道、厨神进阶 4 道）、271 个步骤**每一步都有步骤图**；另有 3 篇早/午/晚饭搭配指南（`assets/` 共 331 张 WebP：60 张封面 + 271 张步骤图，2.6.0 起由 JPG 转为 WebP）
- 同时提供两种形态：**安卓 App**（`android/`）和**网页版 / PWA**（根目录的 `index.html`）
- 开源但**非商业免费使用，任何商业用途须事先取得项目方书面同意**（详见 [`LICENSE`](./LICENSE) 与下文「许可与商用授权」）
- 配套服务端源码在 [`server/`](./server)（PHP + SQLite，可选部署，不部署也不影响离线功能）

## 界面预览

| 首页 | 设置 · 朗读与语音 | 源勺成果打卡 |
|---|---|---|
| ![源勺首页：新手入门与厨神进阶栏目、今日推荐](docs/assets/screen-home.jpg) | ![源勺设置页：在线语音读取服务器已安装模型与音色、音调可调](docs/assets/screen-voice.jpg) | ![源勺成果打卡：自动日期时间、备注感悟与打卡记录](docs/assets/screen-journal.jpg) |

> 图片来自源勺 2.7.0 界面截图（成果打卡为新版暖色页面）。更多介绍、菜谱与下载见项目主页：<https://hanlaisheng.github.io/yuanshao/>

## 功能

| 模块 | 说明 |
|---|---|
| 菜谱 | 60 道内置菜谱，分「新手入门 / 厨神进阶」两大栏目与原有分类；支持按分类/关键词查找；支持导入自己的菜谱，导出/导入 JSON 备份 |
| 新手入门 | 零基础先练基本功：蒸大米饭、煮面条、白粥、小米粥、南瓜粥（各配封面与逐步图解），再加「早饭怎么吃 / 午饭怎么吃 / 晚饭怎么吃」3 篇搭配指南与 4 道零失败练手菜 |
| 厨神进阶 | 4 道有挑战性的硬菜：佛跳墙、松鼠鳜鱼、东坡肉、文思豆腐，每道 5 步全图解；首页「今日推荐」自动避开耗时长的挑战菜 |
| 新用户指引 | 首次安装启动后自动进入 9 步分步指引：依次高亮首页、新手/厨神入口、三餐指南、菜谱详情、做菜模式、菜谱图谱、我的厨房、设置页并说明默认离线/联网可选；**默认带语音播报**，可在卡片内开关语音；右上角可随时「跳过指引」；完成或跳过后不再自动出现，设置 → 显示与语言里可点「重新学习一遍新手指引」 |
| 步骤 | 一步一屏，每步配图；长文本自动排版，不横向溢出 |
| 做菜模式 | 全屏大字 + 屏幕常亮；翻到哪一步念到哪一步；步骤倒计时到点响铃 + 震动；**2.7.0 起不再拦截音量键**，音量键归还系统正常调音量；最后一步有「做完顺便去打卡」勾选条（默认勾选，可在设置里改；取消后点完成只结束、不跳转打卡页） |
| 计时 | 多个计时器并行；App 里交给系统闹钟排程，切后台/锁屏也准点响 |
| 食材图谱 | 看这道菜和别的菜共用哪些食材 |
| 语音朗读（可选两种方式） | **离线内置**（默认）：Matcha-TTS + Vocos 约 51MB（2.6.0 仅权重量化 + DequantizeLinear 后；量化前约 125MB），纯本地推理、不联网；**在线联网（2.4.2 重做）**：由服务器主人选择安装语音模型（支持 OpenAI 兼容服务如 Kokoro-FastAPI、本机 CLI 如 Piper、或显式登记的 Edge），客户端 `tts.php` 实时读取服务器模型目录，设置页只显示真实已安装的模型与音色，可调音色与音调（由模型能力决定）；首次合成后本机 + 服务器双缓存秒出；**服务器未安装模型时明确提示、不伪造音色；在线失败只提示并停止，不自动切回离线或浏览器语音** |
| 多语言 | 简体中文 / 繁體中文 / English 随时切换，单选即生效并记住；覆盖界面、60 道菜名与简介、3 篇三餐指南、新手指引、设置页及 2.4.0 新增的成果打卡、注册找回密码、在线音色与内容包文案 |
| 外观与适老 | 跟随系统 / 浅色 / 深色三档主题；三档字号（**2.7.0 起右上角按钮直接显示当前档位「标准 / 大字 / 超大字」**，不用再靠对比字形判断）、语速三档（慢 / 正常 / 快）、试试听；**2.4.0 移除无效的高对比度开关** |
| 我的厨房（2.4.0 重构） | 顶部账号卡（头像 / 用户名 / 上次同步）+ 4 项统计（菜谱总数、收藏、待采购、打卡）+「源勺成果打卡」入口卡；下方 4 个 tab：收藏、采购清单、导入菜谱、设置；整体简洁大方，360px 窄屏不横向溢出 |
| 源勺成果打卡（2.7.0 全新改版） | 登录后从「我的厨房」或做菜最后一步进入**独立一页**；顶部固定返回栏；暖橙渐变 Hero 卡展示时段问候、累计下厨 / 做过菜品 / 本月记录、连续下厨天数与鼓励语；当前称号成长卡（刚开火的新手 → 厨房新星 → 家常小厨 → 掌勺能手 → 源勺达人 → 源勺厨神）带进度条与距下一称号次数；**拍照**（系统相机）、**录像**（系统录像，默认 5 秒，可在设置选 3 / 5 / 8 / 10 秒，也可从相册选视频）、**相册**（系统选择器，支持照片和视频）；照片兼容 JPG / PNG / WebP / GIF / HEIC / HEIF 等常见格式与高像素原图，原生按需采样、纠正方向、铺白底压成 1920px JPEG，不会因像素高失败；视频保存本机并自动抽帧生成小封面；表单含选菜品、备注（≤1000 字）、感悟（≤2000 字），不添加照片也能保存；「我的下厨足迹」按日期分组倒序展示，视频卡片可直接播放；每条记录可生成 1080×1440 暖色成果分享卡片并调起系统分享面板；登录状态下保存带媒体打卡会后台上传照片/短视频到云端媒体库（随机不可猜测编号，删除记录 / 清空 / 注销时同步删除）；退出登录仍可正常使用全部菜谱与离线语音 |
| 设置页（2.4.0 优化） | 去掉旧顶部大卡，搜索框 + 6 组可折叠分组（朗读与语音、做菜偏好、显示与语言、账号与同步、数据与存储、更新与关于），每组标题带当前状态摘要；内置设置搜索；可点击区域 ≥48dp；深色适配；三语言同步；「显示与语言」组末有「重新学习一遍新手指引」；「更新与关于」里在线内容包与开源商用授权卡排版已修复 |
| 账号与云同步（可选） | 不注册不登录也完全能用。**2.4.0 注册需邮箱验证码**（6 位数字、10 分钟有效、一次性、60 秒冷却），密码输入两次并实时校验不一致报红；**支持「忘记密码」邮箱验证码找回**，重置后撤销全部旧令牌；登录后在设置页手动「上传本机到云端 / 从云端恢复」，登录状态下保存 / 删除 / 清空打卡也会自动上传整份快照；同步收藏、采购清单、自建菜谱、设置、做菜进度与打卡记录（最多 1000 条，整包 ≤4MB）；可退出登录；App 内可「注销账号并删除云端数据」（两次确认 + 密码校验，云端数据永久删除，本机数据保留） |
| 在线内容包（2.4.0 新增） | 设置 → 更新与关于 →「检查内容更新」：从服务器读取内容清单，按需下载新菜谱 JSON、步骤图解与配音，逐个校验 SHA-256 后保存到本机；装完离线可用，**不必每次重构 APK**；同 id 菜谱覆盖内置并排在最前；服务器暂未发布内容包时显示空态提示，不影响内置 60 道菜 |
| 检查更新 | 自动检查（默认开，启动/打开设置时静默只查版本号，24h 最多一次、不带标识、可在设置关闭；关掉后绝不自动联网）+ 手动「检查更新」；有新版本时「我的」顶部横幅 + 设置 tab 小红点 + 设置状态卡与检查更新行「新版本 vX」文字徽标；可「以后再说」忽略该版本，`force_update` 不可忽略；多源下载（官方国内直链 → 国内公共镜像 → GitHub 直连，可关镜像）；Range 断点续传、暂停/继续、换源续下、移动网络二次确认、进度/速度/剩余时间；所有源都强制 **SHA-256** 校验后调起系统安装器 |
| 隐私与安全 | 2.4.2：在线语音改为「服务器部署方自行选择安装模型」，客户端只调用服务器已登记模型，不内置第三方音色、失败不偷偷回退；2.4.1：`PRIVACY.md` / `privacy.html` / `server/zhuoshao/privacy.html` 同步更新，服务端地址改为 `api.hls.gt.tc / zhuoshao`（Altare 自控服务器）；2.4.0 新增邮箱验证码（仅存 HMAC 哈希、10 分钟 5 次、60 秒冷却）、找回密码、同步快照含打卡（4MB / 16KB / 12KB 上限）、在线内容包、邮件服务商第三方表；正文统一用「项目维护方 / 项目方」，署名只保留文末；登录令牌只存 SHA-256 哈希、密码 bcrypt、重置密码撤销全部旧令牌 |
| 默认离线 | 菜谱、图片、离线语音全部打包在 App 内。「自动检查更新」默认开启（只查版本号、无标识、24h 最多一次、可在设置关闭）；除此之外只有你主动选择在线语音、登录账号或点检查更新/下载时才联网 |

## 2.7.0 新增（体验修复 + 短视频打卡 + 成果页改版）

1. **说清楚当前字号**：右上角按钮按当前档位直接显示「标准 / 大字 / 超大字」，配 A 字图标；设置页三档按钮、字号切换提示与「显示与语言」摘要同步统一。
2. **音量键归还系统**：做菜模式不再拦截音量键（移除 `MainActivity.onKeyDown` 与 JS 侧 `__volKey` / `NATIVE.cook` 调用），音量键恢复系统正常调音量；做菜提示与教程文案同步更新。
3. **做完菜打卡可选**：
   - 做菜最后一步新增「做完顺便去打卡」勾选条，已登录且勾选时按钮为「完成 · 打卡」；取消后按钮变为「完成这道菜」，点击只完成并返回，不跳转打卡页。
   - 设置 → 做菜偏好新增「做完菜顺便去打卡」开关（默认开，喜欢打卡的保持勾选即可）与「打卡录像时长」3 / 5 / 8 / 10 秒分段选项（默认 5 秒）。
4. **成果打卡媒体**：
   - `JournalBridge.pick(kind, seconds)`：`photo_camera`（系统相机）、`video_record`（系统录像 `ACTION_VIDEO_CAPTURE`，带时长上限与 29MB 相机侧大小限制）、`media_album`（系统选择器，同时允许图片与视频）。相机/相册均不申请存储或相机权限。
   - 照片：API 28+ 直接从 Uri 用 `ImageDecoder` 按需采样解码（支持系统支持的 HEIC/HEIF/GIF/WebP 等格式，高像素不 OOM、不先整份拷盘、不受 30MB 导入限制），低版本回退 `BitmapFactory` + EXIF 纠正方向；统一铺白底缩至最长边 1920px、JPEG q88 存 `files/journal_photos/`，缩略图最长边 240px 且 base64 ≤5600 字符随云同步。
   - 视频：流式复制到 `files/journal_videos/`，超过 15 秒或 30MB 返回友好提示（界面不出现 30MB 字样）；用 `MediaMetadataRetriever` 读取时长并抽首帧生成封面；设置页可调录像时长 3–10 秒。
   - 云端媒体：新增 `server/zhuoshao/api/media.php`（登录用户 POST 原始二进制，单文件 30MB、每用户 512MB，服务器生成 96 位随机文件名；GET 公开按随机编号读取并带 `nosniff` 与 CSP；POST JSON 或 DELETE 只能删自己的）；`auth.php` 注销账号时一并删除该账号名下 `data/media/u<uid>_*`；`sync.php` 打卡字段校验加入 `photoId / videoId / videoPoster / videoDur`；Nginx 需设置 `client_max_body_size 32m`。
   - 分享：每条足迹可生成 1080×1440 暖色成果卡片（照片 / 视频封面 + 菜名 + 日期 + 备注 + 感悟）并调起系统分享面板。
5. **成果页改版**：暖橙渐变 Hero、时段问候、三项统计、连续下厨天数、称号与进度、下厨足迹时间线、空态三按钮、深色与超大字适配；头像/视觉更温馨，强调成就感与分享欲。
6. **版本与缓存**：`APP_VER = 2.7.0`、`AndroidManifest` `versionCode 25` / `versionName 2.7.0`、Service Worker 缓存 `yuanshao-2.7.0`；新 Release 资产名 `yuanshao-2.7.0.apk`（本地构建名 `源勺-2.7.0.apk`，字节数 `74489818`，SHA-256 `d41458b23bf28d8935ed8c4fa03ecc06fa82f953f36364cf8c2bbce3e4da04e1`）。
7. **升级兼容**：包名 `com.zhuoshao.app`、签名证书 SHA-256 `c7858cc085be967a5addfde7c5033ece3830dfc3d4bf49d7be24e0a9b39d517e`、线上接口路径 `/zhuoshao/` 均不变，可直接覆盖安装并保留本地数据。
8. **隐私政策**：`PRIVACY.md` / `privacy.html` / `server/zhuoshao/privacy.html` 升 2.7.0（生效日期 2026-12-26），补充说明云端打卡媒体上传、随机编号读取、删除与注销清理规则。

## 2.6.0 新增（全面瘦身 + 重做成果打卡）

1. **APK 与存储占用大幅下降**：
   - **离线语音模型量化**：`model-steps-3.onnx` 72.12MB → 36.26MiB，`vocos-22khz-univ.onnx` 51.39MB → 13.09MiB（仅权重量化 int8 + DequantizeLinear，保留原始浮点算子，避免 Android 内置 ONNX Runtime 不支持的 `ConvInteger` / `DynamicQuantizeLinear`）；`assets/tts2` 解包约 50.91MiB、APK 内压缩后 44.11MB；Python sherpa-onnx 与 Android x86_64 模拟器均验证加载/合成通过（`ZhuoShaoVOICE: ready sampleRate=22050`，`probe` 返回 `samples=98875 rate=22050`）；`OfflineTtsEngine` 标记升到 `.unpacked-3`，覆盖升级后旧解包文件会被新模型替换。
   - **菜谱图解转 WebP**：331 张 JPG（31.90MB）转 WebP（quality 78，16.47MB），`index.html` 与 `sw.js` 内 363 / 282 处引用同步改为 `.webp`，`android/assets/assets` 同步更新。
   - **只打 arm64-v8a**：`build.ps1` 默认 `-Abis "arm64-v8a"`，不再把 armeabi-v7a 原生库打进包（原生库压缩后约 9.60MB）。
   - **自动清理缓存与残留**：`MainActivity` 启动与回前台调用 `cleanupStaleCache()`，删除已安装完成（更新包比当前版本旧）或超过 7 天未使用的 `cache/update.apk`（正在授权安装的新包会保留）以及超过 24 小时的旧拍照临时文件；`OnlineTtsPlayer` 在线语音缓存限制为 24MB / 30 天，超出自动清理。
   - **结果**：APK 由 2.5.0 的 173,318,109 字节（约 165.2MiB）降到 74,469,338 字节（约 71.02MiB）；体积占比：tts2 44.11MB、arm64-v8a 原生库 9.60MB、WebP 图解 16.47MB、其余约 0.84MB。
2. **登录后「源勺成果打卡」页面重做**：
   - 顶部改为 sticky 毛玻璃栏，返回键不再被滚出视口；新增咖啡色渐变 hero 卡「好好吃饭，认真记录。」与三格统计（累计打卡 / 打卡菜品 / 本月打卡）。
   - 表单卡新增「拍下今天的成果」照片区：**拍照**（`<input type="file" accept="image/*" capture="environment">` → `MainActivity` 调系统相机写入新增的 `PhotoProvider` 临时 URI，不申请存储权限）与**从相册选**（系统图片选择器）；选中后可预览，底部提供重拍 / 相册 / 移除胶囊按钮；支持点击放大查看。
   - 新增 `JournalBridge`（JS 名 `ZhuoJournal`）：`savePhoto(dataUrl,id)` 将 1280px JPEG 存到本机 `files/journal_photos/<id>.jpg`，`deletePhoto(path)` 仅允许删除该目录文件，`clearPhotos()` 清空；同时生成 240px / ≤5200 字符的缩略图 `photo` 随云同步（本机路径 `photoPath` 不上云，`cloudPayload` 会自动剔除；超长条目会优先丢弃缩略图保住文字）。
   - **仅照片也可打卡**；记录按日期分组，带照片记录显示 16:10 大图与「我的成果」标签；删除单条记录或清空记录会同步删除本机照片。
3. **版本与缓存**：`APP_VER = 2.6.0`、`AndroidManifest` `versionCode 24` / `versionName 2.6.0`、Service Worker 缓存 `yuanshao-2.6.0`；新 Release 资产名 `yuanshao-2.6.0.apk`（本地构建名 `源勺-2.6.0.apk`）。
4. **升级兼容**：Android 包名仍为 `com.zhuoshao.app`、签名证书 SHA-256 仍为 `c7858cc085be967a5addfde7c5033ece3830dfc3d4bf49d7be24e0a9b39d517e`，2.5.0 及更早版本可直接覆盖安装并保留本地数据；服务器接口不变。
5. **隐私政策**：补充说明打卡照片原图仅保存在本机应用私有目录，只有缩略图会随账号同步；相机为可选功能（Manifest 声明 `android.hardware.camera` required=false）。

## 2.5.0 新增（品牌更名为「源勺」/ Yuanshao）

1. **中文品牌更名**：全项目中文名由旧名统一改为**源勺**（「源头的源、开源的源」，英文名 **Yuanshao**，仓库 `hanlaisheng/yuanshao`，官网 `https://hanlaisheng.github.io/yuanshao/`），应用名称、桌面图标下方文字、欢迎页、账号弹窗、新手指引、设置页、更新日志、备份文件名、下载目录、剪贴板提示、邮件验证码文案、隐私政策、LICENSE、README、落地页、截图与 OG 封面均同步更新。
2. **仓库与链接**：GitHub 仓库更名为 `hanlaisheng/yuanshao`（旧仓库链接由 GitHub 自动重定向）；页面 canonical / Open Graph / JSON-LD / sitemap / robots / AppConfig 更新地址、GitHub Release 兜底地址、应用内「项目主页 / 许可协议」链接一并切换到新仓库；版本接口与线上 API 路径继续沿用 `api.hls.gt.tc/zhuoshao/`。
3. **版本与缓存**：`APP_VER = 2.5.0`、`versionCode 23` / `versionName 2.5.0`、Service Worker 缓存 `yuanshao-2.5.0`；新 Release 资产名 `yuanshao-2.5.0.apk`（本地构建名 `源勺-2.5.0.apk`）。
4. **升级兼容**：Android 包名仍为 `com.zhuoshao.app`、签名 keystore 仍为原 `zhuoshao.jks`，所以 2.4.2 及更早版本可直接覆盖安装 2.5.0 并保留本地数据与登录状态；服务器目录 `/zhuoshao/`、SQLite 文件名 `zhuoshao.sqlite`、原生桥 `ZhuoOnline / ZhuoCloud / ZhuoContent` 等内部标识为避免破坏线上接口和老版本同步，继续保留，不属于对外品牌。
5. **历史版本**：2.4.2 及以前的 Release 资产名（如 `zhangshao-2.4.2.apk`）与历史测试记录保持原样，仅作存档；新版本统一使用 `yuanshao-x.y.z.apk`。
6. **测试**：详见 [`压力测试报告.md`](./压力测试报告.md) 第十三节（2.5.0 回归与构建验证）。

## 2.4.2 新增（在线语音改用服务器自选模型 + 超大字体全页面适配）

1. **在线语音改为真实读取服务器模型目录**：服务端新增 `api/tts_lib.php`，`api/tts.php` 重写为「目录 + 合成」两用接口。设置页切到「在线联网」时 `POST tts.php {"action":"probe"}` 读取 `config.php` 中 `tts_models` 里**已启用且配置合法**的模型，只展示服务器真实安装的模型与音色；支持三种引擎：
   - `openai`：调用 OpenAI 兼容语音端点（如 Kokoro-FastAPI `http://127.0.0.1:8880/v1/audio/speech`），支持 `pitch`、mp3/wav；
   - `command`：`proc_open` 数组参数（不经 shell）调用本机 CLI（如 Piper），占位符 `{text_file} {out_file} {voice} {model} {lang} {pitch} {speed}`，文本也可经 stdin；
   - `edge`：仅在 `config.php` 中显式登记为模型时才启用（复用 `edge_tts.php`），不再是默认主通道，也未登记就不会出现。
2. **不伪造音色、不静默替换**：无模型返回空态「服务器尚未安装语音模型」并禁用试听（合成请求返回 503）；模型未安装返回 404、音色不属于该模型返回 400 并列出可用音色；模型不支持音调时强制 pitch=0，设置页隐藏音调按钮并说明；所有合成响应带 `X-ZS-TTS-Model / Voice / Engine / Lang / Pitch / Cache` 便于核对。**移除旧 Edge 主通道与 Google 兜底**。
3. **客户端真实调用并停止自动降级**：Android `OnlineApi` / `OnlineTtsPlayer` / `CloudBridge` 与网页版统一改为 `POST tts.php`（兼容线上只开放 POST 的现状）；App `ZhuoOnline.catalog()` 返回服务器目录，`speak/prefetch(text, rate, lang, model, voice, pitch)` 透传模型与音色；网页版用 `fetch POST` 取 Blob 后 `<audio>` 播放。**在线失败只 `toast` 并停止，不修改 `settings.ttsMode`、不续播队列、不落回离线 Matcha 或浏览器 `speechSynthesis`**（离线模式仅在用户明确选择时使用）。
4. **设置页「朗读与语音」重做**：去掉硬编码的 `VOX` 四音色表与「微软 Edge 神经语音」固定文案；改为动态摘要（`在线联网 · 模型 / 音色 · 语速`）、加载态、空态/错误态（带「重新检测」）、服务器模型卡片（名称、引擎、音色数、音调能力）与所选模型的音色网格；模型/音色持久化 `settings.ttsModel / ttsVoice / ttsPitch`，初始化不再强制 `xiaoxiao`；设置搜索占位改为「搜索设置：语音、主题…」。
5. **服务端检测工具与配置样例**：`config.sample.php` 升 2.4.2，新增 `tts_models`、`tts_default_model`、`tts_default_voice` 及三引擎注释示例；新增 `server/tools/tts_models_check.php`（打印已登记模型/音色，`--test [--model= --voice= --text= --out=]` 逐模型试合成并校验音频魔数，不打印密钥，无模型或失败退出码 1）。
6. **超大字（`data-fs="3"`）适配**：专项 CSS 修复设置页（搜索框、摘要换行、分段按钮、音色网格单列）、我的厨房（账号卡/标题/统计/2×2 tab）、成果打卡（标题独占一行、时间胶囊独立一行、长文本解除单行省略）、做菜模式（步骤正文与底部提示可滚动至底、不遮挡、按钮可换行）的截断、挤压、遮挡与换行错乱。
7. **测试与版本**：离线 PHP 8.3 语法检查 + mock 模型端到端（openai mp3/wav、command CLI、音色不匹配 400、未知模型 404、上游 500 → 502、空文本/超长 400、空配置 503）全通过；网页端 E2E 验证目录加载、模型/音色切换、真实 POST 参数、失败不降级、无模型/网络失败空态；字体审计 320×800 与 360×800（fs=3、暗色、在线模型卡展开）全部 `clipped=0 bad=0`，做菜模式可滚至底部且提示不与按钮重叠；自动化压力测试 72/72 通过（见 [`压力测试报告.md`](./压力测试报告.md) 第十二节）。`APP_VER = 2.4.2`、`versionCode 22` / `versionName 2.4.2`、Service Worker 缓存 `yuanshao-2.4.2`。

## 2.4.1 新增（服务端迁 Altare，修复验证码 / 找回密码 / 在线语音 / 云同步连接）

1. **客户端 API 迁移**：`AppConfig.API_BASE` 改为 `https://api.hls.gt.tc/zhuoshao/api/`（其余客户端逻辑不动，包名 `com.zhuoshao.app`、服务端路径 `/zhuoshao/` 等兼容标识不改）；网页版 `ZS_SERVER_CFG.apiBase` / `privacyUrl` 同步指向新地址。
2. **验证码 / 找回密码 / 在线语音 / 云同步恢复**：2.4.1 起请求发往 Altare 自控服务器，修复 2.4.0 在旧主机上「不支持的操作」/ 邮件未配导致的问题。
3. **隐私政策**：`PRIVACY.md` / `privacy.html` / `server/zhuoshao/privacy.html` 升 2.4.1（生效日期 2026-12-21），服务器位置、内容包/托管方、HTTPS 描述统一为 `api.hls.gt.tc`（Altare）。
4. **版本与测试**：`APP_VER = 2.4.1`、`versionCode 21` / `versionName 2.4.1`、Service Worker 缓存 `yuanshao-2.4.1`；自动化回归 59/59 通过；APK 与 2.4.0 同签名可覆盖安装。

## 2.4.0 新增（厨房重构、成果打卡、邮箱注册、神经语音与在线内容包）

1. **「我的厨房」重构**：`viewMine` 改为 `.mine-head` 账号卡 + `.mine-card` 4 项统计（菜谱总数 / 收藏 / 待采购 / 累计打卡）+「源勺成果打卡」入口卡 + 4 个 tab（收藏、采购清单、导入菜谱、设置）；删除旧 `.set-hero` 顶部大卡；头像卡副标题只显示「上次同步 12月21日 19:40」，360px 窄屏不溢出。
2. **「开源与商用授权」排版修复**：`.lic-card` 卡片 + `.lic-head` 标题行可换行、`.lic-badge` 不折行；「项目主页 / 许可协议 / 隐私政策」三按钮等宽排列；英文界面标题不再被挤成多行。
3. **设置页优化**：移除无效的「高对比度」开关（并清掉已保存的旧字段）；朗读与语音组新增 `.vox-grid` 4 个在线音色卡片（晓晓 · 温柔治愈 / 晓伊 · 细腻灵动 / 云希 · 温润男声 / 云扬 · 沉稳舒展）与 5 档音调（低沉 -4 / 偏柔 -2 / 自然 0 / 明亮 +2 / 清亮 +4），保存在 `settings.ttsVoice` / `settings.ttsPitch`；更新与关于组新增在线内容包 `#contentBox`；「数据与存储」里的清空打卡会同时同步云端。
4. **在线语音升级（微软 Edge 神经语音）**：服务端新增 `api/edge_tts.php`（纯 PHP 实现 Edge Read Aloud WebSocket 协议，无需安装第三方库），`api/tts.php` 改为 Edge 优先、Google 兜底；`OnlineApi` / `OnlineTtsPlayer` 与网页端 `speak()` / `prefetch` 透传 `voice`、`pitch` 参数；服务端按 4 种音色 × 语言缓存 mp3（缓存键含引擎、语言、音色、音调、文本哈希），仍 7 天过期、上限约 300 条。详见 [`语音引擎说明.md`](./语音引擎说明.md)。
5. **账号注册登录优化**：
   - 注册需填用户名（2–20 位）、邮箱（必填，唯一）、6 位邮箱验证码、密码（6–64 位）并输入两次；两次不一致时输入框立即红框（`.bad`）并在下方显示红字（`.ferr.on`），提交按钮同时拦截。
   - 「获取验证码」按钮 60 秒倒计时防连点；验证码 10 分钟有效、一次性、最多输错 5 次；数据库只保存验证码的 HMAC-SHA256 哈希（密钥 `secret.key` 自动生成于数据目录）。
   - 登录弹窗新增「忘记密码？」：切到 reset 模式，输入注册邮箱 + 验证码 + 新密码两次；重置成功后自动切回登录并预填邮箱，同时撤销该账号全部旧令牌。
   - 邮件通道 `api/mailer.php` 支持 `smtp`（原生 socket SMTP，STARTTLS / SSL）、`resend`（HTTPS API）、`mail()`、`log`（仅联调，可配 `expose_dev_code` 回传验证码）与 `auto`。
   - 服务端 `api/auth.php` 新增 `send_code`、`reset_password` 动作，`register` 校验邮箱验证码；`api/lib.php` 新增 `email_codes` 表与限流键（验证码按 IP / 邮箱分别限流）。
6. **源勺成果打卡（登录后独立一页）**：`viewJournal` 不显示底部导航；顶部返回、标题、3 项统计（累计打卡 / 打卡菜品 / 本月打卡）；表单含菜品选择（内置 + 自建 + 在线内容包）、自动日期时间（不可手改，保存时自动带当前时间）、备注（≤1000 字）与感悟（≤2000 字）、封面快照（选菜品或拍照，带暖色兜底背景）；记录列表按时间倒序、每条显示菜品缩略图、日期时间、备注/感悟与删除按钮（需确认）。登录状态下保存、删除、清空后自动 `cloudPushSilent` 同步；未登录时只存本机。做菜模式最后一步新增「完成 · 打卡」按钮进入打卡页。云同步白名单新增 `checkins`（最多 1000 条）；备份导入/导出包含打卡；设置页「清空打卡记录」也会同步云端。
7. **在线内容包（服务器热更新菜谱 / 图解 / 配音）**：服务端新增 `api/content.php`（`?action=manifest` 读取 `content/manifest.json`；`?action=file&pack=&path=` 仅放行清单登记过的文件并校验路径防目录穿越，带 ETag / 缓存头）与打包工具 `server/tools/build_content_pack.php`；Android 新增 `ContentBridge.java`（原生下载到 `files/content/<pack>/`，逐个校验 SHA-256，输出进度，重启后仍可读；`MainActivity` 注册 `ZhuoContent` 并开启 `setAllowFileAccessFromFileURLs(true)` 让 WebView 能读 `file://` 图片与 `<audio>`）；前端「检查内容更新」显示清单、逐个安装并显示进度，安装完成后同 id 菜谱覆盖内置并排最前，步骤图与配音自动改写为本地路径；可移除已安装内容包。发布步骤见 [`server/zhuoshao/content/README.md`](./server/zhuoshao/content/README.md)。
8. **三语言与时间格式**：2.4.0 新增界面、弹窗、校验错误、toast 约 120 条英文规则与繁体转换；打卡时间按语言输出（简中「12月21日 周一 14:43」、繁中「12月21日 週一 14:43」、英文「Dec 21, 2026 · Mon 14:43」）。
9. **同步限制修正**：`api/sync.php` 整包上限 300KB → 约 4MB（`4000000` 字节），单条打卡 8KB → 16KB，单字段 4K → 12KB（修复 2000 字中文感悟被误杀）；超限错误码 413 并说明上限。
10. **隐私政策**：`PRIVACY.md` / `privacy.html` / `server/zhuoshao/privacy.html` 更新为 2.4.0（新增邮箱验证码与找回密码、打卡同步、Edge 在线语音与 Google 兜底、在线内容包、邮件服务商与微软第三方表），作者署名仍只在文末。
11. **版本与测试**：`APP_VER = 2.4.0`、`versionCode 20` / `versionName 2.4.0`、Service Worker 缓存 `yuanshao-2.4.0`；自动化压力测试 56/56 通过，详见 [`压力测试报告.md`](./压力测试报告.md)。

## 2.3.0 新增（新手/厨神栏目、三餐指南、新用户指引与更名）

1. **「新手入门 / 厨神进阶」两大栏目**：首页默认视图新增两张栏目入口卡，分类栏固定置顶「新手入门」「厨神进阶」。
   - **新手入门**：先练基本功 5 道（蒸大米饭、煮面条、白米粥、小米粥、南瓜粥，全部 level 1，各 4 步且逐步配图）；「三餐怎么安排」3 篇指南（早饭、午饭、晚饭）；「学完再练手」4 道零失败家常菜。
   - **厨神进阶**：佛跳墙（约 10 小时，可提前一天准备）、松鼠鳜鱼、东坡肉、文思豆腐 4 道挑战菜，全部 level 3、各 5 步全图解；栏目内有挑战提醒，避免新手误入。
2. **三餐指南页**：每篇指南含搭配公式、3 套推荐搭配（可点菜名圆片直接跳转对应菜谱）、省时步骤、小贴士与「听指南」整篇朗读。
3. **新用户分步指引**：9 步、带语音播报（默认开启，卡片内可开关），自动切换并高亮对应界面；右上角「跳过指引 ×」随时退出；完成或跳过后写入设置不再自动出现；设置 → 显示与语言 → 「重新学习一遍新手指引」可随时重看。老版本覆盖升级不会自动弹出，保留老用户熟悉的使用节奏。
4. **项目更名 Yuanshao**：GitHub 仓库更名为 `hanlaisheng/yuanshao`，公开文档、下载链接、Release 资产名改为 `yuanshao-<版本>.apk`，界面英文展示名与开源许可标题同步改为 Yuanshao；为不破坏老版本覆盖安装与线上服务，安卓包名 `com.zhuoshao.app`、签名、SharedPreferences 键名与服务器 `/zhuoshao/` 路径保持兼容。
5. **隐私与署名调整**：隐私政策正文统一用「项目维护方 / 项目方」，署名信息统一放在文末；`LICENSE` 标题改为 Yuanshao，署名只放文末。
6. **三语言与繁体同步**：新增 9 道菜、3 篇指南的英文名/简介，界面词典新增 88 条 2.3.0 文案，繁体数据重建（60 菜 / 3 指南 / 553 条界面词条）；修复繁体模式下栏目分类用字不同导致筛选为空的问题。
7. **新增 49 张图解**：为 9 道新菜生成 49 张封面/步骤图，统一压缩为 1100×825 JPEG（quality 84，合计约 5.07MB），全部打包进网页版与安卓 App；全库 331 张 jpg 均可正常加载。

## 2.2.0 新增（更新体验与设置页重构）

1. **更新提醒（带文字，不只靠颜色）**：「我的」页顶部横幅「新版本 v2.2.0 可用 · 去更新」+ 设置 tab 小红点 + 设置顶部状态卡徽标 + 「检查更新」行徽标「新版本 vX.Y.Z」。点「去更新」直达「更新与关于」分组并展开。
2. **自动检查更新**：默认开启；App 启动或打开设置时静默请求一次官方版本接口**只查版本号**，原生层（`zhuoshao_update` SharedPreferences）24 小时节流、失败静默；不携带账号 / 令牌 / 设备标识。设置 → 更新与关于可关，**关掉后绝不自动联网**（开关同步到原生层持久化，重开 App 也遵守）。首次升级弹一次性告知说明（只弹一次，可去设置）。
3. **以后再说 / 强制更新**：发现新版本可点「以后再说」忽略该版本（更高版本会重新提醒，原生层存 `ignored_version` / `ignored_code`）；`force_update=true` 时不可忽略、弹窗不可取消，仍可「去下载页」。
4. **多源下载（`ApkDownloader.java`，纯 Java 可 JVM 单测）**：
   - 源顺序：官方国内直链（`download_url`）→ 国内镜像（`mirror_prefixes` + GitHub 直链）→ GitHub Release 直连；`version.json` 可用 `download_urls`（有序数组，元素为 URL 字符串或 `{url,name,mirror}` 对象）与 `mirror_prefixes` 远程配置覆盖；关闭「使用镜像源加速」后过滤全部镜像源，只走官方 / GitHub 直连。
   - 任一下载源失败（HTTP 非 200/206、返回 text/html 反爬页、大小与版本信息不符、SHA-256 不过、连接提前断开）自动换下一源，弹窗提示「线路 i/n · 来源名」与「上一个源不可用，已自动切换线路（保留已下载部分继续）」并 Toast 当前源；**保留已下载部分跨源续下**。
   - **Range 断点续传**：请求 `Range: bytes=pos-`，校验 206 `Content-Range` 起点；若服务器忽略 Range 返回 200 则删除残留从头下；同源提前中断最多续传重试 2 次；`416` 处理。
   - **暂停 / 继续 / 取消**：程序化下载对话框显示「百分比 · 已下/总大小 · 速度 · 剩余时间 · 当前线路」与进度条；暂停断开当前连接并保留文件，继续时从已有字节处 Range 续下；取消立即删除临时文件。
   - **移动网络二次确认**：`ConnectivityManager` 检测到蜂窝网络且非 Wi-Fi / 以太网时先弹「正在使用移动网络…是否继续下载？」（新增只读权限 `ACCESS_NETWORK_STATE`）。
   - **SHA-256 强制校验**：`version.json` 的 `sha256`（或 GitHub asset `digest`）必须为 64 位十六进制才允许下载；所有源下完后校验大小 + SHA-256，不通过删除文件并换源；镜像只解决可用性，永远不是信任根。下载 UA 使用浏览器 UA 以兼容公共代理。
5. **镜像源实测（2026-12-20，本机中国网络）**：

   | 源 | 实测结果 | 结论 |
   |---|---|---|
   | 官方国内直链 `api.hls.gt.tc/zhuoshao/zhuoshao-2.1.1.apk` | 404（运维尚未放包） | 保留为第一优先，放包后自动生效 |
   | GitHub 直连 | 12–18s 超时 0 字节（302 后卡在 `release-assets.githubusercontent.com`） | 仅作最后兜底 |
   | 清华 TUNA / 北外 BFSU / 中科大 USTC 的 `github-release/hanlaisheng/yuanshao` | 全部 404 | **高校镜像只收录精选仓库、不代理任意仓库 Release，无法用作通用源** |
   | `https://gh.monlor.com/` + GitHub 直链 | 1MB 约 390KB/s、4MB 约 863KB/s；`Range: bytes=1048576-5242879` → 206 4,194,304 B（4.86s），Content-Range 正确 | **默认镜像 1** |
   | `https://gh-proxy.org/` | 1MB 221KB/s、4MB 仅 6.6KB/s 不稳定；支持 Range 206 | 默认镜像 2（备用） |
   | `https://gh-proxy.com/` | 206 4MB 可下但速度 34–475KB/s 波动，偶尔返回 85KB text/html 反爬页 | 默认镜像 3（备用；代码会拒绝 text/html） |
   | ghfast.top、ghproxy.net、github.moeyy.xyz、ghproxy.com 旧域、ghproxy.cc、gh.llkk.cc、hub.gitmirror.com、ghproxy.cfd、gh.ddlc.top、ghfile.geekertao.top、github.akams.cn、gitproxy.click、ghcat.com、ghproxy.cn、gh-proxy.net、mirror.ghproxy.com 等 | 连接即败 / 超时 / 429 / 404 / 返回 HTML 反爬页 / 0 字节 | 不采用 |

   > 隐私提示：公共 gh 代理是第三方，下载时对方能看到你的 IP 与下载行为；App 设置里可一键关闭镜像加速，隐私政策已同步告知。
6. **设置页重构**：顶部状态卡（账号 / 云同步上次时间 / 版本 2.2.0 + 更新徽标）；6 组折叠（**朗读与语音 → 做菜偏好 → 显示与语言 → 账号与同步 → 数据与存储 → 更新与关于**），默认只展开第一组并记住展开状态；每组标题显示当前状态摘要（如「离线内置 · 小勺 · 正常」「常亮开 · 响铃开 · 震动开」「未登录 · 不登录也完全能用」「v2.2.0 · 已是最新 · 上次检查 …」）；真实可用的设置搜索（过滤到具体设置项，无结果提示「没有找到相关设置」）；所有按钮 / 行 / 分段按钮 / 搜索框触控区 ≥48dp；深色模式适配；三语言同步（en-ui 词典 + 重建 hant-data）；未做功能（资源包管理 / 在线语音缓存清理 / 单位设置）只留结构位、不放入口。
   - **分组顺序理由**：把最高频的「怎么听」（朗读与语音）放第一，其次做菜时的提醒偏好、显示与语言、账号同步；「数据与存储」与「更新与关于」低频且含破坏性操作（清空 / 恢复默认 / 注销）沉底，降低误触。
   - **折叠而非二级页理由**：设置项总数约 25 个，折叠可一屏看到 6 组标题 + 状态摘要、无需跳转即可展开任意组；搜索可直达具体项，比多级页面更少点击。
7. **`version.json` 推荐模板（2.3.0，兼容 2.1.1 / 2.2.0 旧字段）**：

```json
{
  "latest_version": "2.3.0",
  "version_code": 19,
  "download_url": "https://api.hls.gt.tc/zhuoshao/zhangshao-2.3.0.apk",
  "download_url_backup": "https://github.com/hanlaisheng/yuanshao/releases/download/v2.3.0/zhangshao-2.3.0.apk",
  "download_urls": [
    {"url": "https://api.hls.gt.tc/zhuoshao/zhangshao-2.3.0.apk", "name": "官方国内直链", "mirror": false},
    {"url": "https://gh.monlor.com/https://github.com/hanlaisheng/yuanshao/releases/download/v2.3.0/zhangshao-2.3.0.apk", "name": "镜像 gh.monlor.com", "mirror": true},
    {"url": "https://gh-proxy.org/https://github.com/hanlaisheng/yuanshao/releases/download/v2.3.0/zhangshao-2.3.0.apk", "name": "镜像 gh-proxy.org", "mirror": true},
    {"url": "https://gh-proxy.com/https://github.com/hanlaisheng/yuanshao/releases/download/v2.3.0/zhangshao-2.3.0.apk", "name": "镜像 gh-proxy.com", "mirror": true},
    {"url": "https://github.com/hanlaisheng/yuanshao/releases/download/v2.3.0/zhangshao-2.3.0.apk", "name": "GitHub Release", "mirror": false}
  ],
  "mirror_prefixes": ["https://gh.monlor.com/", "https://gh-proxy.org/", "https://gh-proxy.com/"],
  "sha256": "2905824B3C8111ABBE1F9E28C5AB53C9BB2070E027AE36D402E7713DDFC96D1F",
  "size": 173281245,
  "force_update": false,
  "notes": "2.3.0：新增新手入门/厨神进阶两大栏目、三餐指南与新用户分步指引；项目更名为 Yuanshao。"
}
```

   - `download_urls` 可省略（此时按 `download_url` → `mirror_prefixes + GitHub 直链` → `download_url_backup / GitHub 直链` 生成）；`mirror_prefixes: []` 表示不用镜像；`sha256` 必须是 64 位十六进制，否则客户端拒绝下载并回退 GitHub API 的 `digest`。
8. **增量更新评估（只实测，不改现有 APK 包结构；完整数据与资源包分离评估见《压力测试报告》第八节）**：用 `bsdiff4 1.4.4` 对正式包实测，补丁应用后重建的 SHA-256 与目标包完全一致：
   - 2.1.0 → 2.1.1：补丁 **292,173 B（0.279MB，占新包 0.17%）**；PC 端 diff 58.79s / 峰值内存 2,901MB，apply 0.49s / 峰值 501MB。
   - 2.1.1 → 2.2.0：补丁 **240,559 B（0.229MB，占新包 0.143%）**；diff 48.66s / 峰值内存 2,902MB，apply 0.49s / 峰值 504MB。
   - 结论：diff 必须放发版机/服务器（内存 ~2.9GB、约 49s），apply 可端侧做（约 0.5s、约 504MB 内存、需约 2 倍 APK 临时空间）；建议 2.3.0 在 `version.json` 增加按 `from_version_code` 的 `patches` 并用 bspatch 接入，补丁下载复用现有下载器，重建后仍强制校验完整目标包 SHA-256，失败自动回退全量下载。
   - 资源包分离评估：语音模型 `assets/tts2/` 压缩后约 114.29MB、原生库 arm64/armv7 压缩后约 9.60/8.74MB、图片约 26.88MB；拆出语音模型可把基础包降到约 46MB，但会破坏「装完即完全离线、飞行模式能用」，且 0.23MB 增量补丁已解决升级流量，故 2.2.x 保持单包、本版不做分离。

## 2.1.1 新增与修复（按《源勺改进综述》P0 + P1 落地）

**P0（发版前必做）**

1. **注销账号并删除云端数据**：设置 → 账号与云同步 → 已登录时点红色「注销账号并删除云端数据」→ 第一次确认说明 → 输入登录密码二次确认。服务端 `auth.php?action=delete` 校验 Bearer 令牌 + 密码（`password_verify`，10 次 / 10 分钟限流）后，在同一事务内删除该账号的 `users` 行、全部 `tokens`、`sync` 快照，并清理该账号相关限流文件；成功后 App 清空本机登录态并提示「账号已注销，云端数据已删除」，本机收藏 / 清单 / 自建菜谱 / 设置 / 进度保留。
2. **隐私政策**：仓库根目录 [`PRIVACY.md`](./PRIVACY.md)（完整条款）与 [`privacy.html`](./privacy.html)（当前版本 2.5.0，线上地址 <https://api.hls.gt.tc/zhuoshao/privacy.html>，需运维放上新版后生效）；App「关于源勺」新增「隐私政策」按钮。写明收集什么、存在哪里、保留多久（令牌 30 天；同步快照至覆盖或删号；语音缓存 7 天、上限约 300 清到约 220；限流文件仅窗口期）、共享方（服务器部署方选择的语音模型、GitHub、托管商）与删除方式。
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

> 详细交接（含 P2 评估、实测记录、验收清单）以《源勺-2.1.1-给灵月的交接信息》单独交付，不放入仓库。

## 2.1.0 新增：三种「可选联网」能力

所有联网功能默认关闭 / 不触发，不选就 100% 照旧离线使用。

1. **朗读方式切换**：「我的 → 设置 → 语音朗读 → 朗读方式：离线内置 / 在线联网」
   - 离线内置：与原 2.0 完全一致（整句合成、不截断）。
   - 在线联网（2.4.2 起，2.4.0 曾为 Edge）：App/网页 `POST https://api.hls.gt.tc/zhuoshao/api/tts.php`（`{"action":"probe"}` 取模型目录；`{"text","model","voice","lang","pitch"}` 合成），模型由服务器主人在 `config.php` 的 `tts_models` 中自行选择安装并登记（OpenAI 兼容接口 / 本机 CLI / 显式登记的 Edge），客户端只展示并调用服务器真实目录；`pitch` 仅在模型支持时生效，服务器未安装模型返回 503 且设置页明确空态；服务器按 `v3|model|voice|pitch|lang|text` 缓存（7 天 TTL、上限约 300 条），手机端缓存到 `cacheDir/tts_online/`，MediaPlayer 按语速播放；念当前句时预取下一句。
   - 失败处理（2.4.2 起）：**不再自动切回离线**。在线失败只提示原因并停止，保持在线模式，绝不悄悄改用离线引擎或浏览器语音；想离线请在设置里明确切到「离线内置」。
   - 网页版没有原生桥时 `fetch POST` 取 Blob 后用 `<audio>` 播放同一接口；浏览器直连可能受跨站限制，App 内最稳。
2. **账号与云同步（可选）**：设置页「账号与云同步（可选）」
   - 注册：用户名 2–20 字（中英文、数字、下划线、点、横线），密码 6–64 位，邮箱选填且唯一。
   - 登录态保存在本机（30 天有效），过期自动视为未登录。
   - 「上传本机到云端」把收藏、采购清单、自建菜谱、设置（剔除登录令牌等敏感字段）、做菜进度覆盖保存到服务器；「从云端恢复」二次确认后用云端数据覆盖本机（保留本机登录态）。
   - 全部手动触发，不会在后台偷偷同步。
3. **检查更新（可选）**：关于页「检查更新」→ 读取 GitHub Releases 最新版（`hanlaisheng/yuanshao`），有新版下载 APK 到应用缓存、校验 SHA-256 后通过 `ApkProvider` 调起系统安装器（需用户授权「安装未知应用」）。网页版只提示刷新页面。

### 权限与隐私（2.2.0 更新）

| 权限 | 用途 | 不授权 / 不用时的影响 |
|---|---|---|
| `INTERNET` | 仅用于：① 你切到「在线联网语音」时下载朗读音频；② 你注册/登录/找回密码并点上传/恢复/同步/注销账号时联网；③ 自动检查更新（默认开，只查版本号，可在设置关闭）或你点「检查更新」/ 下载安装包；④ 你点「检查内容更新」并安装在线内容包 | 关闭自动检查且不用可选联网功能时与离线版无差别 |
| `ACCESS_NETWORK_STATE`（2.2.0 新增） | 仅用于下载更新前在本机判断当前是否移动网络，以弹二次确认 | 不读取内容、不上传，只读网络类型 |
| `REQUEST_INSTALL_PACKAGES` | 仅「检查更新」下载新版 APK 并通过 SHA-256 校验后调起系统安装界面 | 不影响任何其他功能 |
| 通知 / 精确闹钟 / 忽略电池优化 / 震动 | 2.0.2 已有：计时到点响铃震动 | 见设置页「做菜偏好 → 权限设置」 |

- **完整隐私政策见 [`PRIVACY.md`](./PRIVACY.md)（在线版 <https://api.hls.gt.tc/zhuoshao/privacy.html>，App 设置 → 更新与关于有入口）。2.5.0 已同步更新版本号、生效日期与品牌更名说明，正文统一称「项目维护方 / 项目方」，署名信息仅保留在文末；仓库内 `PRIVACY.md`、`privacy.html`、`server/zhuoshao/privacy.html` 均为 2.5.0 版本，线上页面需运维上传新版后生效（线上路径 `/zhuoshao/` 为兼容保留，不随项目更名改变）。**
- 默认**不上传**任何数据；在线语音只把**正在朗读的那句步骤文本**发给服务器，由服务器部署方已安装的语音模型合成音频（模型可能为自建开源模型或部署方配置的第三方接口，服务器缓存音频 7 天；客户端只调用服务器 `config.php` 中已登记的模型，不内置第三方音色）；只有你主动注册登录并点上传，才会把收藏 / 清单 / 自建菜谱 / 设置 / 进度存到服务器。
- 服务器地址统一配置（2.1.1 收敛）：客户端只需改 `android/java/com/zhuoshao/app/AppConfig.java` 里的 `API_BASE`（在线语音 / 账号 / 同步 / 注销共用）与 `VERSION_JSON_URL`（检查更新官方版本接口，单个配置项）；网页版改根目录 `index.html` 的 `ZS_SERVER_CFG`（`apiBase` / `privacyUrl`）。Java 其他文件与 `UpdateManager` 不再写死业务地址。
- 密码用 PHP `password_hash`（bcrypt）加盐存储，不存明文；登录令牌为 256 位随机数、有效期 30 天，**服务器只保存令牌的 SHA-256 哈希**（2.1.1 起），退出登录删除当前令牌哈希，注销账号删除全部令牌、同步快照与账号行。
- 服务器端数据：SQLite（`server/zhuoshao/data/zhuoshao.sqlite`，目录用 `.htaccess` 禁止外网访问）+ 语音缓存 `data/tts-cache/`（7 天 TTL，上限约 300 清到约 220）+ 限流计数 `data/ratelimit/`（只存 `md5(键)`、时间戳与次数）。备份与恢复见 `server/backup/RESTORE.md`。

## 多语言说明（2.0.2 起，2.3.0 更新）

- **简体中文**：原文。
- **繁體中文**：**全量转换**——菜名、简介、食材、步骤、贴士、界面菜单、3 篇三餐指南与新手指引文案全部转为繁体（用 OpenCC 在构建时生成，常用台湾用语如「介面」「資料與儲存」「帳號」）。
- **English**：界面菜单、设置页、按钮、提示气泡、分类、新手指引、60 道菜的英文名与简介、3 篇指南名/简介均为英文，并支持用英文名搜索；**食材名与步骤正文暂保留中文**（离线语音模型只有中文，在线语音也读中文原文；保留可避免「界面英文、朗读中文」的割裂）；新手指引的语音播报在三种界面语言下都用中文原文合成。此限制已写在设置页语言说明与更新日志里。
- 切换方式：「我的 → 设置 → 显示与语言 → 界面语言」，点选即时生效并持久保存。从 English 切回简体 / 繁體时，所有静态节点从中文原文重新翻译，任意来回切换都正确；繁体模式下「新手入门 / 厨神进阶」栏目按繁体分类值正确筛选。

## 图解补全（2.0.2 起，2.3.0 扩充）

- 2.0.2 审计发现当时 231 个步骤中仅 99 步有图：把仓库里已存在但未引用的 85 张步骤图（20 道菜）接入数据，又为剩余 14 道菜的 47 个缺图步骤补画写实风格步骤照，结果 231 / 231 步全部有图。
- 2.3.0 新增 9 道菜（新手入门 5 道各 4 步、厨神进阶 4 道各 5 步），共 40 步，全部新生成 49 张图（9 张封面 + 40 张步骤图），统一压缩为 1100×825 JPEG（quality 84，合计约 5.07MB），全部同步进安卓 `assets`。
- 当前：**60 / 60 道菜有封面、271 / 271 步有步骤图**，`assets/` 共 331 张 jpg（60 封面 + 271 步骤图）+ `brand.png` + i18n 脚本。

## 语音引擎（2.0 重做离线引擎 + 2.1.0 可选在线引擎 + 2.4.2 服务器自选模型）

离线引擎（默认）——1.9 的 Piper 小模型 + 82 段预录 mp3 + 系统 TTS 已全部删除，换成：

- **模型**：Matcha-TTS 中文（`model-steps-3.onnx`，2.6.0 起权重量化后 36.26MiB，原 72.12MB）+ Vocos 22kHz 声码器（`vocos-22khz-univ.onnx`，量化后 13.09MiB，原 51.39MB），sherpa-onnx 在手机上 CPU 推理
- **断句**：只在标点处断；第一段在第一个逗号（≥8 字）就断开抢先出声，之后逗号攒够 12 字再断；每段 ≤46 字并强制补句末标点，不吞尾字
- **不裁静音**：只做 1.2 倍增量和段首尾 3ms 淡入淡出，保留字头气声（"听不清"的主因）
- **流式播放**：AudioTrack 边算边播；非阻塞写入 + 卡死检测，停止/打断下一轮立刻生效
- **单线程合成队列**：朗读分段与下一步预取排同一条队（native 引擎不可并发），停止时取消未开始的分段
- **预取**：念当前步时顺手把下一步合成好，翻页首音 ~14ms（命中缓存）
- **厨房词表**：在 6.6 万条基础词表上补了 1736 条菜谱词（焯水、爆香、蛤蜊…），多音字更准

在线引擎（2.1.0 可选 / 2.4.0 Edge / 2.4.1 迁 Altare / **2.4.2 服务器自选模型**，默认关闭）——`POST https://api.hls.gt.tc/zhuoshao/api/tts.php`（源码 `server/zhuoshao/api/tts.php` + `tts_lib.php`）：

- **由服务器主人选择并安装模型**：在 `server/zhuoshao/api/config.php` 的 `tts_models` 里登记（`enabled => true` 才对外），支持三种引擎：
  - `openai`：OpenAI 兼容 `/v1/audio/speech`（推荐 Kokoro-FastAPI 等自建服务，可输出 mp3/wav、支持音调）；
  - `command`：本机 CLI（如 Piper；`proc_open` 数组参数、不经 shell，支持 `{text_file}/{out_file}/{voice}/{model}/{lang}/{pitch}/{speed}` 占位符或 stdin）；
  - `edge`：只有显式登记才会启用（复用 `edge_tts.php`），不是默认，也不会自动出现。
- **目录接口**：`GET ?probe=1` 或 `POST {"action":"probe"}` 返回 `{ok, installed, provider, models:[{id,name,engine,capabilities:{pitch,speed},voices:[...]}], default_model, default_voice, error?}`；客户端设置页据此渲染模型卡与音色，不再硬编码音色表。
- **合成接口**：`POST JSON`（或 GET）`{text, model, voice, lang, pitch}`，文本上限 500 字；返回真实音频（mp3/wav）并带 `X-ZS-TTS-Model/Voice/Engine/Lang/Pitch/Cache`；模型不支持 pitch 时强制 0。未安装任何模型 503、模型不存在 404、音色不匹配 400、上游错误 502（不返回半截音频）。缓存键 `md5('v3|model|voice|pitch|lang|text')`，7 天 TTL，上限约 300 清到约 220，限流 180 次/5 分钟/IP。
- 手机端 `OnlineApi.probeTts()` 取目录，`OnlineApi.getTts(text, lang, model, voice, pitch)` POST JSON 下载，`OnlineTtsPlayer` 缓存键含 model/voice/pitch、按音频魔数存 `.mp3/.wav`，Main 线程 `MediaPlayer` 按语速播放；失败只回调 `__ttsOnlineFail(reason)`，前端提示并停止，**不改模式、不回落离线/浏览器**。
- 网页版：`fetch POST` 取 Blob 后 `new Audio(objectURL)` 播放；无原生桥也能真实调用服务器模型（是否允许跨站取决于服务器 CORS 头）。
- 服务端部署后用 `php server/tools/tts_models_check.php` 查看已登记模型，`--test --model=xxx` 逐模型试合成并校验音频魔数。未在 `tts_models` 登记任何模型时，在线语音会明确提示「服务器尚未安装语音模型」，这是刻意设计（不会偷偷用 Edge/Google/浏览器）。

详细调研、根因和实测见 [`语音引擎说明.md`](./语音引擎说明.md)，压测结果见 [`压力测试报告.md`](./压力测试报告.md)。

## 服务端部署（可选，供自建）

`server/zhuoshao/` 是线上 `https://api.hls.gt.tc/zhuoshao/`（2.4.1 起 Altare 自控服务器）的完整源码，放到任意支持 PHP 8+ 的虚拟主机即可：

```
server/zhuoshao/
  api/lib.php    公共库：CORS、JSON、SQLite 连接（自动建表 users/tokens/sync/email_codes）、Bearer 解析、令牌 SHA-256 哈希（zs_token_key）、IP 限流、secret.key 自动生成；读取同目录 config.php（data_dir / tts_ttl / tts_cache_max / 邮件配置 / expose_dev_code）
  api/auth.php   注册（需邮箱验证码）/ 登录 / 退出 / 当前用户 / 注销账号并删除云端数据 / send_code（发送验证码）/ reset_password（重置密码并撤销全部旧令牌）；password_hash、30 天令牌
  api/sync.php   GET 拉取（120 次/5 分钟/账号）/ POST 覆盖保存（逐字段类型与大小校验：fav/shop/custom/settings/prog/checkins，剔除 settings 中的 cloudToken 等、总 ≤4MB、打卡 ≤1000 条、单条 ≤16KB、备注 ≤1000 字、感悟 ≤2000 字、rev+1）
  api/tts.php    GET/POST 在线语音（2.4.2）：GET ?probe=1 或 POST {"action":"probe"} 返回服务器已启用的语音模型目录；POST/GET 带 text/model/voice/lang/pitch 合成音频（mp3/wav，≤500 字，180 次/5 分钟/IP，带 X-ZS-TTS-* 响应头）；未装模型 503、模型错误 404、音色不匹配 400、上游失败 502
  api/tts_lib.php 在线语音模型库（2.4.2）：读取 config.php 的 tts_models（仅 enabled 且合法）、校验模型/音色，支持 openai（OpenAI 兼容端点）/ command（proc_open 数组参数本机 CLI）/ edge（仅显式登记）三引擎，校验输出音频魔数
  api/edge_tts.php  纯 PHP 的 Edge Read Aloud WebSocket 客户端（2.4.2 起仅在 config.php 显式登记 edge 模型时启用，不再是默认通道）
  api/mailer.php     验证码邮件发送：smtp（原生 socket，支持 STARTTLS / SSL）/ resend（HTTPS API）/ mail() / log（联调）/ auto
  api/content.php    在线内容包：?action=manifest 返回清单；?action=file&pack=&path= 只放行清单登记文件（路径防穿越、ETag、缓存头）
  api/config.sample.php  部署配置示例（data_dir、邮件 mail_mode / smtp_* / resend_* / mail_from、tts 参数、2.4.2 新增 tts_models / tts_default_model / tts_default_voice 及 Kokoro/Piper/Edge 注释示例；不提交 config.php 也能用默认值，但生产必须配邮件通道与要启用的语音模型）
  api/.htaccess  拒绝外网直接访问 lib.php / tts_lib.php / config*.php / edge_tts.php / mailer.php
  data/.htaccess 拒绝外网访问 data 目录（SQLite、secret.key、语音缓存与限流计数）
  content/        在线内容包发布目录：manifest.json（默认空清单）+ packs/.gitkeep + README.md（制作/发布/接口说明）
  privacy.html    在线版隐私政策（2.5.0，与仓库根目录 PRIVACY.md 内容一致，可放到同目录对外访问）
  deploy/DEPLOY.md               部署与迁移指南（环境依赖、Apache / Nginx 两套规则、验证清单、迁移步骤、邮件配置、内容包发布）
  deploy/nginx-zhuoshao.conf.example  Nginx 规则示例
server/backup/
  backup.php     仅 CLI：SQLite VACUUM INTO 一致性备份 + integrity_check + 轮转保留（默认 30 份，可 --db/--out/--keep 或 ZS_BACKUP_DIR；自动读取 api/config.php 的 data_dir）
  RESTORE.md     备份 / cron 定时示例 / 恢复演练 / 真实恢复步骤 / 敏感注意
server/tools/
  cleanup_test_accounts.php  仅 CLI：清理 zs_test_* 测试账号（默认 dry-run，--apply 才删除，事务执行；先跑 backup.php）
  cleanup_test_accounts.sql  等价纯 SQL 与复核查询
  verify_token_hashes.php    仅 CLI：只读核对 tokens 表是否全部为 64 位 SHA-256 哈希（PASS/FAIL，不打印令牌），供 P0 验收
  build_content_pack.php     仅 CLI：把菜谱 JSON、图解与配音打包成在线内容包并更新 manifest.json（用法见 content/README.md）
  tts_models_check.php       仅 CLI（2.4.2）：查看已登记语音模型/音色；--test [--model= --voice= --text= --out=] 逐模型试合成并校验音频魔数，不打印密钥，无模型/失败退出码 1
```

- 要求：PHP 7.4+ / 8.x，扩展 **pdo_sqlite、curl、openssl、mbstring、json**；数据目录可写（建议 `0750`），首次访问会自动创建 `sqlite`、`tts-cache/`、`ratelimit/`。**邮件发送（smtp / resend）与在线内容包都需要服务器能访问外网**（如 `api.resend.com:443` 或你的 SMTP 主机端口）；若选择 `openai` / `command` 本机模型请确保 PHP 进程可访问对应本地端口或可执行文件（`openai` 引擎优先用 curl，无 curl 时退回流包装）；`edge` 引擎仅在显式登记时才会联网访问 Edge 接口。
- **在线语音模型（2.4.2，重要）**：在 `api/config.php` 设置 `tts_models`（示例见 `config.sample.php`），未配置或被禁用时设置页会明确显示「服务器尚未安装语音模型」，合成返回 503——不再自动回退 Edge/Google/浏览器。配置后用 `php server/tools/tts_models_check.php` 检查目录，`--test --model=你的模型id --out=/tmp/sample.mp3` 实测音频；服务端同时支持 GET `?probe=1` 与 POST `{"action":"probe"}`，合成推荐 POST JSON 以兼容只开放 POST 路由的站点。
- **邮件配置（生产必须）**：在 `api/config.php` 里设置 `mail_mode`（`smtp` 或 `resend`）、`mail_from` 与对应账号参数；未配置时注册与找回密码无法收到验证码。`mail_mode=log` 与 `expose_dev_code=true` 仅用于本地联调，**生产必须关闭**。
- **在线内容包**：把打包好的内容包上传到 `server/zhuoshao/content/packs/<id>/` 并更新 `content/manifest.json`，客户端「检查内容更新」即可看到，无需重新发 APK；仓库默认提交的是空清单。详见 `server/zhuoshao/content/README.md`。
- **配置与数据目录分离**：复制 `api/config.sample.php` 为 `api/config.php` 即可把 `data_dir` 指到 Web 根外的私有目录（迁移服务器时推荐）；改数据目录前先把原 `zhuoshao/data/zhuoshao.sqlite` 及 `-wal/-shm` 迁过去；`backup.php` / `cleanup_test_accounts.php` / `verify_token_hashes.php` 会自动读取同一份 `config.php`。
- **data 目录拒绝外网的 Apache 与 Nginx 两套规则**：
  - Apache：`data/.htaccess` 与 `api/.htaccess` 已随仓库提供（`Require all denied` / `FilesMatch`），主机允许 `.htaccess` 即生效；不允许时把规则写进 VirtualHost。
  - Nginx：使用 `deploy/nginx-zhuoshao.conf.example`（对 `/zhuoshao/data/`、`/zhuoshao/backup/`、`/zhuoshao/tools/`、`/zhuoshao/api/config.php`、`/zhuoshao/api/lib.php` 返回 403）。
- 隐私政策网页：把根目录 `privacy.html` 上传到 `zhuoshao/privacy.html` 即可（线上地址 <https://api.hls.gt.tc/zhuoshao/privacy.html>，待运维放上 2.5.0 版本后生效）。
- 换服务器 / 迁移到自控主机：完整步骤见 [`server/zhuoshao/deploy/DEPLOY.md`](./server/zhuoshao/deploy/DEPLOY.md)——客户端只改 `AppConfig.java` 一处配置（`API_BASE`、必要时 `VERSION_JSON_URL`），网页版只改 `ZS_SERVER_CFG`；不想用在线功能可以完全忽略本目录。

## 目录结构

```
index.html                 网页版（单文件：样式、逻辑、60 道内置菜谱、3 篇三餐指南与数据都在里面）
LICENSE                    Yuanshao 开源许可 1.0（中英双语：非商业免费，商用须事先取得项目方书面同意；署名在文末）
PRIVACY.md                 隐私政策（中文正式版 2.5.0；在线版 https://api.hls.gt.tc/zhuoshao/privacy.html）
privacy.html               隐私政策网页（自包含样式，可静态托管；与 server/zhuoshao/privacy.html 完全一致）
sw.js / manifest.webmanifest / icon-*.png   PWA 离线缓存与图标
assets/                    菜谱图片（网页版用，331 张 jpg + brand.png）
assets/i18n/               多语言数据：en-data.js（英文菜名/简介/标签）、en-ui.js（英文界面词条）、hant-data.js（繁体全量菜谱与界面词表，由脚本生成）
语音引擎说明.md             TTS 选型、旧版问题根因、改动与维护
压力测试报告.md            渲染 / 大数据量 / 语音队列 / 打断风暴等压测记录
时长与热量校核表.md        菜谱时长与热量核对
android/                   安卓工程（不依赖 Gradle）
  AndroidManifest.xml      minSdk 21 / targetSdk 34；2.5.0：versionCode 23 / versionName 2.5.0；声明 INTERNET、ACCESS_NETWORK_STATE（仅判断是否移动网络）、REQUEST_INSTALL_PACKAGES 等
  build.ps1                一键构建脚本：aapt2 → javac → d8 → 写 assets/jniLibs → zipalign → 签名
  java/com/zhuoshao/app/
    MainActivity.java      WebView + 原生桥（存文件、外链、剪贴板、常亮、做菜模式、闹钟、语音、在线语音桥 ZhuoOnline、云账号桥 ZhuoCloud、在线内容包桥 ZhuoContent、检查更新；2.4.0 开启 setAllowFileAccessFromFileURLs 供内容包本地音频/图片）
    OfflineTtsEngine.java  内置离线语音引擎（sherpa-onnx，流式播放）
    OnlineApi.java         在线接口客户端（2.4.2：probeTts POST JSON 取目录；getTts(text,lang,model,voice,pitch) POST JSON 合成并校验音频 Content-Type；自动求解站点 JS 反爬挑战 Cookie）
    OnlineTtsPlayer.java   在线语音播放器（2.4.2：catalog 返回服务器目录；缓存键含 model/voice/pitch/lang，按音频魔数存 mp3/wav；失败只回调 __ttsOnlineFail，不降级）
    CloudBridge.java       账号与云同步桥（2.4.0 新增 sendCode 发送邮箱验证码、resetPassword 找回密码；register 带 email / code；全部返回 JSON 字符串）
    ContentBridge.java     在线内容包桥（2.4.0 新增：available / manifest / install，原生下载到 files/content/<pack>/，逐个校验文件大小与 SHA-256，进度与结果通过 window.__contentEvent(jsonString) 回推前端）
    AppConfig.java         2.4.1：API_BASE 指向 Altare（https://api.hls.gt.tc/zhuoshao/api/）；GitHub 仓库/Releases 地址（hanlaisheng/yuanshao）、默认镜像前缀（DEFAULT_MIRROR_PREFIXES）、自动检查间隔 24h 统一配置；迁移只改这里
    UpdateManager.java     更新管理（2.2.0：自动检查节流 + 状态 JSON/红点徽标；以后再说忽略；多源/移动网络确认/暂停继续/进度速度剩余时间/失败换源；强制 SHA-256；官方 version.json + GitHub 兜底）
    ApkDownloader.java     纯 Java 多源下载器（2.2.0：Range 断点续传、换源续下、暂停/继续/取消、拒绝 HTML 反爬页与大小不符、SHA-256 强制校验；可 JVM 单测）
    ApkProvider.java       FileProvider 供系统安装器读取下载好的 APK
  assets/
    index.html / sw.js   与根目录同步的前端
    assets/                菜谱图片与 i18n 数据（App 内置）
    tts2/                  语音模型：model-steps-3.onnx、vocos-22khz-univ.onnx、词表、FST
  jniLibs/                 sherpa-onnx / onnxruntime 的 .so（目录含 arm64-v8a、armeabi-v7a、x86_64；2.6.0 起正式包默认只打 arm64-v8a，模拟器测试可用 `-Abis x86_64`）
  res/                     图标、主题、字符串
  tts-tools/               厨房词表构建脚本（pinyin-pro + segmentit）与基础词表
server/zhuoshao/           可选服务端（PHP + SQLite）：在线语音模型库与目录/合成（tts.php + tts_lib.php，模型由 config.php 的 tts_models 自选登记）、账号注册/邮箱验证码/找回密码/注销（auth.php + mailer.php）、云同步含打卡、在线内容包（content.php + content/）、隐私政策网页、deploy/ 部署迁移文档
server/backup/             数据库备份脚本与恢复文档（backup.php、RESTORE.md）
server/tools/              测试账号残留清理、令牌哈希核对、内容包打包与语音模型检测脚本（cleanup_test_accounts.php / .sql、verify_token_hashes.php、build_content_pack.php、tts_models_check.php）
```

## 下载安装包

到 [Releases](https://github.com/hanlaisheng/yuanshao/releases) 页面下载最新的 `yuanshao-2.7.0.apk`（约 71MB，arm64-v8a，安卓 5.0 及以上；2.6.0、2.5.0 等旧版也保留在同一页面）。

- **2.7.0 安装包**：`yuanshao-2.7.0.apk`（本地构建名 `源勺-2.7.0.apk`），字节数 `74489818`，SHA-256 `D41458B23BF28D8935ED8C4FA03ECC06FA82F953F36364CF8C2BBCE3E4DA04E1`（`versionCode 25` / `versionName 2.7.0`，与 2.6.0 同签名证书 `c7858cc085be967a5addfde7c5033ece3830dfc3d4bf49d7be24e0a9b39d517e`，可直接覆盖安装并保留数据）。
- 2.7.0 直接下载：<https://github.com/hanlaisheng/yuanshao/releases/download/v2.7.0/yuanshao-2.7.0.apk>（备用：<https://api.hls.gt.tc/zhuoshao/yuanshao-2.7.0.apk>，需运维先把包放到线上；未放包时 App 会自动用镜像 / GitHub 源）。
- **2.6.0 安装包**：`yuanshao-2.6.0.apk`（本地构建名 `源勺-2.6.0.apk`），字节数 `74469338`，SHA-256 `5813BF9000A71D480EC7264CC31ECE45632F2F6EBB10F6C7C4CA36AC59443C63`（`versionCode 24` / `versionName 2.6.0`）。
- 2.6.0 直接下载：<https://github.com/hanlaisheng/yuanshao/releases/download/v2.6.0/yuanshao-2.6.0.apk>。
- 2.5.0 安装包（旧）：`yuanshao-2.5.0.apk`（本地构建名 `源勺-2.5.0.apk`），字节数 `173318109`，SHA-256 `9E874E0158538162DCD467F9CC431C5D31DCB62249FAA1DE4EB9B9D2721065C2`（`versionCode 23` / `versionName 2.5.0`）。
- 2.4.2 安装包（旧）：`zhangshao-2.4.2.apk`（本地构建文件名 `掌勺-2.4.2.apk`），字节数 `173,314,013`，SHA-256 `77E7A37E9F9DF0912B2E872153C5B7E0BA6C628488BAB361AC48261082EFFBC5`（`versionCode 22` / `versionName 2.4.2`，签名证书 SHA-256 `c7858cc085be967a5addfde7c5033ece3830dfc3d4bf49d7be24e0a9b39d517e`，与 2.4.1 同签名，可直接覆盖安装）。
- 2.4.2 直接下载（旧）：<https://github.com/hanlaisheng/yuanshao/releases/download/v2.4.2/zhangshao-2.4.2.apk>。
- 2.4.1 安装包（旧）：`zhangshao-2.4.1.apk`，SHA-256 `7FC63AB9C21F291AD8AE0206F3535469AA1D6F921343C39D0EBA48E9B3B60DDA`。
- 2.4.0 安装包（旧，验证码不可用）：`zhangshao-2.4.0.apk`，SHA-256 `876D67901BADC0116225290DE40B714CB0CB8E453A1AFCD700446E7C282E1504`。

## 构建安卓 App

需要：Windows + PowerShell 7、Android SDK（build-tools 34、platforms/android-34）、JDK 17，以及项目所有者提供的签名密钥 `android/keystore/zhuoshao.jks`（不在仓库中，勿提交）。

签名口令只从当前 PowerShell 会话的环境变量读取，**不要写进脚本、仓库或文档**：

```powershell
cd android
$env:ZS_KS_PASS  = Read-Host "Keystore 口令" -MaskInput
$env:ZS_KEY_PASS = Read-Host "Key 口令（与上面相同可留空）" -MaskInput
.\build.ps1 -Sdk "D:\Android\Sdk" `
            -JavaHome "D:\Java\jdk-17" `
            -OutName "源勺-2.6.0.apk" `
            -Abis "arm64-v8a"
Remove-Item Env:ZS_KS_PASS, Env:ZS_KEY_PASS -ErrorAction SilentlyContinue
```

- 输出在 `android/` 的上一级目录；`-Abis` 默认 `arm64-v8a`（真机主流架构，2.6.0 起不再默认打 armeabi-v7a）；只给 x86_64 模拟器测速可传 `x86_64`。
- 脚本**不会**再自动生成新密钥：缺少 `android/keystore/zhuoshao.jks` 会直接报错停止，避免签名变化导致老用户无法覆盖安装。`android/keystore/` 已在 `.gitignore` 中。
- 打包后核对签名证书 SHA-256 必须仍是 `c7858cc085be967a5addfde7c5033ece3830dfc3d4bf49d7be24e0a9b39d517e`。
- 仓库不带 APK（2.6.0 成品约 71MB；更早版本约 160MB），请按上面步骤自行构建，或从 Releases 下载。
- 改动 `index.html` / `assets/i18n/*` 后记得同步到 `android/assets/`：`index.html`、`sw.js` → `android/assets/`；`assets/i18n/*` → `android/assets/assets/i18n/`。

## 网页版

直接用浏览器打开 `index.html` 即可（离线朗读走浏览器自带的 `speechSynthesis`；设置里切到「在线联网」时会 `POST tts.php` 读取服务器模型目录并用 `<audio>` 播放合成音频，浏览器直连可能受跨站限制，App 内最稳；账号云同步与检查更新只在 App 内可用，网页版会给出说明）。
部署到任意静态托管（如 GitHub Pages）后，首次打开会被 Service Worker（2.5.0 缓存名 `yuanshao-2.5.0`）缓存，之后断网也能用。

## 修改读音 / 换模型

- 改 `index.html` 文案后运行 `node android/tts-tools/build_lexicon.js` 重新生成 `android/assets/tts2/lexicon.txt`，再打包。
- 手工加词：往 `android/assets/tts2/lexicon.txt` 追加 `词 chao1 shui3`（拼音带声调数字，ü 写 v，轻声不带数字）。
- 换模型：替换 `android/assets/tts2/` 下的文件，并改 `OfflineTtsEngine.build()` 的配置。

## 第三方组件

- [sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx)（Apache-2.0）：端侧语音推理框架，`android/java/com/k2fsa/sherpa/onnx/` 为其 Java 绑定，`android/jniLibs/` 为其预编译库
- Matcha-TTS 中文模型与 Vocos 22kHz 声码器（来自 sherpa-onnx 模型库，遵循其各自开源许可）
- 词表构建用到 [pinyin-pro](https://github.com/zh-lx/pinyin-pro)（MIT）与 segmentit（MIT）
- 繁体数据用 [OpenCC](https://github.com/BYVoid/OpenCC)（Apache-2.0）的 JS 版 `opencc-js`（MIT）在构建时生成
- 步骤图中的图片（2.0.2 补画 47 张、2.3.0 新增 49 张）由本项目用 AI 生成后人工筛选；菜谱文字、步骤图、代码均适用下方「许可与商用授权」
- 在线语音（2.4.2 可选，由服务器主人自行选择模型）：客户端只调用服务器 `config.php` 中 `tts_models` 登记的模型，仓库不内置第三方音色；`tts_lib.php` 支持 OpenAI 兼容端点（如自建 Kokoro-FastAPI）、本机 CLI（如 Piper）或显式登记的 Edge（`edge_tts.php` 纯 PHP 实现，仅显式登记时启用）；Android 端 `org.json` 为系统自带，无额外第三方库
- 验证码邮件（2.4.0 可选）：`api/mailer.php` 通过部署方自备的 SMTP 服务（原生 socket）或 [Resend](https://resend.com/) HTTPS API 发送，或 PHP `mail()`；不绑定任何特定服务商
- 检查更新兜底接口使用 GitHub REST API（`api.github.com/repos/hanlaisheng/yuanshao/releases/latest`）与 Release 下载，遵循 GitHub 服务条款

## 许可与商用授权

本项目**源码公开、非商业免费，但商用必须事先取得项目方书面同意**。完整条款见 [`LICENSE`](./LICENSE)（中文为准，附英文参考；署名信息只放在文末）。

| 用途 | 是否允许 |
|---|---|
| 个人学习、自用、家庭使用、修改源码 | 免费，直接可用 |
| 教学、公益、评测、技术分享等非商业分发 / 二次创作 | 免费，但须**保留署名**（LICENSE、版权声明、项目地址）并注明修改；衍生作品沿用同一许可 |
| 上架应用商店、收费下载、会员订阅、内购、广告变现、带货引流 | **须事先取得项目方书面授权** |
| 企业内部分发、随硬件/套餐捆绑、预装、外包交付、商业定制、付费培训、付费托管或技术支持 | **须事先取得项目方书面授权** |
| 把代码 / 菜谱文字 / 步骤图 / 语音资源用于商业产品 | **须事先取得项目方书面授权** |

- 商用申请：通过 [GitHub 项目 Issues](https://github.com/hanlaisheng/yuanshao/issues) 联系项目方，说明用途、范围与主体信息，拿到书面授权后再使用。
- App 与网页版内「我的 → 设置 → 更新与关于 → 开源与商用授权」也同步写明了这一点，并附「项目主页」「许可协议」「隐私政策」入口。
- 免责声明：菜谱中的食材、份量、时间与热量仅供参考，不构成健康或医疗建议；按「现状」提供，使用风险自担。

## 数据与隐私

- **默认离线**：不注册、不登录、不切在线语音、不下载更新时，所有数据（收藏、采购清单、自定义菜谱、设置、进度）只存在本机；菜谱、图片、离线语音模型全部在安装包内。2.2.0 起「自动检查更新」默认开启（仅查版本号、无标识、24 小时最多一次、可在设置关闭；关闭后不自动联网）。
- **可选联网**：在线语音只把当前朗读的那句文本发给源勺服务器换取 mp3；账号密码加盐哈希后存服务器，**登录令牌只存 SHA-256 哈希**；云同步数据存服务器 SQLite（整份覆盖、不保留历史版本）。开启镜像加速下载更新时，第三方公共镜像代理可见 IP 与下载行为；关闭后只走官方 / GitHub 直连，所有下载强制 SHA-256 校验。服务器源码公开在 `server/`，可自建。
- **删除数据**：App 设置 → 账号与同步 →「注销账号并删除云端数据」（两次确认 + 密码）会永久删除云端账号、全部登录令牌与同步快照，本机数据保留；「退出登录」只清本机令牌与当前会话，不删云端快照。忘记密码可通过 GitHub Issues 联系项目方协助。
- 换手机前可在「我的 → 设置 → 数据与存储」导出 JSON 备份；注册并登录后也可用「上传本机到云端 / 从云端恢复」在设备间迁移。
- 完整条款见 [`PRIVACY.md`](./PRIVACY.md)。

## 常见问题

<details>
<summary><b>「源勺」和以前的「掌勺」是什么关系？</b></summary>
<p>同一个项目。因为旧名重名较多、不利于宣传，2.5.0 起正式更名为「源勺」（英文名 Yuanshao）。为了不影响已有用户升级和线上账号数据，Android 包名（<code>com.zhuoshao.app</code>）与服务器接口路径（<code>/zhuoshao/</code>）沿用旧标识；旧版本安装包与历史记录保留原名。</p>
</details>

<details>
<summary><b>源勺真的免费吗？可以商用吗？</b></summary>
<p>个人学习与非商业使用免费，没有广告或付费弹窗。开源不等于可以商用：任何商业用途须事先取得项目方书面同意，详见 <a href="./LICENSE">LICENSE</a>。</p>
</details>

<details>
<summary><b>不联网、不注册能用吗？</b></summary>
<p>可以。60 道菜、271 张步骤图、离线语音和计时器全部在安装包内，飞行模式下也能看、能听、能计时。注册登录只用于可选的云同步与成果打卡。</p>
</details>

<details>
<summary><b>为什么 GitHub 仓库叫 yuanshao 而不是「源勺」？</b></summary>
<p>GitHub 仓库名只支持英文字母、数字、点和连字符，不能直接使用中文。「源勺」是应用显示名、页面主标题和搜索关键词；yuanshao 是英文标识与仓库地址，两者指向同一个项目。</p>
</details>

<details>
<summary><b>本地仓库和项目主页是什么关系？</b></summary>
<p><code>docs/</code> 是发布在 GitHub Pages 上的项目主页（<a href="https://hanlaisheng.github.io/yuanshao/">hanlaisheng.github.io/yuanshao</a>）；网页版 / PWA 源码仍是仓库根目录的 <code>index.html</code>，可独立部署到任意静态托管，两者互不影响。</p>
</details>

<details>
<summary><b>离线语音和联网语音有什么区别？</b></summary>
<p>离线语音是内置的 Matcha-TTS 中文引擎，不联网也能朗读；联网语音由服务器主人选择安装语音模型（支持自建 Kokoro/Piper 等），设置页会真实显示服务器已安装的模型与音色，选好音色与音调后首次合成、之后本机与服务器双缓存秒出。服务器未装模型时会明确提示「服务器尚未安装语音模型」，在线失败只提示并停止，不会偷偷改用离线或浏览器语音。</p>
</details>

<details>
<summary><b>有了新菜谱必须重新安装 APK 吗？</b></summary>
<p>不必。2.4.0 起可在「设置 → 更新与关于 → 检查内容更新」通过在线内容包下载新菜谱、步骤图解与配音，校验 SHA-256 后保存到本机，装完离线可用。</p>
</details>

## 找到源勺

- 项目主页（GitHub Pages）：<https://hanlaisheng.github.io/yuanshao/>
- GitHub 仓库：<https://github.com/hanlaisheng/yuanshao>
- 下载安装包：<https://github.com/hanlaisheng/yuanshao/releases/latest>
- 问题反馈与建议：<https://github.com/hanlaisheng/yuanshao/issues>

如果源勺对你有帮助，欢迎在 GitHub 点一个 Star，或把它推荐给身边正在学做饭的朋友。

---

<p align="center"><sub>设计与开发：韩赉圣（<a href="https://github.com/hanlaisheng">@hanlaisheng</a>）</sub></p>