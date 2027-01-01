# 14 概念与写法

这一篇把各层的核心概念和代码写法放在一起，适合第一次读代码，或动手加东西之前看。机制都已在代码里，示例只用来说明写法。完整的设计理由和细节见各节链接的专题文档。

## 1. 全景

| 概念 | 一句话 | 写在哪里 |
|---|---|---|
| Hook | 在微信的方法执行前后插入代码 | `:core:runtime`、`:feature:api` |
| 查询 | 说明要找微信的哪个方法 | `:query` |
| 能力 | 对微信做一件事，例如发消息 | 契约在 `:capability:api`，处理器在 `:capability:impl` |
| 事件 | 微信里发生了一件事，例如收到消息 | 同上 |
| 功能 | 用户能开关的模块功能 | `:feature` |
| MCP | 让外部 AI 调用能力 | `:mcp` |
| i18n | 用户看到的文字 | `:i18n` |

```text
功能 ──────类型化调用──┐
处理器 ────类型化调用──┤                                       ┌─ 已知类的成员
MCP ───────JSON 调用───┼─→ 拦截器 ─→ 调度器 ─→ 处理器 ─────────┼─ 查询找到的方法
配置界面 ──JSON 调用───┘   可用性、权限、限流                  └─ 协议层发包
                                                                      │
调用方 ←──────────────── CapResult：Ok(响应) 或 Err(CapError) ←───────┘
```

有三条规则贯穿全局：

1. **对微信做动作必须走能力。** 功能可以 Hook，但不自己实现"发消息"这类动作，这样权限、限流、超时和审计只需做一次。
2. **先声明，再使用。** 用到的查询、能力和事件写进 `@Requires` 或 `@Optional`，没声明就用会报错或被拒绝。
3. **缺了就锁定，不去猜。** `@Requires` 里任何一项不可用，依赖它的功能或能力就不运行，并给出原因链。`@Optional` 的缺失不会锁定，用之前先问 `isAvailable`。

## 2. Hook

每个 Hook 是一次平铺的调用，动词说明它做什么，回调里直接访问这次调用：

```kotlin
override fun FeatureScope.install() {
    forceResult(DeviceQueries.IsFoldable, value = true)
    after(ChatScreenQueries.AvatarVisibility) { update(receiver as View) }
    // 下面用到的查询是虚构的，只说明写法
    skip(SampleQueries.ShowNotice)
    before(SampleQueries.SetQuality) { args[0] = HIGH }
    mapResult<Int>(SampleQueries.UnreadCount) { if (it > 99) 99 else it }
}
```

| 想做什么 | 动词 |
|---|---|
| 固定返回一个值 | `forceResult(target, value)` |
| 不让它执行 | `skip(targets)` |
| 看或改参数，或按条件提前返回 | `before(targets) { ... }` |
| 改返回值 | `mapResult<T>(targets) { ... }` |
| 调用结束后做点事，抛了异常也要做 | `after(targets) { ... }` |
| 整个接管 | `replace(target) { ... }` |
| 环绕调用（XP82 不支持） | `intercept(targets) { ... }` |

- 选能表达意图的最窄的动词：能用 `forceResult` 就不用 `before`，能用 `mapResult` 就不用 `after`。
- 功能里的目标可以是查询，也可以是 `Method`。功能以外用 `HookService` 上的同名动词，目标只能是 `Method` 或构造器。构造器只支持 `after` 和 `mapResult`。
- **结果用 `Outcome` 表示**：`Returned(value)` 或 `Thrown(error)`。"返回 null"和"抛了异常"因此不会混淆。
- **回调自己出错不会影响微信**：本次跳过这个回调，微信照常执行；但功能会立即停用并留下失败记录，直到用户在诊断页清除。
- 帧（`args`、`receiver`、`outcome`）只在回调期间、当前线程上有效，不要存起来。

详见 [04 加载器](04-loaders.md)。

## 3. 查询

查询是 `@QueryGroup` 里的一个 `object`。ID 由分组名和对象名组成，例如 `gestures.DoubleTapLike`。按下面的顺序选种类：

| 已知什么 | 用什么 |
|---|---|
| 类名（方法名知不知道都行） | `HostMethod`：反射，直接写 Java 签名 |
| 不知道类名，或要看方法体内容 | `MethodQuery`、`MethodsQuery`、`ClassQuery`、`FieldQuery`：DexKit |

```kotlin
@QueryGroup("chat_screen")
object ChatScreenQueries {
    private const val AVATAR = "com.tencent.mm.ui.chatting.view.ChattingAvatarImageView"

    object Avatar : HostClass(AVATAR)
    object AvatarVisibility : HostMethod(AVATAR, "void onVisibilityChanged(android.view.View, int)")
}

@QueryGroup("device")
object DeviceQueries {
    /** Anchored on the system property that the method reads. */
    object IsFoldable : MethodQuery(version = 1, {
        searchPackages("com.tencent.mm.ui")
        matcher {
            returnType = "boolean"
            paramCount = 0
            usingStrings("ro.os_foldable_screen_support")
        }
    })
}
```

