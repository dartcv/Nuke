# 13 构建与体积

## 1. 工具链

版本全部固定在 `gradle/libs.versions.toml`、`native/*/rust-toolchain.toml`、`ui/web/package-lock.json` 与 `native/third_party.lock.json`。2027 年 1 月的版本表：

| 项 | 版本 |
|---|---|
| Gradle 运行环境 | JDK 21 |
| Gradle | 9.9.4（wrapper） |
| AGP | 9.5.3 |
| Kotlin | 2.5.0 |
| KSP | 2.3.16 |
| compileSdk / targetSdk | 37（跟随当前稳定 SDK 调整） |
| minSdk | 27 |
| NDK | 29.0.14206865（r29 正式版） |
| CMake（编译三方 C/C++） | 4.1.2 |
| Rust | 1.101.0，`rust-toolchain.toml` 固定 |
| Node | LTS，npm 锁文件 |
| DexKit | 2.3.1 |
| Xposed API | 82（compileOnly） |
| libxposed API | 102.0.0（compileOnly） |
| libxposed service | 102.0.0 |

仓库：`google()`、`mavenCentral()`，以及只对 `de.robv.android.xposed` 组开放的 `https://api.xposed.info/`。`settings.gradle.kts` 设置 `RepositoriesMode.FAIL_ON_PROJECT_REPOS`。

## 2. 依赖策略

| 类别 | 允许 |
|---|---|
| 运行时（进入 APK） | Kotlin 标准库；DexKit（含 `libdexkit.so`）；libxposed service（含 interface；仅 `:app`，模块自身 App 用它读取激活状态，不在微信里使用） |
| compileOnly | Xposed API 82 与 libxposed API 102（`:core:loader` 编译用，`:app` 只供 R8 用）；`org.json:json`（纯 JVM 模块编译用，运行时由 Android 提供） |
| 构建期 | KSP API；Rust 工具链；Node 与 Vite 工具链 |
| 测试 | JUnit；`com.vaadin.external.google:android-json`（与 Android 行为一致的 org.json，用于 JVM 测试）；`symbol-processing-aa-embeddable` 与 `symbol-processing-common-deps`（KSP 夹具测试） |
| 网页运行时（进入网页包） | `react`、`react-dom` |
| 原生 | Rust：`jni-sys`、`libc`；C/C++：LSPlant、DexBuilder、Dobby、xDL |

**明确禁止**进入 APK：AndroidX 运行时库（appcompat、core、activity、fragment、lifecycle、compose）、Material、kotlinx-coroutines、kotlinx-serialization、OkHttp、Gson / Moshi / Jackson、protobuf-java / protobuf-lite、MMKV / FastKV、QuickJS、EzXHelper / YukiHookAPI / KavaRef、HiddenApiBypass。

新增任何运行时依赖：在本表登记，并在同一次提交中附上 `apkSizeReport` 的前后对比。

libxposed service 经 R8 后在 dex 中约占 5 KB（未压缩，`apkanalyzer dex packages` 的读数），整个 dex 为 1.2 MB。

## 3. 体积措施

`:app` 的关键配置（示意）：

```kotlin
android {
    namespace = "me.dartcv.nuke"
    defaultConfig {
        applicationId = "me.dartcv.nuke"
        minSdk = 27
        ndk { abiFilters += "arm64-v8a" }
    }
    androidResources {
        localeFilters += listOf("zh", "b+zh+Hant")  // values/（英文）总是保留
        additionalParameters += listOf("--allow-reserved-package-id", "--package-id", "0x79")
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    packaging {
        resources.excludes += listOf(
            "META-INF/*.version", "META-INF/**/*.kotlin_module",
            "kotlin/**", "DebugProbesKt.bin", "**/*.kotlin_builtins",
        )
    }
    dependenciesInfo { includeInApk = false; includeInBundle = false }
}

kotlin {
    compilerOptions {
        freeCompilerArgs.addAll("-Xno-param-assertions", "-Xno-call-assertions", "-Xno-receiver-assertions")
    }
}
```

