# 弥乐 · MeloX Android

Apple Music 风格的开源 Android 音乐播放器。用一个播放器听网易云音乐、管理已下载歌曲，也可以按需接入其他音源。支持逐字歌词、悬浮歌词和 AutoMix，不需要 Root。

**[下载最新版 APK](https://github.com/MeloX-Third/MeloX-Android/releases/latest)** · **[帮助文档](https://md.lladlam.top/)** · [English](README.en.md)

支持 **Android 7.0 及以上**。大多数近年的手机选 `arm64-v8a`；只有 32 位 ARM 设备才选 `armeabi-v7a`。

这是你能在安卓上用到的**像** iOS 的应用，**之一**；

这是首个支持**所有主流音乐源**的三方客户端；

支持拓展各种自定义音源。

我们相信，**这个世界不会永远是强者恒强，后来者总有机会！**

## 安装与上手

- **下载：** [0.8.1 正式版](https://github.com/MeloX-Third/MeloX-Android/releases/tag/0.8.1)（`versionCode 33`）。大多数手机选择 `arm64-v8a`，32 位 ARM 设备选择 `armeabi-v7a`。
- **先听歌：** 打开后可先跳过登录；想同步网易云收藏和歌单，再登录对应账号。其他音源可按需在「设置 → 音乐服务」配置，部分服务需要单独登录或导入插件。
- **从旧版升级：** 同签名的正式版可覆盖安装。不要用 `dev-latest` 开发版覆盖正式版，两者签名不同。遇到安装或播放问题，先看 [帮助文档](https://md.lladlam.top/)。

## 0.8.1 更新亮点

- **歌单迁移**：在设置中把歌单复制到其他已登录的音乐服务。未匹配的歌曲会跳过，原歌单不变。
- **AutoMix**：保留下一首前奏，根据节拍、乐句和响度调整转场。分析请求标准音质，播放仍按所选音质协商。
- **播放器**：开合中途可反向拖动，改善队列恢复，修复歌单「更多」闪退。B 站视频封面默认关闭，仅前台播放，可单独限制为非计费网络。
- **共享歌词**：支持逐行投稿，手动上传前可确认当前版本，也可标记错版或撤回。

[中英文发行说明与 SHA-256](docs/releases/0.8.1.md) · [更新日志](CHANGELOG.md)

## 你能用它做什么

- **看歌词：** 逐字点亮、伴唱、翻译，以及系统歌词和悬浮歌词；部分设备支持 HDR 高光。
- **听歌和整理歌单：** 网易云音乐、已下载歌曲、队列、收藏、批量下载和离线播放；音源与账户的权限决定可用曲目和音质。
- **按自己习惯播放：** AutoMix、均衡器、睡眠定时和多种音频输出；系统歌词样式、液态玻璃效果等会随 Android 版本或设备变化。

## 实机预览

| 主页 | 资料库 | 逐字歌词 |
|:---:|:---:|:---:|
| <img src="docs/screenshots/01-home.jpg" width="220" alt="弥乐主页"> | <img src="docs/screenshots/02-library.jpg" width="220" alt="弥乐资料库"> | <img src="docs/screenshots/05-lyrics-portrait.jpg" width="220" alt="弥乐逐字歌词"> |

以上为 0.7.5 的实机截图。[查看更多截图](README.zh-Hans.md#实机截图) · [更新日志](CHANGELOG.md)

## 问题反馈

先查 [帮助文档](https://md.lladlam.top/)。仍有问题，欢迎到 [GitHub Issues](https://github.com/MeloX-Third/MeloX-Android/issues) 反馈，附上 **弥乐版本、手机型号、系统版本和复现步骤**。也可以在 [QQ 群](https://qm.qq.com/q/wbhFQxj7mo) 或 [Telegram](https://t.me/+Eiy42NxIVNUwOWU1) 交流。无法使用 GitHub 时，可发邮件到 `lladlam@outlook.com`。

必要时可在「设置 → 关于」底部导出日志。日志可能包含账号状态、曲目信息或请求地址，发出前请先检查并遮盖隐私。

## 关于本项目

弥乐是 [MeloX](https://github.com/youshen2/MeloX) 的原生 Android 移植版，使用 Kotlin、Jetpack Compose 和 Media3。iOS / macOS 原版由 [youshen2](https://github.com/youshen2) 开发，和 Android 版由不同维护者维护。另有 [Windows](https://github.com/MeloX-Third/MeloX-Windows)、[Linux](https://github.com/MeloX-Third/MeloX-Linux) 和 [Wear OS](https://github.com/MeloX-Third/MeloX-Watch) 项目。

弥乐是非官方项目，与 Apple、网易云音乐、小米等无隶属或授权关系。第三方音源和服务的可用性随接口、地区与设备变化；请遵守当地法律、版权和相关服务条款。

## 构建与贡献

开发环境、Gradle 步骤、APK 签名指纹和目录结构见 [开发与构建说明](README.zh-Hans.md#运行环境)。维护者欢迎与音乐播放或使用体验相关的修复和改进。请先 Fork，再向本仓库的 **`contributor`** 分支提交 PR；涉及界面或交互时，请附实机截图或录屏。详见 [贡献指南](README.zh-Hans.md#贡献指南)。

## 许可证与鸣谢

项目按 [GPLv3](LICENSE) 发布。感谢上游 MeloX、Glasmio、MeiloX 及其他开源项目的贡献和参考，也感谢所有贡献者与赞助者。[完整依赖与鸣谢](README.zh-Hans.md#开源项目与特别鸣谢) · [赞助致谢](README.zh-Hans.md#赞助致谢)