- `*` 是被混淆的名字或任意一个类型，`(...)` 是任意参数；不带包名的类型属于 `java.lang`。
- 必须恰好匹配一个（`MethodsQuery` 自己声明数量范围）。没找到是 `NOT_FOUND`，多了是 `AMBIGUOUS`，都会锁定依赖方。
- 结果按宿主代码身份缓存。`HostMethod` 的签名一改就自动失效；DexKit 查询改了条件要把 `version` 加 1。
- 模块不带微信的 Stub：要调用的方法和要读写的字段，也用 `HostMethod`、`HostField` 声明后取得。

详见 [06 查询层](06-query.md) 与 [12 宿主访问](12-host-access.md)。

## 4. 能力

### 契约

契约说明能力叫什么、要什么、给什么，不含任何微信的类：

```kotlin
@CapabilitySpec(id = "message.send", risk = Risk.WRITE, timeoutMs = 30_000, summary = "Send a text to a friend or a group.")
object SendMessage : Capability<SendMessage.Request, SendMessage.Response> {
    @Model
    data class Request(
        @Doc("Target conversation.") val peer: Peer,
        val content: Element,
    )

    @Model
    data class Response(@Doc("Message id assigned by WeChat's server; null when it did not tell.") val msgId: String?)
}
```

- KSP 由它生成 JSON 编解码器和输入输出的 Schema，MCP 和配置界面直接使用。
- `summary` 和 `@Doc` 用英文，读者是开发者和语言模型。
- `risk` 说明后果：`READ` 只读，`WRITE` 会改变账号里的东西，`DESTRUCTIVE` 无法撤销。
- `audience` 说明谁能用：`PUBLIC` 默认；`ADMIN` 是管理模块自身；`UI_ONLY` 涉及密钥，只给配置界面。
- 消息 ID、会话 ID 等可能超过 2^53 的值用 `String`。没有内容可返回时响应用 `Unit`，JSON 里是 `{}`。

### 处理器

```kotlin
@CapabilityHandler(GetAccount::class)
internal class GetAccountHandler(private val host: HostServices) : Handler<Unit, GetAccount.Response> {
    override fun handle(ctx: HandlerContext, request: Unit, reply: Reply<GetAccount.Response>) { ... }
}
```

- 微信的对象从构造器注入，并且只留在处理器内部；用到的查询写进 `@Requires`。
- 默认在工作线程上运行，可以用 `thread` 改成 `MAIN` 或 `CALLER`。

### 调用

```kotlin
caps.newCall(SendMessage, SendMessage.Request(peer, Element.Text("hi"))).enqueue { result ->
    when (result) {
        is CapResult.Ok -> ...
        is CapResult.Err -> ...   // result.error: CapError
    }
}
```

- `enqueue` 异步，回调恰好执行一次；`execute` 会阻塞，禁止在主线程使用。一个 `Call` 只能用一次。
- 每次调用先过三关：可用性、权限、限流。结束后写一条审计，只记调用方、能力、耗时和错误码，不记内容。
- 超时默认 10 秒，由契约决定，调用方只能调小，MCP 最多 60 秒。
- 调用方身份（`Caller`）由客户端自带，不由调用者填写。

详见 [05 能力层](05-capability.md)。

## 5. 响应与错误

同一个结果在三处有不同的形态：

| 位置 | 成功 | 失败 |
|---|---|---|
| 处理器里：`Reply` | `reply.ok(value)` | `err`、`hostRejected`、`fail` |
| Kotlin 调用方：`CapResult` | `Ok(value)` | `Err(CapError)` |
| MCP 工具结果 | `structuredContent` 是响应对象 | `isError: true`，内容是 `{code, message, retryable, lockReasons}` |

处理器这样选回答方式：

| 情况 | 写法 |
|---|---|
| 成功 | `reply.ok(...)` |
| 预料之中的失败，例如未登录、找不到消息 | `reply.err(ErrorCode.NOT_READY, "...")` |
| 微信自己拒绝了 | `reply.hostRejected(hostCode, "...")` |
| 意外的异常 | 直接抛出；在异步回调里用 `reply.fail(error)` |

- **每次恰好回答一次。** 重复的回答会被忽略并记录；超时或取消之后的回答也会被丢弃。
- `reply.fail`、抛出异常和回答 `INTERNAL` 都算处理器的缺陷，次数多了能力会被锁定。预料之中的失败不要用它们。
- `message` 是英文技术说明，不直接当作界面文案。

| 错误码 | 含义 | 调用方该怎么办 |
|---|---|---|
| `UNAVAILABLE` | 被锁定，或本进程没有 | 看 `lockReasons` |
| `NOT_READY` | 暂时不行，例如未登录 | 稍后再试 |
| `FORBIDDEN` | 没有权限 | 检查声明或令牌作用域 |
| `INVALID_ARGUMENT` | 输入不合规，附出错的路径 | 改输入 |
| `NOT_FOUND` | 目标不存在 | 换目标 |
| `RATE_LIMITED` | 太频繁 | 稍后再试 |
| `TIMEOUT` | 没等到结果，**不代表没有执行** | 只有 `READ` 可以放心重试 |
| `CANCELLED` | 被取消 | — |
| `HOST_REJECTED` | 微信拒绝，附 `hostCode` | 看 `hostCode` |
| `PROTOCOL_ERROR` | 回包看不懂 | 多半是协议变了 |
| `INTERNAL` | 模块的缺陷 | 看诊断 |