R8 规则在 `app/proguard-rules.pro`（每条的理由写在文件里），只保留框架、反射和原生代码按名字查找的入口。其余类改名并移入 `nk` 包，`Log.v`、`Log.d` 被删除。

R8 必须看得到框架 API，所以 `:app` 以 `compileOnly` 声明它们，规则里也不写 `-dontwarn`：缺类时构建应当失败。0.2.0 缺了这些类，R8 把传给 API 102 后端的框架对象当成 null，删掉了后面的调用，模块在 `onPackageReady` 里崩溃，而 debug 包一切正常。

堆栈保留行号，源文件名统一换成 `nk`。每次 `assembleRelease` 把 mapping 存为 `mapping/<build id>.txt.gz`（不提交）；build id 写在日志与诊断报告里，用它找到对应的 mapping，再用 Android SDK 的 `retrace` 还原堆栈。发布时要保存好这个文件，丢了就无法还原。

注册表、编解码器、Schema 都是 KSP 生成的直接引用，没有反射查找，所以不需要为它们写 keep 规则。

其它措施：

- 只打包 `arm64-v8a`。
- 不用 AndroidX 与 Compose；界面是 WebView + 单文件网页。
- 图标用矢量图，或在需要位图时用 WebP。
- 字符串只有三种语言（`localeFilters` 防止依赖带入其它语言）。
- `.so` 不压缩、16 KiB 对齐（AGP 的默认值），可以直接从 APK 内加载。压缩后 APK 更小，但 XP 模式下宿主加载原生库就依赖框架给出的解压路径；在三种加载方式下实测 DexKit 的加载之前不改（Q4）。

## 4. 体积预算与报告

- `:app:apkSizeReport` 拆分统计发布 APK 的各组成部分（压缩后与未压缩）：全部 dex、`libdexkit.so`、`zygisk/`、`assets/webui`、`resources.arsc`、`res/`、其它。输出 `app/build/reports/apk-size.json` 与一份 Markdown 摘要。
- 仓库根目录的 `size-budget.json` 记录每一部分的上限。以实测值加 5% 作为预算；迁移功能时随之调整。
- `checkApkSize`（`check` 的一部分）超预算即失败。提高预算必须在同一次提交里修改 `size-budget.json` 并写明原因。
- 网页包的 gzip 大小单独记录；以后如果考虑改用 `preact/compat` 别名，以它为基线。

## 5. 检查任务

