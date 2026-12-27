# Plugin API v1：当前协议与接入关系

## 实现状态

此文描述当前源码，不代表真机已验证。Manifest 支持核心、目录、音乐库、收藏、下载及认证能力，
完整方法和 UI 接线见 [能力与认证接入](05-capabilities-and-authentication.md)。不能用空实现冒充支持。

```text
第三方 API / 授权测试服务
  → 插件默认导出对象（全部平台适配）
  → SDK 打包生成 globalThis.meloxPlugin
  → PluginIsolatedService（QuickJS + 独立 UID）
  ↔ PluginRuntime ↔ PluginHttpBroker / PluginStorage
  → PluginMusicProvider（标准字段校验与类型映射）
  → MusicProviderRegistry / 共享 DynamicMusicProviders
  → SearchScreen / ProviderPlaybackCommands / MeloXProviderLyricsLoader
  → ProviderPlaybackResolver → PluginMediaDataSource → Media3
```

宿主不读取第三方平台的 songmid、hash、privilege、VIP 字段；只接受 SDK 标准数据。
平台错误到标准错误/播放不可用状态的转换也由插件完成。

## 协议契约

- `plugin-sdk/schema/manifest.schema.json`：Manifest 结构。
- `plugin-sdk/schema/protocol-v1.schema.json`：搜索、歌曲、音质、播放、歌词结构。
- `plugin-sdk/src/`：TypeScript 接口与 `definePlugin`、`PluginError`。
- `PluginManifestParser` / `PluginResultValidator` / `PluginMusicProvider`：Android 校验与映射。
- `plugin-sdk/test/fixtures/manifest-cases.json`：SDK 与 Kotlin 共用的接受/拒绝用例。

当前没有从 Schema 自动生成全部 Kotlin/TypeScript 代码；完整模型的双端一致性验证仍待完成。
Manifest 用例一致性不能代表所有返回类型都已一致。

接口只传 JSON；不依赖 Android Bundle、MediaItem、CookieManager 或 Compose 类型，便于后续
Windows/Web 实现独立的 Host Context。当前仓库不提供这两个平台的运行时。

## Manifest

参考完整样例：`plugin-sdk/examples/test-tone/manifest.json`。

| 字段 | 约束 |
| --- | --- |
| `id` | 稳定的小写分段 ID，如 `org.example.music`；宿主添加 `plugin:` 命名空间 |
| `name` | 非空，最多 120 字符 |
| `version` | SemVer，最大 80 字符；当前不接受 `+build` 元数据 |
| `apiVersion` | 数字 `1`，不接受字符串或其他版本 |
| `entry` | ZIP 内相对 `.js` 路径，无绝对路径、反斜杠、`.`/`..` |
| `capabilities` | 去重数组，完整枚举和必需方法见 Manifest Schema 的 `x-capability-methods` |
| `networkDomains` | 精确的小写 ASCII 域名，不允许通配、IP literal、端口或协议 |

合法 ID 不等于已安装、可信或启用。来源身份不会因插件被卸载而重写为内置来源。

## 调用签名

```ts
search(query, page, pageSize, host): Promise<MusicPage<MusicTrack>>
resolvePlayback(track, quality, host): Promise<PlaybackResolution>
resolveFallback(track, quality, host): Promise<PlaybackResolution>
lyrics(track, host): Promise<LyricsResult>
```

`host` 总是最后一个参数。每次调用重新加载入口；插件不能依赖上次调用留下的全局变量。
额外未声明的方法不会自动成为宿主 UI 的能力。

## 数据规则

歌曲必须有 `id`、`title`、1–32 个带 `name` 的 `artists`。资源 ID 是不透明字符串，最大
4096 UTF-8 字节。宿主将歌曲、歌手及专辑 ID 绑定到声明插件的 `SourceId`，插件不能指定
另一个来源。`albumTrackId` 是可选的来源内专辑曲目标识，沿用不透明字符串格式。宿主仅向所属插件传回该字段。`isrc` 可选，使用无分隔符的大写十二位 ISRC。SDK 不传 Android 的 `ProviderTrackMetadata`。

