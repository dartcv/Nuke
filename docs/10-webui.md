# 10 配置界面

## 1. 定位

配置界面用 React 编写，运行在 **微信进程内**的 WebView 里。放在微信内是因为配置、诊断记录、查询缓存都存放在微信的数据目录，而且 Zygisk 模式下不一定安装了模块 APK。

配置界面本身是能力层的一个调用方：它读写配置、查看诊断、调试能力，全部通过 Bridge 调用能力与管理端点，不直接接触 Kotlin 内部对象。

## 2. 入口与容器

**入口**：系统功能 `system.settings_entry`（位于 `:ui`）在微信设置页加一个「插件」分组，里面是"Nuke"。

- 主入口：在微信的设置页（`MainSettingsUI`，“我”页里的“设置”打开的就是它）搜索栏下方、「账号」分组上方加一个分组：标题「插件」和一行「Nuke」。
  - 整个页面是一个列表，搜索栏是它的第一项，由 `SettingAdditionHeaderSearch` 填充。分组加在这一项里，排在搜索栏下面；微信每次显示这一项都会清空重填，所以 Hook 填充它的方法，每次填完再加。
  - 分组不作为单独的一项插入列表：微信会把显示过的每一项的名字上报给服务器。
  - 行由那个列表自己的适配器造出来，所以日间和夜间都与别的行一样。微信的每一行都自带一个平时隐藏的分组标题，只有分组的第一行显示它，这里用的就是它。
  - 类按名字查找，方法按参数查找，都在第一次打开设置页时进行，不依赖任何查询，所以不用等扫描；结构不符时不加，写一条失败记录，只留备用入口。**待真机验证**。
- 备用入口：不依赖任何查询，只依赖 Android 框架类。模块经 `Instrumentation.callActivityOnCreate` 与 `callActivityOnNewIntent` 观察宿主的所有 Activity，发现 Intent 带有 extra `me.dartcv.nuke.open_settings=true` 时，在下一个恢复到前台的 Activity 上打开配置界面（微信已在运行时 extra 会走 `onNewIntent`）。触发方式有两种：模块自身 App 里的"在微信中打开设置"按钮（用微信的启动 Intent 加上该 extra，模块清单需用 `<queries>` 声明微信包名）；没有安装 APK 的 Zygisk 用户执行 `adb shell am start -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -p com.tencent.mm --ez me.dartcv.nuke.open_settings true`。这样即使查询全部失败，用户仍能打开诊断页。
- 打开设置不改变任何配置，所以不校验是谁发出的 Intent。

**首次启动**：`ui.welcomed` 还没有记下时，主进程在第一个可见的宿主 Activity 上自动打开只含欢迎对话框的同一页面（`ui.init` 返回 `mode = welcome`），不用先进入配置界面；页面随 Activity 暂停交给下一个 Activity，回答后记下 `ui.welcomed` 并关闭。欢迎对话框在 Dex 查找对话框之前，回答后查找进度和结果都使用所选语言。

**容器**：点击入口后，在当前 Activity 上打开全屏 `Dialog`，内含一个 WebView。

- 不需要声明 Activity，不需要 Instrumentation Hook，三种加载方式都可用。
- 返回键交给页面：Bridge 发出 `ui.back` 通知，React 先处理页面内返回，已在首页时关闭 Dialog。
- 选图片要用到 Activity 的结果：`FilePicker` 从当前 Activity 打开系统的选择器，再 Hook 它的 `onActivityResult` 取回答案，所以不需要自己的 Activity。一次选多个文件时（`pickMany`）逐个交给调用方，每个都单独检查大小。

## 3. 技术栈与体积

