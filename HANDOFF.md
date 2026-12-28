# 任务交接单（HANDOFF）

## 最新交接：2026-12-27 综合修复进行中（源码已收尾，待云端验证，未提交）

本轮从 `main` / `f2aa2bb` 接手，保留原有未提交改动。当前工作树仍未提交；已做 `git diff --check` 和针对性源码静态复查，但尚未做 Gradle 构建、单元测试或 ApkSim 验收。Instabox 包装连续返回 `Connection refused`，恢复后必须优先补云端验证。持续约束：不在手机本地编译，未经用户明确要求不提交、不推送、不发布、不回传 APK。

### 本轮已完成或已接线的改动

- **歌单排序持久化：** `LibraryScreen.kt` 的排序从 Compose 局部 `rememberSaveable` 改为按 `library_playlist_sort:<sourceId>:<playlistId>` 读取和写入 `MeloXSettingsPreferences`，无源默认 `netease`；菜单选择立即写入。新增 `MeloXPlaylistSortPreferenceTest` 覆盖音源、歌单 ID 和实际枚举值隔离。
- **强制 Apple Music 播放器：** 删除设置页 `player_shell` 选择；`MeloXSettingsPreferences` 忽略旧值并固定 `AppleMusic`；Classic 场景源码已删除，宿主中的临时 Classic 分支及相关源引用已清理。
- **新安装默认亮度 100% → 80%：** `MeloXSettingsPreferences` 运行时默认和读取默认改为 `.8f`，设置页面滑杆默认改为 `.8f`；已有持久化值仍优先。
- **暂停饱和度 25% 降低：** `MeloXFlowingLightBackdrop.kt` 使用 `animateFloatAsState(tween(360))`，播放目标 `1f`、暂停 `.75f`；CPU、静态、GPU、预热共享饱和度纯函数，渲染循环和 VisualStore 键使用持久化 `userSaturation`，并把 `reduceMotion` 纳入 effect/key。
- **封面流光有效缓存：** `MeloXFlowingLightVisualStore` 拒绝发布 Fallback；预热失败不写入蓝紫占位；GPU 快照恢复 palette/phase/energy 等元数据，即使没有 CPU pixels 也可首帧恢复；新增 Fallback、GPU 无像素、reduce-motion key 和饱和度回归测试。
- **封面调色板有效缓存：** `ArtworkDynamicPalette` 与 `MeloXDetailPalette` 在内存缓存外增加 SharedPreferences 磁盘缓存，只写成功结果，不写 Fallback。
- **歌单详情封面就绪触发：** `LibraryScreen.kt` 增加 `artworkReadyRevision`，Hero 的 `AsyncImage.onSuccess`（及 error 回调）递增 revision，并让 `paletteFor` effect 以 `(coverUrl, artworkReadyRevision)` 重启；`MeloXDetailPaletteProvider.paletteFor` 改用 `context` 参数。
- **括号伴唱自动识别：** `MeloXIOSLyricsPanel` 始终调用 `withQqBracketBackingVocals()`，不再读取开关；运行时兼容默认值改为 `true`，设置页手动开关移除；`QqBracketBackingTest` 新增连续三行括号回归测试。
- **歌词等待、焦点与逐字扫亮：** 间奏起点纳入上一行全部伴唱结束时间；closing 的 dot/gap progress 现在有界且防零时长；handoff focus 优先 waiting/clock focus；`sweepRows()` 按物理位置合并相邻同方向字形并保留 bidi run 分区，补了跨 bidi 的回归测试；完整排版的英文/混排行使用 `ShapedLyricMask` 并按 `remember(layout, blurMask)` 重建。
- **资料库 Glasmio：** 现有资料库主骨架、错误态、下载页和详情顶栏均运行在全局 `MeloXGlasmioPageBackdropHost` 或本页录制层内；未发现新增独立的自录制玻璃环。仍需云端截图确认采样范围。

### 仍未完成（下一步优先）

