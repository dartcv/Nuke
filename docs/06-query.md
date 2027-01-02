# 06 查询层

## 1. 职责

`:query` 是唯一发起 DexKit 查找的地方。它负责：

- 收容全部查询定义（按领域分包）。
- 计算宿主代码身份，管理查询缓存。
- 在需要时执行 DexKit 扫描，并把结果解析成当前 ClassLoader 里的 `Class` / `Method` / `Field`。

能力处理器、事件源和功能只**声明**自己依赖哪些查询，在运行时取结果；它们从不直接创建 `DexKitBridge`。

## 2. 声明查询

每个查询是一个 Kotlin `object`，放在带 `@QueryGroup` 的分组对象里。查询 ID 由 KSP 生成为 `<分组>.<对象名>`，不手写 ID，也不手动注册。

```kotlin
// :query  me.dartcv.nuke.query.defs
@QueryGroup("device")
object DeviceQueries {
    /** Whether this is a foldable; known by the system property that it reads. */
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

依赖另一个查询时，从它的结果出发继续找：

```kotlin
object RawSender : MethodQuery(version = 1, { matcher { usingEqStrings("do cgi cmdId=", ", cgiUrl=") } })

@DependsOn(RawSender::class)
object RawRequest : MethodQuery(version = 1, { ctx ->
    matcher {
        name = "<init>"
        paramTypes("byte[]")
        declaredClass { superClass { addFieldForName("BaseRequest") } }
        addCaller(ctx.descriptor(RawSender))
    }
})
```

`ctx` 能给出上游的类名（`className`），方法的描述符、所属类、名字、参数和返回类型（`descriptor`、`ownerOf`、`nameOf`、`parametersOf`、`returnTypeOf`），以及已知类的父类（`superclassOf`）。

匹配器说不清的条件（例如"没有用到某个字符串"）写在 `accepts` 里，它在匹配之后逐个筛选：

```kotlin
object Action : FieldQuery(version = 1, { ... }) {
    override fun accepts(field: FieldData): Boolean = !Modifier.isFinal(field.modifiers)
}
```

KSP 只能读取声明与注解，读不到构造器参数之类的表达式，所以查询之间的依赖必须写成 `@DependsOn` 注解；`ctx` 只允许取 `@DependsOn` 中列出的上游结果。`version` 与匹配规则只在运行时使用，写在构造器参数里即可。

### 查询种类

| 种类 | 结果 | 基数 |
|---|---|---|
| `HostClass` | 一个类：类名已知，按名取得 | 恰好一个 |
| `ClassQuery` | 一个类：由 DexKit 查找 | 恰好一个 |
| `HostMethod` | 一个方法或构造器：不用 DexKit，在已知的类里按 Java 签名反射查找 | 恰好一个 |
| `MethodQuery` | 一个方法或构造器：由 DexKit 查找 | 恰好一个 |
| `HostField` | 一个字段：在已知的类里按 Java 声明反射查找 | 恰好一个 |
| `FieldQuery` | 一个字段：由 DexKit 查找 | 恰好一个 |
| `MethodsQuery` | 一组方法 | 声明 `min..max` |

### HostMethod、HostField 与 HostClass

类名没有混淆时用它们；只有类名未知，或要看方法体内容时才用 DexKit。

```kotlin
object Avatar : HostClass(AVATAR)
object AvatarVisibility : HostMethod(AVATAR, "void onVisibilityChanged(android.view.View, int)")
// 以下只说明写法
object UnreadCount : HostMethod(STORE, "int getUnreadCount(...)")
object Drag : HostMethod(DRAWER, "private boolean *(float, String)")
object NewIntent : HostMethod(INTENT, "<init>(android.content.Context, Class)")
object Manager : HostField(SDK, "static * INSTANCE")
```

- `*` 表示被混淆的名字或任意一个类型，`(...)` 表示任意参数。不带包名的类型属于 `java.lang`，嵌套类写作 `java.util.Map$Entry`。
- 写出的修饰符必须具备，没写的不限；除 `<init>` 外必须写返回类型。
- 写明名字的成员可以是继承来的；名字为 `*` 时只在该类自身查找。
- 编译器生成的桥接方法不算数，除非没有别的方法匹配。
- 匹配不到为 `NOT_FOUND`，匹配到多个为 `AMBIGUOUS`。

模块里没有微信的 Stub，要调用的方法和要读写的字段也从这里取得：微信改了接口时，依赖它的能力或功能被锁定，而不是在调用时才出错。见 [12](12-host-access.md)。

### 版本

这三种查询的版本由类名和签名算出，不用手写。DexKit 查询的 `version` 从 1 开始，改动匹配规则时必须加 1，缓存中只有这一条会失效并重新查找。

## 3. 声明依赖

能力处理器、事件源和功能用同一个注解声明依赖：

```kotlin
@Requires(
    queries = [ChatScreenQueries.Avatar::class],
    capabilities = [SendMessage::class],
    events = [MessageReceived::class],
)
```

- `@Optional(...)` 声明可选依赖：缺失时不锁定，运行时用 `scope.isAvailable(...)` 判断后降级。功能一项也用不上时可以在 `install` 里报错放弃；若当时还有可选查询没扫描，这不算失败，功能等扫描后再试（见 [07](07-feature.md#4-作用域)）。
- 运行时只能取得已声明的查询结果。取未声明的查询，调试构建直接抛 `UndeclaredQueryException`，发布构建记录诊断并锁定该调用方。这条规则保证静态依赖图与实际使用一致。

## 4. KSP 生成物与编译期校验

`:query` 模块内：

- 生成查询目录：ID、种类、`@DependsOn` 依赖、对象引用，以及按依赖拓扑排好的顺序。
- 校验：对象确实继承某个查询类型；分组内名称唯一；依赖无环。`version >= 1` 在运行时加载目录时检查。

使用方模块（`:capability:impl`、`:feature`、`:ui`）内：

- `@Requires` 引用的类型必须是查询、能力契约或事件契约，写入本模块索引。

`:app` 聚合时（见 [02](02-project-structure.md#4-ksp-生成物与跨模块聚合)）：

- 引用的查询全部存在；没有被任何人依赖的查询给出警告（它仍会被扫描，但很可能是死代码）。
- 输出 `catalog.json`，其中包含"哪个查询锁定哪些能力与功能"的完整关系，诊断页面与审阅都用它。

依赖图在编译期就确定，运行时求解可用性时**不需要实例化任何功能或处理器**，避免在查询就绪前触发它们的初始化代码。

## 5. 何时查找

首次初始化（以及宿主代码身份变化后）在主进程统一查找一遍全部查询：

```text
主进程启动
 ├─ attachBaseContext：计算宿主代码身份，读取缓存
 │    ├─ 全部命中 → 同步解析，正常安装
 │    └─ 有缺失或新增 → 缺失项为 PENDING，依赖它们的能力与功能本次不安装
 └─ 首帧之后（仅当有 PENDING）
      ├─ 首次欢迎尚未回答时先弹出欢迎对话框，回答后才开始查找，进度文案使用所选语言
      ├─ 后台线程（低优先级）加载 libdexkit.so；互不依赖的查询并行提交给 DexKit 的共享线程池
      ├─ 在第一个可见的宿主 Activity 上弹出查找进度对话框，更新进度和进度条
      ├─ 保存缓存，发布新快照
      ├─ 把失败写入诊断
      └─ 关闭进度对话框并弹窗汇总结果；有新增可用项时提供"重启微信"按钮
