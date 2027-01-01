# 04 加载器

三个入口与三个 Hook 后端都在 `:core:loader`，同一个 APK 全部携带，没有 product flavor。Zygisk 原生部分用 Rust 编写。

## 1. 三种入口一览

| | XP82 | API 102 | Zygisk |
|---|---|---|---|
| 适用环境 | 支持经典 API 的框架（LSPosed 等） | 支持 libxposed API 102 的框架 | Magisk / KernelSU / APatch，开启 Zygisk（或 ZygiskNext 等实现） |
| 入口声明 | `assets/xposed_init` + Manifest meta-data | `META-INF/xposed/java_init.list`、`module.prop`、`scope.list` | 安装脚本放置的 `zygisk/arm64-v8a.so` |
| 入口类 | `loader.xposed82.Xposed82Entry`（实现 `IXposedHookZygoteInit`、`IXposedHookLoadPackage`） | `loader.libxposed102.Libxposed102Entry`（继承 `XposedModule`） | `loader.zygisk.ZygiskEntry.bootstrap(...)`，由 Rust 经 JNI 调用 |
| 何时进入 | `handleLoadPackage` | `onModuleLoaded` → `onPackageReady` | `postAppSpecialize` |
| Hook 后端 | `XposedBridge.hookMethod` | `hook(executable).intercept(hooker)` | LSPlant（经 JNI） |
| 调用原方法 | `XposedBridge.invokeOriginalMethod` | 框架提供的原调用 | LSPlant 返回的 backup 方法 |
| 模块 APK 路径 | `StartupParam.modulePath` | `moduleApplicationInfo.sourceDir` | 原生层写入宿主 `code_cache` 的副本 |
| 原生库（DexKit） | `System.loadLibrary`，依赖框架为模块 ClassLoader 设置的库路径；能否直接从 APK 内加载取决于待实测 Q4 的打包方式 | 同左；压缩打包时可改用 `moduleApplicationInfo.nativeLibraryDir` 下的绝对路径 | 原生层解出到 `code_cache`，Java 侧以绝对路径 `System.load` |
| 系统要求 | 取决于框架 | 取决于框架 | API 27+，仅 `arm64-v8a` |

框架 API 只以 `compileOnly` 声明，只有 `:core:loader` 的代码使用它们：`de.robv.android.xposed:api:82`、`io.github.libxposed:api:102.0.0`。`:app` 的声明只供 R8 使用（见 13）。XP82 的类型只出现在 XP82 入口与后端，libxposed 的类型只出现在 API 102 入口与后端；API 102 路径不得回落到旧 API。

## 2. 入口元数据

| 文件 | 内容 |
|---|---|
| `AndroidManifest.xml` | `xposedmodule=true`、`xposedminversion=82`、`xposeddescription`（字符串资源）、`xposedscope`（数组资源，只含 `com.tencent.mm`） |
| `assets/xposed_init` | `me.dartcv.nuke.loader.xposed82.Xposed82Entry` |
| `META-INF/xposed/java_init.list` | `me.dartcv.nuke.loader.libxposed102.Libxposed102Entry` |
| `META-INF/xposed/module.prop` | `minApiVersion=102`、`targetApiVersion=102`、`staticScope=true`、`autoHotReload=false` |
| `META-INF/xposed/scope.list` | `com.tencent.mm` |
| 根目录 `module.prop` | Magisk 模块信息（`id`、`name`、`version`、`versionCode`、`author`、`description`），由构建任务按 Gradle 版本号生成；`id` 与 applicationId 相同，为 `me.dartcv.nuke` |
| `customize.sh`、`META-INF/com/google/android/*` | Magisk 安装脚本，见第 8 节 |

注意区分两个 `module.prop`：`META-INF/xposed/module.prop` 给 libxposed 框架读，根目录的给 Magisk 读。

