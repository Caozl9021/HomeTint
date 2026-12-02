# HomeTint

[English](README.en.md) · 简体中文

仅在**主屏幕、主屏幕文件夹和底栏**显示莫奈（主题）图标；应用抽屉、搜索、最近任务和系统其他位置保持 ART+ 原图标。

适用于 ColorOS / OxygenOS 系统桌面（`com.android.launcher`），LSPosed 模块（libxposed API 102）。也支持基于 Launcher3 的桌面：Pixel Launcher（`com.google.android.apps.nexuslauncher`）和 AOSP Launcher3（`com.android.launcher3`），在这些桌面上提供莫奈图标（按 HomeTint 的规则、图标库和来源顺序）和彩色图标；莫奈图标在哪里显示由系统的主题图标开关决定，“仅主屏幕”和“系统界面也用彩色图标”只在 ColorOS 上可用。

## 功能

- **只改主屏幕**：底栏、桌面文件夹（包括文件夹预览）一起主题化，抽屉保持原样；打开/关闭应用的动画也使用主题图标。
- **默认来源顺序**：应用自带单色图层（含 roundIcon）→ 图标库 → 系统重绘 `monochrome.png` → 算法生成。主屏幕上不会出现原图标，除非你为某个应用选择「原图标」。
- **逐应用设置**：自动 / 应用自带 / 系统重绘 / 算法生成（四种方式）/ 图标库 / 图标包图标生成 / 图片生成 / 导入单色图标 / 借用其他应用的图层 / 借用其他包名的系统重绘 / 原图标，并可单独缩放（30%–150%）。
- **图标库**：导入含单色图标的 zip，按名称自动匹配（`<包名>/monochrome.png`、`<包名>/<Activity>_monochrome.png`、`<包名>.png`），未匹配的图标可手动选择。本项目不附带任何第三方图标。应用页可把应用自带、系统重绘、算法生成或当前图标加入「我的图标」库；借用其他应用或重绘时，被借用的图标会自动存入，来源消失后仍然可用。
- **彩色图标**：图标库里的彩色图标（像图标包），或在应用页单独选择（图标库、图标包、图片），用在应用抽屉、搜索、最近任务，以及主屏上没有莫奈图标的应用；可保持作者设计的样子或裁成系统形状。
- **系统界面也用彩色图标**（可选，需要 root）：写入 ColorOS 自带的图标文件（`/data/oplus/uxicons`），设置、分享菜单等系统界面也显示这些彩色图标，总是裁成系统图标形状。原有文件先备份，关闭开关即还原。需要开启系统的 ART+ 图标，使用第三方主题或图标包时不生效；系统主题自带图标的预装应用仍用系统的；其他应用重启后才显示。
- **莫奈图标位置**：仅主屏幕（默认），或跟随系统的主题图标开关。
- **制作与分享图标库**：从应用当前的图标新建图标库（可只含莫奈图标、只含彩色图标或两者都有，填写名称、作者、简介；已自定义的应用默认勾选），通过系统分享或导出为 zip；对方导入前先预览，按包名自动匹配。也可以把已安装的图标包转换为图标库（仅供个人使用）。自己制作图标库请看 [图标库制作指南](docs/CREATING_LIBRARIES.md)，完整规则见 [格式规范](docs/LIBRARY_FORMAT.md)。
- **导出为图标包**：把 HomeTint 当前的图标做成一个图标包应用，在手机上生成、安装，支持图标包的桌面（Lawnchair、Nova、Kvaesitso 等）不需要 root 也能使用；图标变化后自动更新。图标包有自己的 Material 3 Expressive 页面：图标预览、作者等信息、使用说明（创建时可选显示哪些，或只用一个小对话框），并能自己隐藏桌面图标。
- **社区图标库**：在应用内浏览、下载他人分享的图标库，用 GitHub 账号登录后一键上传自己的图标库；可添加多个社区服务器作为来源。服务器可以自建，见 [自建社区服务器](docs/SELF_HOSTING.md) 和 [社区说明](docs/COMMUNITY.md)。不需要时可以在设置中关闭。
- **即时生效**：设置通过 LSPosed 远程配置下发，桌面原地刷新图标，无需重启，设置应用本身不需要 root。
- **崩溃保护**：桌面连续崩溃时模块自动停用，在设置应用里一键重新启用。
- **设置界面**：Jetpack Compose Material 3 Expressive 官方组件，莫奈取色，取色模式可选系统 / Material 2021 / 2025 / 2026，支持配色风格、深浅色、隐藏桌面图标（从 LSPosed 打开）；平板和展开的折叠屏上分为两栏（系统分栏，沿铰链分开，可拖动分隔条调整宽度或收成一栏）；支持键盘、鼠标右键、拖放导入，旋转或调整窗口时保留状态；适配 TalkBack 等无障碍功能。
- **语言**：English（US / UK）、简体中文、繁體中文（台灣 / 香港）、日本語、한국어、Deutsch、Español、Français、Português (Brasil)、Русский、Türkçe、العربية、Tiếng Việt、Bahasa Indonesia。导出的图标包页面也是这些语言。
- **导出日志**：设置 › 高级，导出设备与桌面版本、LSPosed 状态、模块在桌面内的状态与日志、最近一次桌面崩溃和配置，便于反馈问题。
- **备份与恢复**：配置连同自定义图标导出为一个 zip。

