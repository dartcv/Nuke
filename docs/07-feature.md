# 07 功能层

## 1. 定义

功能是用户能在配置界面里开关的模块行为，例如"平板模式""旋转头像""隐藏某个入口"。功能可以：

- 通过 `HookService` Hook 微信（目标来自已声明的查询）；
- 调用已声明的能力；
- 订阅已声明的事件；
- 读取自己的选项。

功能**不能**：

- 自己实现"对微信做一个动作"。需要的动作如果还没有对应能力，就先新增能力。
- 引用其它功能，或依赖 `:capability:impl`、`:protocol:*`、`:core:loader`、`:mcp`、`:ui`。
- 自己开线程，或在生命周期之外持有 Activity、View。

## 2. 声明

下面的例子只说明写法，模块里没有这个功能。

```kotlin
// :feature  me.dartcv.nuke.feature.chat
@Feature(
    id = "chat.auto_reply",
    category = Category.CHAT,
    stage = Stage.EARLY,              // CRITICAL | EARLY | DEFERRED
    process = [ProcessKind.MAIN],     // 默认只在主进程
    hotToggle = true,                 // 开关无需重启微信
)
@Requires(capabilities = [SendMessage::class], events = [MessageReceived::class])
object AutoReply : FeatureEntry {
    val answer = stringOption(default = "", maxLength = 200)      // 选项键取属性名：answer
    val friends = peerListOption(groups = false)

    override fun FeatureScope.install() {
        events.subscribe(MessageReceived) { event ->
            if (config[answer].isEmpty() || event.peer.id !in config[friends]) return@subscribe
            caps.newCall(SendMessage, SendMessage.Request(event.peer, Element.Text(config[answer]))).enqueue { }
        }
    }
}
```

