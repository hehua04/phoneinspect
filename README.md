# PhoneInspect

[![build](https://github.com/hehua04/phoneinspect/actions/workflows/build.yml/badge.svg)](https://github.com/hehua04/phoneinspect/actions/workflows/build.yml)

**在手机上直接看每个请求的完整响应头和真实状态码** —— 不接电脑、不用 USB。包括 JS 层永远读不到的 `Set-Cookie`、重定向链，以及 301/302 本身。

**EN** · An on-device network inspector for Android WebView. Requests are replayed through its own HTTP stack, so you see real status codes, redirect chains and `Set-Cookie` — things page-level JS (Eruda, vConsole) can never read. No PC, no USB, no Gradle: `bash build.sh` produces a ~250KB APK.

<p align="center">
  <img src="docs/shot-list.png" width="31%" alt="请求列表：绿色已接管、橙色已探测未接管、灰色未重放、红色失败，按页面分段" />
  <img src="docs/shot-filter.png" width="31%" alt="只看失败，tab 上显示 1/7" />
  <img src="docs/shot-detail.png" width="31%" alt="详情页把这条请求到底发生了什么写清楚" />
</p>

> **只用于调试你自己拥有、或已获授权调试的站点。** 所有数据只在本机：没有账号、没有上传、没有统计、没有第三方 SDK。

## 快速开始

1. 下载 `PhoneInspect.apk` 传到手机安装（需允许未知来源），或 `adb install -r PhoneInspect.apk`
2. 打开 App，在顶部输入网址 —— 页面就在 App 内打开
3. 底部面板：网络 / 控制台 / 元素 / 源码 / 性能 / 诊断（预览版） / 存储（预览版） / 信息

从 1.5.2 起，根目录的 PhoneInspect.apk 使用独立发布证书。旧版调试包与新版发布包签名不同，无法直接覆盖安装。切换前请先保存需要保留的记录，卸载会清除应用数据。自行构建和 CI 生成的调试包使用相同包名，不能覆盖正式包。

minSdk 26（Android 8+），无原生库，不分 32/64 位。

## 为什么不用 Eruda / vConsole

那类工具 hook 的是页面里的 `XMLHttpRequest` 和 `fetch`，撞三条规范墙：

- 跨域请求只能读到 CORS 安全列表里的响应头
- `Set-Cookie` 是 forbidden response header，任何 JS 手段都读不到
- 导航请求（HTML 文档本身）、CSS/JS/图片、重定向链全在 hook 范围外

PhoneInspect 把拦截搬到 WebView 的原生层，用 OkHttp（`libs/okhttp-3.14.9.jar`）把请求重发一次。重发不经过页面的 fetch，**CORS 根本不适用**，所以第三方站点的响应头同样能看全。

## 网络模式

| 模式 | 行为 | 用在哪 |
|---|---|---|
| **拦截 GET**（默认） | 原生层重发 GET，拿到状态码、全部响应头、`Set-Cookie`、重定向链、文本响应（最多前 512 KiB，受历史缓存预算限制），再回填给 WebView | 排查接口问题 |
| **仅记录** | 只记 URL 和请求头，不动真实流量 | 怀疑拦截本身引起异常时对照 |
| **关闭** | 关闭网络记录和重放 | 定位问题时做减法 |
| **CDP**（2.0 预览） | 直接监听当前 WebView 的网络事件，保留浏览器协议、缓存和重定向行为 | 查看 POST 请求体、文本响应与实际计时 |

### 2.0.0-rc1 候选版

- 仍使用独立的 PhoneInspect Preview 包。网络和控制台的筛选栏提供「清空」「导出」。清空会同时移除网络、控制台和性能记录，网页请求继续执行。
- WebSocket 和 SSE 的实时详情跟随最新消息。手动滚动或打开搜索会暂停显示，采集继续，点顶部状态栏即可恢复。
- CDP 最多同时跟踪 400 个待处理 HTTP 请求（含等待读取正文的请求）。达到上限时提示并跳过部分采集，尽量优先保留主文档。待处理量超过 64 时，普通子请求仍会尝试读取正文，但不再启动额外的流式备份。主文档和 SSE 不受此备份阈值限制。
- 切换页面后，新主文档显示 5 秒后结束旧页未完成的 HTTP 和 SSE 采集。清空记录后可点性能面板的「刷新」重新读取当前页指标。
- [真机检查、性能数据和复测方法](docs/RC1-QA.md)

### CDP 预览版

打开 **PhoneInspect Preview**，先点 **CDP** 再输入地址。已打开的页面只会记录连接后的请求，需要首屏数据时可手动刷新。切换模式不会自动重发请求。连接失败会退回「仅记录」。本机连接只访问当前进程的 WebView 调试接口，不依赖电脑或外部代理。

- 请求详情新增「请求体」，支持 JSON 高亮、折叠和查找。请求数据取自内核事件，限制为 64 KiB，文件字段可能省略。TXT 导出不包含请求体，单条「复制全部」包含已采集的请求体，请留意敏感数据。
- 主文档发起时即展示，子资源收到响应头后展示，加载完成后补齐耗时与文本响应。可在概览查看远端地址、协议、建连和发送后等待时间。单条解压后超过 2 MiB 的响应跳过完整读取，文本最多保留 1,048,576 个 UTF-16 单元。缓存移除、请求失败、无正文和非文本响应会分别提示。
- 对文本主文档、Fetch、XHR 和 Blob，内核支持时会同步保留前 64 KiB。完整正文不可用时显示这段备份和原因。快速结束、缓存命中或内核不支持时可能没有备份。监听仅限当前 WebView 页面目标。
- 搜索 `blob:` 查看内核报告的 Blob 请求。文本按普通响应查看，二进制以 Base64 预览，最多保留 65536 字符。仅创建但未请求的对象不会列出。
- 搜索 `WS` 查看 WebSocket。每条连接一行，点开默认进入「消息」，显示相对握手时间、方向和文本或 Base64。点状态栏可暂停显示，采集继续。最多同时跟踪 32 条连接，每条保留最近 100 项且合计最多 65536 个 UTF-16 单元，单条负载最多 8192 个单元。清空后旧连接停止显示。面板导出不含消息内容，详情「复制全部」包含当前记录的消息。

- 在网络面板搜索「预检」查看 CORS Preflight。预检请求仍尝试读取正文，WebView 找不到正文时显示专门提示。普通 OPTIONS 请求保留原有行为。

### 查看站点存储（preview7）

打开 HTTP(S) 网页，向左滑动底部标签栏，点「存储」。面板只读，点「刷新」重新读取当前主页面的数据。

- **Cookie**：普通模式显示网页可读的 Cookie。CDP 连接后按当前网址查询，可查看内核提供的域名、路径、HttpOnly、Secure、SameSite 和有效期。保留同名不同路径的条目。CDP 查询失败时退回网页可见范围，以面板提示为准。最多显示 500 条。
- **Local Storage / Session Storage**：显示当前主页面所属来源的键名，点开时才读取对应值。若键名或页面发生变化，请刷新后重新选择。列表检查前 1000 项，键名最多 8192 个 UTF-16 单元，合计最多 131072 个。超出限制时有提示。
- **查找与复制**：按键名或 Cookie 属性筛选，点开后可在值内搜索、查看格式化 JSON，分别复制键名或原值。单个存储值最多读取前 524288 个 UTF-16 单元。截断时只能复制片段。
- 退出面板或换页时丢弃当前列表和详情。存储快照不附加到 TXT 或 HAR。网络记录本身仍可能有 Cookie 等敏感头。复制存储内容时会标记剪贴板数据为敏感，请留意剪贴板同步和分享范围。

### HAR、CORS 与 SSE（preview6）

- 在「网络 → 导出 → 保存 HAR 1.2」保存当前列表中全部 HTTP(S) 记录，包含其他导航，不受筛选影响。保留 TXT 分享和保存。HAR 不含控制台、Blob、WebSocket 或 SSE 事件内容。进行中的请求使用导出时的快照。
- 默认移除查询参数、URL 凭据和片段，只保留少量请求头和响应头，不含正文。域名、路径和 IP 仍可能有敏感信息。勾选后会包含可见头、查询参数、可用的文本请求体和响应正文，可能含令牌和个人数据。缺失或不完整的请求体、multipart 不导出。截断的响应正文带有标注。
- HAR 计时由现有记录换算，连接时间包含 TLS，缺失的发送时间按 0 处理。未知响应状态记为 0。仅记录模式没有实际响应数据，拦截 GET 的结果来自重放。可用 _source 区分来源。
- CDP 模式搜索 CORS 或「预检」，点请求查看概览。能取得内核错误时展示错误码和中文解释。通过相同会话、地址及内核发起请求 ID 关联预检和实际请求。仅凭 HTTP 200 或缺少某个可见头不会判定跨域成功或失败。
- 搜索 SSE，点开默认进入「事件」。原生 EventSource 使用内核事件。Fetch / XHR 的 text/event-stream 响应使用内核流式数据，适合查看 POST 返回的事件流。点顶部状态可暂停显示，后台继续接收。每个请求最多保留最近 100 条，合计最多 65536 个 UTF-16 单元，单条数据最多 8192 个单元。
- Fetch 实时显示依赖 WebView 流式接口。如果没有收到事件且响应正常结束，会尝试从不超过 2 MiB 的已收正文补读，时间按完成时刻标注。普通分块 JSON、NDJSON 不在 SSE 解析范围内。

### TLS 与证书、复制为 cURL（preview5）

- 在 HTTPS 请求详情点「TLS 与证书」。CDP 有安全信息时显示 WebView 实测的协议、加密套件、签发者、有效期和备用名称。缓存或内核未提供证书信息时可能没有入口。
- 「拦截 GET」展示最近一跳重放连接的证书信息，使用证书例外时会提示。诊断面板可点每组的证书行查看 OkHttp 返回的证书链、签名算法、公钥类型、SHA-256 指纹，支持复制信息和导出 PEM。主动测试另建连接，结果可能与 WebView 不同。
- 完整诊断按逐 IP 测试取得的站点证书指纹比较，至少需要两个有效样本。报告包含指纹。指纹差异可能来自 CDN 配置或证书轮换。
- 在 HTTP(S) 请求详情点「复制为 cURL」，预览适用于 Bash / sh 的命令。默认去掉查询参数和正文，请求头只保留 Accept 和 Content-Type。勾选后会包含查询参数、可用请求头（可能含 Cookie、Authorization）和已采集的完整文本请求体。路径本身也可能敏感。复制前请核对。
- 命令根据原始请求记录生成，省略 URL 中的账号密码、片段和部分传输相关头。截断的正文和 multipart 不拼入命令。工具不会执行命令，手动执行可能重复提交操作。

### 网络诊断（preview4 起）

从「诊断」输入域名，或在 HTTP(S) 请求详情点「诊断」带入站点及计时快照。点快速或完整诊断才会主动请求。诊断只 GET 根路径，保留协议和端口，去掉路径参数和片段，不带网页凭据、不跟随跳转。检测到系统代理时跳过直连。

- 快速诊断使用当前 Android 网络解析地址，按系统顺序连接。第一次读取成功后在同一连接池再次请求，报告实际是否复用。
- 完整诊断再按 IPv4、IPv6 和 HTTPS 限定 HTTP/1.1 分组测试，并逐一比较最多 8 个解析地址。保留原始主机名与证书校验。无 IPv6 默认路由时跳过 IPv6 专项。
- 每组独立连接池，串行请求，每次最多读取 1 MiB，连接超时 12 秒、读超时 10 秒、单次调用上限 30 秒。可随时停止。检测到默认网络变化会停止，排除未完成项。
- 色条表示每次请求中的阶段占比。DNS 单列，TCP 和 TLS 包含失败尝试，等待从发完请求头计至收到响应头，其他包括发送和读取。完成次数包括收到 HTTP 错误码并完成读取的请求。原记录与 OkHttp 使用的客户端、路径及缓存不同，时间仅供对照。
- 「复制」「导出」仅包含本次诊断快照，可能包含域名和 IP。分享前请核对。网络面板普通导出不附加诊断数据。

### 面板

底部面板分 **网络 / 控制台 / 元素 / 源码 / 性能 / 诊断 / 存储 / 信息** 八块。控制台自动注入钩子，捕获 `console.*`、未捕获异常和 Promise 拒绝。点任意请求打开全屏详情，可分别查看概览、请求头、响应头、响应体。右上角「复制全部」复制整条记录，阅读器的「复制」只复制当前内容。

顶栏：`‹` `›` `⟳` 前进后退刷新，`主页` 回到内置引导页（跳回历史第一条，不新增记录），输入框右侧的 `✕` 一键清空（有内容时才出现）。

### 协议选择

模式行右侧三个绿色胶囊可以随时切换重放连接使用的协议：

| 选项 | `protocols()` | 语义 |
|---|---|---|
| **自动**（默认） | `[HTTP_1_1, HTTP_2]` | h2 优先，服务端不支持则回落 h1，最接近浏览器 |
| **H1** | `[HTTP_1_1]` | 真能强制降级，服务端都支持 h1 |
| **H2** | `[HTTP_1_1, HTTP_2]` + 结果检查 | 不是"只接受 h2"。OkHttp 3.x 的 `protocols()` 要求列表里必须有 h1，没法靠列表强制；实际做法是协商完再检查 `response.protocol()`，不是 h2 就记一条「服务端没协商到 HTTP/2」并把页面交回 WebView |

因为没法在 ALPN 层强制，H2 选项的语义是「探测」而不是「强制」：连上之后看协商结果，不是 h2 就记一笔（`Replay.java:206-214`），页面交给 WebView 正常加载。切换协议后会自动重新加载当前页面，因为已加载的页面不会中途换协议。

详情页展示的是 `response.protocol()` 的真实结果，不是猜的。

## 元素检查 / 源码 / 执行 JS

面板有 6 个标签，tab 行可横向滚动：网络 / 控制台 / 元素 / 源码 / 性能 / 信息。

**元素** —— 点「开始拾取」后点页面元素，显示标签、id/class、CSS 选择器路径、位置尺寸和十余条关键计算样式，页面上有高亮框跟随滚动。拾取模式下页面不响应点击，但可以正常滚动（位移超过 10px 视为滚动，不触发选取）；换页面会自动退出。

**源码** —— 两个视图，差别本身就是线索：

- **原文**：拦截层拿到的服务器响应字节，解码后展示。这是真正的 `view-source`，注释、原始缩进、还没被 JS 渲染的模板都在，最多保留 524288 个 UTF-16 代码单元。换页时清除旧原文，未接管新主文档时显示为空。
- **DOM**：`document.documentElement.outerHTML` 快照，反映 JS 执行后的结构。分片回传避免 IPC 大包，最多保留 800000 个 UTF-16 代码单元。换页或重新抓取后，旧快照的迟到分片会被忽略。

**控制台** —— 底部输入框在页面上下文执行 JS，结果显示为紫色 `[eval]` 日志。优先用 `eval` 而不是函数包裹，`return` 和局部变量声明都是正常语义。页面 CSP 的 `script-src` 不含 `'unsafe-eval'` 时自动改走直接注入：宿主 `evaluateJavascript` 不受页面 CSP 约束，否则严格 CSP 的站点连 `document.title` 都执行不了。

## 全屏与代码阅读（1.6.0）

- 面板右侧的「全屏」可展开任意标签，点「半屏」或按返回键恢复。开始拾取元素时自动恢复半屏。查看详情时 WebView 仍继续运行。
- 原文、DOM 和请求详情按行显示。特别长的行每约 512 个 UTF-16 代码单元分成一段，↳ 表示续行，复制时不插入换行。单段内可长按选择，跨段复制请先长按起点行号，再长按终点行号。头信息页长按行号复制单项。
- 工具栏可横滑。点「搜索」输入关键字，用 ↑ / ↓ 循环跳转，「Aa」切换大小写匹配。搜索针对当前显示版本，可跨续行。点「高亮」「换行」「行号」开关对应显示，A− / A+ 调整字号。关掉换行后可横向滚动每一段。
- HTML、JSON、JavaScript、CSS 使用轻量语法着色。完整 JSON 默认格式化，点击行号旁的三角折叠或展开节点；搜索会展开所有节点。「原文」可切回原始文本。无效、超深或格式化后过大的 JSON 保留原文。高亮只辅助阅读，不验证语法。
- 拦截 GET 的文本预览最多保留前 512 KiB。历史请求体与响应体共用 8 MiB 文本预算。包含 CDP 记录时，预算按应用堆上限的 1/16 调整，最低 8 MiB、最高 24 MiB。超出时将较早的长文本缩至前 2048 个 UTF-16 单元，最近两条 CDP 主文档优先保留。此限制不包含主文档原文、DOM、日志、临时排版和网络缓冲区。被截断的响应会显示原因，搜索和复制范围仅限保留部分。

## 性能

「性能」tab 汇总当前页面的加载情况：

- **里程碑**：从 WebView 的 Performance API 读取 TTFB、DOMInteractive、DOMContentLoaded、FCP、LCP、load 和简化的 CLS 累计值（LCP / CLS 用 `PerformanceObserver` 在注入时开始观察）。各模式都会采集；加载完成后自动取两次，也可点右上角「刷新」手动重取。没有 Navigation Timing Level 2 的旧内核回退到 `performance.timing`。
- **长任务**：统计主线程长任务次数、总耗时和每次超过 50 ms 的累计时间，列出最慢 5 次的耗时、浏览器归因和开始时间。归因如 self 表示当前上下文，不能直接定位到脚本行。
- **交互延迟 INP**：用 Event Timing 观察点击、触摸和键盘交互，同一 interactionId 取最长事件，按交互总数每 50 次跳过一个最慢样本，保留最慢 10 个候选。未提供 interactionCount 时按 Chromium 的交互 ID 间隔估算次数。结果为当前页面估值，短事件可能低于采集阈值。进入性能面板或点「刷新」更新快照，复制与导出使用最近快照。不支持的内核会单独提示。
- **资源与分类**：页面资源条目数量、传输与解压大小；按 MIME / 扩展名把当前页记录归为文档、脚本、样式、图片、字体、媒体、数据、其他，并列出重放耗时 Top 5。
- **瀑布图**：每行一个请求，横条从开始时刻画到结束时刻，右侧标耗时（最多画前 60 条）。有页面指标时用浏览器的资源计时（覆盖所有类型请求，各模式都能用）；没有时退回请求记录计时（拦截 GET 或 CDP）。横条分色显示 DNS、连接、TLS、请求等待和读取，灰色为其他或不可见阶段（如跨域计时受限）。已匹配的拦截请求按重放耗时占比分色，条长仍为浏览器计时，详情分别列出两种总耗时。点行查看并复制计时详情，可唯一关联时还能打开网络请求详情。
- **分阶段耗时**：拦截 GET 的每条请求在详情页「概览」、复制全部和导出里给出总耗时、DNS、连接（含 TLS）、等待首字节（TTFB）、读取响应耗时，以及是否复用连接、网络传输字节（压缩后）与解压后大小。流式响应在内容读完或关闭时补齐完整耗时与传输字节，读完前摘要里用 `≥` 标出。
- 计时使用单调时钟；OkHttp `EventListener` 在连接与请求回调里累计各阶段，多跳重定向为各跳之和。沿用每域 6 路并发、整包读完才交回 WebView（超过 4 MiB 或流媒体才边读边传），未改动转发策略。

页面指标和耗时都包含调试层本身的开销，比裸浏览器慢是正常的；要测页面本身的表现，建议用「关闭」模式对照页面指标。跨域 iframe 的资源不在主文档的 Performance API 里。

## 崩溃日志
App 会接管未捕获异常，把堆栈写到 `Android/data/com.phoneinspect/files/crash/`（保留最近 5 份），下次启动时自动出现在「控制台」里，不需要连电脑。

要看实时日志还是得用 adb：

```bash
adb logcat -b crash -d          # 只看崩溃缓冲区
adb logcat AndroidRuntime:E *:S # 只看异常
```

## 版本

版本号唯一来源是 `version.properties`，`build.sh` 读它并通过 `aapt2 --version-code/--version-name` 注入，清单里不写死，避免两处漂移。

```
versionCode=28
versionName=1.8.0
```

改完直接 `bash build.sh`，App 内「信息」面板会显示当前安装的版本。每次发版记得 `versionCode` +1；加功能升中版本，修问题升修订号。

### 变更记录

**1.8.0** —— 运行时性能与交互式瀑布图

- 性能报告新增长任务统计、最慢任务和 INP 估值。
- 瀑布图按阶段分色，点击可查看计时并跳转至唯一匹配的请求详情。

**1.7.0** —— 性能面板与耗时分解

- 新增「性能」tab：页面里程碑（TTFB / DOMContentLoaded / load / FCP / LCP / CLS）、资源条目、请求分类汇总、重放耗时 Top 5 和瀑布图。
- 拦截请求新增分阶段耗时：DNS、连接（含 TLS）、等待首字节、读取响应，以及是否复用连接、网络传输字节；详情页、导出和性能报告都会显示。
- 耗时改用单调时钟；流式响应在读完时补齐完整耗时与传输字节，进行中显示 `≥`。
- 页面指标来自 WebView Performance API（三种模式都可采集），LCP / CLS 由注入的观察器累计。

**1.6.0** —— 全屏面板和代码阅读

- 源码与网络详情共用按需排版的阅读器，后台建立行索引，分段显示超长单行。
- 增加语法高亮、匹配跳转、行号、字号调节、JSON 格式化和折叠。
- 增加响应预览容量和历史缓存预算。

**1.5.2** —— 导航归属与日志修复

- 换页时被主动取消的请求保留在原页面，标为「已取消」，不计入失败，也不再交回 WebView 重发。
- 网络与控制台按导航编号分组，迟到的记录归回原组。原文和 DOM 在新导航开始时失效。
- 每个进程只安装一次崩溃处理器，页面关闭时解除界面监听并取消待执行的刷新。
- 导出的每条网络记录与日志都带本地时间（含毫秒和时区）及导航编号。编号 0 表示未归属页面。
- 单条控制台消息最多保留 16384 个 UTF-16 代码单元，超长时显示原始长度。

**1.5.1** —— 修复流式响应、跨源跳转和导出保存

- 修复未知长度的大响应在切换流式传输时丢字节的问题，流式响应也会写回 Cookie 并记录重定向链。
- 跨源跳转不再携带原请求的 `Authorization`，TLS 证书例外按每一跳的目标单独判断。
- 从文件选择器返回时，即使应用进程已被系统重启，也能继续保存导出。

**1.5.0** —— 导出与分享

- 「导出」不再只往应用私有目录写一个找不到的 txt：现在会把网络记录、控制台日志和运行环境拼成一份文本，可选「分享…」走系统分享面板，或「保存到文件…」自己选位置（SAF，不需要存储权限）。
- 导出内容补上四态、说明、重定向链、请求头和响应头；文件不经过剪贴板。

**1.4.1** —— 控制台在严格 CSP 站点可用

- 页面 `script-src` 不含 `'unsafe-eval'` 时，控制台不再把输入交给页面里的 `eval`，改由宿主直接注入执行；`document.title` 这类最基础的表达式不会再被 CSP 拦掉。正常站点仍走 `eval`，语义不变。

**1.4.0** —— 从"能看到"补到"看得懂"

- **记录四态**：已接管 / 未重放 / 已探测未接管 / 失败，分别用绿、灰、橙、红。不再是满屏红 `ERR`，POST 埋点也不再被当成接口全挂。
- **导航分段**：列表按页面分成 `#1 / #2 / #3`，换页后旧记录不丢也不混，详情页能看到"这条是在哪个页面上发的"。
- **搜索与筛选**：网络页支持 URL / 方法 / 说明关键字和「只看失败 / 主文档」；控制台支持日志关键字和「警告+ / 错误」。tab 上显示 `1/75`，不会误以为请求只有一条。
- **清缓存**：信息页可以清 HTTP 缓存（含 301 跳转记录）或连 Cookie 一起清。301 被永久缓存导致"服务端改了浏览器还跳老地址"时用得上。
- **列表数据层**：记录带稳定 id，点击按 id 反查。修复加载中点第 3 行打开第 4 条，以及 `IllegalStateException: The content of the adapter has changed` 导致的进程崩溃。
- **流式转发**：超过 4MB 和流媒体改为边下边传，不再"读一截丢弃再让 WebView 重发"，服务端只收到一次请求。
- **换页取消**：切页面时叫停上一页还在跑的请求，被取消的不记为失败。

**1.3.7** —— 自签证书站点可选「继续访问」。

## 构建

不需要 Gradle，也不需要 Android Studio。工具链是 `aapt2 + javac + d8 + zipalign + apksigner`。

```bash
bash build.sh        # 调试包输出到 build/PhoneInspect-debug.apk
bash build.sh preview  # 独立调试包 .workbuddy/preview/build/PhoneInspect-preview.apk，可与正式版共存
bash deploy.sh       # 构建、校验并安装调试包（仅用于调试设备）
```

`deploy.sh` 存在的理由：`bash build.sh | tail -3 && adb install ...` 这种写法里，管道的退出码是 `tail` 的，**构建失败也会继续往下走**，于是把仓库里上一次残留的 APK 装到手机上，看起来像「先装了旧包再装新包」。`deploy.sh` 会检查构建退出码、比对 APK 与 `version.properties` 的版本、装完再回读设备上的 versionCode，任一步不符就中止。

首次运行会自动调用 `bootstrap.sh` 下载 build-tools 35 与 platform 35（约 120MB）到 `sdk/`。这一步是**从 Google 官方源下载 SDK 组件**，和安装 Android Studio 里勾选的是同一批文件。

依赖：JDK 11+、`curl`、`unzip`、`python3`（用于把 `classes.dex` 合进 APK，因为 Git Bash 没有 `zip`）。

已有 SDK 时可运行 `python3 tests/run.py` 做本地 JVM 回归测试。测试使用临时 Android 类替身，不需要连接手机。

### 本地发布签名（Windows）

维护者在 Git Bash 运行 `bash build.sh unsigned`，成功后在项目根目录的 PowerShell 运行 `.\release.ps1`。脚本核对包名、版本、对齐和发布证书指纹，验签通过后才替换根目录 APK。不会上传或发布。可加 -Candidate 选项将测试包单独保存到 .workbuddy/，保留根目录的正式 APK。其他开发者可直接使用调试构建。

- 发布证书 SHA-256 为 `138D0015EA0632CBBCF0249B6BC39F7BBFB74166E787FC1A3DFE42A39F168F65`。
- 发布密钥由维护者保管，不随源码分发。签名脚本不会自动创建或替换密钥。
- 本机密码由 Windows 当前账户保护。换电脑、重置系统前请导出独立备份。在 PowerShell 运行 `.\release.ps1 -Backup 'E:\PhoneInspect-release.p12'`，将示例路径换成离线介质上的新文件名。按提示设置独立的强密码并分开保管。备份包含私钥，不能上传到认证平台或提交到仓库。

## 原理

```
WebView 请求
   ↓
WebViewClient.shouldInterceptRequest()      ← 后台线程，可阻塞
   ↓
Replay.fetch()  用 OkHttp 重发一次（协议可选）
   ↓ 逐跳处理 3xx，记录重定向链，Set-Cookie 写回 CookieManager
WebResourceResponse(mime, enc, status, reason, headers, data)
   ↓
WebView 拿到"看起来像正常响应"的内容并渲染
```

几个必须踩过才知道的坑，代码里都处理了：

- **`getRequestHeaders()` 默认不含 Cookie**。WebView 故意不把它放进请求头，必须自己 `CookieManager.getCookie(url)` 取；而且每一跳都要重新取，跳转后域名和路径变了才是正确的那份
- 重发时**丢掉** `Accept-Encoding`，交给 OkHttp 自动协商并解压
- 重发时**丢掉** `If-None-Match` / `If-Modified-Since`，否则服务端返回 304 空包，页面直接白屏
- 回给 WebView 的头**必须删掉** `Content-Length` / `Content-Encoding` / `Transfer-Encoding`，因为 body 已被解压，长度和原头对不上会导致渲染失败
- `Set-Cookie` 不能靠响应头传给 WebView，要逐条写进 `CookieManager` 再 `flush()`
- **主文档的 3xx 只能记不能拦**。`WebResourceResponse` 的构造器硬性禁止 300–399，会直接抛 `IllegalArgumentException: statusCode can't be in the [300, 399] range`。所以主文档遇到 3xx 只能记下真实状态码和响应头，然后 `return null` 交给 WebView 自己重新请求并跟随跳转。代价是这次重放白发一遍，好处是文档 URL 由 Chromium 维护，页面里的相对路径不会解析错。子资源的 3xx 仍由工具手动跟随，能记全链路
- **缺 `Content-Type` 不能给 `octet-stream`**。HTML 会被当成二进制，页面静默白屏且不报错。要按扩展名兜底再嗅探内容
- **响应头没 charset 时不能硬编码 utf-8**。国内老站大量是 GBK，得先看 `<meta charset>`，再判断是否合法 UTF-8，都不是才回落 GBK
- **大响应边读边传**。已知超过 4 MiB 时直接流式转发。未知长度读到超过阈值时，将已读取的前缀接回剩余流，不需要重新下载。
- **深色渲染要三个 API 一起关**。`WebView.setForceDarkAllowed(false)` 在部分 WebView 上不生效，还得加 `WebSettings.setForceDark(FORCE_DARK_OFF)`，并给页面注入 `<meta name="color-scheme" content="light">`。否则页面会被当成深色主题渲染：`<p>` 的计算颜色是 `rgb(255,255,255)`，白底黑字的页面直接变成黑底白字
- **软键盘的回车在部分输入法上会触发两次** `onEditorAction`，一次导航发两遍请求。`go()` 里对同一地址做了 600ms 去抖

## 已知限制

- **HTTP/2 能看，HTTP/3 不能**。协议可切（自动 / 仅 h1 / 探测 h2）。但 OkHttp 从来没正式支持 QUIC，早年那个 `okhttp-quic` 分支早已废弃，所以 HTTP/3 完全看不到，QUIC 站点会退回 h2 或 h1。要看 HTTP/3 只能换 Cronet（包体积 10MB+）。
- **h2 只是"能连"，不是"等同浏览器"**。`shouldInterceptRequest` 是每请求一次阻塞调用，单例 OkHttpClient 的连接池能复用连接、多路复用流，但 h2 优先级、流依赖、103 Early Hints 这些调度行为拿不回来。
- **协议只管被拦截的请求**。POST、WebSocket、Service Worker 不走这里，仍然由 WebView 自己决定协议。
- **传统拦截模式拿不到 POST 请求体**。`WebResourceRequest` 不提供 body，所以非 GET 请求只记录 URL 和请求头、不重发。
- **超大响应与流媒体**。超过 4 MiB 或属于视频、音频、SSE 等类型时流式转发。流式文本关闭后从前 8192 字节生成预览，不会保留完整流。
- **主文档的 3xx 只探测、不接管**。能看到状态码和响应头，但响应体由 WebView 重新请求获取，这类跳转实际会发两次请求。
- **iframe 里的 console 收不到**。`evaluateJavascript` 只作用于主 frame，跨域 iframe 的日志拿不到。
- **跨域 iframe 里的元素选不进去**。同源 iframe 可以，跨域只能选到 iframe 这一层。
- **DOM 快照有失真**。不含 shadow DOM，`<input>` 的当前输入值也不在 `outerHTML` 里（那是属性不是属性值）。
- **源码原文依赖主文档响应**。在「拦截 GET」或「CDP」下重新加载网页，读取到 HTML 响应后才能查看。
- **JS 桥 `PI` 对所有页面开放**。恶意页面理论上能刷日志（有 500 条上限，风险很低）。只在调试自己的站点时用。
- **导出走文件或分享，不写剪贴板**。记录含 `Set-Cookie`，剪贴板对其它 App 可读；分享前确认接收方可信。分享用的临时文件落在应用 cache，只保留最近 5 份。
- **部分回退会重复请求**。正常接管时直接将响应交给 WebView。主文档重定向、H2 探测未协商到目标协议等情况下，WebView 可能重新请求。
- **性能数据含调试层开销**。拦截模式下请求由重放层转发，单域并发上限 6、整包读完才交给 WebView，所以 load 时间通常比裸浏览器长；页面里程碑和瀑布在「关闭」模式也能采集，可作为对照。流式响应的耗时在读取结束时才完整。
- 记录只存在内存里，切后台被回收就没了，最多保留 400 条；性能数据同样只在内存里，保留最近 12 次导航。

### 这些不打算做

公开 issue 之前先看这里，省得互相等：

- **HTTP/3 / QUIC**。OkHttp 从来没正式支持，要看只能换 Cronet（+10MB）。
- **Service Worker 注册与 CacheStorage 清理**。「清缓存」只清 HTTP 缓存和 DOM Storage，SW 需要另一套 API，收益低于复杂度。
- **macOS 构建脚本**。`bootstrap.sh` 只写了 Windows/Linux 两条分支，mac 用户可以手动放 SDK。
- **把记录持久化到磁盘**。会顺带把 Cookie 写进文件，风险大于收益。

## 目录

```
app/
  AndroidManifest.xml
  res/                          自适应图标
  java/com/phoneinspect/
    MainActivity.java           界面、WebView、网络模式、JS 桥、性能采集
    CdpNetwork.java             CDP 会话、HTTP、Blob 和 WebSocket 事件关联
    CdpMessages.java            WebSocket 消息历史
    CdpPrefix.java              流式正文备份与二进制 Blob 预览
    DevToolsSocket.java         当前进程的 WebView 调试套接字
    Replay.java                 重发与响应头抓取（核心）
    Navigation.java             导航编号、主文档原文与 DOM 快照
    Net.java                    数据模型与内存存储
    PanelAdapter.java           请求列表 / 日志列表
    Detail.java                 全屏请求详情
    Har.java                    HAR 1.2 导出与敏感字段处理
    Cors.java                   跨域错误说明与预检关联
    SseStream.java              SSE 事件解析与历史
    TlsInfo.java                WebView 安全摘要、证书链与 PEM
    CurlCommand.java            cURL 命令生成
    InspectDialog.java          证书详情与命令预览
    NetLab.java                 网络诊断与逐地址计时
    LabView.java                诊断面板与独立报告
    CodeReader.java             阅读器与搜索、选择、工具栏
    StorageData.java            当前页面的 Cookie 和 Web Storage 读取
    StorageView.java            存储面板、筛选与单项详情
    CodeDocument.java           文本索引和匹配
    JsonLayout.java             有大小和深度限制的 JSON 格式化
    Syntax.java                 轻量语法着色
    Perf.java                   页面性能模型、分类汇总与报告文本
    PerfWaterfallView.java      性能瀑布图
    ExportProvider.java         导出分享用的只读 ContentProvider
libs/
  okhttp-3.14.9.jar             纯 Java 版 OkHttp（非 4.x 的 Kotlin 版）
  okio-1.17.2.jar               OkHttp 依赖
bootstrap.sh                    下载 SDK 组件
build.sh                        一条命令出 APK
docs/                           README 用截图
```

## 自签名证书

访问证书不受信任的站点（自签名、证书链不完整）时会弹窗，可选「继续访问（不安全）」。确认后该 `host:port` 在本次运行内被记住，重放层与 WebView 都不再校验它的证书。

两条链路都要处理：我们自己的 OkHttp 重放，和 WebView 自己的请求（POST、未拦截的资源）。弹窗统一走 `onReceivedSslError` —— 重放失败后返回 `null`，WebView 会重试并触发它，所以在那一处弹一次即可。

例外只在进程内有效，重启 App 会重新询问；这是刻意的，避免一次误点变成长期后门。

## 使用边界

这个工具会把请求重放到自己的网络栈里，所以能拿到 `Set-Cookie`、真实状态码和完整重定向链；它也能在用户确认后，对指定站点信任任意证书。

**只用在你自己拥有的、或已获授权调试的站点上。**

- 所有数据只存在本机：没有账号、没有上传、没有统计、没有第三方 SDK。
- 为了让 `chrome://inspect` 能接进来做对照，App 无条件开启了 `WebContentsDebuggingEnabled`——能通过 adb 连上这台手机的人，也能查看这个 WebView 里的内容（包括 Cookie）。介意的话别在有敏感登录态的机器上用。
- 「继续访问（不安全）」只在本次进程内有效，重启即失效，不会变成长期后门。

## 许可

MIT，见 [LICENSE](LICENSE)。内置依赖 OkHttp 与 Okio，均为 Apache-2.0，详见 [THIRD-PARTY.md](THIRD-PARTY.md)。
