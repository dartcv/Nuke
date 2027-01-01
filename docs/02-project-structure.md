# 02 项目结构

## 1. 目录树

```text
Nuke/
├─ README.md、AGENTS.md（CLAUDE.md 是它的链接）
├─ docs/                                  设计文档
├─ settings.gradle.kts
├─ build.gradle.kts
├─ gradle/libs.versions.toml              依赖版本的唯一来源
├─ size-budget.json                       APK 各组成部分的体积预算（见 13）
├─ build-logic/                           included build：约定插件与检查任务
│  └─ src/main/kotlin/
│     ├─ nuke.root.gradle.kts           根项目：仓库级检查与 build-logic 测试
│     ├─ nuke.jvm.library.gradle.kts    纯 JVM 模块约定
│     ├─ nuke.android.library.gradle.kts
│     ├─ nuke.android.application.gradle.kts   :app 约定，含 APK 检查
│     ├─ nuke.ksp.gradle.kts            应用 KSP 并接入 :ksp 处理器
│     ├─ conventions/                     版本目录访问、Kotlin 参数、签名来源、边界检查注册
│     └─ checks/                          CheckBoundaries、CheckStrings、CheckApkContents、
│                                         ApkSizeReport、BundleWebUi、BuildNative、GenerateEntryMetadata
├─ app/                                   :app  唯一的 application 模块：组装与打包
│  ├─ host-scope.properties               宿主包名与不进入的子进程
│  └─ src/main/
│     ├─ AndroidManifest.xml              XP82 的 meta-data；模块自身启动页
│     ├─ resources/                       原样进入 APK 根目录
│     │  ├─ META-INF/com/google/android/update-binary、updater-script
│     │  └─ customize.sh                     Magisk 安装脚本
│     │                                      （META-INF/xposed/* 与根目录 module.prop 由构建生成）
│     ├─ res/                             仅启动图标等 App 自身资源；字符串不放这里
│     └─ kotlin/me/dartcv/nuke/
│        ├─ assembly/                     ApplicationLoaderProfile、对象图组装、管理端点处理器
│        └─ MainActivity.kt               模块自身 App 的启动页（WebView 外壳）
├─ core/
│  ├─ runtime/                            :core:runtime  纯 JVM
│  │  └─ me/dartcv/nuke/runtime/{annotation,hook,loader,diagnostics,config,startup,log}
│  ├─ loader/                             :core:loader  Android library
│  │  └─ me/dartcv/nuke/{loader/{xposed82,libxposed102,zygisk},backend/{xposed82,libxposed102,lsplant}}
│  └─ host/                               :core:host  Android library
│     └─ me/dartcv/nuke/host/{resources,service,reflect,lifecycle,storage,dex,ui}
├─ i18n/                                  :i18n  Android library：全部外显字符串
│  └─ src/main/res/{values,values-zh,values-b+zh+Hant}/strings.xml
├─ query/                                 :query  Android library（DexKit）
│  └─ me/dartcv/nuke/query/{scan,resolve,cache}，查询定义在 me/dartcv/nuke/query/defs/
├─ protocol/
│  ├─ codec/                              :protocol:codec  纯 JVM：Protobuf 线格式、动态消息、JSON 映射
│  └─ transport/                          :protocol:transport  Android library：借微信的网络层发送 CGI 请求
├─ capability/
│  ├─ api/                                :capability:api  纯 JVM：契约、共享模型、客户端接口、处理器 SPI
│  │  └─ me/dartcv/nuke/capability/{client,codec,spi,model,spec/<领域>}
│  ├─ runtime/                            :capability:runtime  纯 JVM：客户端实现、拦截器、路由、事件总线
│  └─ impl/                               :capability:impl  Android library：处理器与事件源
│     └─ me/dartcv/nuke/capability/impl/<领域>/
├─ feature/                               :feature  Android library：全部用户功能，按领域分包
│  ├─ api/                                :feature:api  嵌套的独立模块：FeatureEntry、FeatureScope、选项 DSL
│  └─ src/main/kotlin/me/dartcv/nuke/feature/<领域>/
├─ mcp/                                   :mcp  纯 JVM：MCP 协议、HTTP 传输、鉴权、工具映射
├─ ui/                                    :ui  Android library：设置入口、WebView 容器、Bridge
│  ├─ src/main/kotlin/me/dartcv/nuke/ui/（设置入口与 WebView 容器）、ui/bridge/
│  └─ web/                                React 工程（npm，不是 Gradle 模块）
│     ├─ package.json、package-lock.json、vite.config.ts、tsconfig.json
│     └─ src/{App.tsx,pages/,components/,nukeui/,bridge/,i18n/,licenses/,mock/}
├─ ksp/                                   :ksp  KSP 处理器，只在构建期使用
├─ native/
│  ├─ zygisk/                             Rust crate nuke-zygisk → libnuke_zygisk.so
│  │  ├─ Cargo.toml、rust-toolchain.toml
│  │  ├─ src/{lib,abi,module,scope,payload,artifacts,jni,record,starts,sys}.rs
│  │  └─ shim/                            CMakeLists.txt 与唯一的自有 C++ lsplant_shim.cpp
│  ├─ guard/                              Rust crate nuke_guard：发布 APK 的签名校验 → libnuke_guard.so，也链接进 libnuke_zygisk.so
│  ├─ risk/                               Rust crate nuke_risk：设备与进程检测 → libnuke_risk.so
│  └─ third_party.lock.json               三方源码的 Git URL 与 revision
└─ tools/                                 开发机脚本（Python），不进入 APK
   ├─ build_native.py                     编译全部原生库，导出重链接材料
   ├─ check_commit_msg.py                 检查提交信息（.githooks 与 CI）
   └─ check_zygisk_installer.py           在临时目录模拟 Magisk 安装
```