1. Instabox 恢复后同步当前工作树，运行 `git diff --check`、限定 UI/core.plugin/core.lyrics 单测和 `:app:assembleDebugPerf -PmeloxEmulator=true`；构建通过后再做 ApkSim 静态截图验收。
2. 用测试结果确认排序、流光缓存/GPU 恢复、饱和度、间奏 progress、歌词 focus、跨 bidi sweep 和 shaped blur；若有编译错误先修复，不要在手机本地编译。
3. 云端截图重点检查：暂停→恢复、重进播放页、无封面/取色失败、GPU 流光、浅色背景歌词亮度、英文/混排模糊及间奏 closing。
4. 继续检查资料库下载/错误/二级页的玻璃采样矩形，确认没有采样自身；必要时用 ApkSim 补截图，不扩大功能范围。
5. 研究并对齐 Apple Music 歌曲过渡 UI 行为；此项尚未改动。
6. 仅用 Instabox 做静态检查、单元测试、DebugPerf 构建和 ApkSim 验收；本轮未提交、推送、发布或回传 APK。

## 历史交接：歌词亮度与未播放模糊修复（用户真机反馈，未提交）

- 用户已拿到前版并反馈：未播放歌词比原来亮、相邻几行被提亮、浅色背景下高亮和光晕过曝、部分未播放英文不模糊。明确要求**恢复之前的亮度逻辑、不要恢复旧版普通叠加**，封面流光混色此次不用改。前版已通过快进合并的 36 笔提交推送到 `origin/main`，HEAD `f2aa2bb`。当前工作树在 `main`，仅四个歌词源码文件有未提交修复；未推送、合并或打新标签。下面“已实施”及“未推送”记录的是前一轮状态。
- **亮度：** 从 `f6a84d0` 的旧歌词面板恢复 `sourceDistanceOpacity`、`sourceEmphasis` 和原行增益公式；离焦行随距离衰减、拖动预览其它行回到 `.62`。恢复 `timedUnplayedAlpha`（相邻行亮度 / 当前行增益比，预览时使用绝对亮度），贯穿带注音分行、伴唱和主唱。遮罩的未开始半透明值改为该行传入的未播放系数，不再固定 `.2`。新 `lyricRowGain` / `lyricUnplayedGain` 单测覆盖每行透明度、当前行相对未唱比例及拖动预览；行级焦点过渡仍 120 ms。**`lyricLight` 仍在列表根、没有删除 `ADD`。** 行增益是像素的预乘系数，浅背景最终观感可能仍比旧普通合成亮。
- **光晕：** 扫亮前沿仍按连续线性遮罩走，不用旧缓亮曲线。长音光晕及普通光晕仅恢复旧 `sourceGlowRevealProgress` 的裁切进度，光晕画在字形隔离层内，被同一连续带遮住。形状和整行增益独立于渐变；关闭动效仍可保留逐字遮罩，见已有参数。未扩大加色层覆盖插件/按钮，也未改封面组件或取色持久化默认值。
- **模糊：** 此前复杂文字/混排回退整段排版时，非逐字分支遗漏 `blurMask`，含英文的行绕开模糊。新增 `ShapedLyricMask` / `blurredLyricMask`：仅对已排版的完整文本生成 ALPHA_8 字形覆盖率，再用保留原半径的 `BlurMaskFilter` / `extractAlpha` 缓存；不复用拆字坐标、不做逐帧读回，按字体/半径重建。静态行及有音节的非活动行共享；最多 4 Mi 像素的保护条件中超过上限会回退不模糊。主唱普通字形仍沿用原有 `glyphPaint` 模糊路径，英文独立字形现在正常进入该路径；未改变质量档位、边缘渐隐、内容加色和各设置开关。新实现不能保证旧版平台模糊轮廓逐像素相同，未做全设备测。
- **云端验证：** 当前未提交源码的清单 `../.libcompare/brightness/all.sums`，1,688 Android 输入，SHA-256 `c84b8b464c88ac8cf977e2e9637ae510b78a3387cd506e8dfbaf8c4ca17ec886`；4 个 SDK 夹具同旧。限定 UI / core.plugin / core.lyrics，107 套件 **496 项，494 通过、2 跳过、0 失败**，新增 2 项亮度/预览回归（`MeloXLyricSweepTest` 共 7 项）。`verify2.log`、`test.err` 在 `../.libcompare/brightness/`。远端 `rollout/verifybrightness.log` 为实际成功日志。旧 `lyrics/all.sums`（`64e82555…`）只对应前版，勿用新改动对照旧清单。
- **实拍：** 云端 x86_64 DebugPerf 隔离样例 v39（不可分发），`../.libcompare/brightness/afterqv39-{before,after,light}.png`。同位置「Wu」及中英混排，末行保持相同 alpha 单独检验模糊。相同窗口蓝色递减量峰值（线性差阈值不称物理半径）两行 102 → 34、102 → 90，最大相邻差 98 → 12、98 → 34。`edges.log` 是本轮实测；图 `/mnt/data/MeloX-Lyric-Blur.png` 是缩略对照，非整机真实歌曲。云源码已还原，v39 容器已停。未复测真实封面遮罩空间与 HDR/浅色不同模式上限。原始 MeiloX 风格图和最初 v37 实测仍在 `../.libcompare/lyrics/`，而本轮亮度已改，**不能拿最初对照图当作当前最终观感**。
- **APK：** 用户要求 APK 后，构建并核对无探针 **ARM64** `rollout/arm-lyrics-c84b8b46.apk`。源码相同、DebugPerf 调试签名沿用原包，与原 `.dev` / 0.8.1 (33) 可覆盖；R8 映射含新 `blurredLyricMask`。交付 `MeloX-0.8.1-LyricSweep-BlurFix-Dev-arm64-v8a.apk`，29,463,861 字节，SHA-256 `e04f9fb70bf5314af56863c32c0232dfd315a147a5f753ad9af94705983c7b6d`。**已复制并回读校验手机 `PhoneWork`、同时存 `/mnt/data`**；下载链接为 `/mnt/data/MeloX-0.8.1-LyricSweep-BlurFix-Dev-arm64-v8a.apk`。第一轮仅给下载链接未同步复制手机，发现后已补。旧 LyricSweep（无 BlurFix）不是修复版；后续以新文件名和摘要辨别。未单独重新构建其它 ABI，未运行真机自动化。
- **接续限制：** 继续在 Instabox 构建、运行测试及验收，不使用手机本地编译。此工作目录的 `../remote` 包装可连接已有环境，Mihomo 仅保留已有项目配置，不输出或迁移订阅/凭据。`Python`/R8 构建先前出现过打包死锁，已停指定阻塞任务并调并行池；本轮已正常完成。若出现新问题需先检查新反馈，不自行再改亮度和缩放目标。最终建议把这四个修复文件与新的证据/交接归入独立提交（用户尚未要求提交本修复）。历史安全与工作树约束仍适用。

