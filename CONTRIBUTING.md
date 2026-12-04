# Contributing / 贡献指南

## English

- **Discuss first.** For anything beyond a small fix, open an issue (or comment on an existing one) before writing code.
- **Building and tests.** See [README › Building](README.md#building). All unit tests must pass:
  `./gradlew :format:test :server:test :libtools:test :app:testLsposedDebugUnitTest :app:testNorootDebugUnitTest`.
- **Interface.** Use the official Material 3 Expressive components as they ship (Compose Material 3), with their
  default styles. Do not add custom colours, shapes or spacing to them, and do not copy the look of other apps.
- **Text.** Change interface text only in `tools/i18n/<language>.json` (`en.json` is the source), then run
  `python tools/strings_gen.py`. Never edit the generated `strings.xml` files. Follow `tools/i18n/NOTES.md` and
  `tools/i18n/GLOSSARY.md`.
- **Pull requests.** One change per pull request. State how it was tested: device or emulator, Android version and
  launcher.
- **Licence.** HomeTint is GPL-3.0-or-later; the icon pack template (`iconpack/`) is Apache-2.0. Contributions are
  accepted under the licence of the files they change. New files carry the same SPDX header as the files next to them.

## 中文

- **先讨论。** 除小修复外，请先开 issue（或在已有 issue 下留言）再动手。
- **构建与测试。** 见 [README › Building](README.md#building)。所有单元测试必须通过：
  `./gradlew :format:test :server:test :libtools:test :app:testLsposedDebugUnitTest :app:testNorootDebugUnitTest`。
- **界面。** 使用官方 Material 3 Expressive 组件（Compose Material 3）及其默认样式，不要为其添加自定义颜色、形状或间距，也不要模仿其他应用的外观。
- **文字。** 界面文字只在 `tools/i18n/<语言>.json` 中修改（以 `en.json` 为准），然后运行 `python tools/strings_gen.py`。不要直接修改生成的 `strings.xml`。请遵循 `tools/i18n/NOTES.md` 和 `tools/i18n/GLOSSARY.md`。
- **Pull Request。** 每个 PR 只做一项改动，并说明测试方式：设备或模拟器、Android 版本和桌面。
- **许可。** HomeTint 采用 GPL-3.0-or-later，图标包模板（`iconpack/`）采用 Apache-2.0。贡献按所修改文件的许可证接受。新文件须带有与同目录文件相同的 SPDX 头。