## 安装

下载：[GitHub Releases](https://github.com/ShiomiMio/HomeTint/releases)，或 LSPosed 模块仓库（`moe.shiomi.hometint`）。

HomeTint 有两个版本，都叫 HomeTint，「关于」页写着是哪个版本，可以同时安装：

- **LSPosed 版**（`HomeTint-v*.apk`）：本身就是 LSPosed 模块，莫奈图标直接画在桌面上；也包括需要 root 的功能（系统界面的彩色图标、读取其他桌面逐个应用设置的图标）。没有加载模块时，其余功能照常可用，首页会提示换用免 root 版（可选「不再提示」，在 设置 › 常规 里可以再打开）。
- **免 root 版**（`HomeTint-v*-noroot.apk`）：不含模块和 root 代码，不需要 LSPosed。图标做成图标包，在支持图标包的桌面（Lawnchair、Nova、ColorOS 的主题编辑器等）里应用。

在两个版本之间迁移：装好另一个版本后，在「设置 › 备份 › 迁移设置到…」（LSPosed 版未加载模块时也可以在首页）迁移，设置和图标库会作为备份交给另一个版本恢复（可撤销）。图标包各自由制作它的版本管理。迁移完成后，接收的版本会在首页提示原版本仍在本机，可以卸载或保留；卸载后，原版本制作的图标包将无法再更新。

LSPosed 版的安装步骤（支持新版 Xposed API 102 的框架都可以，例如 LSPosed、Vector）：

1. 安装 LSPosed 或 Vector（API 102 或更新）。
2. 安装 `HomeTint-v*.apk`。
3. LSPosed → 模块 → 启用 HomeTint，作用域勾选正在使用的系统桌面（ColorOS 的「系统桌面」，或 Pixel Launcher / Launcher3）。
4. 系统图标风格保持 ART+，然后在 HomeTint 首页点「重启桌面」，或重启手机。

卸载：卸载应用后重启桌面或重启手机，图标随即恢复原样。开启过「系统界面也用彩色图标」的话，先关闭它（还原系统的图标文件）再卸载。

## 构建

需要 JDK 17+ 与 Android SDK（compileSdk 37.2，SDK 里的 `platforms/android-37.2`）。

```bash
./gradlew distApk
```

产物在 `dist/`：`HomeTint-v<版本>.apk`（LSPosed 版）和 `HomeTint-v<版本>-noroot.apk`（免 root 版），两者来自同一份代码（Gradle 的 `lsposed` 和 `noroot` 两个 flavor）。`./gradlew :format:test :server:test :app:testLsposedDebugUnitTest :app:testNorootDebugUnitTest` 运行单元测试；`./gradlew :server:serverJar` 构建社区服务器；没有 Android SDK 时加 `-Phometint.serverOnly=true`（见 [自建社区服务器](docs/SELF_HOSTING.md)）。

界面文字：每种语言一个文件，在 `tools/i18n/<语言>.json`（`en.json` 是原文，`NOTES.md` 写给译者，共用术语在 `tools/i18n/GLOSSARY.md`）；改完运行 `python tools/strings_gen.py`，它会检查缺失的条目、占位符和复数形式，再生成 `strings.xml`（包括图标包模板和社区服务器的页面文字），这些生成的文件不要直接改。

发布签名：在项目根目录放 `keystore.properties`（`storeFile`、`storePassword`、`keyAlias`、`keyPassword`），或设置环境变量 `HOMETINT_STORE_FILE`、`HOMETINT_STORE_PASSWORD`、`HOMETINT_KEY_ALIAS`、`HOMETINT_KEY_PASSWORD`。都没有时使用调试签名。

## 工作原理

- `hook/`：桌面进程内的钩子。ColorOS 桌面（`Hooks`）：为桌面缓存的图标附加单色图层和 ART+ 形状的底板，并且只在主屏幕、文件夹和底栏使用桌面自带的主题图标绘制。Launcher3 系桌面（`Launcher3Hooks`）：在桌面向图标提供者取图标时，给出 HomeTint 的单色图层或彩色图标，并把配置写进图标缓存的状态，配置一变图标就重建。
- `core/`：桌面和设置应用共用的来源解析与渲染，预览与实际效果一致。
- `app/`：设置应用。配置保存在应用内，通过 LSPosed 的远程偏好和远程文件发布给桌面。

## 许可

© 2026 汐見未央（ShiomiMio）。[GPL-3.0-or-later](LICENSE)。第三方组件见 [NOTICE](NOTICE)。

图标包模板（`iconpack/`，即每个生成的图标包里的页面和代码）单独使用 [Apache-2.0](iconpack/LICENSE)，见 [iconpack/NOTICE](iconpack/NOTICE)。用 HomeTint 生成的图标包可以按作者自己定的条款分享、发布和出售（见[发布图标包](docs/PUBLISHING_PACKS.md)），只需保留图标包里自带的许可声明（图标包页面 › 关于 › 开源许可）。图标包里的图标和文字来自作者本人；收录了来自其他图标库的图标时，以那些图标库的许可为准。