## 历史计划（前一轮）：MeiloX 逐字歌词对齐计划（2026-12-26）

**下一位代理先读 [逐字歌词实施计划](docs/MEILOX-LYRICS-PLAN.md)。本轮只写了计划和本入口，未修改歌词代码、编译、测试或提交。** 用户要把计划交给下一个代理；获准实施后，按文档里的分步对照与验收清单推进。

- 目标是按排版后的物理行跨字连续扫亮，并让未唱字与渐变中段随所在位置的封面流光显色。MeiloX 的白字遮罩与背景加色是两个步骤，不等于打开 MeloX 旧版 30% 封面主色混合开关。
- 接手基线 `fix/music-source-login` / `f6a84d0b21`。先看 `git status -sb`，保留现有修改。此前的队列测试和构建结果不代表歌词计划已验收。仅在 Instabox 构建和运行测试。

## 上一阶段：全部改动已在本地分批提交（2026-12-26，设备本地日期）

分支 `fix/music-source-login`，起点 `03fbdcebb2`。原有 79 个已修改文件和 26 个未跟踪文件共 105 个，已拆成 **29 笔功能、修复及相关文档提交，另加 1 笔交接单**。本轮只整理提交和更新交接单，未推送、合并、打标签或发布。下文历史记录中的 `HEAD 03fbdce`、工作树数量及“未提交”均为当时状态。

- **内容校验：** 第 29 笔 `40aef849f5` 的 Git 树为 `5b710f7314de5a7a80f8dc8f0de96de3e050388e`，与拆分前除本文件外的完整工作树快照一致。104 个变更文件逐一通过 SHA-256 核对；各笔暂存差异通过 `git diff --cached --check`。共享文件按功能分段提交，相关测试随实现提交。
- **验收范围：** 复核了先前 Instabox 验收所用的 1,685 个 Android 输入和 4 个 SDK 夹具。此前限定 UI、core.plugin 的 400 项中 398 通过、2 跳过、0 失败；v33 断网队列样例 11 个检查点通过，v34 为无探针构建。结果仅对应最终输入，本轮没有重新编译或逐笔运行测试。
- **接手时：** 先看 `git status -sb` 和新的用户反馈，不再重复提交本批改动。最新 Android 校验清单是 `../.libcompare/queue/all.sums`，不是 Glasmio V2 的 `round2/all.sums`。队列实测、交付物与未验项见下方播放器记录。构建和运行测试仍只在 Instabox 进行。