分页从 1 开始，每页 1–100 条；响应 `page/pageSize` 必须和请求一致，`items.length` 不能
超过请求页长，`hasMore` 必须是布尔值。插件浏览器支持上下页；跨源聚合保留每源分页元数据，
聚合搜索 UI 支持上下页，每源 total/hasMore 单独保留。

`PlaybackResolution` 的 `type` 支持 playable、preview、loginRequired、subscriptionRequired、
regionRestricted、copyrightRestricted、unavailable。playable 的 `headers` 映射到宿主
`requestHeaders`；`quality` 请求参数和 `actualQuality` 返回值意义不同。普通 Provider 的 URL
使用绝对 HTTPS，域名须在权限列表中；过期 URL 拒绝使用。不支持 DRM 或自定义 Media3 实现。

`resolveFallback` 只由声明 `resolver` 能力的插件实现，输入是**另一个来源**的 track
（`track.source` + `track.id`）。为避免第三方补源常见的 HTTP CDN 直链被错误拒绝，该方法的
`playable.url` 允许 HTTP(S)、不要求在 `networkDomains` 内；但仍必须是渐进式音频、不能使用
`credential: "active"`，且宿主不会向媒体 URL 注入插件账号凭据。普通 `resolvePlayback`
仍保持 HTTPS + 域名白名单。

歌词的 `timeMs` 是从歌曲开头计算的毫秒值，必须非递减；最多 2000 行。`text`、翻译和
罗马音由插件转换。逐字歌词可附加 `syllables`，每个片段包含 `text`、`startTimeMs` 和 `endTimeMs`。时间为从歌曲开头计算的毫秒值。开始时间非递减，片段不得超出已声明的行范围。每行最多 512 个片段，单次响应最多 8000 个。普通行同步歌词可省略此字段。

当前图片请求尚未经过插件网络代理，Provider 会抑制插件封面，避免未经权限校验的 Coil 请求。
标准 `total` 已保留到 MusicPage，目录详情的轨道页也保留总数。

### 榜单完整快照（只读候选解码，尚未接入）

现有 rankings(page, pageSize) 的标准响应不变。宿主有独立、按需调用的解码器可检查可选的
rankingSnapshot 对象：{ version: 1, complete: true, total, items: [{ ranking, playlist? }] }。
这不代表宿主路由会使用它，也不表示现有插件会发出它。只接受与请求一致的第 1 页；
total 等于扩展条目数且不超过请求页宽（最多 100），整个响应仍遵守 128 KiB JSON 上限。
保留扩展的顺序和重复项，不与标准 items 拼接；不使用标准页的 total 或 hasMore 推断扩展完整性。

ranking 使用既有榜单对象。只有真实对应同一资源 ID 的歌单才提供 playlist；投影必须明确给出
trackCount 和 playCount（可以是 0），描述不借用榜单副标题。投影只读，不授予编辑权限。
无扩展返回缺失，不合规返回无效，有效空快照仍是完整结果；不截断或只取有效行。
解码通过仅代表形状有效，不证明上游真的完整，也不改变包审核、会话与信任检查。
无法安全完成一次完整读取、超过现有边界，或尚未审核来源时，不能以此替换旧来源。

### 本地音乐

插件声明 `localMedia` 后可在 `search` 中调用 `host.localMedia.search` 分页读取宿主已索引的歌曲资料。授权通过插件安装页面确认。宿主只提供歌曲标识与目录资料。文件路径和 URI 留在宿主进程。

`lyrics` 可用 `host.localMedia.lyrics(id)` 读取当前请求歌曲的本地缓存歌词。
可选的只读能力 `favoriteTracksRead` 独立于 `favorites` 和 `libraryHistory`，只包含
`favoriteTracksPage(page, pageSize)`。页码及每页大小为 1–100，按原请求返回曲目页和明确的
`hasMore`；若提供 `total`，须是非负整数。完整空列表是成功，不得用空页表示权限或网络错误。
该契约目前不接管任何旧来源，宿主调用方必须另外确认账号、授权及归档范围。