## 6. 事件

能力是模块主动去做，事件是微信那边发生了什么。契约用 `@EventSpec`，负责观察微信的类用 `@EventSource`：

```kotlin
events.subscribe(MessageReceived) { if (it.peer.type == PeerType.GROUP) count(it.peer) }
```

- 事件源在 Hook 里只调用 `sink.emit(event)`，它只是排队；监听者在事件线程上运行，不会拖慢微信。
- 现有的事件：`message.received`，别人发来的新消息；`moments.received`，新加载的朋友圈动态。

## 7. 功能

功能把上面这些拼起来：

```kotlin
@Feature(id = "chat.rotate_avatars", category = Category.CHAT, hotToggle = true)
@Requires(queries = [ChatScreenQueries.Avatar::class, ChatScreenQueries.AvatarVisibility::class, ...])
object RotateAvatars : FeatureEntry {
    val turnMs = intOption(default = 1000, range = 200..60_000)

    override fun FeatureScope.install() {
        after(ChatScreenQueries.AvatarVisibility) { ... config[turnMs] ... }
        onClose { ... }
    }
}
```

- `FeatureScope` 提供 `config`、`queries`、`caps`、`events` 和 Hook 动词。通过它注册的 Hook 和订阅在功能关闭时自动释放，其他资源用 `onClose` 清理。
- 选项是对象的属性，配置界面按类型自动渲染，不用写 React。

详见 [07 功能层](07-feature.md)。

## 8. i18n

分界线只有一条：**用户会看到吗？**

| | 用户看到的文字 | 其他 |
|---|---|---|
| 例子 | 功能标题、按钮、Toast | 日志、异常、`summary`、`@Doc`、`CapError.message` |
| 语言 | 英文（`values/`）、简体（`values-zh/`）与繁体（`values-b+zh+Hant/`） | 英文 |
| 来源 | 只来自 `:i18n` 的 Android 资源 | 直接写在代码里 |

- 功能、选项、能力的键由 ID 派生，把 `.` 换成 `_`：`other.tablet_mode` → `feature_other_tablet_mode_title` 和 `feature_other_tablet_mode_desc`。
- Kotlin 用 `Strings.get(R.string.xxx)`，派生键用 `Strings.byName(key)`。资源来自模块自己的 APK，不读微信的。
- React 页面也从 Android 资源取字符串，自己不带文案。
- `checkStrings` 在构建时检查：键在三种语言里都有、占位符一致、代码里没有硬编码的中文。

详见 [03 国际化](03-i18n.md)。

## 9. MCP

MCP 不实现任何微信操作，只是能力的另一个调用方。新增一个 `PUBLIC` 能力，就自动多一个工具：

| 能力 | MCP 工具 |
|---|---|
| ID `message.send` | 名称 `message_send` |
| `cap_message_send_title` | 标题 |
| `summary` 加风险说明 | 描述 |
| 生成的 Schema | `inputSchema`、`outputSchema` |
| `READ` / `DESTRUCTIVE` | `readOnlyHint` / `destructiveHint` |

一个令牌能调用什么，由这几项共同决定：

1. **作用域**：`read`、`write`、`destructive`、`admin`，默认只有 `read`。
2. **能力覆盖**：单独允许或禁止某个能力，禁止优先。
3. **消息内容**：是否允许读取别人发来的消息，默认不允许，其他权限不能代替它。
4. **可达会话**：只能碰指定的会话。
5. **单独开关**：`DESTRUCTIVE` 能力还要用户在配置界面逐个打开。

`tools/list` 只列出这个令牌能用、现在也可用的工具。事件用 `events_poll` 轮询。服务默认关闭，默认只监听 `127.0.0.1`，令牌只保存哈希。

详见 [09 MCP](09-mcp.md)。

## 10. 要加东西时

| 要加 | 步骤 |
|---|---|
| 功能 | 写 `@Feature` 对象 → 需要的话加查询 → 在三种语言里加标题与说明 |
| 查询 | 在 `query/defs` 的分组里加一个 `object`，优先用 `HostMethod` |
| 能力 | 在 `:capability:api` 写契约 → 在 `:capability:impl` 写处理器，用到的微信方法写成查询 → 在三种语言里加标题与说明。MCP 不用改 |
| 事件 | 写 `@EventSpec` 契约 → 写 `@EventSource` 类 |
| 文案 | 三种语言一起写 |

注册和索引都由 KSP 生成，没有要手动维护的列表。写完运行 `./gradlew check`；Hook 和签名是否真的有效，只能在真机微信上确认。