模块自身的 App 不是宿主，但经典框架也会把模块加载进它的进程。`Xposed82Entry` 认出自己的包名后，只向 App 类加载器里的 `Activation.report` 报告框架名，不认领进程、不装任何 Hook。API 102 的框架不这样做，它通过 `io.github.libxposed:service` 的 Provider 交给 App 一个服务，从中能读到作用域和正在运行的目标进程（[10 第 9 节](10-webui.md#9-模块自身-app)）。

宿主范围只有一个权威来源：`app/host-scope.properties`，写明包名和不进入的子进程；构建时生成 `HostScope`。主进程与其余子进程都会进入。`scope.list`、`xposedscope`、Rust 侧的进程过滤与 `checkApkContents` 都与它比对。

## 3. 入口仲裁

用户可能同时启用了多种方式（例如 LSPosed 和 Zygisk）。同一进程只能有一个入口生效：

- 各入口在 `System.getProperties()` 上同步地"先到先得"写入令牌 `me.dartcv.nuke.loader.owner = <入口种类>@<pid>`。不同入口可能各自在不同的 ClassLoader 里加载了一份模块代码，静态变量不共享，系统属性是进程级的，因此可用作仲裁点。
- 先到达有效回调的入口拥有该进程。失败的拥有者保持拥有直到进程结束，不自动切换后端。
- 不根据"能看到哪些框架类"去猜后端，也不设置静态的"现代优先"顺序。
- 这不是对第三方 ART Hook 引擎的互斥保证。

## 4. LoaderEnv 与 LoaderProfile

```kotlin
// :core:runtime
enum class LoaderKind { XPOSED82, LIBXPOSED102, ZYGISK }

class ModuleArtifact(
    val apkPath: String,   // 宿主进程可读的模块 APK
    val buildId: String,   // 与 dex 内常量比对，确保资源与代码来自同一构建
    val nativeDir: String?, // Zygisk 下原生库所在目录；其它方式为 null，用 System.loadLibrary
)

interface LoaderEnv {
    val kind: LoaderKind
    val frameworkName: String      // 例如 "LSPosed"、"Zygisk/LSPlant"
    val frameworkApi: Int          // 82、102；Zygisk 为 0
    val processName: String
    val hostClassLoader: ClassLoader
    val moduleClassLoader: ClassLoader
    val artifact: ModuleArtifact
    val hooks: HookBackend
}

// :core:loader 只认识这个接口
interface LoaderProfile {
    fun onLoaderReady(env: LoaderEnv)
}
```

`LoaderProfile` 的实现是 `:app` 中的 `me.dartcv.nuke.assembly.ApplicationLoaderProfile`，入口按类名加载（类名写在 `:core:loader` 的常量里，并有 R8 keep 规则）。这样 `:core:loader` 不依赖 `:app`，`:app` 也不链接任何框架 API。

## 5. Hook 契约

业务代码（功能、能力处理器、事件源）只使用 `HookService`；后端只实现 `HookBackend`。两者都在 `:core:runtime`。

```kotlin
// 业务可见
interface HookService {
    fun before(target: Executable, priority: Int = DEFAULT_PRIORITY, callback: BeforeFrame.() -> Unit): Subscription
    fun after(target: Executable, priority: Int = DEFAULT_PRIORITY, callback: AfterFrame.() -> Unit): Subscription
    fun replace(target: Executable, callback: CallFrame.() -> Outcome): Subscription
    fun intercept(target: Executable, callback: InterceptFrame.() -> Outcome): Subscription // 需后端支持
    fun supports(capability: HookCapability): Boolean
}

sealed interface Outcome {
    data class Returned(val value: Any?) : Outcome   // void 方法与返回 null 都用它
    data class Thrown(val error: Throwable) : Outcome
}

interface CallFrame { val target: Executable; val receiver: Any?; val args: Arguments }
interface BeforeFrame : CallFrame { fun returnEarly(value: Any?); fun throwEarly(error: Throwable) }
interface AfterFrame : CallFrame { var outcome: Outcome }
interface InterceptFrame : CallFrame { fun proceed(): Outcome }   // 继续调用链的其余部分

// 后端 SPI，只有 :core:loader 实现
interface HookBackend {
    val removal: RemovalCapability
    fun supports(capability: HookCapability): Boolean
    fun attach(target: Executable, callbacks: BackendCallbacks): BackendBinding
    fun invokeOriginal(target: Executable, receiver: Any?, args: Array<Any?>): Any?
    fun deoptimize(target: Executable): Boolean
}
```

调用处使用 `HookVerbs.kt` 中的动词。每个 Hook 是一次平铺的调用，回调以帧为接收者：

| 动词 | 作用 |
|---|---|
| `forceResult(target, value)` | 不执行原方法，固定返回 `value`；目标不能返回该值时，安装时即报错 |
| `skip(targets)` | 不执行原方法，返回 null；目标返回基本类型时，安装时即报错 |
| `before(targets) { ... }` | 查看或修改参数，或用 `returnEarly` 提前返回 |
| `mapResult<T>(targets) { ... }` | 改写返回值；原方法抛异常时不执行 |
| `after(targets) { ... }` | 调用结束后执行，抛异常时也执行 |
| `replace(target) { ... }` | 接管整个调用；`callForOutcome` 让被调方法的异常照样传给调用方 |
| `intercept(targets) { ... }` | 环绕调用，需后端支持 |

除 `replace` 外都可传多个目标：要么全部 Hook 成功，要么全部撤销。`arg<T>(index)` 按类型读取参数。

`HookService` 由调度器实现，每个调用方拿到的实例已绑定自己的所有者 ID（功能 ID、能力 ID），失败可以归因。

### 语义规则

1. 同一后端里，一个目标方法只有一个底层 Hook；调度器在它上面复用所有订阅。
2. 优先级与 Xposed 一致：before 按优先级从高到低执行，after 从低到高；before/after 成对进入和退出。
3. 区分"返回 null"、"宿主抛出的异常"和"回调自身出错"，不用一个 null 表示多种状态。回调自身出错不传播进微信：记录到诊断，该订阅本次跳过，宿主照常执行。
4. `proceed`（继续调用链）与"调用原方法"（绕过全部 Hook）是两种能力，不能用后者模拟前者。
5. 帧只在当前同步回调内有效，不跨线程、不存入长期字段、不交给稍后运行的代码。
6. 取消订阅是幂等的；正在进行的调用照常完成。是否能物理卸载由后端的 `removal` 如实报告（Zygisk 下跳板会保留到进程结束）。
7. 安装失败回滚该次注册；不留下未报告的桥接。

### 各后端如何实现

| 能力 | XP82 | API 102 | Zygisk（LSPlant） |
|---|---|---|---|
| before / after | `XC_MethodHook(priority)` 的回调 | 在 `intercept` 内于 `proceed` 前后执行 | Kotlin 调度器在回调里先后执行 |
| replace | before 中直接给出结果 | `intercept` 中不调用 `proceed` | 调度器不调用 backup |
| intercept（带 proceed） | **不支持**：经典 API 没有调用链 | `chain.proceed(args)` | 调度器调用剩余订阅与 backup |
| 调用原方法 | `XposedBridge.invokeOriginalMethod` | 框架原调用 | backup 方法 |
| deoptimize | 框架提供时反射调用，否则返回 false | 框架接口 | `lsplant::Deoptimize` |

依赖 `intercept` 的功能在 XP82 下被锁定，原因为"加载方式不支持"。能用 before/after/replace 表达的逻辑不要用 `intercept`。

## 6. 各入口的职责

每个入口只做四件事：过滤包名与进程、参与仲裁、组装 `LoaderEnv`、交给 `LoaderProfile`。不在入口里写业务逻辑。

- **XP82**：`initZygote` 记下 `modulePath`；`handleLoadPackage` 中只处理 `com.tencent.mm` 且 `isFirstApplication` 的回调。
- **API 102**：`onModuleLoaded` 记下进程名与 `moduleApplicationInfo`；`onPackageReady` 中只处理目标包且 `isFirstPackage` 的回调，使用 `param.classLoader` 作为宿主 ClassLoader；`onHotReloading` 返回 `false`。
- **Zygisk**：`bootstrap(processName, artifactDir)` 先完成仲裁，取得所有权后才调用 `nativeInitialize()` 初始化 LSPlant；原生层不抢先修改 ART。此时宿主还没有 ClassLoader，所以先 Hook `Instrumentation.newApplication`，第一次调用时从参数取得宿主 ClassLoader、交给 `LoaderProfile`，再重新调用该方法，使模块刚装上的 Hook 也能看到这一次。

## 7. Zygisk 原生入口（Rust）

### 7.1 组成

```text
native/zygisk/
├─ Cargo.toml            crate-type = ["staticlib"]，no_std；依赖只有 jni-sys、libc
├─ src/lib.rs            内存分配与 panic 处理
├─ src/abi.rs            Zygisk API v4 的 C ABI 声明（函数表与参数结构）
├─ src/module.rs         导出 zygisk_module_entry；模块生命周期
├─ src/scope.rs          进程过滤
├─ src/payload.rs        特化前从模块目录读取 DEX、APK 与原生库
├─ src/artifacts.rs      特化后把 APK 与原生库写入宿主 code_cache
├─ src/jni.rs            创建 ClassLoader、RegisterNatives、调用 bootstrap
├─ src/record.rs         启动记录文件（见 11）
├─ src/sys.rs            文件与线程的 libc 封装；Rust 标准库会让产物增大一倍多
└─ shim/                 lsplant_shim.cpp 是唯一的自有 C++：把 LSPlant/Dobby/xDL 包成 extern "C"；
                         CMakeLists.txt 把 Rust 静态库与它们链接成 libnuke_zygisk.so
```

三方 C/C++ 原样使用、静态链接，版本记录在 `native/third_party.lock.json`：

| 库 | 用途 | 许可证 |
|---|---|---|
| LSPlant（及其依赖 DexBuilder） | ART 方法 Hook | LGPL-3.0 |
| Dobby | LSPlant 需要的 inline hook | Apache-2.0 |
| xDL | 解析 `libart.so` 私有符号（含 `.gnu_debugdata`） | MIT |

**LSPlant 用主分支的最新提交，不用发布版**：它的最后一个发布版是 v6.4，不支持 Android 16；新系统的适配与崩溃修复只在主分支。发布本模块前先检查上游有没有新提交。当前为 2026-12-20 的 `40cb1948`。它需要标准库模块 `std`，上游用预编译的 `org.lsposed.libcxx` 提供；这里由 `shim/cxx/cxxConfig.cmake` 用 NDK 自带的模块源码编译，不引入另一份 libc++。

LSPlant 与 DexBuilder 是 LGPL-3.0：发布时必须允许用户替换这两个库重新链接。`tools/build_native.py --export-relink <目录>` 导出重链接所需的 Rust 静态库、垫片、CMake 脚本与全部三方源码，随发布附上。DexKit 同为 LGPL-3.0，以独立的 `libdexkit.so` 存在。许可证全文在配置界面的"关于 → 开源许可"里（`ui/web/src/licenses/`）。

### 7.2 流程

**`zygisk_module_entry`**：登记四个回调与模块对象的指针。回调不使用这个指针，但它不能为 null：Zygisk 会丢弃这样的模块，不调用任何回调，也不留日志。

**`preAppSpecialize`**（仍有权限读取模块目录）：

1. 检查进程属于 `HostScope`、应用数据目录最后一段是目标包名、UID 在普通应用范围；拒绝系统、隔离与 SDK sandbox 进程。不符合则设置 `DLCLOSE_MODULE_LIBRARY` 并返回。
2. 经 `getModuleDir()` + `openat` 读入内存：`payload/classes*.dex`（按编号连续读取，最多 128 个）、`payload/module.apk`、`natives/libdexkit.so`。不列目录，只读固定的名字；总计不超过 64 MiB，只接受普通文件，拒绝符号链接，并核对文件头。发布版随后校验签名（第 9 节）。
3. 记下 `pre_ok` 或 `pre_fail:<原因>`，特化后才写入文件。被跳过的进程不留记录。

**`postAppSpecialize`**（已降权）：

1. 把 `module.apk` 与原生库写入宿主 `code_cache/nuke-<摘要>/`（先写临时名再改名，删除旧摘要目录）。
2. 创建载荷 ClassLoader，父加载器为系统 ClassLoader。Android 10 起用 `InMemoryDexClassLoader(ByteBuffer[], librarySearchPath, parent)`，库路径是 `<目录>/module.apk!/lib/arm64-v8a`，`System.loadLibrary` 因此能直接从 APK 里加载（库在 APK 中不压缩且按页对齐）。更早的系统只有不带库路径的构造函数：要用 `System.load("<目录>/module.apk!/lib/arm64-v8a/<库>")`，自己调用 `loadLibrary` 的第三方类在那里不可用。
3. 对 `me.dartcv.nuke.backend.lsplant.JniLsplantDriver` 调用 `RegisterNatives`。库不是经 `System.load` 加载的，JNI 无法自动找到符号，必须手动注册。
4. 调用 `ZygiskEntry.bootstrap(processName, artifactDir)`，它返回 null 或失败原因，记录 `bootstrap_returned` 或 `bootstrap_failed:<原因>`。
5. DEX 缓冲区、ClassLoader 与本库保持到进程结束，不提前释放。

LSPlant 的初始化放在一个新 attach 的原生线程里执行一次并等待结果，避免以载荷的 Java 调用帧作为查找私有 JNI 成员的调用者；失败后保持 Hook 禁用并报告阶段，不重试。

### 7.3 JNI 契约

```text
me.dartcv.nuke.backend.lsplant.JniLsplantDriver
  nativeInitialize()Ljava/lang/String;      成功为 null，否则是原因（例如缺少的 ART 符号）
  nativeHook(Ljava/lang/reflect/Executable;Ljava/lang/Object;Ljava/lang/reflect/Method;)Ljava/lang/reflect/Method;
  nativeDeoptimize(Ljava/lang/reflect/Executable;)Z
```

回调方法是 `LsplantBridge` 的 `public Object invoke(Object[])`：实例方法的数组首项是 receiver。返回的 backup 由 Kotlin 调度器显式调用。取消后物理 Hook 与 backup 保留到进程结束，避免晚到的跳板与物理卸载竞争；再次 Hook 同一方法时复用。

### 7.4 构建

- `:app:buildNative` 调用 `tools/build_native.py`：按 `native/third_party.lock.json` 拉取三方源码，cargo 编出静态库，再由 CMake 链接。不用 `cargo-ndk`：LSPlant 使用 C++ 模块，本来就需要 CMake。
- 产物作为普通条目 `zygisk/arm64-v8a` 打入 APK，不放 `lib/`：它只由安装脚本解出，这样可以压缩，也不会被系统解压。不带 `.so` 扩展名是因为 AGP 会丢弃这样的资源。
- `buildNative` 还编出 `libnuke_risk.so`（设备检测，见 docs/11 第 8 节）与 `libnuke_guard.so`，并为调试版与发布版各出一份 `libnuke_zygisk.so`（见第 9 节）。
- Release profile：`opt-level = "z"`、`lto = "fat"`、`codegen-units = 1`、`panic = "abort"`、`strip = "symbols"`。
- 只导出 `zygisk_module_entry`（版本脚本隐藏其它符号）；链接参数 `-z max-page-size=16384` 保证 16 KiB 页对齐；不依赖 `libc++_shared.so`；`-ffile-prefix-map` 去掉编译机器的路径。
- `HostScope`（包名与排除的子进程）由构建脚本以环境变量传给 cargo，Rust 侧用 `env!` 编译进常量，不在 Rust 里另写一份。
- 构建脚本检查产物：导出符号、16 KiB 对齐、动态依赖只有系统库。`:app:testNative` 运行 `cargo test` 与 `cargo clippy -D warnings`。

## 8. APK 即 Magisk 模块

APK 本身就是合法的 Magisk 模块 ZIP：把同一个 APK 改名为 `.zip` 即可在 Root 管理器中安装。这样只有一个产物，Zygisk 载荷与 XP 模式的代码必然来自同一构建。

APK 根目录包含：`module.prop`、`customize.sh`、`META-INF/com/google/android/update-binary` 与 `updater-script`（来自 `:app/src/main/resources`）。

`customize.sh`（`SKIPUNZIP=1`）：

1. 要求 `BOOTMODE`、`API >= 27`、`ARCH = arm64`，否则中止。
2. 从 `$ZIPFILE` 解出 `classes*.dex` 到 `$MODPATH/payload/`，`zygisk/arm64-v8a` 到 `$MODPATH/zygisk/arm64-v8a.so`，`lib/arm64-v8a/libdexkit.so` 到 `$MODPATH/natives/`，并把 `$ZIPFILE` 本身复制为 `$MODPATH/payload/module.apk`（提供资源与 WebUI）。
3. 逐个检查非空，提示用户开启 Zygisk、确认微信不在排除列表、重启设备。

签名之后不得再修改归档。`tools/check_zygisk_installer.py`（由 `:app:checkInstaller` 运行）在临时目录模拟安装并校验结果（不代表真机安装通过）。

## 9. 签名校验

发布版只运行本项目证书签名的 APK。目的是拦住"改完再签名"的二次打包；源码公开，自己编译或修改原生库的人仍然可以绕过，这一点是接受的。

- `native/guard`（Rust，`no_std`）保存证书的 SHA-256 指纹，按 APK Signature Scheme v2 依次核对：证书、公钥、RSA 签名、整个 APK 的内容摘要。只看证书不够：Root 管理器安装模块时不验证签名。
- **Zygisk**：读完文件之后、执行或写入任何内容之前校验，并要求解出的 `classes*.dex` 与 `libdexkit.so` 和 APK 内的条目逐字节一致。拒绝时启动记录写 `pre_fail:signature: <原因>`。
- **XP82、API 102**：`ApplicationLoaderProfile.onLoaderReady` 第一步经 `libnuke_guard.so` 校验，早于任何 Hook。库加载失败也算拒绝。拒绝时日志写 `signature_refused reason=<原因>`。
- 拒绝之后模块什么都不做，微信照常运行。
- **调试版不校验**。`:app:buildNative` 为两种构建各出一份 `libnuke_zygisk.so`（cargo feature `verify`），不靠 APK 里的标志区分，所以改 APK 关不掉校验。
- 没有签名配置时不存在 release 变体，只能打调试包。用别的密钥签名时，`:app:checkSignatureGuard` 会让 `assembleRelease` 失败；它在成品 APK 上运行同一份校验代码，并确认改动过的副本会被拒绝。
- 更换证书必须同时改 `native/guard/src/lib.rs` 的 `CERTIFICATE`。只支持 RSA 2048 与单一签名者。

## 10. 为什么不用 Go

- Go 运行时自带调度线程、信号处理与 GC。ART 依赖 SIGSEGV 实现隐式空检查与栈溢出检测，两套信号处理在同一进程中容易冲突。
- `c-shared` 产物带完整运行时，体积以 MB 计，违背体积目标。
- 关键依赖（LSPlant、Dobby、xDL）都是 C/C++，Go 还要经 cgo 再包一层。

因此 Go 不进入 APK。开发机工具沿用 Python。

## 11. 验证

- 每种入口单独上机冒烟：入口回调、仲裁、HookService 的 before/after/replace（XP82 以外再测 intercept）、卸载语义。用一个可控的测试应用作为作用域。
- 同时启用 LSPosed 与 Zygisk，确认只有一个拥有者，且另一个入口安静退出。
- Zygisk：检查启动记录各阶段；微信在排除列表时的表现；`code_cache` 中旧摘要目录被清理。
- `checkApkContents`：入口类存在于 dex、元数据与 `HostScope` 一致、对框架的 Hook 调用还在、框架 API 类没有被打包（见 13）。