| 任务 | 内容 |
|---|---|
| KSP 编译期校验 | ID 唯一、依赖存在且无环、契约与处理器一一对应（见 [02](02-project-structure.md#4-ksp-生成物与跨模块聚合)） |
| `checkBoundaries` | 模块依赖符合规则表；源码 import 不越界（见 02） |
| `checkStrings` | 各语言键一致、占位符一致、派生键齐全、无硬编码中文（见 [03](03-i18n.md#9-校验checkstrings)） |
| `checkApkContents` | 入口类在 dex 中；dex 仍调用两种框架的 Hook 接口；`java_init.list`、`scope.list`、`xposedscope`、根目录 `module.prop` 与 `HostScope` 和版本号一致；Magisk 安装文件齐全；`.so` 存在且 16 KiB 对齐；没有微信的类、框架 API 类、被禁止的依赖与 Kotlin 残留资源 |
| `checkApkSize` | 体积预算 |
| `:ui:webTest` | 网页的单元测试（vitest） |
| `:ui:webBuild` | 类型检查（`tsc --noEmit`）与打包；构建 APK 时运行 |
| `:app:testNative`、`:app:buildNative` | `cargo test`、`cargo clippy -D warnings`；导出符号、动态依赖与对齐检查 |
| `:app:checkSignatureGuard` | 发布 APK 能通过自己的签名校验，被改动的副本不能（见 [04](04-loaders.md#9-签名校验)） |
| `:app:checkInstaller` | `tools/check_zygisk_installer.py`：在临时目录模拟 Magisk 安装 |

## 6. 常用命令

```bash
./gradlew :app:assembleDebug                              # 调试 APK，含三种入口
./gradlew :app:assembleDebug -Pnuke.webui.skip=true     # 没有 Node 时只构建 Kotlin 部分
./gradlew :app:assembleRelease                            # 需要本项目的签名密钥
./gradlew check                                           # 单元测试与全部检查
./gradlew :app:apkSizeReport
python3 tools/build_native.py --export-relink <目录>        # LGPL 重链接材料，随发布附上
python3 tools/check_zygisk_installer.py app/build/outputs/apk/release/app-release.apk
```

签名信息放在 `local.properties` 或环境变量中，不提交。没有签名配置时只有调试版：release 变体不存在，`check` 也不运行针对发布 APK 的检查。发布版本始终使用同一证书签名，否则用户无法覆盖升级，模块也会拒绝运行。

### 用 CI 发布

`.github/workflows/ci.yml` 在推送 `v*` 标签时发布，三个任务依次运行，前一个失败就不再往下：

1. `build`：运行全部检查，打出签名的 `Nuke.apk`，导出 LGPL 重链接材料 `relink.tar.xz`。
2. `release`：建立 GitHub Release，附上这两个文件与 `SHA256SUMS`。更新说明由 `.github/scripts/release.py` 从上一个 `v*` 标签以来的提交生成；标签里有连字符（如 `v2.1.0-beta.1`）时标为预发布。
3. `telegram`：把 `Nuke.apk` 连同更新说明发到 Telegram 频道。

推送到 `master` 只检查和打包，不发布。想把某个分支的调试 APK 发到频道时，在 Actions 页手动运行 `Build and publish APK to Telegram`。

仓库需要这些 secret：

| 名称 | 内容 | 缺少时 |
|---|---|---|
| `SIGN_KEYSTORE_BASE64` | 密钥库文件的 base64 | 推送 `master` 只打调试版；推送标签则失败 |
| `SIGN_KEYSTORE_PASSWORD`、`SIGN_KEY_ALIAS`、`SIGN_KEY_PASSWORD` | 密钥库密码、别名、密钥密码 | 同上 |
| `TELEGRAM_BOT_TOKEN` | 机器人令牌；机器人要有在频道发消息的权限 | Telegram 任务失败，GitHub Release 不受影响 |
| `TELEGRAM_CHAT_ID` | 频道的 `@名称`，或以 `-100` 开头的数字 ID（客户端显示的 ID 前面要补上 `-100`）；没有时用旧名 `TELEGRAM_CHAT_NAME` | 同上 |

密钥必须是 `native/guard` 认得的那一把（见 [04](04-loaders.md#9-签名校验)），否则 `checkSignatureGuard` 会让构建失败。

发布一个版本：在 `gradle.properties` 里提高 `nuke.versionName` 与 `nuke.versionCode`，合入 `master`，等 CI 通过后给那个提交打上同名标签并推送。CI 不核对标签与 `nuke.versionName` 是否一致。

`.gitignore` 至少包含：`local.properties`、`build/`、`.gradle/`、`ui/web/node_modules/`、`ui/web/dist/`、`artifacts/`。

## 7. 测试分层

| 层 | 内容 | 运行环境 |
|---|---|---|
| JVM 单元测试 | `:core:runtime`（Hook 调度语义，用假后端）、`:capability:runtime`（拦截器、权限、超时、取消）、`:mcp`（协议、鉴权、HTTP 边界）、编解码往返 | 开发机 / CI |
| KSP 测试 | 用真实编译夹具验证生成物与错误信息 | 开发机 / CI |
| 加载器冒烟 | 每种加载方式在可控测试应用上的 Hook 语义 | 真机 |
| 端到端 | 在真实微信上验证首批能力、功能、配置界面与 MCP | 真机 |
| 网页 | 类型检查；Bridge 客户端单元测试 | 开发机 / CI |
| 原生 | `cargo test`（载荷读取与校验逻辑）；安装脚本模拟 | 开发机 / CI |

不使用 Robolectric：需要 Android 的逻辑尽量放进纯 JVM 模块测试，其余在设备上测。