| 项 | 选择 |
|---|---|
| 框架 | React 19 + TypeScript |
| 构建 | Vite，用 `vite-plugin-singlefile` 把 JS 和 CSS 内联成一个 `index.html` |
| 路由 | 不用路由库，页面状态自己管理 |
| 状态 | React Context + `useSyncExternalStore`，不用状态库 |
| 样式 | 自带的组件库 `src/nukeui/`（见第 7 节），手写 CSS + CSS 变量，不用第三方 UI 组件库或 CSS 框架 |
| 图标 | 用到的 Phosphor Icons（MIT）以内联 SVG 路径放在 `src/nukeui/Icon.tsx`，不用图标字体 |
| 国际化 | 不用 i18n 库，字符串来自 Android 资源（见 [03](03-i18n.md#7-react-页面取字符串)） |

- 构建产物的 gzip 大小由 CI 跟踪并有预算（见 [13](13-build-and-size.md#4-体积预算与报告)）。React 与 ReactDOM 是产物中最大的部分。
- 已决定保持 React，发布构建不把 `react`、`react-dom` 别名为 `preact/compat`。以后体积吃紧时，只改打包配置即可切换（gzip 后约省 40–50 KiB），代价是只能用两者都支持的 API。

## 4. 构建流水线

```text
ui/web/src/**  ─┐
keys.gen.ts  ───┼─ npm ci && npm run build（Vite）─▶ ui/web/dist/index.html
package-lock ───┘                                         │
                         :ui:bundle<变体>WebUi 复制 ◀──────┘
                                 ▼
          ui/build/generated/assets/bundle<变体>WebUi/webui/index.html（作为 :ui 的 assets 源目录）
```

- `:ui:webBuild` 与 `:ui:bundle<变体>WebUi`（例如 `:ui:bundleDebugWebUi`）是带输入输出声明的 Gradle 任务，源码不变时不重新构建。
- 完整构建需要 Node LTS 与 npm。只改 Kotlin 时可以用 `-Pnuke.webui.skip=true`，打包一个占位页面。
- 构建产物不提交到仓库。

## 5. Bridge 协议

页面与 Kotlin 之间用 JSON-RPC 2.0，与 MCP 保持一致：

- 页面 → Kotlin：WebView 上注册的 `@JavascriptInterface` 对象只有一个方法 `postMessage(json: String)`。
- Kotlin → 页面：`evaluateJavascript("window.__nukeBridge.receive(<json>)")`，用于返回结果和推送通知。
- 所有调用都是异步的，Kotlin 侧在工作线程处理，不阻塞 WebView 线程。管理端点和能力各用一个线程：能力可能要等微信的服务器，不能让其它操作排在它后面。管理端点里只有下载头像的 `module.peers.pictures` 也走能力的线程。
- 页面等 15 秒没有结果就报 `TIMEOUT`；`protocol.cgi_send` 等 35 秒，比能力自己的 30 秒时限略长（`client.ts` 的 `SLOW`）。

| 方法 | 说明 |
|---|---|
| `ui.init` | 返回语言、字符串表、主题、窗口边距、构建信息、加载方式信息 |
| `ui.close` | 关闭配置界面 |
| `ui.haptic` | 手机轻微振动一下（`{toggle}` 区分点击与开关）。这是通知，没有返回值；与 `ui.close` 一样在 Bridge 线程上立即处理，不排队等工作线程 |
| `ui.toast` | 用微信的 Toast 显示一条消息（参数是字符串键） |
| `ui.pickPicture` | 打开系统的图片选择，`{side}` 是最大边长（像素）。立即返回，结果由通知 `ui.picturePicked` 送来：`{data}` 是 `data:` 地址，`{error}` 是原因，都没有表示用户没选。选图可能超过调用的 15 秒时限，所以不用返回值 |
| `ui.pickFile` | 为一个文件选项打开系统的文件选择，`{id, key, type, maxBytes, side}`。容器把文件交给 `module.options.set_file`（也用于移除，只提供给页面），内容不经过页面；完成后发通知 `ui.filePicked`，`{error}` 是没有成功的原因 |
| `ui.restart` | 重启微信（所有进程）。先清除启动标记，这次退出不算启动崩溃。成功后页面随进程一起消失；三秒后页面还在，就提示没有重启 |
| `ui.answer` | 只用于第 11 节的对话框：`{button, chosen, typed, peers}`，按钮的位置、选中的选项、输入的文字和选中的会话 ID；直接点一个选项时 `button` 为 `null` |
| `ui.tray` | 只用于第 12 节的文件面板：`{action, …}`，`read` 返回所有包和文件，其余是页面上的一次操作（发送、试听、添加、移动、改名、删除、改设置）。`pictures` 与 `lengths` 要读文件，走能力的线程 |
| `cap.list` | 能力与管理端点目录（含可用性与锁定原因链），按调用方过滤 |
| `cap.call` | `{id, input}` → 结果。`id` 是管理端点或任何能力，后者的调用方身份为 `Caller.WebUi` |

管理操作（功能开关、配置读写、诊断、重新扫描、MCP 令牌）都是 `module.*` 能力，统一走 `cap.call`，Bridge 不为它们单独加方法。

Kotlin 推送的通知：`ui.back`、`ui.picturePicked`、`ui.filePicked`、`ui.themeChanged`、`ui.insetsChanged`、`ui.dialogText`（对话框的文字变了，如倒计时）、`ui.dialogProgress`（对话框的进度条变了）、`ui.trayChanged`（文件面板里的文件变了，页面重新 `read`）、`i18n.changed`、`config.changed`、`queries.changed`（扫描进度与结果）、`status.changed`（只在模块自身 App 中）。

## 6. 页面

| 页面 | 内容 |
|---|---|
| 首页 | 搜索功能（按名称、说明和 ID，结果按分类列出）；当前账号的资料卡（头像、昵称、用户 ID，点用户 ID 复制）；安全模式开关；功能分类；诊断、MCP、设置、配置备份（导出与导入）、关于的入口 |
| 分类 | 该分类的功能：开关、锁定标记、"重启后生效"标记，开发者模式下显示功能 ID。点开有选项的功能是选项对话框（按 Schema 通用渲染，一起保存），点开锁定的功能是原因链或失败记录。自己会做事的功能另有"运行记录"；选项里的按钮经 `module.features.run` 执行，它只提供给页面，不提供给 MCP；好友分组的头像由页面裁成 128 像素的小图，与选项一起保存；每个会话一张图片的选项直接以任务列表显示在对话框里，图片裁成 256 像素，超过 32 KiB 时降低质量 |
| 诊断 | 重启微信、诊断报告、设备检测的入口、清除模块数据、各状态的功能数量、失败记录（查看、清除即解锁）、失败的查询、不可用的能力 |
| MCP | 开关、监听地址与端口、令牌列表与作用域、每个 `DESTRUCTIVE` 能力的允许开关。审计目前只写日志 |
| 原始请求 | 开发者模式下才有入口。填路径、CGI 编号、长连接的请求编号与响应编号（可为 0）和内容（JSON、Hex 或 Base64），经 `protocol.cgi_send` 发送；发送前显示大小和前 256 字节并确认，同一时间只有一个。响应可以按三种格式查看和复制。JSON 里超出 2^53 的整数由 `bytes.ts` 改写成 `{"$varint":"…"}`，不会被 JavaScript 舍入 |
| 设备检测 | 点首页的头像或从诊断页进入，内容见 [11 第 8 节](11-diagnostics.md#8-设备检测) |
| 设置 | 外观的入口；开发者模式 |
| 外观 | 主题（跟随系统 / 浅色 / 深色）、语言（跟随系统 / 简体中文 / 繁體中文 / English）、强调色、点击振动；背景图片及其模糊、压暗、卡片不透明度与卡片模糊 |
| 关于 | 模块、微信、加载方式与框架的版本，宿主代码身份，Zygisk 启动记录，源代码与频道的链接（端点 `module.link.open` 只接受这两个名字，不接受网址）。从这里打开开源许可页：每个第三方组件一行，点开是许可全文 |

欢迎对话框可以选语言；有功能模板时还可以选一组要开启的功能（`Templates.kt`：目前没有模板，页面就不提这件事）。模板里的功能不需要先设选项，不影响别人看到的内容，也不以用户的名义发送任何东西，由测试对照功能目录检查。应用模板只开启功能，不关闭也不改选项。首次启动时它自动出现在查找进度对话框之前；如果还没记下 `ui.welcomed` 就从设置入口打开配置界面，页面里也会显示同一个对话框。关闭对话框后记下 `ui.welcomed`，不再询问。

关闭配置界面时，如果功能的开关或选项和打开时不一样，或者安全模式等新增了需要重启才生效的更改，会先问一次是否重启微信。支持热切换的功能也算：它们的 Hook 立即生效，但微信已经显示或缓存的内容不一定跟着变。改了又改回去的、没存成功的、打开之前就在等待重启的不算；主题、语言、MCP 等当场生效的设置也不算。

首页始终保留，其它页面直接替换它，没有过渡：新页面立即出现并像果冻一样抖一下（`Pages.tsx`，关键帧由两个不同步的弹簧算出），返回时首页同样抖一下。系统要求减少动画时不抖。点击时手机是否振动由“外观”里的设置决定，默认关闭，界面上的抖动与它无关。

资料卡来自 `module.account.get`，它只提供给页面，不提供给 MCP。内容来自 `HostServices.account()`（见 [12](12-host-access.md#5-宿主服务)）。头像只有网址，由模块在微信进程里下载；页面的 CSP 不允许外部图片，头像以 `data:` URL 传入。这些内容不写入日志和诊断报告。

选择会话的列表（`PeerEditor.tsx`，选项和第 11 节的对话框共用）用搜索框上方的下拉选项（nukeui 的 `SelectRow`）切换好友、群聊、公众号，只列出该处能选的种类，只有一种时不显示；打开时停在第一个有已选项的种类，已选的排在最前，搜索只在当前种类里进行。名单来自 `module.peers.list`。头像只为滚动到眼前的行读取：页面把 ID 攒成每批最多 16 个交给 `module.peers.pictures`，模块下载后缩小，以 `data:` URL 返回，在内存里保留最近 300 张。网址留在模块里（`PeerBook`），页面只能要名单上的人的头像，不能让模块访问别的地址。没有头像或下载失败时显示名称的第一个字。

返回键依次关闭最上层的菜单、对话框、页面，清空搜索，最后关闭配置界面（`Store.pushLayer`）。

开源许可的清单与全文在 `src/licenses/`。`licenses.test.ts` 把清单与 `native/third_party.lock.json`、`Cargo.lock`、`package.json` 和版本目录比较，加了依赖却没列出时测试失败。DexKit 自带的第三方代码和传递依赖没有锁文件可比，升级 DexKit 时要人工核对。

按 Schema 生成表单的通用能力调试台没有做：调试协议用“原始请求”，其它能力可以经 MCP 调用。

分类页完全由数据驱动：功能描述符给出 ID、分类、状态、选项 Schema，页面用派生字符串键取标题与说明。新增功能不需要改页面代码。

## 7. 主题与适配

- 外观与交互照搬旧版的设计系统 NukeUI（1.0.7 的 `core/designsystem`，Compose）。`ui/web/src/nukeui/` 是它的网页版：尺寸、颜色、时长与 Compose 代码一致（1 dp = 1 px），不依赖本项目的其它代码，页面只从 `nukeui/index.ts` 导入。没有用到的组件（底部抽屉、溢出菜单）没有移植。
- 强调色由 `color.ts` 换算成各处用到的颜色；与底色太接近的会调整明度，对比度至少 2.1，小字至少 4.5。没有选过时不保存，用默认色。
- 背景图片由系统的图片选择器选取，缩小到屏幕大小，以 `data:` URL 存在模块数据目录的 `background` 文件里（上限 8 MiB），经 `module.background.get` 交给页面。它不进配置备份，也不提供给 MCP。
- 点击效果：`press.ts` 用一个全局监听器处理所有带 `data-press` 的元素。按下时按弹簧（阻尼比 0.5，刚度 300）缩小 4 px，随手指倾斜，松手弹回；开始滚动即取消。快速轻点时也会先压下七成再弹回，这一点比原版更明显。
- 其它动画用 CSS。Compose 的弹簧曲线换算成 `linear()`，不支持它的 WebView（Chrome 113 以前）用相近的 `cubic-bezier`。系统关闭动画时全部停用。
- 主题默认跟随微信的夜间模式（`Configuration.uiMode`），也可以固定为浅色或深色；经 `ui.init` 与 `ui.themeChanged` 告知页面，页面切换 CSS 变量。
- 全屏 Dialog 采用边到边布局，系统栏边距经 `ui.init` 与 `ui.insetsChanged` 传给页面。

## 8. 安全

- 页面只从模块 APK 的 assets 读取，用 `loadDataWithBaseURL("https://nuke.invalid/", html, "text/html", "utf-8", null)` 加载。
- `shouldOverrideUrlLoading` 拒绝一切导航；`shouldInterceptRequest` 对除 `data:` 以外的任何请求返回 403（`loadDataWithBaseURL` 的主文档本身经 `data:` 加载，也会进入这个回调）；页面内声明 CSP：`default-src 'none'; script-src 'unsafe-inline'; style-src 'unsafe-inline'; img-src data:`。
- WebView 设置：`allowFileAccess = false`、`allowContentAccess = false`、禁止混合内容、关闭地理位置。
- Bridge 对象只注册在这个 WebView 上。
- 只在调试构建中开启 `WebView.setWebContentsDebuggingEnabled(true)`。
- WebView 只在主进程创建。

## 9. 模块自身 App

模块 APK 有一个最小的启动 Activity（`android.app.Activity`，不用 AndroidX），用于 LSPosed 的"模块设置"按钮与桌面图标：

- 加载同一个 `index.html`，`ui.init` 返回 `mode = standalone`。
- 页面在该模式下显示：激活状态、"在微信中打开设置"（见第 2 节备用入口）、启用步骤、"导出 Zygisk 安装包"（端点 `app.export_apk`：用系统文件选择器把 APK 原始字节保存为 `.zip`，可直接作为 Magisk 模块安装）、外观设置、桌面图标开关、版本、开源许可和项目链接。
- 不显示功能与配置，因为它们存放在微信的数据目录里。外观设置也是两份：这里改的只影响这个 App，存在它自己的 `config.json`。

激活状态由 `Activation` 判断，端点是 `app.status.get`，变化时发 `status.changed`：

| 状态 | 条件 |
|---|---|
| `ACTIVE` | 经典框架加载了模块（见 [04 第 2 节](04-loaders.md#2-入口元数据)），或 API 102 服务的作用域里有微信 |
| `STALE` | 同上，但服务报告微信的进程里运行的不是当前版本 |
| `UNSUPPORTED` | 同上，但微信没有以 64 位 ARM 运行 |
| `OUT_OF_SCOPE` | 服务已连接，作用域里没有微信 |
| `NONE` | 两者都没有。Zygisk 从这里看不到，页面会说明 |

桌面图标是 `activity-alias` `.MainActivityLauncher`，端点 `app.icon.set` 只启用或停用它。`MainActivity` 自己保留 `MODULE_SETTINGS`，所以隐藏后框架管理器仍能打开；没有框架时页面会先提醒，隐藏后只有重新安装才能找回图标。

## 10. 开发与调试

- 浏览器开发：`npm run dev`，使用 `src/mock/main.tsx` 模拟 Bridge，假数据也在其中，字符串来自三份 `strings.xml` 生成的 JSON（只用于开发）。查询参数 `samples` 加上模块自己没有的例子（每种选项、每种状态、失败记录和功能模板），`many` 加上约 200 个功能，`theme=dark`、`lang=en`、`empty`、`fail`、`damaged`、`standalone` 切换场景，`mode=welcome`（或 `welcomeOnly`）显示首次欢迎，`dialog=ask`（或 `input`、`pin`、`forward`、`items`、`many`、`details`）显示第 11 节的对话框，`dialog=stickers`（或 `voices`）显示第 12 节的文件面板，加上 `empty` 是没有文件的样子，`open=诊断|设备检测` 依次点击含有这些文字的按钮。
- 设备调试：调试构建中用 `chrome://inspect` 连接微信内的 WebView。
- 类型检查：`tsc --noEmit` 作为构建的一部分；Bridge 消息类型在 `src/bridge/protocol.ts` 中定义。

## 11. 微信里的对话框

功能在微信里弹出的对话框（询问、单选、多选、输入文字、选择会话、带搜索的详情）、启动时的 Dex 查找进度和扫描结果，由同一个页面用 nukeui 的 `Dialog` 画出来，外观、主题、强调色和语言与配置界面一致。

- 功能只描述内容：`ui.dialog { DialogContent(标题, 文字, 选项, 分组的详情, 输入框, 会话, 按钮, 进度条) }`（`:feature:api`），返回的 `OpenDialog` 可以改文字、改进度或关闭。
- `input = TextInput(提示, 初始文字, 最大长度, 行数)` 加一个文本框（`isPin` 表示固定位数的数字密码：默认显示为圆点，可以点按钮查看，输满之前主按钮不能点，对话框不能截屏，也不交给系统的自动填充），`peers = PeerChoice(是否含群聊, 数量上限, 已选, 是否含公众号)` 加分栏、可搜索的会话列表（与会话选项用的是同一个）。按钮的 `onTap` 里用 `typed` 和 `peers` 取得结果，会话是 ID；要的内容还没填好时主按钮不能点。有这两样时，点对话框外面不会关闭它。没有前台 Activity 时返回 `null`。`:feature` 不依赖 `:ui`，由 `:app` 的 `HostSurroundings` 接到 `UiEnvironment.show`。
- `panel = PanelContent(图标名, 点会话时的回调)` 把同样的内容显示成从左边滑出的面板（`Panel.tsx`，「侧滑面板」使用）：顶部是随时刻变化的天空，太阳或月亮在对应的位置，月亮按当天的月相绘制；中间是各选项，图标名是 `Shortcut` 的小写名称，与 `Panel.tsx` 的 `ICONS` 对应，`Panel.test.ts` 检查没有遗漏；下面是未读且没有免打扰的会话，由页面自己通过 `conversation.list` 读取。点会话时 `button` 为 `null`，`peers` 是那一个会话的 ID。点面板外、返回键或向左滑动都会关闭。
- 容器仍是当前 Activity 上的全屏 `Dialog` 加 WebView（`PageDialog`），窗口透明，由窗口压暗后面的微信。加载的是同一个 `index.html`，`<html>` 上多一个 `data-dialog`，页面背景因此透明。`ui.init` 返回 `mode = dialog` 和内容，页面除此之外只读取设置里的外观。
- 用户的回答经 `ui.answer` 送回，返回键、点对话框外面和“取消”都算没有选择。一个对话框只有一个结果（`Question`）：回答、被用户关闭，或因为功能关闭、Activity 结束、页面出错而作废；作废时不通知功能。
- 页面没起来之前看不到对话框，但它已经挡住了触摸，所以 8 秒内没有 `ui.init` 就关闭并写一条失败记录。没有退回系统对话框的做法。
- 内容可能来自聊天，只经 Bridge 以 JSON 传递，不进入日志。

## 12. 表情与语音面板

「表情面板」「语音面板」在聊天里长按表情或语音按钮打开，是从下边升起的一块面板（`Tray.tsx`），容器与第 11 节相同，只是窗口压暗得浅一些，看得到后面的聊天。

- 功能给 `DialogContent` 一个 `tray = FileTray`（`:feature:api`）：里面有哪些包、每个包有哪些文件，以及能对它们做什么。页面的操作经 `ui.tray` 到 `TrayCalls`（`:ui`），它检查参数后调用 `FileTray`；文件变了由 `OpenDialog.refresh()` 让页面重新读取。
- **包**：表情包、语音包就是功能数据目录 `saved` 下的文件夹，直接放在 `saved` 里的文件属于「默认」包，所以旧版本存下的文件都还在。包可以新建、改名、删除（连同里面的文件），默认包不能改名和删除。上次打开的包会记住。
- **发送**：点一下发送；打开“双击发送”后，第一下只是选中，语音同时试听，再点一次才发送。“发送后关闭面板”默认打开。这些设置就是功能自己的选项，在面板右上角和配置界面里都能改。
- **管理**：长按一个文件进入多选，可以移动到别的包或删除，语音只选一个时还可以改名。右上角的加号一次可以选多个文件，加到正在看的包里。
- **内容**：页面只拿到文件名、图片的 `data:` 地址和语音的时长，拿不到路径；图片与时长在滚动到时才读取。动图小于 200 KiB 时给原文件，更大的给一张静态缩略图，发送的始终是原文件。微信的语音是 SILK 格式，试听时用微信自己的解码方法转成 WAV（`VoiceQueries`），这个微信没有该方法时只能发送，不能试听。
- 出错时 Bridge 只回 `NOT_FOUND`，不带文件名，文件名因此不会进入日志。
