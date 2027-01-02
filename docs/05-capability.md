# 05 能力层

> 现状：下面的机制都已实现。对微信的能力见 [11 节](#11-现有的能力与事件)；`conversation.mark_read`、`moments.like` 等没有列在那里的只是举例。

## 1. 定义

| 概念 | 是什么 | 例子 | 谁能调用 |
|---|---|---|---|
| 能力 | 对微信的一个操作，请求/响应式 | `account.get`、`message.send` | 功能、MCP、配置界面、其它能力 |
| 事件 | 微信推给模块的通知 | `message.received` | 功能订阅；MCP 轮询 |
| 管理端点 | 管理模块自身，形式与能力完全相同，位于 `module.*` 命名空间 | `module.features.set`、`module.queries.rescan` | 配置界面；MCP 需管理员作用域 |

能力层分三个模块：

- `:capability:api`：契约（ID、请求/响应模型、风险等级）、共享模型、客户端接口（`client` 包）、处理器 SPI（`spi` 包）。纯 JVM，**不出现任何 Android 或微信类型**，调用方只依赖它。
- `:capability:runtime`：客户端实现、拦截器、路由、调度、事件总线、JSON 动态入口。只有 `:app` 依赖它。
- `:capability:impl`：处理器，真正调用微信（微信自己的服务、界面或协议层）。

管理端点的处理器在 `:app` 的 `assembly` 包里，因为只有组装层能看到配置、诊断、查询状态等全局对象。

## 2. 声明契约

```kotlin
// :capability:api  me.dartcv.nuke.capability.spec.message
@CapabilitySpec(
    id = "message.send", risk = Risk.WRITE, timeoutMs = 30_000,
    summary = "Send a text to a friend or a group. ...",   // 给 LLM 看，英文，不是外显字符串
)
object SendMessage : Capability<SendMessage.Request, SendMessage.Response> {
    @Model data class Request(
        @Doc("Target conversation.") val peer: Peer,
        @Doc("A text; other things can only be received.") val content: Element,
    )
    @Model data class Response(
        @Doc("Message id assigned by WeChat's server, ...") val msgId: String?,   // 64 位 ID 用字符串
    )
}

// 请求和响应都没有内容时写 Unit
@CapabilitySpec(id = "conversation.mark_all_read", risk = Risk.WRITE, summary = "Mark every conversation as read.")
object MarkAllRead : Capability<Unit, Unit>

// 事件
@EventSpec(id = "message.received", risk = Risk.READ, summary = "A new message of a friend or in a group arrived ...")
object MessageReceived : Event<MessageReceived.Payload> {
    @Model data class Payload(val peer: Peer, val senderUid: String, val msgId: String, val time: Long, val content: Element)
}
```

共享模型放在 `me.dartcv.nuke.capability.model`：

```kotlin
@Model data class Peer(val type: PeerType, val id: String)   // id 是微信的会话 ID：好友的 wxid，或群的 …@chatroom
enum class PeerType { FRIEND, GROUP }

@Model sealed interface Element {                            // 微信的一条消息只有一样内容
    @Variant("text") data class Text(val text: String) : Element
    @Variant("other") data class Other(val kind: Int) : Element   // 只会收到；kind 是微信的消息类型
}
```

### 模型规则

- 响应为 `Unit` 的能力编码为空对象 `{}`。
- 支持的类型：`Boolean`、`Int`、`Long`、`Double`、`String`、`ByteArray`（JSON 中为 base64）、枚举（JSON 中为字符串）、`List<T>`、`Map<String, T>`、可空与默认值、嵌套 `@Model`、带 `@Variant` 的密封接口（JSON 中以 `type` 字段区分）。
- 消息 ID、用户 ID、会话 ID 等 64 位或可能超过 2^53 的值一律用 `String`。
- 校验注解：`@Size`、`@Range`、`@Pattern`，在 JSON 解码时检查，类型化调用不检查；`@Doc` 写进 Schema 的 `description`。
- 模型里不能出现微信对象。微信对象只存在于处理器内部。

- 一个模型最多 4 个带默认值的属性；构造器里的 `require` 失败算作输入错误。

### KSP 为每个契约生成

- 请求/响应的编解码器（基于 `org.json`，系统自带，零依赖）。
- 输入与输出的 JSON Schema（2020-12 的一个子集）。
- 契约索引项：ID、风险、受众、说明、Schema、编解码器、默认超时、派生字符串键 `cap_<id>_title` / `cap_<id>_desc`。

## 3. 调用模型

调用方式刻意模仿网络客户端：构造请求 → 得到 `Call` → 同步 `execute()` 或异步 `enqueue()` → 拿到结果或错误。

```kotlin
// :capability:api
interface CapabilityClient {
    fun <Q : Any, R : Any> newCall(capability: Capability<Q, R>, request: Q, options: CallOptions = CallOptions.DEFAULT): Call<R>
    fun <E : Any> subscribe(event: Event<E>, listener: (E) -> Unit): Subscription
}

interface Call<R> {
    fun execute(): CapResult<R>                       // 阻塞；在主线程调用会直接抛 IllegalStateException
    fun enqueue(callback: (CapResult<R>) -> Unit)     // 回调线程由 CallOptions 决定
    fun cancel()
}

data class CallOptions(
    val timeoutMs: Long? = null,        // 为空时用契约的默认值
    val callbackOnMain: Boolean = false,
)

sealed interface CapResult<out R> {
    data class Ok<R>(val value: R) : CapResult<R>
    data class Err(val error: CapError) : CapResult<Nothing>
}
```

功能中的使用：

```kotlin
scope.caps.newCall(MarkConversationRead, MarkConversationRead.Request(peer)).enqueue { result ->
    if (result is CapResult.Err) scope.log.w("mark_read failed: ${result.error.code}")
}
```

每个调用方拿到的 `CapabilityClient` 已经绑定了自己的身份，不能冒充其它调用方。

## 4. 拦截器与调度

```kotlin
// :capability:runtime
interface Interceptor {
    fun before(call: CallInfo): CapError? = null    // 返回非空即短路
    fun after(call: CallInfo, result: CapResult<Any>, elapsedNanos: Long) {}
}
```

内置拦截器，按顺序：

| 顺序 | 拦截器 | 作用 |
|---|---|---|
| 1 | 可用性 | 能力被锁定或不在当前进程 → `UNAVAILABLE`，附原因链 |
| 2 | 权限 | 见第 5 节 |
| 3 | 限流 | 按调用方与能力计数；超限 → `RATE_LIMITED` |
| after | 审计 | 有界环形缓冲，只记录调用方、能力 ID、耗时、结果码，不记录请求内容 |

调度器负责拦截器管不到的事：

- **缺陷计数**：处理器每次抛异常、经 `reply.fail` 报告异常或回复 `INTERNAL` 都计数并进入诊断，达到上限即锁定（见 11），锁定后通知 `:app`。
- **回调线程**：`enqueue` 的结果在单独的线程上交付，不占用处理器线程，处理器卡死时调用方仍能收到 `TIMEOUT`。
- **线程**：处理器声明 `thread = CALLER | MAIN | WORKER`（默认 `WORKER`）。工作线程池很小（2–4 个，命名 `nuke-capabilities`），由 `:app` 注入执行器。
- **超时**：契约给默认值（默认 10 秒），调用方只能调小；MCP 调用上限 60 秒。超时后返回 `TIMEOUT`，处理器之后的回复被丢弃并记日志。
- **取消**：协作式。处理器可检查 `ctx.isCanceled`；取消后的回复被丢弃。
- **重试**：客户端从不自动重试 `WRITE` 与 `DESTRUCTIVE` 调用。

拦截器只有 before/after 两段，没有做成可改写请求的链式结构；将来确实需要重试或改写请求时再升级。

## 5. 调用方身份与权限

```kotlin
sealed interface Caller {
    data class Feature(val featureId: String) : Caller
    data class Mcp(val tokenId: String) : Caller
    data object WebUi : Caller
    data class Capability(val capabilityId: String) : Caller   // 处理器调用其它能力
    data object System : Caller
}

enum class Risk { READ, WRITE, DESTRUCTIVE }
enum class Audience { PUBLIC, ADMIN, UI_ONLY }
```

| 调用方 | 允许调用 |
|---|---|
| 功能 | 只能调用自己在 `@Requires` 中声明过的 `PUBLIC` 能力与事件 |
| 处理器 | 只能调用自己在 `@Requires` 中声明过的能力 |
| 配置界面 | `PUBLIC`、`ADMIN`、`UI_ONLY` 全部可调；`DESTRUCTIVE` 由界面先弹确认 |
| MCP | 由令牌作用域决定，见 [09](09-mcp.md#5-权限模型)；`UI_ONLY` 永远不可调 |
| 系统 | 全部 |

受众说明：

- `PUBLIC`：微信能力，默认全部导出给 MCP。
- `ADMIN`：管理端点（功能开关、配置、诊断、重新扫描），MCP 需要管理员作用域。
- `UI_ONLY`：涉及密钥的端点（例如 MCP 令牌管理），任何 MCP 令牌都不能调用，防止提权。

## 6. 错误模型

```kotlin
data class CapError(
    val code: ErrorCode,
    val message: String,                         // 英文，给开发者与 LLM
    val retryable: Boolean = false,
    val lockReasons: List<LockReason> = emptyList(),
    val hostCode: Int? = null,                   // 微信返回的错误码
)
```

| 错误码 | 含义 | 可重试 |
|---|---|---|
| `UNAVAILABLE` | 被锁定（查询失败、运行失败、加载方式不支持、不在当前进程） | 否（需重新扫描或清除记录） |
| `NOT_READY` | 暂时不可用：未登录、内核未初始化 | 是 |
| `FORBIDDEN` | 调用方无权调用 | 否 |
| `INVALID_ARGUMENT` | Schema 或语义校验失败 | 否 |
| `NOT_FOUND` | 会话、消息、联系人等不存在 | 否 |
| `RATE_LIMITED` | 超过限流 | 是 |
| `TIMEOUT` | 超时 | 仅 `READ` |
| `CANCELLED` | 已取消 | 否 |
| `HOST_REJECTED` | 微信明确返回失败，附 `hostCode` | 视情况 |
| `PROTOCOL_ERROR` | 回包无法解析或不符合预期 | 否 |
| `INTERNAL` | 处理器缺陷或意外异常，会进入诊断 | 否 |

界面展示时用 `web_*` 文案说明哪件事没做成，错误码和 `message` 只作为附带的技术详情。

## 7. 可用性与锁定

能力和事件的可用性由依赖图求出（见 [06](06-query.md#7-失败语义与锁定传播) 与 [11](11-diagnostics.md#2-可用性状态)）：

- 声明的查询任一失败、依赖的能力被锁定、存在未清除的失败记录 → 锁定。
- 查询尚未扫描 → 待扫描（`PENDING`），调用返回 `UNAVAILABLE`，原因"等待扫描"。
- 锁定的能力不出现在 MCP 的 `tools/list` 中；配置界面的"能力"页照常显示，并给出原因链。

## 8. 处理器

```kotlin
// :capability:impl  me.dartcv.nuke.capability.impl.message
@CapabilityHandler(SendMessage::class, thread = HandlerThread.WORKER)
@Requires(queries = [MessageQueries.Send::class])
internal class SendMessageHandler(
    private val host: HostServices,      // 由生成的工厂注入
) : Handler<SendMessage.Request, SendMessage.Response> {
    override fun handle(ctx: HandlerContext, request: SendMessage.Request, reply: Reply<SendMessage.Response>) {
        val service = host.messages() ?: return reply.err(ErrorCode.NOT_READY, "nobody is logged in")
        // 把纯模型转换为微信的对象，调用它的消息服务；在微信的回调里 reply.ok(...) 或 reply.hostRejected(code, msg)
    }
}
```

`Handler`、`HandlerContext`、`Reply`、`EventSink` 定义在 `:capability:api` 的 `spi` 包，只引用纯 JVM 类型。处理器需要的宿主对象不经过 `HandlerContext`，而是写成构造器参数，由 KSP 生成的工厂注入。工厂认识的参数类型是固定的：`HostServices`、`QueryResults`（已按 `@Requires` 限定）、`HookService`（所有者已绑定）、`EventSink<E>`（仅事件源）；出现其它类型时编译失败。`Log` 是全局对象，直接使用。事件源用 `@EventSource` 标注并实现 `Bootstrappable`。

规则：

1. `reply` 恰好调用一次；微信回调里的意外异常用 `reply.fail(error)` 报告。调度器负责发现重复回复和超时后的迟到回复，记入诊断。
2. 响应只包含纯模型，不泄漏微信对象。
3. 不跨账号缓存微信服务对象，每次调用从 `HostServices` 取。
4. 预期内的业务失败返回 `HOST_REJECTED` 或 `NOT_FOUND`；意外异常由调度器捕获，返回 `INTERNAL` 并记录诊断。
5. 链接类错误（`NoSuchMethodError`、`NoSuchFieldError`、`NoClassDefFoundError`、宿主类型的 `ClassCastException`）说明与当前微信不兼容：该能力在本进程立即锁定并写失败记录。处理器运行错误的锁定只在本进程有效；预装 Hook 与 Hook 回调失败的锁定保持到清除记录为止。
6. 需要调用其它能力时用 `ctx.caps`，并在 `@Requires(capabilities = [...])` 中声明。
7. 需要预先安装 Hook（例如捕获服务实例）的处理器实现 `spi` 包中的 `Bootstrappable`，在 `bootstrap()` 里经注入的 `HookService` 安装；运行时按 `@CapabilityHandler(stage = ...)` 声明的阶段调用它，阶段含义与功能相同（见 [07](07-feature.md#3-安装阶段)）。

一个能力用微信自己的代码实现还是用协议包实现，完全由处理器决定，契约与调用方不受影响。

## 9. 事件

- 事件源位于 `:capability:impl`，在 `bootstrap` 中通过 `HookService` 观察微信，拿到 `EventSink<E>`。
- 事件源在 Hook 回调内把微信对象复制成纯模型，然后投递；回调线程上不做其它工作。
- 事件总线在专用线程 `nuke-events` 上分发。订阅者的异常只影响该订阅，计入诊断。
- 功能用 `@Requires(events = [...])` 声明订阅。事件与能力一样可被锁定，订阅一个被锁定的事件会让功能一起锁定。
- MCP 通过 `events_poll` 工具读取有界环形缓冲（见 09）。

## 10. JSON 动态入口

MCP、配置界面 Bridge 与跨进程转发都使用同一个动态入口：

```kotlin
interface DynamicCapabilityClient {
    fun describe(caller: Caller): List<CapabilityInfo>   // ID、风险、受众、说明、Schema、可用性；按调用方过滤
    fun callJson(id: String, input: JSONObject, caller: Caller, options: CallOptions): Call<JSONObject>
}
```

步骤：查找 ID → 进入与类型化调用完全相同的拦截器 → 用生成的编解码器校验并解码（严格，不做隐式类型转换）→ 调度 → 编码响应。被拒绝的调用因此同样进入审计。输入上限：8 MiB、32 层、16384 个节点，拒绝重复键。

## 11. 现有的能力与事件

| ID | 风险 | 做什么 |
|---|---|---|
| `account.get` | READ | 当前账号的 `wxid` 和昵称 |
| `contact.list_friends` | READ | 通讯录里的好友，含企业微信联系人：备注名、昵称、头像。不含公众号、微信自己的帐号、已拉黑和已隐藏的 |
| `contact.list_official` | READ，只给页面 | 关注的公众号：名称和头像。公众号不是 `Peer`，其它能力都不接受它的 ID |
| `contact.accept_request` | WRITE | 通过好友申请，几秒后出现在好友列表里 |
| `contact.set_remark` | WRITE | 设置好友的备注名 |
| `contact.check` | WRITE | 用转账前的查询问服务器对方是否还有你这个好友。对方看不到，也不改变什么；算作 WRITE 是因为查多了账号会被限制。没有得到名字不一定是被删，也可能是对方没有实名 |
| `contact.delete` | DESTRUCTIVE | 删除好友 |
| `group.list` | READ | 已加入的群聊 |
| `group.members` | READ | 群成员：昵称、身份、邀请人，以这部手机知道的为准 |
| `conversation.list` | READ | 会话列表，不含消息内容和已隐藏的会话；可以只问一个会话 |
| `conversation.mark_read` | WRITE | 把一个或全部会话标为已读 |
| `conversation.mute`、`conversation.pin` | WRITE | 免打扰、置顶，或取消 |
| `conversation.hide` | WRITE | 不显示该会话，直到它有新消息 |
| `conversation.delete_history` | DESTRUCTIVE | 删除这部手机上该会话的全部消息，无法恢复 |
| `message.send` | WRITE | 发文字（可带一行尾注）、链接卡片，或把文件作为图片、视频、语音、表情、文档发送；只发给当前账号的好友和所在的群，其他 ID 返回 `NOT_FOUND`。消息在微信里变为“已发送”才算成功；断网时返回 `TIMEOUT`，微信之后可能自己补发 |
| `message.send_app` | WRITE | 用调用方写的 XML 发一条微信应用消息；只发给当前账号的好友和所在的群。和微信自己的应用消息一样入库并发送，微信变成“已发送”才算成功 |
| `message.forward` | WRITE | 转发这部手机上的一条消息。通话、红包、转账不能转发；引用只转发文字；语音到达后显示为自己发的 |
| `message.recall` | DESTRUCTIVE | 撤回自己发的消息，服务器只允许几分钟内的 |
| `message.add_note` | WRITE | 在会话末尾加一行灰色小字，只在这部手机上，不发送 |
| `message.list` | READ，含消息内容 | 读取一个会话在这部手机上的消息 |
| `moments.list` | READ，含消息内容 | 这部手机加载过的朋友圈动态，含点赞和评论 |
| `moments.refresh` | READ | 让微信加载最新的动态 |
| `moments.like`、`moments.comment` | WRITE | 点赞或取消、评论或回复 |
| `moments.publish` | WRITE | 发朋友圈。微信收下就回答，之后才上传。MCP 客户端不能指定应用私有文件夹里的图片 |
| `moments.delete` | DESTRUCTIVE | 删除自己的动态 |
| `payment.open_red_packet`、`payment.accept_transfer` | DESTRUCTIVE | 领红包、收转账，返回金额（分）。只进不出；因为不能撤回，MCP 要用户单独允许才能调用 |
| `payment.open_gift` | DESTRUCTIVE | 打开聊天里的礼物，或参与它的抽奖。收下礼物要填地址，是另一个请求，这里不会发出；公司的礼物只能在微信的页面里打开。MCP 同样要用户单独允许才能调用 |
| `steps.rank` | READ | 微信运动今天的好友排行 |
| `steps.like` | WRITE | 给排行榜里的好友点赞 |
| `protocol.*` | — | 见 [08](08-protocol.md#5-协议能力) |

| 事件 | 风险 | 说明 |
|---|---|---|
| `message.received` | READ，含消息内容 | 好友或群里别人发来的新消息；早于 10 分钟的不报 |
| `moments.received` | READ，含消息内容 | 微信加载了这部手机上没有的朋友圈动态；早于一天的不报 |

超时与重试的约定：写操作从不自动重试。请求发出后没有可用的回答时，处理器返回 `TIMEOUT`，表示"可能已经生效"；`NOT_READY`、`INVALID_ARGUMENT`、`NOT_FOUND` 等表示没有发出。

发送文件时，功能可以给出任何路径；其他调用方（MCP、页面）只能用 `Android/data/com.tencent.mm/files/nuke/send` 里的文件，只写文件名，别的位置返回 `FORBIDDEN`。微信收下文件就回答，上传在之后进行，所以 `msgId` 为空。作为文档发送的文件先复制到旁边的 `nuke/sent`，保留 14 天。语音由微信自己的编码器从声音文件生成，最长 60 秒。

微信没有把好友、群和公众号的列表放在内存里，这几项与头像直接读它的主数据库（`HostDatabase`，见 [12](12-host-access.md#5-宿主服务)），条件与顺序照微信自己的通讯录。只有查询，不写入。

## 12. 命名

- 能力：`<领域>.<动词>[_<对象>]`，全小写下划线，例如 `message.send`、`contact.list_friends`。
- 事件：`<领域>.<过去分词>`，例如 `message.received`。
- MCP 工具名把 `.` 换成 `_`：`message_send`。只用 `[a-z0-9_]`，兼容对工具名限制最严的客户端。
- ID 至少两段，可以更多（`module.features.set`）；把 `.` 换成 `_` 后也不能重复。
- ID 一经发布不再改名；要改语义就新建 ID，旧 ID 标记弃用。

## 13. 测试

- `:capability:runtime`：用假处理器测试拦截器顺序、权限、超时、取消、重复回复。
- 每个 `@Model` 至少有一个编解码往返测试；Schema 由生成器保证与编解码器一致，再用样例输入校验。
- 处理器在设备上测试，覆盖成功、`HOST_REJECTED`、`NOT_READY` 三条路径。