```

- 只有主进程扫描。子进程只读缓存；缓存不存在时依赖项保持 `PENDING`，下次启动生效。
- 不在冷启动路径上同步扫描，不阻塞微信启动。
- 能力在扫描完成后可以立即变为可用（处理器不需要提前安装 Hook 的情况）；需要早期 Hook 的功能与能力等重启后生效。
- 配置界面不提供手动重新扫描；清除模块数据会清空查询缓存，下次启动时重新扫描。

## 6. 缓存与宿主代码身份

### 宿主代码身份

只看版本号不够：热补丁可能在版本号不变时替换代码。身份由以下内容计算：

- 微信的 `versionCode` 与 `versionName`。
- 基础 APK 与 split APK 的路径、设备号、inode、大小、mtime、ctime（`Os.stat`）。
- 宿主 ClassLoader 实际加载的非基础 DEX（热补丁）列表及其文件元数据。
- 调试构建额外加入模块构建 ID，每次构建都重新扫描；发布构建依靠查询的 `version` 增量补查。

读取不到可靠元数据时，主进程每次启动都保守地重新扫描，不弹窗汇总（重启也不会让结果留下来），只在诊断页说明。

### 缓存文件

位于宿主数据目录 `no_backup/nuke-v2/query/`，跨进程读写用文件锁，写入采用"临时文件 + 原子改名"。

```json
{
  "schema": 1,
  "identity": "sha256 of the identity fields",
  "generation": 7,
  "entries": {
    "device.IsFoldable": { "v": 1, "status": "OK", "result": ["Lcom/tencent/mm/ui/a;->b()Z"] },
    "protocol.RawSender": { "v": 1, "status": "AMBIGUOUS", "count": 3 },
    "protocol.RawRequest": { "v": 1, "status": "DEPENDENCY_FAILED", "cause": "protocol.RawSender" }
  }
}
```

- 身份变化 → 全部重扫；身份相同但条目缺失或 `v` 不符 → 只补查这些条目。
- 已不在目录中的旧条目在保存时删除。
- 失败结果也缓存，避免每次启动重复扫描同一个失败项；清除模块数据会清除它们。
- 扫描开始时记下 `generation`；保存时若发现缓存已被清空或换代，丢弃本次结果。

## 7. 失败语义与锁定传播

| 查询状态 | 含义 |
|---|---|
| `OK` | 找到，且基数符合声明 |
| `NOT_FOUND` | 没有匹配 |
| `AMBIGUOUS` | 要求唯一却匹配到多个。**从不取第一个** |
| `ERROR` | 扫描时抛出异常 |
| `DEPENDENCY_FAILED` | 依赖的查询失败 |
| `RESOLVE_FAILED` | DexKit 找到了，但在当前 ClassLoader 中反射解析失败 |
| `PENDING` | 尚未扫描 |

锁定沿依赖图向上传播：

```text
能力 protocol.cgi_send          LOCKED
 └─ 查询 protocol.RawRequest    DEPENDENCY_FAILED
     └─ 查询 protocol.RawSender  NOT_FOUND