## 2. 模块职责与依赖

| 模块 | 类型 | 职责 | 允许依赖的项目模块 | 运行时三方依赖 |
|---|---|---|---|---|
| `:core:runtime` | JVM | 注解（含 `@Feature` 用到的分类、阶段、进程枚举）；Hook 契约与调度（HookService）；可用性模型与依赖图求解；功能生命周期；诊断与配置模型；日志接口；`LoaderEnv` 契约 | 无 | 无 |
| `:core:loader` | Android | 三个入口与三个 Hook 后端；入口仲裁；Zygisk 的 Java 侧引导与 LSPlant JNI 驱动 | core:runtime | 无（框架 API 为 compileOnly） |
| `:core:host` | Android | 模块资源；宿主服务；按名读取与运行时子类；生命周期与首帧；文件存储 | core:runtime、i18n | 无 |
| `:i18n` | Android | 全部字符串资源；`Strings` 门面；生成的键名 → 资源 ID 表 | 无 | 无 |
| `:query` | Android | 查询定义（公开）；宿主代码身份；DexKit 执行、缓存、结果解析（internal） | core:runtime、core:host | DexKit |
| `:protocol:codec` | JVM | Protobuf 线格式读写、动态消息、JSON 映射、输入上限 | 无 | 无（`org.json` 为 compileOnly） |
| `:protocol:transport` | Android | 经微信自己的网络层发送 CGI 请求、核对回包 | protocol:codec、core:runtime、core:host、query | 无 |
| `:capability:api` | JVM | 能力与事件契约、共享模型、客户端接口（`client`）、处理器 SPI（`spi`：`Handler`、`Reply`、`HandlerContext`、`EventSink`）、调用方身份、错误码 | core:runtime | 无（`org.json` 为 compileOnly） |
| `:capability:runtime` | JVM | 客户端实现、拦截器、路由、调度、事件总线、JSON 动态入口 | capability:api、core:runtime | 无 |
| `:capability:impl` | Android | 能力处理器与事件源 | capability:api、core:runtime、core:host、query、protocol:codec、protocol:transport | 无 |
| `:feature:api` | Android | 功能框架：`FeatureEntry`、`FeatureScope`、选项 DSL、`FeatureDescriptor` | capability:api、core:runtime、core:host、query、i18n | 无 |
| `:feature` | Android | 全部用户功能 | feature:api（及其传递依赖） | 无 |
| `:mcp` | JVM | MCP JSON-RPC、Streamable HTTP、鉴权、工具映射 | capability:api、core:runtime | 无 |
| `:ui` | Android | 设置入口（系统功能）、WebView 容器、Bridge | feature:api（及其传递依赖） | 无（React 产物作为 assets） |
| `:ksp` | JVM | 注解处理器 | 无 | 永不打包 |
| `:app` | Application | 组装、入口元数据、打包、管理端点处理器、模块自身启动页 | 全部 | libxposed service |

### 禁止的依赖