### 本地提交索引（按提交顺序）

#### 音乐源安装、登录与内容入口

1. `094e4d708b` feat(plugins): 首次安装音乐源时默认启用并保留更新时的停用选择
2. `c29a8b9eaa` feat(plugin-sdk): 声明并校验短信、多通道扫码与网页登录方式
3. `88488ed938` feat(auth): 将受控登录和账号关联接入音乐服务音源面板
4. `f3fbd47907` feat(discovery): 按插件音源能力加载首页、发现和 Sonify 栏目
5. `9efa13022f` feat(library): 为插件曲库接入分类导航、每日推荐和 Sonify 入口
6. `2cab1a6c23` fix(library): 按可用宽度限制标准歌单封面尺寸

#### 云控与节日开屏

7. `1f9152964b` feat(remote-config): 切换 v2 签名配置并解析节日封面规则
8. `0381f83632` feat(splash): 按云控授权同步节日图片并在冷启动居中展示

#### AutoMix、播放交接与歌词

9. `bc4ca7e48d` feat(diagnostics): 单独保存并导出有界 AutoMix 决策历史
10. `94d99459a4` feat(automix): 复用播放器歌词缓存提取主唱与伴唱时间区间
11. `aca0a27514` feat(automix): 在均衡器输出端采集双轨 PCM 电平与中断指标
12. `14550e408d` feat(automix): 为各过渡策略生成独立时长和分频增益曲线
13. `efcb762198` feat(automix): 评估人声覆盖、有效重叠和自然衔接准入
14. `304eec02db` feat(automix): 按节奏、人声与有效重叠竞争多策略转场方案
15. `438d4f36ee` fix(playback): 同步双轨暂停恢复、淡入交接与主导轨时钟
16. `27d1c781ca` feat(player): 跟随 AutoMix 主导轨切换播放信息与预取歌词
17. `5c58144448` docs(automix): 记录策略竞争、连续性准入和双轨验收规则

#### Glasmio、设置与交互

18. `f2d50e19af` feat(glass): 增加行内按钮、分段、筛选和偏好列表的兼容控件
19. `1196645978` refactor(settings): 将设置和音乐服务的配置项迁移至 Glasmio
20. `2d2cd93337` fix(settings): 统一账号与音乐服务筛选并正确处理空结果和折叠状态
21. `1fbede4e4e` refactor(plugins): 统一账号、登录、插件管理及分享页的列表控件
22. `e11ae491aa` feat(market): 使用行内筛选并提供重试和清除搜索操作
23. `a2f6b83103` refactor(settings): 为模型下载与歌单迁移展示统一任务进度
24. `b0713646bf` refactor(cloud): 仅为独立云盘页面接入本地筛选框
25. `76a3f73289` feat(messages): 惰性加载联系人与会话并保留未读数语义
26. `09b43bb72c` fix(search): 共享列表侧滑状态并处理全滑偏好与无操作方向

#### 播放器队列

27. `cdff369bfd` refactor(queue): 将四个播放模式按钮改为流光背景上的独立镂空胶囊
28. `ac3768ccda` feat(queue): 以条目键驱动分区调序、跟手动画和读屏操作
29. `40aef849f5` fix(queue): 松手时补齐快速拖动漏掉的换位且不重复移动

#### 交接单

30. `docs(handoff): 记录本地原子提交索引与云端验收状态`（仅 `HANDOFF.md`）。

查看本批全部 30 笔，包括交接单自身：

```sh
handoff=$(git log --reverse --format=%H 40aef849f5..HEAD -- HANDOFF.md | head -n 1)
git log --reverse --oneline 03fbdcebb2.."$handoff"
```

---

## 历史：播放器队列与 MeiloX 逐字歌词分析（2026-12-26，提交前）

**本节记录原子提交前的验收结果。** Glasmio V2 后，用户明确追加了播放器列表调序图标与动画、四个模式按钮及其背景的 MeiloX 对齐、README 下载和逐字歌词原理分析。歌词只要求分析，不改播放器歌词渲染。这里的四键是播放队列的随机、循环、无尽、AutoMix，不是音乐库的歌单详情。

