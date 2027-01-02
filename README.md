<p align="center"><img src=".github/icon.svg" width="128" alt="Nuke"></p>

<p align="center">
  <a href="https://github.com/dartcv/Nuke/actions/workflows/ci.yml"><img alt="CI" src="https://github.com/dartcv/Nuke/actions/workflows/ci.yml/badge.svg?branch=master" /></a>
  <a href="https://developer.android.com/"><img alt="Android" src="https://img.shields.io/badge/Android-arm64--v8a-3DDC84?style=flat-square&logo=android&logoColor=white" /></a>
</p>

# Nuke

Nuke 是给**微信**（`com.tencent.mm`）用的 Xposed / Zygisk 模块。装好以后，微信设置页的搜索栏下方会多出一个「插件」分组，「Nuke」就在里面。

> **这是重写版，还没有在真机上测试过。** 架构与 [NukeApp-OSS](https://github.com/dartcv/NukeApp-OSS) 相同，按微信 8.0.81 改写，旧版和 [WeKit](https://github.com/Ujhhgtg/WeKit) 的微信功能大多已经重新实现。旧版指 1.0.7，它的代码不在这个仓库里；QQ 与抖音、与后端的对接和 NukeNative 不在这里。新版不读取旧版的配置。愿意帮忙测试的话，按[测试清单](docs/testing-phase1.md)来。

## 能做什么

| 分类 | 例如 |
| --- | --- |
| 聊天界面 | 消息时间与详情、自定义气泡、渲染 Markdown、滑动消息快捷操作、合并连续消息、进入与删除动画 |
| 消息 | 防撤回、一键撤回并编辑、批量撤回、消息复读、导出聊天记录、屏蔽指定消息、加密消息、发送卡片 |
| 媒体与表情 | 默认勾选原图、音频作为语音发送、语音面板与表情面板、自动语音转文字、图片数量不限 9 张 |
| 主页 | 会话分组标签、左滑菜单、批量管理会话、快捷按钮、底部导航栏、侧滑面板、类 QQ 标题栏 |
| 联系人与群 | 隐藏联系人、查找已删除你的好友、批量操作好友、自定义好友头像、自动通过好友申请、群成员变动提醒 |
| 朋友圈 | 去除广告、转发、防删除、自动点赞、上传高清原图 |
| 红包与支付 | 自动抢红包、自动抢礼物、自动收款、指纹支付 |
| 小程序、视频号与公众号 | 去除广告、跳过启动页、保存视频、网页菜单 |
| 通话 | 通话时不限制聊天、屏蔽通话铃声 |
| 自动化 | 自动回复、定时发送、AI 回复与总结、AI 助手、JavaScript 脚本 |
| 界面与其他 | 壁纸动态配色、自定义 DPI、虚拟定位、修改运动步数、清理缓存、平板模式 |

全部功能见[功能列表](docs/15-features.md)。它们默认都关闭。会以你的名义发送、点赞或收钱的功能，说明里写明了它会做什么；这类自动操作太多，微信可能限制账号。

此外还有：

- **诊断**：每个不可用的功能都说得出原因，可以导出不含个人信息的报告；连续启动失败时自动进入安全模式。
- **设备检测**：看看这台手机和微信进程有没有 root、注入、调试等痕迹，只显示，不上传。
- **MCP 服务**（默认关闭）：让电脑上的 AI 工具使用好友、群、会话、消息和朋友圈等能力，按令牌分权限；不能撤回的动作要逐项允许。
- **外观**：深浅主题、强调色、自定义背景图片，界面有简体中文、繁體中文和英文。

## 需要什么

- Android 8.1（API 27）及以上，`arm64-v8a` 设备。
- 微信。代码按 8.0.81（arm64，versionCode 3240）分析，其他版本没有核对过；找不到所需代码时，相关功能会锁定并说明原因。
- 下面两种环境之一。功能一样，区别只是模块怎么进入微信：

| 方式 | 要求 |
| --- | --- |
| Xposed | 支持经典 Xposed（API 82）或现代 libxposed（API 102）的框架，例如 LSPosed |
| Zygisk | Magisk、KernelSU 或 APatch，并开启 Zygisk |

两种都启用也没关系：同一个进程里只有最先到达的入口生效。

## 安装

### Xposed

1. 安装 APK，在框架里启用 Nuke，作用域选微信。
2. 强行停止微信，再重新打开。

打开 Nuke 这个应用可以看到模块有没有激活。它的桌面图标可以隐藏，之后从框架的模块页打开。

### Zygisk

1. 把同一个 APK 改名为 `.zip`，或在模块应用里导出「Zygisk安装包」。不需要另外安装 APK。
2. 在 root 管理器里从本地安装这个 zip。
3. 确认 Zygisk 已开启，并且微信**不在**排除列表（DenyList）里。
4. 重启手机。

## 使用

1. 打开微信的「我」→「设置」，点搜索栏下方「插件」分组里的「Nuke」。
2. 按分类找到想要的功能，打开开关。带选项的功能点进去设置。
3. 标着「重启微信后生效」的改动，在「诊断」页点「重启微信」即可；退出设置时也会询问。

第一次启动或微信更新之后，模块会在后台查找所需的代码，完成时弹窗说明结果。

## 出问题时

**微信设置里没有「插件」分组和「Nuke」**

- 先试备用入口：在模块应用里点「在微信中打开设置」，或者在电脑上执行：

  ```bash
  adb shell am force-stop com.tencent.mm
  adb shell am start -a android.intent.action.MAIN -c android.intent.category.LAUNCHER \
    -p com.tencent.mm --ez me.dartcv.nuke.open_settings true
  ```

  能打开的话，到「诊断」页看失败记录并导出诊断报告。
- Xposed：检查作用域里勾了微信，并且强行停止过微信。
- Zygisk：检查 Zygisk 是否开启、模块是否启用、微信是不是在排除列表里、有没有重启手机。启动记录在微信数据目录的 `cache/nuke-zygisk.txt`（需要 root），日志用 `adb logcat -d -s 'Nuke/Zygisk'` 看。

**某个功能显示已锁定**：点开它可以看到原因。微信更新后，功能依赖的内部代码可能变了，需要等模块跟进。

**微信反复闪退**：连续几次启动失败后模块会自动进入安全模式，只留配置界面。也可以在首页手动打开安全模式。

## 构建

需要 JDK 21、Node LTS、Python 3 与 Android SDK（在 `local.properties` 中写 `sdk.dir=…`），SDK 里要有 `ndk;29.0.14206865` 与 `cmake;4.1.2`，还需要 Rust 1.101.0 和它的 `aarch64-linux-android` 目标（cargo 不在 `PATH` 时写 `cargo.dir=…`）。第一次构建会从 GitHub 拉取三方源码。

```bash
./gradlew :app:assembleDebug      # 调试 APK
./gradlew check                   # 单元测试与全部检查
./gradlew :app:assembleRelease    # 发布 APK，需要签名配置
./gradlew :app:apkSizeReport      # 体积报告
```

发布版在运行时校验自己的签名，所以只有本项目的密钥能打出可用的发布包；其他人请用调试版，它不校验。发布签名写在 `local.properties` 的 `signing.storeFile`、`signing.storePassword`、`signing.keyAlias`、`signing.keyPassword`，或环境变量 `NUKE_SIGNING_STORE_FILE`、`NUKE_SIGNING_STORE_PASSWORD`、`NUKE_SIGNING_KEY_ALIAS`、`NUKE_SIGNING_KEY_PASSWORD`，四项要么全写，要么都不写。

代码怎么组织、怎么加功能，从[设计文档](docs/README.md)开始看，其中 [14 概念与写法](docs/14-concepts.md)最适合先读。

## 许可证

代码来自以 [MIT](LICENSE) 许可发布的 NukeApp-OSS，版权归 dartcv，见 [NOTICE](NOTICE)。功能清单参考了旧版 Nuke 与 WeKit，没有使用它们的代码。

模块的原生库静态链接了 LSPlant 和 DexBuilder（LGPL-3.0）。按 LGPL 的要求，你可以替换这两个库并重新链接：`python3 tools/build_native.py --export-relink <目录>` 会导出所需的目标文件和脚本。全部第三方组件的许可全文在模块的「关于 → 开源许可」里。

## 免责声明

使用“AI 服务”的功能会把你选的聊天文字发给你填写的服务商，没有填写就不发送任何东西。

本项目与微信、腾讯没有任何关联，也未获其认可。修改应用可能违反其服务条款，请只在自己的设备上、自担风险使用。

## 致谢

- 界面与设计：[QAuxiliary](https://github.com/cinit/QAuxiliary)（cinit）、[Phosphor Icons](https://github.com/phosphor-icons/core)。
- 注入与 Hook：[LSPlant](https://github.com/LSPosed/LSPlant) 和 [DexBuilder](https://github.com/LSPosed/DexBuilder)（LSPosed）、[Dobby](https://github.com/jmpews/Dobby)（jmpews）、[xDL](https://github.com/hexhacking/xDL)（hexhacking）、[Zygisk 示例模块](https://github.com/topjohnwu/zygisk-module-sample)的 API 头文件（topjohnwu）、Xposed API 与 libxposed。
- 查找：[DexKit](https://github.com/LuckyPray/DexKit)（LuckyPray）。
- 配置界面：[React](https://github.com/facebook/react)。
