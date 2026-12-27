# 更新清单与下载分发

- App 只在 `mdl-cdn.lladlam.top` 获取小清单：`/app/update.json?format=identity`。`format=identity` 是固定缓存键，用于与历史上错误缓存的压缩正文隔离，不要每次生成随机参数。
- APK、字体继续走 `mdl.lladlam.top`；APK 的版本化 URL 保持长期缓存。镜像清单失败才继续走 GitHub 路由。
- CDN 首次请求限 3 秒，返回非 JSON、错误状态或不支持的内容编码都不会阻断 `mdl` 回退。手动检查会请求重新验证缓存、比较两个镜像的版本。同版本优先 `mdl` 提供的清单。

## 反代控制台与发版验收

1. 在 LightCDN 和 `mdl` 所用的 Cloudflare 上只调整 `/app/update.json`（以及兼容的 `/app/latest.json`）：遵循源站的 60 秒缓存，或给清单单独设置不超过 60 秒的边缘 TTL；不要套用 APK 的缓存规则。LightCDN 保留查询参数缓存键，对清单禁用压缩/内容转换，或确保 `Content-Encoding` 与协商结果正确并区分编码变体。
2. APK 先上传、校验签名，再上传清单。发版后清除两层清单缓存，包括 CDN 的 `?format=identity` 变体；不清除 APK 的版本化缓存。
3. 从两个域名分别用 `curl --compressed -fsS --max-time 8 -H 'Accept-Encoding: identity' URL` 取回正文并用 JSON 解析器检查。版本应与发布 tag 一致；`assets` 中两个 ABI 的 URL 都应在 `mdl.lladlam.top` 上，大小和 SHA-256 对应各自的 APK。再检查响应头没有四小时的清单 TTL。HTTP 200 本身不算通过。
4. 同版本重发时版本线不变，`meloxBuildRev`、APK 内置修订号和 GitHub tag 的 `-vN` 必须一致，例如 `0.8.0-v3`。Android `versionCode` 是覆盖安装码，不能用它代替正式修订号；跨版本线也务必保持安装码递增。
