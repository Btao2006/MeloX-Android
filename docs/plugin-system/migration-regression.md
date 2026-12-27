# 音源迁移回归测试

在同一台构建机上将旧版和待验证版的 11 个插件分别放入 `older/` 和 `bundles/`。每个目录每个音源只保留一个 `melox-<slug>-<数字版本>.melox-plugin`。从 Android 项目的 android 目录运行以下命令。

```sh
MELOX_MIGRATION_FIXTURES=/absolute/path/to/fixtures ./gradlew :app:testDebugUnitTest \
  --tests '*PluginManagerTest.migrationArchivesPreserveLegacyRowsAndStayIndependentOfNativeFactories'
```

没有配置环境变量时该用例会跳过。配置后，缺包、版本重复或包声明的音源身份不符都会失败。检查报告时确认此用例没有跳过。

用例使用真实归档和内存仓库。在没有内置音源工厂的环境中安装旧包、启用、更新、重建管理器、恢复、停用、卸载并重装。每次校验都使用相同编号的旧版与插件歌曲，检查收藏反序列化、播放队列身份及下载索引键。此测试不执行插件脚本，也不修改用户数据库。

设备测试使用 `com.lladlam.melox.core.plugin.PluginRcDeviceRunner`，指定 `-e migration true`。先在调试应用的缓存目录放入 `migration/old/<slug>.melox-plugin` 和 `migration/new/<slug>.melox-plugin`。此路径会启动插件运行时，核对插件声明的方法。账号授权、在线播放与真实旧版应用覆盖升级仍需分别验证。

测试通过不会自动授权插件访问旧账号、改写收藏或删除歌单。

## APKSim 与真实隔离服务

构建测试 APK 时可指定 `-PmeloxEmulator=true -PmeloxTestInstrumentationRunner=androidx.test.runner.AndroidJUnitRunner -PmeloxMigrationAssets=/absolute/path/to/test-fixtures`。只在该目录的 `migration/old`、`migration/new` 下放入受信的构建产物，文件名均为 `<slug>.melox-plugin`。这些文件仅打入测试 APK。

- `PluginMigrationArchiveTest.bundledQuickJsUpgradeWithoutBinder` 在测试进程执行打包的 QuickJS 脚本，核对方法声明和持久化安装状态。它不调用宿主网络或账号接口。
- `PluginMigrationArchiveTest.upgradePreservesLegacyAccountSlots` 使用独立的测试存储验证 Bilibili、QQ 音乐、酷我、网易云、酷狗、酷狗概念版、Spotify 和汽水的旧字段读取、保留和登出失效。不会读取真实用户的账号。
- `PluginMigrationArchiveTest.upgradesAndRestoresInstalledArchives` 走正式隔离服务。必须在支持隔离 UID 的 Android 环境运行。APKSim 0.101.0 把服务和应用运行在同一个进程，无法验证该边界。

## 账号保留范围

宿主保留旧账号存储。关联时校验源、插件包摘要、认证方式与目标域名。凭据仍由宿主管理。更换插件包后需重新关联。关联权限不应当作原生媒体桥或歌单写入桥的审核凭据。未能打开加密存储时保留原文件及共享密钥，本次进程的临时更改不能保证跨重启保存。

## 无账号在线验收

在带测试资源的 AndroidJUnitRunner 构建上运行 `-e guestOnline true -e class com.lladlam.melox.core.plugin.GuestSearchOnlineTest`。用例只执行与宿主目录审核记录匹配的测试包，通过 QuickJS、宿主 HTTP 代理和正式歌曲解析器检索“晴天”。每个音源应返回 1 至 5 首歌曲，且所有歌曲的音源标识必须匹配。仅允许匿名请求，禁止凭据和登录 Cookie，插件临时存储在每个用例后丢弃。此项不验证正式 Binder 隔离、播放、下载或真实登录。

Spotify 搜索需要账号，Jellyfin 需要指定服务器，本地音源需要设备曲库。这三项不计入匿名在线搜索通过数。

APKSim 0.101.0 可以用 `instrument.py --workers 2 --test-timeout 300` 并行运行不同测试单元。模拟器会让同一应用的隔离服务共享宿主 UID，因此正式回包会被拒绝。请勿为模拟器关闭宿主身份核验。