```

诊断页面与 `UNAVAILABLE` 错误都携带这条原因链，界面用 `web_lock_*` 文案说明是哪一类，再原样列出原因链。

## 8. 运行时取结果

```kotlin
interface QueryResults {          // 由 FeatureScope / HandlerContext 提供，只能取已声明的查询
    fun clazz(query: ClassQuery): Class<*>
    fun method(query: MethodQuery): Method
    fun constructor(query: MethodQuery): Constructor<*>
    fun executable(query: MethodQuery): Executable   // 随微信版本不同，找到的可能是方法，也可能是构造器
    fun field(query: FieldQuery): Field              // 已设为可访问
    fun methods(query: MethodsQuery): List<Method>
}
```

- 描述符按宿主 ClassLoader 解析，结果按 ClassLoader 弱引用缓存，`Method` 等对象永不落盘。
- 调用方在安装时取一次并保存在自己的作用域里，不在热路径反复解析。

## 9. 离线验证：查询矩阵

在开发机上对多个微信版本批量验证查询。**尚未实现**，设想如下：

1. `:query` 的 instrumented test 在模拟器上运行，用 `DexKitBridge.create(apkPath)` 打开 `tools/host-apks/` 下的每个微信 APK（APK 不提交到仓库），执行全部查询，输出每个 APK 的 JSON 报告。
2. `tools/query_matrix.py` 汇总成矩阵：查询 × 微信版本 → `UNIQUE` / `AMBIGUOUS` / `MISSING` 与描述符。
3. 修改或新增查询时附上矩阵结果；支持的微信最低版本也由矩阵确定。

离线扫描看不到热补丁，所以它不能替代设备上的验证。

## 10. 编写查询的规则

- 优先使用稳定锚点：日志与异常字符串、注解里的字符串值、清单中声明的组件类名、没有混淆的类名、由稳定类型构成的方法签名。
- 避免依赖混淆名、字段顺序、容易变化的数值常量。
- 默认要求唯一结果；返回多个结果的查询必须声明基数范围。
- 模块要带参数调用的方法，匹配条件里写明参数类型。否则热补丁或新版本改了参数时，查询仍然找得到它，依赖它的功能不会锁定，而是每次调用都失败。
- 每个查询写一行注释，说明锚点是什么、为什么能跨版本存活。
- 查询定义只能使用 DexKit 的查询 DSL 与 `ctx` 提供的上游结果，不能访问宿主对象或配置。