- `id`：`<领域>.<名称>`，发布后不改名。标题与说明的字符串键由 ID 派生（`feature_chat_auto_reply_title` / `_desc`），见 [03](03-i18n.md#4-键命名)。
- 功能是 `object` 或有无参构造器的类；KSP 拒绝 abstract、inner、泛型类。
- `@Requires` 与 `@Optional` 的含义见 [06](06-query.md#3-声明依赖)。
- `FeatureEntry`、`FeatureScope` 与选项 DSL 位于 `:feature:api`。`:feature` 中的用户功能和 `:ui` 中的系统功能都依赖它。

## 3. 安装阶段

| 阶段 | 时机 | 用途 |
|---|---|---|
| `CRITICAL` | `Application.onCreate` 之前，同步 | 必须在微信初始化前生效的 Hook；尽量少用 |
| `EARLY`（默认） | `Application.onCreate` 成功返回后，同步，先于首个 Activity | 大多数功能 |
| `DEFERRED` | 首帧之后 | 与启动无关、可以晚装的功能 |

运行时先按进程、阶段、可用性（查询、依赖、失败记录、安全模式、用户开关）筛选，再实例化选中的功能，最后按阶段安装。`install` 总是在主线程上调用；耗时工作交给作用域提供的执行器。

## 4. 作用域

```kotlin
interface FeatureScope {
    val hooks: HookService          // 所有者已绑定为本功能
    val queries: QueryResults       // 只能取已声明的查询
    val caps: CapabilityClient      // 调用方已绑定为 Caller.Feature(id)，只能调已声明的能力
    val events: FeatureEvents       // 只能订阅已声明的事件
    val config: FeatureConfig       // 本功能的选项，读取时总是当前值，可监听变化
    val ui: FeatureUi               // 当前 Activity、Toast、对话框，Activity 前后台切换
    val folder: File                // 本功能在微信私有目录里的文件夹
    fun onTap(option: ActionOption, action: () -> Unit)         // 用户点了选项里的按钮，主线程
    val isClosed: Boolean           // 供后台的长任务检查
    fun post(delayMs: Long = 0, action: () -> Unit): Pending    // 主线程，可取消
    fun background(action: () -> Unit)                          // 可以等待文件与网络的线程
    fun isAvailable(dependency): Boolean    // 用于 @Optional 依赖
    fun onClose(action: () -> Unit)
}
```

Hook 动词（见 [04](04-loaders.md)）可直接在作用域上使用，目标是已声明的查询或 `Method`：

```kotlin
override fun FeatureScope.install() {
    forceResult(DeviceQueries.IsFoldable, value = true)
    after(ChatScreenQueries.AvatarVisibility) { update(receiver as View) }
    // 下面用到的查询是虚构的
    skip(SampleQueries.ShowNotice, SampleQueries.PlaySound)
    before(SampleQueries.Drag) { if (arg<Float>(0) < 0) returnEarly(false) }
    mapResult<Int>(SampleQueries.UnreadCount) { if (it > config[limit]) 0 else it }
}
```

- 功能拥有的订阅和资源都属于它的作用域。关闭作用域时全部释放，关闭是幂等的。
- 安装失败时回滚已注册的内容，并写失败记录。例外：还有可选查询没扫描时，失败说明不了什么，不写记录；功能处于 `PENDING`，扫描完成后再安装（不支持热切换的在重启后）。
- `post`、`background`、`onTap` 与界面回调里抛出的异常记为 `EVENT_DELIVERY`，功能继续运行；作用域关闭后它们不再执行。
- 读写文件、等待能力结果（`execute()`）只能在 `background` 里。
- 对话框用 `ui.dialog` 描述内容，由模块的页面画出来（见 [10](10-webui.md#11-微信里的对话框)）。作用域关闭时对话框随之关闭。
- Hook 回调里抛出的异常不会传进微信：该功能在本进程立即停用，写失败记录，下次启动时保持锁定，直到用户在诊断页清除（见 [11](11-diagnostics.md#3-失败记录)）。

### 会改变账号的功能

自动收红包和转账、自动点赞、批量群发与删除这类功能以用户的名义做事，都遵守：

- 对账号有影响的动作，**先把"已做"写进磁盘再执行**。结果不明（`TIMEOUT`、`INTERNAL`）按已做处理，不重发；只有确定没有发出（`NOT_READY` 等）才撤销记录，稍后再试。
- 记录文件损坏时按"都已做过"处理，不能当成空文件。
- 每一步之前重新检查账号、选项与作用域。
- 一次只做一件，前一件有结果后才做下一件，两次之间停顿一段带随机成分的时间，并有数量上限（每小时、每天或每次）。服务器第一次拒绝就停下，不换一个对象再试。
- 由用户点按钮开始、影响很多人的动作，先用对话框写明人数再确认；会一直自己运行的功能在说明里写清它会做什么、别人能不能看到。
- 自动抢红包的“模拟点击”打开微信的红包页，只按那一个“开”，并且只在这一页显示在最前面时按；用户自己打开的红包页不碰，实名等别的询问留给用户。微信不在前台时不领，也不改用网络请求。
- 付钱的事一律不自动做。领红包和收转账只进不出。抢礼物只是打开，填地址收下的那一步留给用户。
- 支付密码只有“指纹支付”会用到：它存在功能文件夹的 `password` 文件里，用 Android 密钥库里的 AES-GCM 密钥加密，每用一次都要验证一次指纹，指纹增加或清空后密钥由系统销毁。输入密码用页面的对话框（`TextInput` 的 `isPin`，见 [10](10-webui.md#11-微信里的对话框)），密码经 Bridge 只交给这个功能，不进入配置、导出、日志、运行记录、诊断报告和 MCP。
- 做了什么写进 `RecordBook`（`:core:host` 的 `storage` 包，存为 `folder/records.json`，最多 200 条，相同的失败只留最近一次）。有记录的功能，选项对话框里会出现"运行记录"。记录里有好友的名字，所以不进入日志、诊断报告，也不提供给 MCP；"清除模块数据"会删除它。

### 使用 AI 的功能

服务商的地址、模型和密钥由用户在“AI 服务”里填写，没有预设任何服务器。接口是 OpenAI 的聊天格式（`AiClient`），只接受 `https`，局域网地址除外。密钥属于填写时的那个服务器，地址改成别的服务器以后不再发送，要删掉重填。

- 聊天文字只发给这家服务商，只来自用户选的会话或刚刚点按的那一个；说明里写清这一点。
- 别人写的内容对模型只是资料。“AI 助手”只由用户输入的话开始，只能用用户勾选的能力（`Tool` 里列出的，没有 `DESTRUCTIVE` 和 `ADMIN`），每次改动先问用户。
- 自动回复（按关键词或由 AI）都经过 `Answering`：先记下再回答，每个会话每小时、所有会话每天都有上限，两个自动回复的账号不会一直互相回答。

### 脚本

“脚本”运行用户粘贴或从文件选取的 JavaScript，每个脚本在一个看不见的 WebView 里有自己的 Worker，没有网络、文件、Cookie 和存储。代码最多 64 KB，第一行的注释是名字。脚本能用的只有：

| 写法 | 作用 |
|---|---|
| `nuke.onMessage(f)` | 为该脚本选的会话有新消息时调用 `f({id, time, sender, peer: {type, id}, text, kind})`；不是文字的消息 `text` 为 `null`。自己发的不算 |
| `nuke.send(peer, text)` | 发文字，返回 Promise |
| `nuke.call(tool, input)` | 调用勾选过的能力，返回 Promise，失败时带原因。有 `list_friends`、`list_groups`、`group_members`、`list_conversations`、`list_messages`、`list_posts`、`send_message`、`add_note`、`mark_read`、`mute`、`pin`、`set_remark`、`like_post`、`comment_post` |
| `nuke.log(…)` | 记在内存里，留最近 100 行 |
| `setTimeout`、`setInterval` | 定时 |

针对一个会话的能力只在为该脚本选的会话里有效；好友、群、会话和动态的列表，以及点赞和评论不受此限制。改动之间停顿 1.5 到 5 秒，默认每个脚本每小时 20 次、所有脚本每天 100 次。WebView 的进程被系统结束后，所有脚本停下，直到用户保存或开关一个脚本，或者重启微信。

## 5. 开关与热切换

- `hotToggle = true`：关闭时关闭作用域（卸载订阅），开启时立即安装。
- `hotToggle = false`：配置界面显示"重启微信后生效"。
- 无论哪种，Hook 的物理卸载能力由后端决定（见 [04](04-loaders.md#语义规则)），功能逻辑上的停用总是立即生效。

## 6. 选项

选项是功能对象上类型为 `Option<*>` 的属性。KSP 读取这些属性的名称与类型，生成设置 Schema 和派生字符串键，配置界面按 Schema 通用渲染。**新增功能通常不需要写任何 React 代码。**

| 类型 | 声明 | 界面控件 |
|---|---|---|
| 布尔 | `boolOption(default)` | 开关 |
| 整数 | `intOption(default, range)` | 数字输入或滑块 |
| 字符串 | `stringOption(default, maxLength)` | 文本框 |
| 密钥 | `secretOption(maxLength)`，类型为 `String`。页面与 MCP 只看到是否已设置（圆点），导出的配置里没有它，导入时保留本机的；它在微信私有文件夹的 `config.json` 里是明文 | 文本框 |
| 枚举 | `enumOption(default = Mode.ALL)`，取值来自 Kotlin 枚举类型 | 单选 |
| 多选 | `enumSetOption<E>(默认值…)`，取值来自 Kotlin 枚举类型；存储里不认识的取值忽略，其余照用 | 多选对话框 |
| 字符串列表 | `stringListOption(maxItems)` | 列表编辑 |
| 会话列表 | `peerListOption(groups, maxItems, official)`；`official` 默认关闭，只有单凭会话 ID 就能工作的功能才打开，因为能力不认识公众号 | 好友、群聊、公众号分栏选择 |
| 每个会话一个数字 | `peerNumbersOption(range, groups, maxItems, official)`，类型为 `Map<String, Int>`；键 `*` 代表其余会话，存储为 `会话ID=数字` 的列表 | 同上，每行一个数字框 |
| 好友分组 | `peerGroupsOption(maxItems, maxPeers)`，类型为 `List<PeerGroup>`；存储为 `{name, peers, picture}` 的列表，名称不能重复，`picture` 是不超过 32 KiB 的 `data:` 图片或空 | 分组列表，每组可改名称、头像和好友 |
| 每个会话一张图片 | `peerPicturesOption(maxItems, groups, official)`，类型为 `List<PeerPicture>`；存储为 `{peer, picture}` 的列表，每个会话只有一项，`picture` 是不超过 32 KiB 的 `data:` 图片 | 直接列在选项对话框里：每个会话一行，点开更换或删除，最后一行添加 |
| 时刻 | `timeOption(hour, minute)`，类型为 `Int`，从零点起的分钟数 | 时和分两个数字框，24 小时制 |
| 颜色 | `colorOption(default)`，类型为 `Int?`（ARGB），`null` 表示不设颜色；存储为 `#AARRGGBB`，空字符串表示不设 | 颜色对话框，含不透明度和“清除” |
| 文件 | `fileOption(accept, maxBytes, side)`，类型为 `File?`；`accept` 是 MIME 类型，`side` 大于 0 时图片缩小到这个边长以内。存储为文件在功能文件夹里的位置 | 显示文件名，点一下用系统的文件选择器选取，旁边有“清除” |
| 按钮 | `actionOption()`，没有值；做什么由 `install` 里的 `onTap(选项) { … }` 决定 | “执行”按钮 |

- 选项键取属性名（转成小写下划线），所以属性名发布后不改。
- 枚举选项（单选与多选）必须使用 Kotlin 枚举类型，KSP 才能在编译期列出全部取值，生成 `option_<功能ID>_<选项键>_<取值>` 这类键并交给 `checkStrings` 检查。
- 默认值、范围等写在调用参数里，只在运行时使用；生成的描述符直接引用这些属性读取它们。
- 没有小数和百分比选项：用整数，单位写进标题或说明，例如“转一圈的时间（毫秒）”“透明度（%）”。
- 文件由模块在微信进程里直接从选择器复制到功能的文件夹（`<选项键>-<编号>/<用户的文件名>`），内容不经过 Bridge，所以不受它的大小限制。选好立即保存，不等对话框里的“保存”；每次选取路径都不同，功能在 `config.onChange` 里比较路径就知道换没换。文件丢失时读到 `null`。安卓不认识字体等类型，这时 `accept` 用 `*/*`，功能自己检查内容。
- 按钮用于“现在清理一次”这类由用户发起的动作。只有功能正在运行、改过的选项都已保存时才能点，否则页面写明原因。动作在主线程执行，要尽快返回，费时的工作交给 `background`；结果由功能自己用 Toast 或对话框告诉用户，两者都显示在配置界面之上。抛出的异常记为 `EVENT_DELIVERY`，页面也会提示。会影响账号或很多联系人的动作先用对话框确认。

## 7. 配置存储

- 配置存放在宿主数据目录 `no_backup/nuke-v2/config.json`，结构为"全局设置 + 每个功能的开关与选项值"。卸载模块不会删除它；配置界面提供"清除模块数据"。
- 只有主进程写入。写入方式：读最新值 → 修改 → 写临时文件 → `fsync` → 原子改名 → 递增代次。
- 其它进程用 `FileObserver` 监听改名事件，按代次重新加载。
- 支持导出与导入（JSON）；导入时先完整解码与校验，再一次性提交，损坏的备份不会部分写入。导出内容不包含 MCP 令牌，也不包含用户选的文件和它们的名字；导入后保留本机现有的文件。

## 8. 系统功能

少数功能属于模块自身，始终开启，不能被失败记录锁定（但失败仍会记录），在安全模式下也运行：

| ID | 位置 | 作用 |
|---|---|---|
| `system.settings_entry` | `:ui` | 在微信设置页的搜索栏下方加一个「插件」分组，从里面打开配置界面；首次启动先弹出欢迎对话框（见 [10](10-webui.md#2-入口与容器)） |
| `system.init` | `:app` | 欢迎结束后的查找进度对话框、扫描结果弹窗、重启提示 |

## 9. 默认值与分类

- 用户功能默认关闭。只有声明了 `defaultEnabled = true` 的默认开启，目前没有。配置里没有记录开关时用默认值；只改选项不算碰过开关。
- 分类有 `chat`（聊天界面）、`message`（消息）、`media`（媒体与表情）、`home`（主页）、`contacts`（联系人与群）、`moments`（朋友圈）、`payment`（红包与支付）、`miniapp`（小程序）、`channels`（视频号与公众号）、`calls`（通话）、`look`（界面美化）、`automation`（自动化）、`other`（其他）和留给系统功能的 `system`，名称的字符串键是 `category_<分类>`。没有功能的分类不显示。分类里不再分组。
- 新增一个分类要改三处：`:core:runtime` 的 `Category` 枚举、三种语言的 `category_<分类>`、`ui/web/src/pages/Home.tsx` 的 `ICONS`（图标与首页上的次序）。

## 10. 迁移旧功能

旧版（1.0.7）的功能这样迁移：

1. 先把功能里"对微信做动作"的部分拆成能力（契约 + 处理器）。
2. 把定位逻辑改写为 `:query` 中的查询对象，写清锚点注释；类名没有混淆时用 `HostMethod`。旧版的描述符和字符串锚点是按更早的微信写的，要在 8.0.81 上重新核对。
3. 功能本身只保留 Hook 与业务判断，用 `@Requires` 声明全部依赖。
4. 文案全部移入 `:i18n`，补齐三种语言。
5. 按功能该做的事写测试。

迁移来的功能、它们与旧版和 WeKit 的对照、没有迁移的功能和原因，见 [15 功能列表](15-features.md)。WeKit 使用 GPL-3.0，旧版有些代码与它同源，所以两边的代码都不能搬过来：只看它们做什么，怎么做从微信自己的代码里找。

写新功能时可以参考：

| 要做的事 | 参考 |
|---|---|
| 固定微信方法的返回值 | `other.tablet_mode`，在 `CRITICAL` 阶段安装 |
| 跟着聊天里的消息行 | `chat.rotate_avatars` 与 `ChatRows.kt`（`watchRows`、`refillRows`） |
| 消息、会话、朋友圈动态、加号菜单里的菜单项 | `MessageMenu.kt`、`ConversationMenu.kt`、`PostMenu.kt`、`PlusMenu.kt` |
| 隐藏会话，并修正未读数 | `ConversationList.kt` 的 `hideConversations` 与 `refreshHidden` |
| 按住输入栏的加号、表情或语音按钮 | `onHold`；微信只在建立输入栏时给按钮命名，所以这样的功能要重启微信才生效 |
| 资料页和群资料页的一行 | `InfoPage.kt` 的 `addToInfoPage` |
| 自动收取、自动点赞 | `Taker.kt`、`NewPosts.kt` |
| 对很多人逐个执行，带进度和“停止” | `oneByOne` |