- 当时工作树 `/workspace/MeloX-Android-fresh`，分支 `fix/music-source-login`，HEAD `03fbdce`，79 个已跟踪文件修改、26 个未跟踪（含本文件），无暂存。不重置、不清理。相对 Glasmio V2 只有 8 个文件变化、2 个新增，清单 `../.libcompare/queue/changes`。旧 `round2/all.sums` 现在会报告 8 处不同，属预期。当前校验命令：

```sh
cd /workspace/MeloX-Android-fresh
git status -sb; git diff --check
sha256sum -c --quiet ../.libcompare/queue/all.sums
sha256sum -c --quiet ../.libcompare/rollout/fixtures.sums
(cd ../.libcompare/queue && python3 verifyinputs.py)
```

- 上一对话完成 `MeloXQueuePanel.kt`、`MeloXIOSNowPlayingScene.kt`、`MeloXPlayerUi.kt`、新增 `MeloXQueueOrder.kt`、`MeloXQueueOrderTest.kt` 及 5 份字符串资源。分离歌名点击与 48dp 调序手柄，保留长按整行拖动，抬起/让位/回弹、分区和重复歌曲独立键；四个独立胶囊直叠播放器原有封面流光，不再整条磨砂。保留心动模式和长按提示。没有改音乐库、AutoMix 算法或歌词代码。
- **已完成续接，等待用户看图反馈。没有待取构建或待复制的文件。** 复核时上一阶段的 v30（无探针）/ v32（样例）与 1,685 项清单一致，但 `first-rapid.log` 显示单次滑动未换位。在全新 v32 容器复现了从第一行到第二行滑动 950ms，松手等 9 秒 Media3 顺序仍未变（`resume-isolated.log`）。旧源码和摘要另存 `../.libcompare/queue/snapshot32/`，旧包不要再作验收基准。
- 本次在同一批文件中的 `MeloXQueuePanel.kt`、`MeloXQueueOrder.kt`、`MeloXQueueOrderTest.kt` 修复上述遗漏。Reorderable 3.1.0 异步调度换位，松手时有可能尚未执行；继续沿用原拖动动画与自动滚动，正常松手才校验可见落点，按开始时的分区槽位及最新条目顺序补齐未完成的移动。取消、已落位、播放索引变化、跨区或目标分区其他条目顺序变化不补发；增加 2 个回归测试。
- 本地与 Instabox **最终 1,685 个 Android 输入和 4 个 SDK 夹具**核对通过。当前 `../.libcompare/queue/all.sums` 自身 SHA-256 `f1b8b2d8da1a51601a116ae8b86dc0ef2d06d8082096f3a7bd4ed698049bf589`。以下日志均位于 `../.libcompare/queue/`：`verify33.log`（限定 UI 和 core.plugin，89 类 400 项，398 通过、2 跳过、0 失败；队列 6 项全过）。不是全项目测试。
- 最终云端无探针 **`rollout-v34.apk`**：x86_64 DebugPerf `com.lladlam.melox.android.dev` 0.8.1 (33)，SHA-256 `ba01b547a52678a3d7e813c1107421239dc85692edb59951c1b02e7d7d887cb8`。构建末尾 SSH 中断导致 `clean34.log` 不完整；重连已查 Gradle 成功日志，并将包与产物逐字节比对，签名、归档 CRC、R8 修复方法映射和四项测试标记正反检查均通过（`audit34.log`、`audit34-r8.log`）。**v31/v32/v33 都是隔离样例，不得分发。** 云端源码已还原，断网容器已停。未回传 APK、未提交、推送或发布。手机上的 Glasmio V2 不含队列改动。
- ApkSim 0.101.0、v33 断网样例：`short33.result` 和 `afterqv33-short.log` 共 11 个检查点（含初始状态）：950/350/200 ms 正反向调序、跨两行及返回、轻点手柄、跨区阻止，实际 ExoPlayer 顺序与当前索引均符合预期。`results33.log` 和 `verify-screens.py v33` 核对 17 张实测图，含重复歌曲、无条目 ID、长按正文拖回、短按模式切换与长按提示。样例使用真实队列组件和 MediaController，封面、曲目是合成数据；底部 Media3 检测行只存在于样例。未播放音频、未登录真实账号，非整页或真机验收。
- 已交付并回读校验 `PhoneWork/MeiloX-2.0.2-README.zip`（MeiloX `0dacc58`，22 张截图含 5 张播放器图，另附 logo；按上游 Git blob 核对，第 4 张播放器图是队列）和 `PhoneWork/MeloX-Queue-MeiloX-20261226.zip`（SHA-256 `75d05e8188b5e8b358cf026fa32f949d4098a1c425ee05c7e169a93b654dbdfd`，修复后 v33 的 17 张原图、三张对照、快速拖动复验、歌词分析和原理图）。可直接查看 `/workspace/MeloX-Queue-Review/`；不要运行旧 `record.py` 或 `report.py`，它们引用修复前的 v32。
- `MeiloX-lyrics.md` 根据 `ref/PlayerKaraokeLineText.kt` 和 `lib/` 的 lyrics-ui 2.0.2 源码对读：按换行后每行的音节时间和字形位置移动一条约 M 字宽的 DstIn 渐变带，单个像素的 alpha 乘数 20%→60%→100%，聚焦、上浮及长音光效另算。`MeiloX-mask.png` 是示意图，不是录屏。MeloX 仍主要按字分段羽化，未移植歌词效果。
- 后续只按用户新反馈推进。实际硬件手感、横屏、旧系统、TalkBack 未验；不主动登录、回传 APK 或修改歌词。仍只用既有远端 Instabox 构建与测试，沿用下方安全和工作树约束。

