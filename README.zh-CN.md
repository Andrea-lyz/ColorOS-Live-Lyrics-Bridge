# ColorOS Live Lyrics Bridge

[![构建 Debug APK](https://github.com/Andrea-lyz/ColorOS-Live-Lyrics-Bridge/actions/workflows/build-debug.yml/badge.svg)](https://github.com/Andrea-lyz/ColorOS-Live-Lyrics-Bridge/actions/workflows/build-debug.yml)
[![最新版本](https://img.shields.io/github/v/release/Andrea-lyz/ColorOS-Live-Lyrics-Bridge)](https://github.com/Andrea-lyz/ColorOS-Live-Lyrics-Bridge/releases/latest)

语言：[English](README.md) | 简体中文

<p align="center">
  <img src="GIF.gif" alt="ColorOS 锁屏歌词演示" width="360">
</p>

让更多音乐 App 的歌词，出现在 ColorOS / OPlus 自带的锁屏歌词页面里。

它不是一套盖在锁屏上的悬浮窗，而是把播放器的完整歌词交给系统原生界面显示。这样既能保留 ColorOS 的锁屏风格、切歌动画和息屏显示，也能补上逐字高亮、翻译和外观设置。

> 当前正式版本：**v5.3.0**（[更新说明](.github/release-notes/5.3.0.md)）。

## 主要功能

- 在 ColorOS 原生锁屏和 AOD 页面显示完整歌词。
- 支持普通逐行歌词、逐字高亮和双语翻译；具体效果取决于播放器能提供什么数据。
- 可选 Salt Player 式字符上浮动画会跟随揭示前沿；开启“普通逐行歌词进度”后，普通逐行歌词也可使用该效果。
- 长歌词会自动换行或平滑浏览，不会为了塞进一行而缩成很小的字。
- 可分别调整实时高亮、当前行未高亮、实时翻译/进度、非实时正文/翻译亮度，以及上下边缘渐隐和非活动行额外淡化。
- 还可调整颜色、光晕、模糊、字号、字重、对齐、缩放和动效；歌词之间与同一句内部换行的间距可以分开设置。
- 内置“默认、柔和、醒目、极简”四种风格，设置时可以直接预览。
- 可按播放器记住翻译开关，也可以清理歌词开头的歌名、制作人员和版权信息。
- 歌词显示时可以保持屏幕常亮，也可以设置一个自定义的亮屏时长。
- 保留系统媒体卡片的上一首、播放/暂停、下一首等原有操作。
- 针对切歌、暂停恢复、AOD 切换、重复歌词和中日文长句做了专门处理。
- 自带管理应用：首页、商店、外观、状态四个标签，首次使用有设置清单；桌面图标可在首页隐藏。
- Provider 商店：签名目录，下载校验后交给系统安装器；显示每个 Provider 是否已在 LSPosed 启用，专属 Provider 可一键申请作用域；可选的更新提醒默认关闭。
- 状态页按功能显示是否生效及原因；某项增强多次出错时会单独暂停并回退到官方效果，不影响其他功能。

可选的动态封面：在 Bridge 商店中安装
[动态封面 Provider](https://github.com/Andrea-lyz/ColorOS-Live-Lyrics-Providers/blob/main/artwork-provider-am/README.md)，
并在 Bridge「外观 → 动态封面」中选择、授权后，锁屏歌词小封面与大封面会播放当前歌曲的方形动态封面；
C17 还支持同步镜像动态背景与封面取色光晕。动态封面的帧率可在 10–30 fps 之间调节：调低更省电，
调高更流畅（默认 30 fps，即视频原帧率）。不安装 Provider 时锁屏保持官方静态封面，AOD 始终使用静态封面。

## 使用前先确认

这个模块适合满足以下条件的设备：

- 已 Root，并安装支持 **libxposed API 102** 的 LSPosed / LSP 管理器。
- 系统本身带有 ColorOS / OPlus 原生锁屏歌词页面。
- 愿意在系统更新或播放器大版本更新后，重新确认兼容性。

项目最低 Android API 为 26，但这不等于所有 Android 8.0 以上设备都能使用。真正决定是否兼容的是手机上的 OPlus SystemUI 实现。5.0 在 ColorOS 17（PJZ110）上完成设备验收；SystemUI 16.99.12 / 17.99.02 与 SystemUIPlugin 16.001.002 / 17.000.002 的其他已知构建做了静态兼容核对，其他型号未验证。5.2.1 起适配 ColorOS 17.0.2（17.0.2.300，SystemUI 17.99.02.1020），并在同一台手机上完成设备检查。一加、OPPO、真我等设备即使系统名称相近，也可能因为 SystemUI 版本不同而表现不同。

如果系统原本没有锁屏歌词页面，本模块不会另外创建一个悬浮歌词窗口。

## 架构与播放器适配

Bridge 只运行在 `system` / `com.android.systemui`，不再进入播放器进程，也不再接收 Provider 私有广播。独立 Provider 在目标播放器进程内把歌词写入播放器自己的 `MediaSession` / `MediaMetadata["lyricInfo"]`；Bridge 只消费这份 ColorOS 原生数据并提供样式、逐字渲染、翻译按钮、AOD 和兼容增强。

Provider 与 Bridge 可以独立安装：

- 只安装 Provider：ColorOS SystemUI 可直接消费播放器的原生 `lyricInfo`。
- 额外安装 Bridge：在原生链路之上增加通用增强；不会再次提交一份歌词。
- 每个 Provider 都是使用 libxposed API 102 与静态作用域的独立 Root / LSPosed 模块，在 Bridge 商店中按各自版本安装和更新。

| 播放器 | Provider 模块 | 歌词能力 |
| --- | --- | --- |
| Salt Player | `player-salt` | 逐字、翻译、公开翻译 CustomAction |
| ConePlayer / 光锥音乐（正式版、Google Play 版） | `player-cone` | 完整时间轴、翻译、公开翻译 CustomAction |
| 酷我音乐 | `kuwo-music` | 官方 `lyricInfo` 追加逐字与翻译 |
| LX Music（ToSide / Walnut） | `player-lx` | 逐字、翻译、蓝牙歌词身份与封面兼容 |
| Poweramp | `player-poweramp` | 同目录 `.lrc` / 内嵌标签、翻译 |
| 酷狗音乐 / 酷狗概念版 | `player-kugou` | 官方 payload 追加逐字与 type-1 翻译 |
| QQ 音乐官方版 | `player-qq` | 官方 payload 追加逐字与翻译；QQ HD 不在范围 |
| 网易云官方版 / 荣耀版 / 修改版 9.0.40 | `player-netease` | 官方追加或按运行 profile 构造逐字与翻译 |
| Apple Music | `player-apple` | JNI TTML 逐字与翻译 |
| Spotify | `player-spotify` | Color Lyrics 逐行或逐字；不支持翻译 |
| 汽水音乐 | `player-qishui` | 宿主 TrackLyric / 缓存回退，逐字与翻译 |
| 通用播放器 | `universal-provider` | 在设置 App 中选择目标 MediaSession 播放器；由 system_server 统一补全歌词 |
| Readify AI | `player-readify` | 在线朗读的事件驱动句子窗口（见下文） |

通用播放器 Provider 只运行在 `system_server`，在其设置 App 中选择目标播放器。使用它时请关闭
播放器的蓝牙歌词、车载歌词或类似功能；这些会覆盖标题的路径当前不能同时启用。播放器更新后，
私有歌词接口仍可能变化。上表表示当前代码与验收范围，不代表未来所有播放器版本永久兼容。

Metrolist 自 5.0 起不再提供专属 Provider，建议改用通用播放器 Provider。

### 通用播放器 Provider

`Provider-Universal` 面向没有专用适配、但能正常创建 Android `MediaSession` 的播放器。它不是
“全应用自动 Hook”：模块只驻留在 `system_server`，只有在 Provider 设置 App 中由用户勾选的包才会
进入观察、取词与 metadata 补全链路；未勾选的音乐、视频和其他媒体 App 不会被改写。

安装后先打开 **Universal Player Provider**，在播放器列表中选择目标 App，再按需要调整歌词来源
优先级、逐字、翻译、原始歌词和调试选项。它会保留宿主已有 metadata，并只把标准
`MediaMetadata["lyricInfo"]` 附加到选中的当前 MediaSession；安装 Bridge 后仍由 Bridge 负责
SystemUI 的外观、AOD 和翻译按钮增强。

请不要同时对同一播放器启用专属 Provider 与通用 Provider。部分播放器的蓝牙歌词、车载歌词会把
当前歌词行写入媒体标题；请关闭这类功能，否则冷启动首曲、匹配、缓存和切歌识别可能不可靠。遇到
问题时附上已脱敏的 Provider/Bridge 日志、目标包名和复现步骤，不要上传完整歌词、cookie、token
或私人媒体路径。

Bridge 已为 Halcyon（`com.ella.music`）、Flamingo（`yos.music.player`）、QZ Music
（`love.qz.music`）、PrismMusic（`com.lg.sllocalmusic`）和 Melox（`com.melox.player`）提供纯包名的 SystemUI 歌词入口、
媒体历史与 AOD 兼容。这不是歌词来源白名单：播放器仍必须从自己的 MediaSession 发布
标准 `lyricInfo`，旧的应用内 v4 广播不会被接收，也不需要额外 Provider APK。

## 安装

1. 安装 `ColorOS-Live-Lyrics-Bridge-<版本>.apk`，在 LSPosed 中启用，作用域保持 `system` 与 `com.android.systemui`。
2. 打开 Bridge（桌面图标或 LSPosed 模块设置），在“商店”中安装自己播放器对应的专属 Provider，或通用播放器 Provider。
3. 在 LSPosed 中启用该 Provider：专属 Provider 可在商店卡片上一键申请作用域，只勾选对应音乐 App；通用播放器在其设置 App 中选择目标播放器。
4. 重启目标播放器与 SystemUI；首次安装或改变作用域后建议重启手机。
5. 不要同时让旧词幕 Provider 与本项目的 Provider hook 同一播放器。

自 5.0 起，Bridge Release 只包含 Bridge APK；Provider 由 Providers 仓库按各自版本发布，并通过 Bridge 商店的签名目录分发。

从 3.8.x 升级时，请先阅读[迁移指南](docs/4.0/MIGRATION-3.8-TO-4.0.zh-CN.md)，其中列出
新旧 applicationId、准确 Provider scope、不再支持的播放器、配置备份与降级边界。
需要词幕 Provider 时，从
[LyricProvider 原项目](https://github.com/tomakino/LyricProvider) 获取；词幕显示/产品问题
向原项目反馈，不由 Bridge 或 Provider 仓库受理。

## 怎么设置外观

打开 Bridge（桌面图标或 LSPosed 模块设置），在“外观”标签进入歌词外观设置。

你可以先选一个风格预设，再按喜好微调。修改时只会更新预览，点击“应用并保存”后才会真正应用到锁屏。设置页还提供：

- 独立的“歌词亮度与渐隐”页面：实时/未高亮/翻译/翻译进度亮度、非实时正文与翻译跟随或独立亮度、RecyclerView 原生上下渐隐开关/长度、非活动行额外淡化；
- 播放器翻译默认值和翻译按钮记忆；
- 歌词开头信息清理；
- 普通逐行歌词进度与翻译进度；
- 字符上浮动画：未唱字符沉在基线下方，揭示前沿经过时升到正常基线并停住（Salt Player 式），幅度可调，默认关闭；逐字歌词生效，开启普通逐行歌词进度后普通逐行歌词同样生效，息屏低帧率下自动关闭；
- 长歌词纵向浏览与长翻译横向滚动；
- 60 / 90 / 120 Hz 歌词刷新上限；
- “歌词显示时保持屏幕点亮”和自定义时长。

设置页里的刷新率只限制歌词绘制，不会强制屏幕一直以高刷新率运行。

默认、柔和、醒目、极简四套预设会显式设置新增亮度与渐隐字段；任一预设管理的颜色、排版、动效、亮度或渐隐参数发生偏离后，都会识别为“自定义”。柔和与醒目保留旧版随模糊/缩放启用的 90% 非活动行淡化，默认与极简关闭额外行淡化。

“外观”标签中提供独立的“Bridge 配置备份与恢复”入口。它会备份和恢复 Bridge 的两个配置域，覆盖主 UI、全局/逐播放器翻译设置、开头清理规则与逐曲修正、调试设置和设置页语言；页面内也提供二次确认后的全量重置。schema v3 无法保证无损降级：旧 codec 可能拒绝已保存配置，因此降级前应先创建完整 Bridge 备份，并准备在旧版中重置设置。

完整默认值、预设矩阵、迁移规则与降级边界见 [Bridge 4.0 歌词亮度与渐隐设置说明](docs/4.0/LYRIC-VISUAL-CONTROLS.md)。

## 常见问题

### 安装后完全没有歌词

先打开 Bridge 的“首页”和“状态”标签：确认 Bridge 模块在运行、对应 Provider 已在 LSPosed 启用，并查看各功能未生效的原因。再确认系统原生锁屏歌词页面存在、Bridge 使用推荐作用域。完成后强行停止音乐 App；如果仍无效，再重启手机。

### 有普通歌词，但没有逐字或翻译

这通常表示当前播放器或当前歌曲只提供了逐行歌词。逐字和翻译不能凭空生成；它们取决于歌词源本身是否包含对应数据。Spotify Provider 当前就是仅原文歌词。

### 切歌后还是上一首，或显示“暂无歌词”

请先在商店中把 Bridge 和所用 Provider 都更新到最新版本，并确认同一播放器只启用了一个 Provider（专属 Provider 与通用播放器 Provider 二选一）。随后强行停止播放器并重启系统界面；涉及作用域变化时直接重启手机。

### 系统更新后失效

ColorOS 的锁屏歌词属于厂商私有 SystemUI 功能，系统更新可能改变内部结构。请在 [Issues](https://github.com/Andrea-lyz/ColorOS-Live-Lyrics-Bridge/issues) 中附上手机型号、系统版本、SystemUI 版本、播放器版本和 LSPosed 日志。

### 会不会修改音乐文件或上传歌词？

Bridge 只读取本机播放器 MediaSession 中的原生歌词并增强 SystemUI 显示，不会修改音乐文件。是否联网获取歌词取决于对应播放器或 Provider 的实现。

## 给播放器开发者

如果你的播放器已经有完整时间轴歌词，推荐直接发布公开的 `MediaMetadata["lyricInfo"]` 数据。这样用户只需安装 Bridge，不必再安装专用 Provider，播放器本身也不需要依赖模块 APK。

- [播放器接入协议（中文）](docs/PLAYER_INTEGRATION.zh-CN.md)
- [Player integration protocol (English)](docs/PLAYER_INTEGRATION.md)
- [Provider 适配技术指南](https://github.com/Andrea-lyz/ColorOS-Live-Lyrics-Providers/blob/main/docs/4.0/PROVIDER-ADAPTATION-GUIDE.zh-CN.md)
- [3.8.x → 4.0 迁移指南](docs/4.0/MIGRATION-3.8-TO-4.0.zh-CN.md)
- [Bridge 与 LyricProvider 的职责说明](docs/LYRIC_PROVIDER_BRIDGE.zh-CN.md)

## 本地构建

需要 JDK 21。项目输出仍使用 Java 17 字节码，以保持 Android 兼容性。

```powershell
.\gradlew.bat :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
.\scripts\validate-release-contract.ps1 -ProviderRepoRoot ..\ColorOS-Live-Lyrics-Providers
```

Debug APK 位于 `app\build\outputs\apk\debug\app-debug.apk`。

## 支持项目

如果这个项目对你有帮助，欢迎通过微信或支付宝支持后续适配。

<p align="center">
  <img src="PY_QR.png" alt="微信和支付宝支持二维码" width="600" height="400">
</p>

## 开源协议与致谢

Copyright 2026 Andrea-lyz。本项目采用 [Apache License 2.0](LICENSE) 开源。

项目使用 [Accompanist Lyrics Core](https://github.com/6xingyv/accompanist-lyrics-core) 解析时间轴歌词；可选 Provider 基于 [tomakino/LyricProvider](https://github.com/tomakino/LyricProvider) 生态扩展。感谢相关项目的作者与贡献者。

同时感谢 [Lyrico](https://github.com/Replica0110/Lyrico) 与
[Lyrico-Plugins](https://github.com/Replica0110/Lyrico-Plugins) 在本地音乐元数据、歌词管理和
插件化歌词源方面提供的开源工作与启发。

Android、ColorOS、OPlus、LSPosed 以及各音乐 App 名称的商标权归各自权利人所有。本项目与这些产品的官方团队没有隶属或背书关系。

## Readify 句子窗口

Readify 在线朗读适配及事件驱动高亮见 [协议与验证说明](docs/SENTENCE_WINDOWS.md)。需要在商店中安装 Readify Provider；Bridge 的系统作用域不变。
