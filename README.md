# 掌勺 · 离线菜谱

> 把菜谱、步骤图、计时器和**离线语音**一起装进手机：不联网也能看、能听、能计时，连系统语音包都不用装。

- 版本：2.0.1（2.0 起内置 Matcha-TTS 中文语音引擎）
- 内置 51 道家常菜（每道都有步骤图、步骤要点、贴士和翻车点）
- 同时提供两种形态：**安卓 App**（`android/`）和**网页版 / PWA**（根目录的 `index.html`）

## 功能

| 模块 | 说明 |
|---|---|
| 菜谱 | 51 道内置菜谱，按分类/关键词查找；支持导入自己的菜谱，导出/导入 JSON 备份 |
| 步骤 | 一步一屏，配步骤图；长文本自动排版，不横向溢出 |
| 做菜模式 | 全屏大字 + 屏幕常亮；翻到哪一步念到哪一步；步骤倒计时到点响铃 + 震动 |
| 计时 | 多个计时器并行；App 里交给系统闹钟排程，切后台/锁屏也准点响 |
| 食材图谱 | 看这道菜和别的菜共用哪些食材 |
| 离线语音 | 内置 Matcha-TTS + Vocos（约 125MB 模型），纯本地推理、不联网、无网络权限 |
| 适老 | 三档字号、高对比度、语速三档（慢 / 正常 / 快）、试试听 |
| 完全离线 | 菜谱、图片、语音全部打包在 App 内；只有"看视频"外链需要联网打开 |

## 语音引擎（2.0 重做）

1.9 的 Piper 小模型 + 82 段预录 mp3 + 系统 TTS 已全部删除，换成：

- **模型**：Matcha-TTS 中文（`model-steps-3.onnx`，72MB）+ Vocos 22kHz 声码器（51MB），sherpa-onnx 在手机上 CPU 推理
- **断句**：只在标点处断；第一段在第一个逗号（≥8 字）就断开抢先出声，之后逗号攒够 12 字再断；每段 ≤46 字并强制补句末标点，不吞尾字
- **不裁静音**：只做 1.2 倍增量和段首尾 3ms 淡入淡出，保留字头气声（"听不清"的主因）
- **流式播放**：AudioTrack 边算边播；非阻塞写入 + 卡死检测，停止/打断下一轮立刻生效
- **单线程合成队列**：朗读分段与下一步预取排同一条队（native 引擎不可并发），停止时取消未开始的分段
- **预取**：念当前步时顺手把下一步合成好，翻页首音 ~14ms（命中缓存）
- **厨房词表**：在 6.6 万条基础词表上补了 1736 条菜谱词（焯水、爆香、蛤蜊…），多音字更准

详细调研、根因和实测见 [`语音引擎说明.md`](./语音引擎说明.md)，压测结果见 [`压力测试报告.md`](./压力测试报告.md)。

## 目录结构

```
index.html                 网页版（单文件：样式、逻辑、51 道内置菜谱数据都在里面）
sw.js / manifest.webmanifest / icon-*.png   PWA 离线缓存与图标
assets/                    菜谱图片（网页版用）
截图-语音设置.png          App 设置页语音区块截图
语音引擎说明.md             TTS 选型、旧版问题根因、改动与维护
压力测试报告.md            渲染 / 大数据量 / 语音队列 / 打断风暴等压测记录
时长与热量校核表.md        菜谱时长与热量核对
android/                   安卓工程（不依赖 Gradle）
  AndroidManifest.xml      minSdk 21 / targetSdk 34，无网络权限
  build.ps1                一键构建脚本：aapt2 → javac → d8 → 写 assets/jniLibs → zipalign → 签名
  java/com/zhuoshao/app/
    MainActivity.java      WebView + 原生桥（存文件、外链、剪贴板、常亮、做菜模式、闹钟、语音）
    OfflineTtsEngine.java  内置离线语音引擎（sherpa-onnx，流式播放）
  assets/
    index.html / sw.js / 图标   与根目录同步的前端
    assets/                菜谱图片（App 内置）
    tts2/                  语音模型：model-steps-3.onnx、vocos-22khz-univ.onnx、词表、FST
  jniLibs/                 sherpa-onnx / onnxruntime 的 .so（arm64-v8a、armeabi-v7a、x86_64）
  res/                     图标、主题、字符串
  tts-tools/               厨房词表构建脚本（pinyin-pro + segmentit）与基础词表
```

## 下载安装包

到 [Releases](https://github.com/hanlaisheng/zhuoshao/releases) 页面下载 `zhuoshao-2.0.1.apk`（约 147MB，arm64-v8a + armeabi-v7a，安卓 5.0 及以上）。

## 构建安卓 App

需要：Windows + PowerShell 7、Android SDK（build-tools 34、platforms/android-34）、JDK 17。

```powershell
cd android
.\build.ps1 -Sdk "D:\Android\Sdk" `
            -JavaHome "C:\path\to\jdk-17" `
            -OutName "掌勺-2.0.1.apk" `
            -Abis "arm64-v8a,armeabi-v7a"
```

- 输出在 `android/` 的上一级目录；`-Abis` 默认 `arm64-v8a,armeabi-v7a`（真机）；只给模拟器测速可传 `x86_64`。
- 首次构建若没有 `android/keystore/zhuoshao.jks`，脚本会自动生成一个测试签名；正式发布请换成你自己的 keystore（`android/keystore/` 已在 `.gitignore` 中）。
- 仓库不带 APK（成品约 147MB，超过 GitHub 单文件 100MB 限制），请按上面步骤自行构建。

## 网页版

直接用浏览器打开 `index.html` 即可（走浏览器自带的 `speechSynthesis` 朗读）。
部署到任意静态托管（如 GitHub Pages）后，首次打开会被 Service Worker 缓存，之后断网也能用。

## 修改读音 / 换模型

- 改 `index.html` 文案后运行 `node android/tts-tools/build_lexicon.js` 重新生成 `android/assets/tts2/lexicon.txt`，再打包。
- 手工加词：往 `android/assets/tts2/lexicon.txt` 追加 `词 chao1 shui3`（拼音带声调数字，ü 写 v，轻声不带数字）。
- 换模型：替换 `android/assets/tts2/` 下的文件，并改 `OfflineTtsEngine.build()` 的配置。

## 第三方组件

- [sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx)（Apache-2.0）：端侧语音推理框架，`android/java/com/k2fsa/sherpa/onnx/` 为其 Java 绑定，`android/jniLibs/` 为其预编译库
- Matcha-TTS 中文模型与 Vocos 22kHz 声码器（来自 sherpa-onnx 模型库，遵循其各自开源许可）
- 词表构建用到 [pinyin-pro](https://github.com/zh-lx/pinyin-pro)（MIT）与 segmentit（MIT）
- 菜谱文字与图片仅用于个人学习与自用

## 数据与隐私

- App 不申请网络权限，所有数据（自定义菜谱、收藏、设置）只存在本机。
- 换手机前在「我的 → 数据管理」导出 JSON 备份。