- `:feature` 不得依赖 `:capability:impl`、`:capability:runtime`、`:core:loader`、`:mcp`、`:ui`。功能之间也不得互相引用。
- `:capability:impl` 只实现 `:capability:api` 的 `spi` 包，不依赖 `:capability:runtime`；处理器需要的宿主对象由生成的工厂经构造器注入（见 [05](05-capability.md#8-处理器)）。
- `:mcp`、`:ui` 不得依赖 `:capability:impl`、`:feature`。
- 只有 `:core:loader` 引用 `de.robv.android.xposed.*` 与 `io.github.libxposed.*`。`:app` 也以 `compileOnly` 声明它们，只为让 R8 看到这些类（docs/13 第 3 节），代码里不得 import。
- 只有 `:app` 依赖 `:capability:runtime` 并完成组装。
- 只有 `:capability:impl` 使用协议层。
- 纯 JVM 模块（`:core:runtime`、`:protocol:codec`、`:capability:api`、`:capability:runtime`、`:mcp`）不得引用 `android.*`（编译器即可保证）。
- 库模块不读取 `:app` 的 `BuildConfig`；构建身份、日志、平台服务都经显式接口传入。

### 如何保证

- Gradle 模块图本身挡住大部分越界。
- `checkBoundaries`（build-logic）再检查两件 Gradle 管不到的事：项目依赖声明是否符合上表；源码 import 是否越界（例如 `de.robv`、`io.github.libxposed` 只出现在 `:core:loader`，`com.tencent` 等宿主包不得 import）。

## 3. 包命名

| 范围 | 包名 |
|---|---|
| 基础包 | `me.dartcv.nuke`（与 applicationId 相同） |
| 注解 | `me.dartcv.nuke.runtime.annotation` |
| 能力契约 | `me.dartcv.nuke.capability.spec.<领域>`，例如 `...spec.message` |
| 能力处理器 | `me.dartcv.nuke.capability.impl.<领域>` |
| 查询定义 | `me.dartcv.nuke.query.defs` |
| 功能 | `me.dartcv.nuke.feature.<领域>` |
| KSP 生成代码 | `me.dartcv.nuke.generated.<模块>`；跨模块聚合用的索引类放在 `me.dartcv.nuke.generated.index` |
| 资源包 ID | `0x79`（默认不注入宿主资源，见 [12](12-host-access.md#6-模块资源)） |

功能的领域名与它的分类相同（见 [07](07-feature.md#9-默认值与分类)），例如 `chat`、`other`；`system` 留给系统功能，`module` 留给管理端点。

## 4. KSP 生成物与跨模块聚合

KSP 只能看到当前模块的源码，所以分两段：

1. **模块内**：每个带注解的模块运行 `:ksp`，生成本模块的产物，并在 `me.dartcv.nuke.generated.index` 包下生成一个带 `@GeneratedIndex` 的索引类：

   | 模块 | 生成物 |
   |---|---|
   | `:query` | 查询目录（ID、种类、版本、依赖、拓扑序） |
   | `:capability:api` | 每个契约的编解码器与 JSON Schema；契约索引 |
   | `:capability:impl` | 处理器工厂与 `@Requires` 声明 |
   | `:feature`、`:ui` | 功能描述符（ID、阶段、进程、热切换、`@Requires`） |

2. **聚合**：`:app` 的 KSP 以聚合模式运行，用 `Resolver.getDeclarationsFromPackage("me.dartcv.nuke.generated.index")` 读取所有依赖模块的索引（与 Hilt 聚合依赖的做法相同），生成运行时唯一使用的 `ModuleCatalog`，并做全局校验：
   - ID 全局唯一（查询、能力、事件、功能各自唯一）。
   - 每个能力契约恰好有一个处理器；每个事件恰好有一个事件源。
   - 依赖图无环，引用的查询/能力/事件都存在。
   - 管理端点（`module.*`）不被功能声明依赖。
   - 输出 `required-strings.txt`（派生字符串键清单，供 `checkStrings` 使用）与 `catalog.json`（全部能力、查询与依赖关系，供审阅和生成文档）。

所有注册都通过生成代码直接引用类，运行时不靠反射或 `ServiceLoader` 查找，R8 也就不需要为它们写 keep 规则。

## 5. 非 Gradle 部分

| 目录 | 构建方式 | 产物去向 |
|---|---|---|
| `ui/web` | `npm ci && npm run build`（Vite），由 `:ui:webBuild` 调用 | `ui/build/generated/assets/bundle<变体>WebUi/webui/index.html`，作为 `:ui` 的 assets 源目录；不提交到仓库 |
| `native/zygisk` | `tools/build_native.py`（cargo 与 CMake），由 `:app:buildNative` 调用 | APK 条目 `zygisk/arm64-v8a` |
| `native/guard` | 同上 | `lib/arm64-v8a/libnuke_guard.so`（只在发布版） |
| `native/risk` | 同上 | `lib/arm64-v8a/libnuke_risk.so` |
| `tools/` | 开发机上手动或在 CI 中执行 | 报告文件 |

## 6. 新增内容要改哪些文件

| 要做的事 | 需要改动 | 自动获得 |
|---|---|---|
| 新增一个查询 | `query/.../defs/<组>Queries.kt` 里加一个 `object` | 进入扫描目录与诊断页面 |
| 新增一个能力 | `capability/api/.../spec/<领域>/<名称>.kt`（契约）；`capability/impl/.../<领域>/<名称>Handler.kt`（处理器）；`i18n` 中 `cap_<id>_title` / `cap_<id>_desc` 两个键（每种语言各一份） | MCP 工具、Schema 校验、不可用时出现在诊断页、锁定与审计 |
| 新增一个事件 | 契约（同上）+ 事件源；无需字符串 | 功能可订阅、MCP 可轮询 |
| 新增一个功能 | `feature/.../<领域>/<名称>.kt`；`i18n` 中标题、说明与每个选项的键 | 配置界面中的开关与选项、锁定原因展示、失败记录 |