## 历史：Glasmio V2 切换时的状态（2026-12-26）
**两轮非音乐库 Glasmio 改造及云端验收已完成，手机测试包已回传。当前等待用户真机反馈，未确认已安装。** 无待取回的构建任务。未提交、推送或发布；不用重打包或再次回传。

- 项目：`/workspace/MeloX-Android-fresh`，分支 `fix/music-source-login`，HEAD `03fbdce`。切换前 `git status --short` 为 76 个已跟踪文件修改、24 个未跟踪文件（含本交接单），无暂存。包含多项先前工作，不能把整个工作树视为本轮差异。
- 实测基准包：`/storage/emulated/0/PhoneWork/MeloX-0.8.1-Glasmio-V2-Dev-arm64-v8a.apk`。`com.lladlam.melox.android.dev`，0.8.1 (33)，29,442,633 字节，SHA-256 `47e17d8a8a6d04ed0928c8447451426fea743b28bd326a17561e1864017ad5a4`。与上一版版本号相同，核对时用文件名或摘要区分。两份截图 ZIP 也在同一目录。
- 切换前 `git diff --check` 和以下输入校验均通过。接手时从项目根目录运行；如有变化先核实来源，不要覆盖新修改。`.libcompare` 在项目的**上一级**。

```sh
cd /workspace/MeloX-Android-fresh
git status --short --branch
cat ../.libcompare/round2/changes
sha256sum -c --quiet ../.libcompare/round2/all.sums
sha256sum -c --quiet ../.libcompare/rollout/fixtures.sums
```

收到具体反馈后，优先按复现路径、截图或相关日志定位，针对性修改并云端复验。若没有新反馈，不自行扩大范围或操作真实账号。

## 1. 任务目标与验收口径
- 当前授权：在音乐库以外的页面接入已有 Glasmio 0.1.7，云端编译并用 ApkSim 真实截图验收。不要改音乐库、嵌入式云盘表现、播放页、底栏和 Sonify，不为引入控件升级整个依赖树。
- 此前 MeiloX 与 MeloX 音乐库同机对比已经暂停；没有批准音乐库改版。

## 2. 已完成改动
- 当前工作树为 fix/music-source-login，在原有未提交修改上继续开发。首轮改动 24 个 UI Kotlin 文件、1 个新增测试。具体相对路径清单在工作区 `.libcompare/rollout/changes`。不要将其他未提交修改算成本轮改造。
- `ui/glass/MeloXPreferenceControls.kt`、`MeloXInlineControls.kt` 新增独立适配；设置、音乐服务、插件管理、消息等按调用点迁移。账号排行和 Bilibili 登录改用分段；仅独立云盘换搜索。联系人、会话改为按 ID 惰性行；搜索结果侧滑适配位于 `ui/search/SearchResultSwipeActions.kt`。
- 保留原低版本路径、已禁用的 GlasmioSwitch 和全局音乐库共用组件。`SearchSwipeOrderTest.kt` 覆盖全滑偏好与空项。