`isFavorite` 和 `setFavorite` 可读写当前请求歌曲的收藏状态。宿主校验歌曲 ID 和写入值与原请求一致。
歌单方法可调用一次 `host.localMedia.playlist()`。宿主使用本次调用的参数操作已有本地歌单。
`resolvePlayback` 可返回 `{ type: "localTrack", id }`。该 ID 必须与本次请求相同，宿主按当前索引打开媒体。此能力与网络域名、局域网、外部回退及账号权限互斥。

公网 API 的 `PUT` 和 `DELETE` 需要 `credential: "active"`，且目标必须在凭据授权的 HTTPS 域名内。宿主拒绝这两种请求的重定向。`DELETE` 只接受空请求体。

## 错误

SDK 的 `PluginError` 提供稳定 code。JS 拒绝会返回错误码；未知异常转换为 PLUGIN_ERROR，
原始异常堆栈和可能包含 Token 的信息不会写入全局日志。宿主当前将这些码包装成调用失败，
尚未提供全部错误码对应的本地化 UI。

## 额外能力

目录/音乐库/收藏/下载/认证的方法、Manifest 及标准返回类型见
[能力与认证接入](05-capabilities-and-authentication.md)。宿主检查必需方法后才发布 Provider；
UI 按声明隐藏未提供的栏目和操作。全部平台字段转换依然由插件完成。

## 声明式界面扩展

使用现有 `.melox-plugin` 包。Manifest 以 `apiVersion: 1` 声明可选 `ui` 能力，并提供 `contributions`。

```json
{
  "capabilities": ["ui"],
  "contributions": [
    { "id": "connection", "title": "服务器连接", "slot": "extensions" }
  ]
}
```

每个插件最多声明 32 个入口，入口 ID 在插件内唯一。新增 `slot` 会触发升级权限确认。启用后由宿主显示入口，停用或卸载会移除入口和打开的页面。旧插件可以继续使用已有能力。声明 `ui` 的插件需要支持本节的新版宿主。

| `slot` | 宿主位置 |
| --- | --- |
| `extensions`, `pluginDetails`, `services` | 设置扩展及其搜索、插件管理详情（也是旧版音源操作的兼容入口）、音乐服务中该插件音源的专属操作 |
| `search` | 搜索页的插件扩展，进入时带入当前查询词 |
| `home`, `explore`, `library` | 该插件作为音源时的首页、发现、音乐库 |
| `songMenu`, `playerMenu` | 该插件曲目的歌曲菜单与播放器更多菜单 |
| `playlist`, `album`, `artist` | 插件目录中的歌单、专辑、歌手详情 |
| `lyrics`, `queue` | 该插件当前曲目的歌词与队列面板 |
| `navigation`, `playerPage` | 主导航内的扩展入口、播放器页面选择器内的扩展入口 |

Android 迁移分支在「音乐服务 → 音乐源」为每个已安装且提供音乐源的插件注册一行，与内置来源使用同一列表。启用并通过运行时校验后才可选为当前来源；从市场或本地确认安装音乐源后默认启用，不自动切换来源；更新、重启保留用户停用选择。插件账号、局域网配置及该插件声明的 `services` / `pluginDetails` 操作出现在当前音源下方；新功能优先使用 `services`。仅解析器或通用 UI 扩展不注册为音乐源。安装、更新、权限、诊断和卸载仍由插件管理处理。

`uiPage(request, context)` 返回 `UiPage`。请求包含入口 `entry`、当前页面 `page`、从 1 开始的页号 `index`、查询词 `query`。资源入口另附带 `scope`，包含本插件拥有的 `type` 和资源 `id`。首次打开时 `page` 等于入口 ID。`link` 将同插件子页加入返回栈。

`UiPage` 提供 `settings`、`connection`、`collection`、`detail`、`search`、`status` 六种模板。模板共用原生控件渲染器，`search` 另外显示搜索框。每页最多 50 个控件，且控件 ID 在页内唯一。可选 `tracks` 最多 30 条，使用标准歌曲模型。插件声明 `playback` 后可从页面启动其可播放曲目。`hasMore` 控制下一页入口。

