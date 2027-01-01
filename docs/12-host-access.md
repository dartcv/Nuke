# 12 宿主访问

## 1. 两种方式

模块不带微信的 Stub：微信的大部分类名和方法名都被混淆，每次更新都会变，能写进 Stub 的只占少数，还要为它们改动 ClassLoader。微信的类、方法和字段都在运行时取得，不能写在 `import` 里。

| 方式 | 适用对象 | 出问题时 |
|---|---|---|
| **查询** | 所有要 Hook 的方法；事先知道类名或特征的类、方法、字段 | 查找失败则锁定依赖方（见 [06](06-query.md)） |
| **按名读取**（`Members`） | 类要到运行时才知道的对象，而它的成员名没有混淆 | 抛出异常，由调用方或 Hook 调度器记录 |

唯一的例外是设置入口（见 [10](10-webui.md#2-入口与容器)）：扫描还没完成或失败时也要能打开配置界面，所以它自己按类名找到要 Hook 的方法。

能用查询的都用查询：它在使用前就确认目标存在，失败时有诊断。类名已知用 `HostClass`、`HostMethod`、`HostField`，类名未知用 DexKit：

```kotlin
@QueryGroup("chat_screen")
object ChatScreenQueries {
    private const val AVATAR = "com.tencent.mm.ui.chatting.view.ChattingAvatarImageView"

    object Avatar : HostClass(AVATAR)
    object AvatarVisibility : HostMethod(AVATAR, "void onVisibilityChanged(android.view.View, int)")
}
```

用 `@Requires(queries = [ChatScreenQueries.Avatar::class])` 声明后，经 `queries.clazz(...)`、`queries.method(...)`、`queries.field(...)` 取得。

## 2. 按名读取

`Members` 在对象的实际类里按名字找成员，结果按类缓存：`call(对象, 名字, 参数...)`、`fieldOrNull(对象, 名字)`。`invoke(方法, 对象, 参数...)` 调用查询找到的方法。两种调用都抛出微信自己抛出的异常，而不是反射包装过的。

只在下面的情况按名字访问：对象由微信交给模块，它的类名被混淆，成员名没有。例如 CGI 信封的 `getType()`、`getReqObjImp()`，以及数据库各表对应的类：微信自己按 `field_<列名>` 查找它们的字段，所以这些名字不变（`StoredMessage`）。

其余的字段名都被混淆，而且每个版本都不同。**不能凭字段的声明顺序认出成员**，按下面的次序另找依据：查询能写出的特征（类型、谁在读写它）；没有混淆的 getter 读回来的值（`EnvelopeBuilder` 就是这样做的，见 [08](08-protocol.md#4-传输)）。都没有就让安装失败，不要悄悄什么也不做。

## 3. 实现微信的接口与抽象类

- 接口用 `HostProxy.create(类型) { method, arguments -> ... }`，接口的类来自查询。`hashCode`、`equals` 和 `toString` 它自己回答；返回 `null` 时按返回类型换成 0、`false` 或微信那一份 `Unit`。
- 抽象类用 `HostSubclass(父类, 构造器参数, 要覆盖的方法).newInstance(handler, 参数...)`。它在运行时写出一个很小的 DEX（`SubclassDex`），用 `InMemoryDexClassLoader` 以微信的加载器为父加载。被覆盖的方法只能有对象参数，返回 `void`、`boolean` 或对象。旧版为此带着 dexmaker 库，现在不需要了。

## 4. ClassLoader

- 模块代码由框架（或 Zygisk 的 `InMemoryDexClassLoader`）加载，看不到微信的类；查询一律用宿主的 ClassLoader 解析。
- 微信自带热补丁（Tinker）：有补丁时，它在 `attachBaseContext` 里把整个加载器换掉。所以查询与宿主服务都用 `attach` 之后的 `app.classLoader`，不用框架在加载时给的那个。
- 微信自带 Kotlin 标准库，与模块的不是同一份：不能把模块的 Kotlin 函数对象直接交给微信，要用 `Proxy` 实现微信那一份 `kotlin.jvm.functions.FunctionN`。
- `core/host/host-prefixes.txt` 列出宿主的包名前缀。`checkBoundaries` 用它拒绝 import，`checkApkContents` 用它确认 APK 里没有微信的类。

## 5. 宿主服务

`:core:host` 的 `HostServices` 集中提供对微信运行时对象的访问。只有能力处理器与事件源拿得到它，功能要对微信做动作就调用能力。

| 成员 | 内容 | 线程 |
|---|---|---|
| `uid()` | 当前账号的 `wxid`；未登录、微信还在启动或首次扫描没有完成时为 null | 任意，开销小 |
| `account()` | `wxid`、昵称和头像网址（小图在前）；没有账号时为 null | 任意，会读数据库 |

两者用到的方法由 `AccountQueries` 找到，经 `accountMembers`（`:capability:impl`）在每次调用时取，所以首次扫描完成后不用重新建立。`HostDatabase` 读微信的主数据库，只有 `select`：微信的数据库把错误吞掉，换成一个没有列的游标，它把这种情况报告为异常。

规则：

- 账号是边界。账号切换时，所有与账号相关的缓存失效；处理器每次调用都重新取服务对象，不跨账号持有。
- 获取路径优先使用没有混淆的稳定入口。

## 6. 模块资源

模块的字符串与 WebUI 页面都在模块 APK 里。在微信进程中使用它们时：

1. 加载器提供模块 APK 的可读路径（见 [04](04-loaders.md#1-三种入口一览)）：XP82 为 `modulePath`；API 102 为 `moduleApplicationInfo.sourceDir`；Zygisk 为原生层写入 `code_cache` 的副本。
2. 用该路径构建一个**独立的** `Resources`：首选 `PackageManager.getResourcesForApplication(ApplicationInfo)`，其中 `sourceDir` 与 `publicSourceDir` 指向该 APK；不可用时退回到新建 `AssetManager` 并 `addAssetPath`。不注入微信自己的 `Resources`，所以模块资源 ID 与微信互不干扰，微信的 `AssetManager` 也不被改动。
3. 语言覆盖时，用新的 `Configuration` 重建这个 `Resources`。
4. 构建身份检查：构建时把构建 ID 同时写进 dex 中的常量与 APK 的 `assets/build-id`。读取到的 `assets/build-id` 必须与已加载 dex 中的常量一致，否则资源 ID 可能错位。不一致时拒绝使用模块资源，配置界面不可用，并写失败记录。
5. WebUI 页面经同一个 `Resources` 的 `AssetManager` 读取 `assets/webui/index.html`。

资源包 ID 设为 `0x79`（aapt2 `--allow-reserved-package-id --package-id 0x79`）。正常路径不注入宿主，用不到它；保留它是为了在必须向宿主 `Resources` 注入时（例如以后需要在微信原生 View 中直接引用模块资源）不与微信的 `0x7f` 冲突。

## 7. 隐藏 API

- 模块不豁免隐藏 API，也不引入 HiddenApiBypass 依赖。
- 用到隐藏成员的地方很少：模块资源的 `addAssetPath` 退路（`ModuleResources`），Zygisk 入口对 `LoadedApk.makeApplication*` 的反优化，以及「预见性返回动画」对 `ActivityThread.handleLaunchActivity` 的可选 Hook 和它改写的标志字段。
- 第一项取不到时模块资源不可用，并写失败记录；第二项取不到时只记日志，启动照常继续；第三项取不到 Hook 目标时诊断里列为查找失败，标志字段也取不到时这个功能不起作用。

## 8. 边界规则

- 反射缓存以 ClassLoader 为键的一部分（弱引用），不能只用类名做键。
- `Class`、`Method`、`Field` 与宿主对象不落盘、不跨进程、不跨账号。
- 任何模块都不得 import 宿主包（`checkBoundaries` 检查）。
- 宿主对象不进入能力的请求或响应模型。