## 3. 已验证状态
- Instabox 离线编译 `:app:assembleDebugPerf -PmeloxEmulator=true`，x86_64 DebugPerf 签名通过。`:app:testDebugUnitTest` 限定 UI 与 core.plugin，87 类 389 项，387 通过、2 跳过、无失败。第一次少了 4 个 SDK 测试文件，补齐后原样重跑通过。
- ApkSim 0.101.0 实测深浅色音乐服务、1.4 倍字号、切换音源、插件管理、市场离线搜索与清除、返回位置恢复、Bilibili 登录方式互切。8 组对照和 22 张原图见 PhoneWork/MeloX-Glasmio-UI-20261226.zip。应用容器断网，不代表真实联网或登录测试。对照基线的音乐库、Sonify、播放器和全局入口文件哈希未变。

### 第二轮（2026-12-26）
- 增量 10 个 UI 文件（8 个主代码、2 个测试），以工作区 `.libcompare/round2/changes` 和 `all.sums` 为准。两轮合计 26 个主代码文件、2 个测试。按首轮前快照核对了受保护目录；第二轮没有改云盘或其他全局入口。
- 修正设置账号结果与空提示共存、音乐服务搜不到、筛选标题误写折叠偏好；区分框内清空和外侧关闭，补回退路径清空键。搜索每个列表共用滑动状态，处理无操作方向慢滑误长按。消息 99+ 保留完整计数语义。
- 云端 1,683 个 Android 输入、4 个 SDK 测试文件核对通过。限定 UI 与 core.plugin 测试 88 类 394 项，392 通过、2 跳过、0 失败。无探针 DebugPerf x86_64 构建、签名及标记检查通过。常规构建 v2 与离线探针 v20（修复前）/ v21（修复后）严格区分，探针只临时替换隔离云端源码，已还原核验；不可分发探针包。

- ApkSim 0.101.0 断网样例实测：登录及音乐服务筛选、折叠保持、空结果、千名联系人筛选清空；搜索连续半滑互斥、全滑两种偏好、无操作行双向慢滑、长按与纵滚均符合回调计数；消息 120 和 1,234,567 角标同为 53px；周榜/总榜 3→6→3 首，迟到响应未覆盖。强制兼容分支的清除、角标、榜单、全滑与长按已完成；兼容清除键按图标坐标测试，节点未读到标签，读屏待真机核对。PhoneWork/MeloX-Glasmio-Checks-20261226.zip 含 8 组对照、41 张原图。底部测试导航只存在于探针，非应用底栏。非真机/真实数据/实际旧系统验收。

- 用户随后明确请求回传手机测试包。已用同一源码在 Instabox 离线构建无探针 ARM64 DebugPerf，文件 `PhoneWork/MeloX-0.8.1-Glasmio-V2-Dev-arm64-v8a.apk`，与 AutoMix V6 Dev 的包名、签名和版本号匹配；两份回传文件与云端 SHA-256 一致。仅本次按要求交付，尚未真机验收。

## 4. Glasmio V2 当时的后续计划（历史）
1. 阅读用户新的反馈，先核对 `git status --short` 和 `.libcompare/round2/changes`。不要重复做已通过的验证。
2. 后续重点：真机硬件加速、实际 Android 7–11、真实数据下的搜索手势、消息与排行。未经用户授权不登录或操作真实数据。
3. 若恢复音乐库调查：官方 2.0.2 仅 ARM64，原样校验通过。旧版模拟器默认的 Robolectric 正常解绑会触发额外断开回调，在隔离环境关闭该选项后曾渲染官方首屏；没有完成音乐库双端实拍。不能拿本次非音乐库图或历史图替代。

## 5. 关键约束与已排雷事项
- 使用工作区 MeloX-Android-fresh，不要重置或清理。仅云端 Instabox 编译、测试；联网及 SSH 走现有 Mihomo VLESS 包装。禁止展示或转移订阅、凭据及运行配置。仅向云端同步需要的代码和夹具。
- 云端隔离构建应包含 `plugin-sdk/schema/manifest.schema.json` 和 `plugin-sdk/test/fixtures/` 下协议用例。不要让行内玻璃采样正在录制自身的祖先。未经批准不提交、推送、发布或回传 APK。
