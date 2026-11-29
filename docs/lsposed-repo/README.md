# HomeTint

Themed (Monet) icons on the home screen, home-screen folders and the dock of the ColorOS / OxygenOS system launcher
(`com.android.launcher`). The app drawer, search and recents keep their ART+ icons. Also works with Pixel Launcher and
AOSP Launcher3, where the system's themed-icon switch decides where Monet icons show.

- Source order for every app: its own monochrome layer → icon library → system redraw → generated.
- Per app: choose the source (own layer, redraw, generated, icon library, icon pack, image, another app's layer or
  redraw, original) and the glyph size.
- Colour icons from libraries or chosen per app, in the drawer, search and recents.
- Icon libraries from a zip of icons, matched to apps by file name; make one from your current icons and share it, or
  browse and share them in community libraries (can be switched off).
- Export your icons as an icon pack app for launchers that use icon packs.
- Icon preview of every app, Monet or colour, light or dark.
- Changes apply live; crash guard; backup and log export.
- Settings app in Material 3 Expressive with Monet colours; 16 languages; two panes on tablets and foldables.

Scope: System Launcher (`com.android.launcher`), or Pixel Launcher / Launcher3. Requires LSPosed with libxposed API 102.

Source code, changelog and issues: https://github.com/ShiomiMio/HomeTint

---

在 ColorOS / OxygenOS 系统桌面（`com.android.launcher`）的主屏幕、主屏幕文件夹和底栏显示莫奈主题图标，应用抽屉、搜索和最近任务保持
ART+ 图标。也支持 Pixel Launcher 和 AOSP Launcher3，在那里由系统的主题图标开关决定莫奈图标显示在哪里。

- 默认来源顺序：应用自带单色图层 → 图标库 → 系统重绘 → 算法生成。
- 可逐个应用选择来源（应用自带、系统重绘、算法生成、图标库、图标包、图片、借用其他应用或重绘、原图标）并调整大小。
- 彩色图标：来自图标库或逐个应用选择，用于应用抽屉、搜索和最近任务。
- 图标库：导入图标 zip，按文件名自动匹配应用；可以用当前图标制作图标库分享给别人，也可以在社区图标库浏览和分享（可关闭）。
- 把当前图标导出为图标包应用，供支持图标包的桌面使用。
- 图标预览：所有应用的莫奈或彩色图标，浅色或深色。
- 设置即时生效；崩溃保护；备份与日志导出。
- 设置应用采用 Material 3 Expressive 与莫奈取色；16 种语言；平板和折叠屏双栏显示。

作用域：系统桌面（`com.android.launcher`），或 Pixel Launcher / Launcher3。需要支持 libxposed API 102 的 LSPosed。

源代码、更新日志与问题反馈：https://github.com/ShiomiMio/HomeTint
