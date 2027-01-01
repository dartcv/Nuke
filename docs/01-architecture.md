# 01 架构总览

本文定义重写后的 Nuke 的目标、分层、调用路径、启动时序和全局规则。各层细节见后续文档。

## 1. 目标、非目标与反目标

### 目标

- 一个 APK 同时支持三种加载方式：经典 Xposed API 82、libxposed API 102（LSPosed 现代 API）、Zygisk。三种方式功能一致，区别只在于模块如何进入微信。
- 作用域只有微信（`com.tencent.mm`）。
- 对微信的每个操作都封装为**能力**：稳定 ID、类型化请求/响应、风险等级、可机器读取的 Schema。功能层、配置界面和 MCP 用同一个客户端以"发请求"的方式调用能力，彼此不直接依赖。
- 全部能力自动导出给 MCP，不为 MCP 单独写适配代码。
- 被混淆的类/方法/字段统一由**查询**（DexKit）定位：查询集中在独立的 `:query` 模块，能力和功能静态声明自己依赖哪些查询，KSP 收集全部查询与依赖关系；首次初始化时统一查找，失败只**锁定**依赖它的能力或功能。
- 支持简体中文、繁体中文和英文，所有外显字符串都来自 Android 资源，包括 React 配置界面。
- 运行时依赖最少、APK 最小，体积有预算并在 CI 中跟踪。
- 任何不可用都说得清原因：每个锁定都有可展示、可导出的原因链。

### 非目标（当前不做）

- QQ、抖音等其它宿主。旧版一个 APK 带三个宿主，现在每个宿主各是一个项目（抖音见 NukeApp-OSS）。
- 后端：账号、云端配置、更新检查。后端也要重写，之后再接。
- 旧版的 NukeNative（VMP 与其中的算法）。
- 自带免 Root 修补器。API 102 入口仍可配合第三方的 LSPatch 使用。
- 用户脚本。
- 从旧版迁移配置。
- 非 `arm64-v8a` 设备。
- 库隐藏、挂载规避等反检测手段。
- Jetpack Compose、Material 组件、AndroidX 界面栈和 KavaRef。

