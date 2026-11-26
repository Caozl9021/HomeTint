# HomeTint

Themed (Monet) icons on the home screen, home-screen folders and the dock of the ColorOS / OxygenOS system launcher
(`com.android.launcher`). The app drawer, search and recents keep their ART+ icons.

- Source order for every app: its own monochrome layer → icon library → system redraw → generated.
- Per app: choose the source (own layer, redraw, generated, icon library, icon pack, image, another app's layer or
  redraw, original) and the glyph size.
- Icon libraries from a zip of monochrome icons, matched to apps by file name; make one from your current icons and share it.
- Changes apply live; crash guard; backup and log export.
- Settings app in Material 3 Expressive with Monet colours; English, 日本語, 简体中文, 繁體中文.

Scope: System Launcher (`com.android.launcher`). Requires LSPosed with libxposed API 102.

Source code, changelog and issues: https://github.com/ShiomiMio/HomeTint

---

在 ColorOS / OxygenOS 系统桌面（`com.android.launcher`）的主屏幕、主屏幕文件夹和底栏显示莫奈主题图标，应用抽屉、搜索和最近任务保持
ART+ 图标。

- 默认来源顺序：应用自带单色图层 → 图标库 → 系统重绘 → 算法生成。
- 可逐个应用选择来源（应用自带、系统重绘、算法生成、图标库、图标包、图片、借用其他应用或重绘、原图标）并调整大小。
- 图标库：导入单色图标 zip，按文件名自动匹配应用；也可以用当前图标制作图标库，分享给别人。
- 设置即时生效；崩溃保护；备份与日志导出。
- 设置应用采用 Material 3 Expressive 与莫奈取色。

作用域：系统桌面（`com.android.launcher`）。需要支持 libxposed API 102 的 LSPosed。

源代码、更新日志与问题反馈：https://github.com/ShiomiMio/HomeTint