控件类型为 `toggle`、`singleChoice`、`multiChoice`、`slider`、`number`、`text`、`secret`、`url`、`button`、`link`、`status` 和 `qr`。选择项使用稳定 ID，URL 控件提交 HTTP(S) 地址，插件通过自己的存储保存业务设置，按现有网络和凭据权限访问服务。`secret` 输入仅在用户提交时传给声明该控件的插件，值不写入页面状态恢复或宿主诊断。

`uiAction(request, context)` 接收同样的页面上下文，加上控件 ID `control` 和用户提交的 `value`。无参数按钮省略 `value`。返回可选的 `message` 和 `refresh`，默认重新加载当前页面。界面 API 只在用户操作对应入口时运行，后台调度、专用登录回调和实时房间同步由独立宿主能力处理。

### 局域网直连

Manifest 可用 `lanCookie` 声明会话 Cookie 名称，或用 `lanTokenHeader` 声明令牌请求头名称。两者只能选择一个。插件须声明 `ui`，且使用独立的网络权限。用户在插件详情授权一个私网 IPv4 地址、协议和端口。API、封面与媒体沿用这组授权，直连禁止跳转。

`context.lan.origin()` 返回已授权地址，`signedIn()` 返回本地会话状态。用户提交 `uiAction` 时可以调用 `sha256(value)`、`signIn(token)` 和 `signOut()`。插件负责登录协议，宿主将会话加密保存，`credential: "active"` 仅向已授权服务器发送凭据。携带关联凭据的局域网 API 请求允许无请求体的 `DELETE`。封面请求也使用关联会话。更换地址和撤销授权会使旧会话失效。

### 音频时长探测

`context.media?.durationMs(url)` 在 `resolvePlayback` 中返回渐进式音频的时长，单位为毫秒。宿主校验该 URL 的网络权限，每次解析最多探测两次，单次上限 1.5 秒。无法读取时返回 `null`。探测请求使用匿名连接。

`apiToken` 可声明 `Cookie` 请求头。此模式只允许一个确切的 HTTPS 域名，`prefix` 必须为单个 Cookie 名加 `=`。用户在插件账号页导入该 Cookie 的值，宿主通过 `credential: "active"` 附加凭据。携带该凭据的请求禁止跳转，插件返回的媒体请求头不得直接声明 Cookie。

### 音乐源交互登录（V1）

`authentication` 只定义会话如何存储和使用，不用于生成音乐源登录输入框。`loginMethods` 为可选的有序列表（1–12 项，不重复），需声明 `ui`。例如：

- 网易云：`["phone:neteaseSms", "web:neteaseWeb", "qr:neteaseQr"]`。
- QQ 音乐：`["phone:qqSms", "qr:qqQr", "qr:wechatQr"]`，两条扫码通道独立创建及取消。
- `qr:entry:login` 指向同包 `pluginDetails` 下的 `login`，复用临时登录会话；可以用不同入口 ID 声明多条扫码通道。

固定通道须经宿主校验来源、授权策略与安装包，声明不授予权限。不得通过方法名传入任意网页地址、脚本或凭据。手机号、短信验证码以及官方网页的完整 Cookie 不传给 JS。未声明此字段的旧包保留原有入口；登录成功后由音乐服务管理账号。OAuth PKCE 和局域网服务器连接保持各自的授权流程。

插件 SDK 提供 `login.phone(adapter)`、`login.qr(adapter)`、`login.web(adapter)`，用于在构建时生成有序的 `loginMethods`。例如：

```ts
import {login} from '@melox/plugin-sdk';
const loginMethods = [login.phone('qqSms'), login.qr('qqQr'), login.qr('wechatQr')];
```

`phone` 为受控短信适配器（`neteaseSms`、`qqSms`、`kuwoSms`），不接受任意脚本表单。`qr` 支持多条独立的 `entry:入口ID` 或受控扫码通道。`web` 包括网易云、YouTube、Spotify 官方通道和 `oauth2Pkce`（须有对应 OAuth 配置，宿主处理回调）。开发包校验只允许指定 `.dev` 构建与指定包字节使用登录通道，不放行生产包、原生媒体或旧歌单写入。Spotify 需要在官方授权后确认关联；旧版只允许账号关联的包不复制会话。Jellyfin 和飞牛直接使用各自服务器连接页；本地音乐无需登录。
