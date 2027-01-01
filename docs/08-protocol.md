# 08 协议层

## 1. 定位

协议层负责微信与服务器之间的协议本身：Protobuf 的读写，以及经微信自己的网络层发送 CGI 请求。它不依赖能力层，只有 `:capability:impl` 使用它。

- 微信自己的代码能做到的事（例如发消息）优先用那些代码，处理器见 [05](05-capability.md)。协议层留给没有现成入口的请求。
- 模块不改动微信的加密、签名与登录流程，也不自己开连接：请求交给微信的网络层，带有账号信息的 `BaseRequest` 由它填。
- 旧版的 NukeNative（VMP 与其中的算法）没有搬过来，这里也不需要它。

## 2. 模块划分

| 模块 | 类型 | 内容 |
|---|---|---|
| `:protocol:codec` | 纯 JVM | Protobuf 线格式读写、动态消息模型、JSON ↔ Protobuf 映射、输入上限 |
| `:protocol:transport` | Android | 经微信的网络层发送 CGI 请求、核对回包 |

`:protocol:codec` 与 FuckQQ 的同名模块基本相同，少了 OIDB。

## 3. 编解码

- `ProtoWriter` / `ProtoReader`：varint、zigzag、fixed32、fixed64、length-delimited 和少见的 group。全部手写，零依赖。
- 没有 `.proto` 时用动态模型 `ProtoMessage`（字段号 → 值列表），两种解码模式：

| 模式 | 行为 | 用途 |
|---|---|---|
| `STRICT` | 只按线格式解码：wire type 2 一律是字节串 | 分析协议，编辑后重新编码 |
| `LENIENT` | 尝试把字节串解释为字符串或嵌套消息 | 展示与快速读取 |

编辑后重新编码必须基于 `STRICT`。未知字段与字段顺序由 `ProtoMessage` 原样保留。

JSON 映射：

- 键是字段号字符串；重复字段用数组。
- 普通字符串按 UTF-8；二进制用 `{"$hex": "..."}` 或 `{"$base64": "..."}`。
- 定宽类型与 group 用显式包装：`{"$fixed32": 1}`、`{"$fixed64": "..."}`、`{"$group": {...}}`。绝对值超过 2^53 的 varint 输出为 `{"$varint": "..."}`。
- 不同字段之间的顺序与过长的 varint 不保留；需要逐字节还原时用 `ProtoMessage`。
- `LENIENT` 下可打印的 UTF-8 优先当作文本，其次才当作消息；最多猜测 16384 个字段，超出的部分保持十六进制。
- group 在 JSON 中每层占两级，嵌套超过 15 层的 group 解码后无法再交给 `proto_encode`（`StrictJson` 限 32 层）。

解码默认最多 1 MiB、32 层、16384 个节点，超限直接失败，不截断成"成功"。

## 4. 传输

```kotlin
class CgiRequest(val uri: String, val cgi: Int, val body: ByteArray, val cmdId: Int = 0, val respCmdId: Int = 0)

sealed interface CgiResult {
    class Ok(val errType: Int, val errCode: Int, val errMsg: String?, val body: ByteArray) : CgiResult
    class Rejected(val errCode: Int, val errMsg: String?) : CgiResult          // 服务器拒绝，没有回包
    class Failed(val reason: CgiFailure, val message: String) : CgiResult
}

fun interface CgiClient {
    fun send(request: CgiRequest, callback: (CgiResult) -> Unit)
}
```

- 微信的一个请求叫 CGI：路径（`uri`）、编号（`cgi`）和一个 Protobuf 消息。`cmdId` 与 `respCmdId` 是它在长连接上的编号，为 0 时走 HTTP。`body` 不含字段 1，微信在那里放自己的 `BaseRequest`。
- `WeChatCgiClient` 照微信自己发送原始请求的做法（供它的脚本使用，由 `ProtocolQueries.RawSender` 找到）：把字节放进两个原始消息，组成信封，交给微信所有请求共用的队列。不 Hook 任何东西，也不经过微信自己的请求。
- 信封构造器的字段名每个版本都变，彼此又没有区别。`EnvelopeBuilder` 先组一个**不发送**的信封，给每个字段填上不同的值，再用名字没有混淆的 getter 读回来，由此认出哪个字段是什么；对不上就报错，不去猜。
- 微信只替自己的消息读取 `BaseResponse`，不看原始消息，所以由模块读出其中的错误码与说明。`CgiResult.Ok` 只说明收到了回包，业务成不成功看 `errType` 与 `errCode`；个别回包把错误码放在别处，那时要看 `body`。
- 请求结束后，微信的队列会通知所有监听这个编号的界面，有的不检查就转换成自己的类，会让微信崩溃。所以回调一到，先把信封上的编号改成 0，微信就找不到要通知的监听者。
- 登录、注册和交换密钥的请求被微信强制转换成它自己的类，用原始消息发会让微信崩溃，所以按编号一律拒绝（`UNSUPPORTED`）。
- 从不自动重试。没有回包不代表服务器没有处理，超时由能力运行时报告为 `TIMEOUT`。

## 5. 协议能力

| ID | 风险 | 请求 | 响应 |
|---|---|---|---|
| `protocol.proto_decode` | READ | `{bytes, mode?: STRICT|LENIENT}` | `{message: 动态消息 JSON}` |
| `protocol.proto_encode` | READ | `{message: 动态消息 JSON}` | `{bytes}` |
| `protocol.cgi_send` | DESTRUCTIVE | `{uri, cgi, body, cmdId?, respCmdId?}` | `{errType, errCode, errMsg, body}` |

`bytes` 与 `body` 是 base64 字符串。响应的 `body` 是整个回包，字段 1 是它的 `BaseResponse`。

`DESTRUCTIVE` 意味着：MCP 令牌必须有 `destructive` 作用域，并且用户在配置界面中单独启用了该能力；配置界面调用时先弹确认。

## 6. 安全

- 限流：每个调用方每分钟 10 个，全部合计 30 个。请求最多 4 MiB，回包最多 700 KiB。
- 登录、注册和交换密钥的请求发不出去，见上一节。其余没有黑名单；如果以后发现某个请求会交出密钥，就在 `CgiSendHandler` 里拒绝它。
- 限定了可达会话的 MCP 令牌不能调用没有会话参数的 `DESTRUCTIVE` 能力，因为原始请求可以发往任何会话。
- 日志与诊断报告不包含请求和回包的内容。

## 7. 测试

- `:protocol:codec`：已知字节与已知结构互转、`STRICT` 往返无损、上限与畸形输入。
- `:protocol:transport`：用结构相同的替身类在 JVM 上测试信封、回包核对与失败路径。真实的网络层只能在设备上测。