哪些能力与事件已经有了，见 [05 第 11 节](05-capability.md#11-现有的能力与事件)；下文出现的其它名字只是举例。

### 反目标（即使"能用"也算失败）

- 依赖的查询失败后，能力仍返回"成功"或静默降级。
- MCP 在没有鉴权、没有用户授权的情况下可以执行写操作。
- 为了方便引入大依赖（Compose、AppCompat、协程、序列化库、OkHttp、Gson、protobuf 运行时、MMKV……）。
- Kotlin 或 TSX 源码里出现硬编码的中文外显字符串。
- 功能绕过能力层直接操作微信，导致同一个操作有多份实现。

## 2. 约束

| 约束 | 影响 |
|---|---|
| 微信代码被混淆且频繁更新；热补丁（Tinker）可能在版本号不变时替换代码和类加载器 | 查询结果按"宿主代码身份"缓存，不能只按版本号 |
| 微信是多进程应用：主进程 `com.tencent.mm`，小程序、推送等在各自的子进程 | 进程是边界；只有主进程扫描 DexKit、运行 MCP |
| Zygisk 模式没有 Xposed 框架 | 自带 ART Hook（LSPlant），自行加载 DEX、原生库和资源 |
| Zygisk 特化后 SELinux 不允许读模块目录 | 所需文件在 `preAppSpecialize` 阶段读入内存 |
| 模块代码运行在微信进程里，ClassLoader 与宿主不同 | 微信的类只能用宿主的 ClassLoader 按名取得，不能写在 `import` 里；模块资源需要单独加载 |
| Android 隐藏 API 限制 | 尽量不用隐藏成员，不做豁免；用到的地方见 [12](12-host-access.md#7-隐藏-api) |
| 体积优先 | 不用 AndroidX/Compose；运行时依赖只有 [13 第 2 节](13-build-and-size.md#2-依赖策略)列出的三个 |

## 3. 分层

```mermaid
flowchart TD
    subgraph Callers[调用方]
        F[功能层 :feature]
        M[MCP :mcp]
        W[配置界面 :ui + React]
    end
    subgraph Cap[能力层]
        CA[契约 :capability:api]
        CR[客户端 / 拦截器 / 路由 :capability:runtime]
        CI[处理器 :capability:impl]
    end
    P[协议层 :protocol:*]
    Q[查询层 :query（DexKit）]
    H[宿主访问 :core:host]
    R[运行时内核 :core:runtime]
    L[加载器 :core:loader]
    F --> CA
    M --> CA
    W --> CA
    CR --> CA
    CI --> CA
    CI --> P
    CI --> Q
    CI --> H
    F --> Q
    F --> H
    P --> Q
    P --> H
    Q --> H
    H --> R
    L --> R
```

依赖只能向下。要点：

- 调用方（功能、MCP、配置界面）只依赖能力**契约**（`:capability:api`），看不到处理器、协议层和其它调用方。
- 能力处理器可以使用协议层、查询结果和宿主访问。一个操作调用微信的代码还是走协议包，是处理器内部的事，调用方无感。
- 功能可以 Hook（经 HookService）并使用查询结果，但"对微信做一个动作"必须调用能力，不得自行实现。
- `:core:runtime` 是纯 JVM 模块，不引用 Android、微信、Xposed 或 DexKit 类型。
- 只有 `:core:loader` 能看到 Xposed API 82 与 libxposed API；只有 `:app` 负责组装（包括唯一依赖 `:capability:runtime`）。

模块与依赖规则的完整表格见 [02 项目结构](02-project-structure.md)。

## 4. 一次能力调用

```text
调用方                               能力客户端                               处理器
功能：caps.newCall(SendMessage, req)┐
MCP： tools/call {json} ──校验/解码─┤
界面：bridge cap.call {json} ─解码──┤
                                   ▼
                         拦截器（before 段，任一拒绝即短路）
                           1 可用性：被锁定 → UNAVAILABLE（附原因链）
                           2 权限：调用方身份 × 能力风险 × 授权
                           3 限流
                                   ▼
                         路由：capabilityId → Handler ──────────────▶ SendMessageHandler
                         调度：线程、超时、取消                          └ 微信的代码 / 协议层
                                   ◀──────────── Reply.ok / Reply.err ───┘
                         拦截器（after 段）：审计、诊断计数
```

进程内调用直接传递类型化对象；只有在 MCP、WebUI Bridge、跨进程这些边界才编码为 JSON。无论从哪里来，同一能力经过的拦截器完全相同。详见 [05 能力层](05-capability.md)。

## 5. 启动时序

### 主进程

| 时刻 | 动作 |
|---|---|
| 框架回调（XP82 `handleLoadPackage` / API 102 `onPackageReady` / Zygisk `bootstrap`） | 过滤包名与进程；入口仲裁（先到者得）；组装 `LoaderEnv` |
| 仲裁成功后立即 | 检查启动崩溃标记（可能进入安全模式）；Hook `Application` 生命周期 |
| `Application.attachBaseContext` | 打开模块资源（i18n）、配置、诊断存储；计算宿主代码身份；读取查询缓存 |
| `Application.onCreate` 之前 | 求解可用性图（查询 → 能力/事件 → 功能，叠加用户开关、失败记录、安全模式）；安装 `CRITICAL` 阶段的处理器引导与功能 |
| `Application.onCreate` 成功返回后 | 安装 `EARLY` 阶段（默认）的功能 |
| 首帧之后 | 安装 `DEFERRED` 功能；首次欢迎未回答时先弹欢迎，回答后再在查询缓存缺失时后台扫描 DexKit 并弹查找进度对话框，保存后提示重启；按配置启动 MCP；延时清除启动崩溃标记 |

### 子进程

微信的子进程分两类：小程序和小游戏（`MINI_APP`，`:appbrand0` 到 `:appbrand4`），其余的（`OTHER`，如 `:push`、`:tools`、`:sandbox`）。隔离进程（名字以 `isolated_process` 或 `xweb_sandboxed_process` 开头）既不能读文件也不能使用账号，入口直接返回；范围写在 `app/host-scope.properties`。

子进程只读配置和查询缓存，不扫描、不运行 MCP；只安装声明了该类进程的功能，没有这样的功能时什么都不做。缓存不存在时，依赖查询的项目保持"待扫描"，等主进程扫描后下次启动生效。

### 其它应用

入口直接返回。Zygisk 模式下对非目标进程设置 `DLCLOSE_MODULE_LIBRARY`。

## 6. 全局规则

1. 能力不可用时明确报告（错误码 + 原因），不返回占位成功，不吞异常假装兼容。
2. ClassLoader、进程、账号、宿主代码身份都是边界：反射缓存不能只用类名做键；`Method`、`Class` 等对象永不落盘。
3. Hook 帧只在当前同步回调内有效，不跨线程、不存入长生命周期字段。
4. 框架加载、最终 ClassLoader 就绪、Application Context 就绪、界面可见、账号登录是不同的时刻，不能当成同一个"启动点"。
5. 生成的文件不手改；注册表、入口元数据、JNI 绑定各只有一个权威来源。
6. 外显字符串只来自 Android 资源。日志、异常信息、给 LLM 看的工具描述不算外显字符串，使用英文。
7. 64 位整数（消息 ID、用户 ID 等）在 JSON 中一律编码为字符串，避免 JavaScript 与部分 LLM 客户端丢精度。
8. 新增运行时依赖必须在 [13 构建与体积](13-build-and-size.md) 的白名单中登记，并附体积变化。

## 7. 方案取舍

| 问题 | 候选方案 | 选择与理由 |
|---|---|---|
| 能力调用形态 | ① 进程内类型化，边界处 JSON ② 所有调用都走 JSON ③ 直接调用接口 | ①：保留类型安全与性能，同时所有调用经过同一拦截器链。② 徒增编解码开销并丢失类型；③ 无法统一做锁定、权限与审计，调用方还会依赖实现 |
| 查询声明 | ① 每个查询一个 `object`，依赖用注解静态声明 ② 旧版的"属性 + 运行时依赖列表" ③ 注解里写字符串 ID | ①：KSP 不实例化功能就能得到完整依赖图，并在编译期检查悬空引用、环和重复。② 依赖图只能在运行时得知，必须先实例化功能；③ 无法跳转和安全重构 |
| 查询时机 | ① 首次启动时同步扫描 ② 首帧后后台扫描并提示重启 | ②：不阻塞微信冷启动；缓存命中时仍同步解析 |
| 序列化 | ① KSP 生成 `org.json` 编解码 ② kotlinx.serialization ③ 手写 JSON | ①：零运行时依赖（`org.json` 由系统提供），Schema 与编解码同源。③ 容易与 Schema 不一致 |
| 异步模型 | ① `Call.execute()` / `enqueue()` ② Kotlin 协程 | ①：契合"网络请求"语义，不引入协程库 |
| 配置存储 | ① 原子 JSON 文件 + 代次 + FileObserver ② MMKV / FastKV ③ SharedPreferences | ①：零依赖、多进程可用。② 增加原生库；③ 多进程不安全 |
| 配置界面容器 | ① 微信内全屏 Dialog + WebView ② 寄生 Activity ③ 只放在模块自身 App | ① 作为 MVP，三种加载方式都可用，不需要 Instrumentation Hook；需要文件选择器等再升级到 ②。③ 无法管理存放在微信数据目录的配置 |
| React 的字符串 | ① 运行时经 Bridge 从 Android 资源取 ② 构建时把 `strings.xml` 转成 JSON 打进网页 | ①：唯一来源，语言覆盖只实现一次。② 字符串在 APK 中重复，JS 里还要再做一遍语言切换 |
| MCP 实现 | ① Kotlin ② Rust（旧版做法） | ①：Native 只在必要时使用 |
| Zygisk 原生语言 | ① Rust 入口 + 三方 C/C++ 薄 shim ② 保留旧版的 C++ 入口 ③ Go | ①：符合"Native 用 Rust"。② 要长期维护一份 C++ 业务代码；③ 不适合注入 ART 进程，见 [04](04-loaders.md#10-为什么不用-go) |

## 8. 现状与后续

1. **已完成，待真机验证**：三种加载器、查询层、能力层、协议层、MCP 服务、诊断、配置界面、模块自身 App；账号、好友、群聊、消息和协议能力；两个从旧版迁移的功能。
2. **后续**：旧版的其余功能逐个迁移，每个按 [02 第 6 节](02-project-structure.md#6-新增内容要改哪些文件)新增；后端重写后再设计对接方式。
