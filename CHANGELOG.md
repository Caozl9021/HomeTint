# Changelog

Versions below 1.0.0 are pre-releases; 1.0.0 is the first public release.

## 0.4.8 (unreleased)

- Package name `io.github.shiomimio.hometint`, following the LSPosed module repository's naming rule. It is a new
  app for Android: move the settings over with a backup.

## 0.4.7 (unreleased)

- Restarting the launcher (from the app, the root-manager action or after a module update) no longer deletes the
  launcher's icon cache, which made ColorOS rebuild every ART+ icon at once.
- Drawer previews show the launcher's real ART+ icon (read from its icon cache through the module) instead of the
  app's original icon.
- Log export (Settings › Advanced): device and launcher versions, LSPosed state, the module's state and recent log
  inside the launcher, the last launcher crash and exit reasons, the configuration and the app's own log.
- Icons can be added to the "Saved icons" library from an app's page (app's own, system redraw, generated or the
  current icon). Icons borrowed from another app or redraw are saved there automatically and used when the source
  is gone.
- Two panes from 600 dp (landscape phones, tablets, unfolded foldables; m3 allows two panes on medium windows for
  settings lists), split at a separating hinge; docked search results from 600 dp.
- Pages whose search bar scrolls away keep the status bar area covered; the size row shows the value above a
  full-width slider; empty-state lines are gone (sources and filters with nothing to offer are hidden instead).
- A borrowed icon's saved copy only stands in while the borrowing rule is in place.
- Accessibility: list headings, announced status changes, labelled sliders and loading indicators, radio-group
  semantics.
- Languages: English (US, UK), Japanese, Simplified Chinese, Traditional Chinese (Taiwan, Hong Kong).
- Settings UI follows the Material 3 Expressive specs more closely: tonal back button, switch handle icons, filled
  icons on every row, Expressive button/chip/menu variants, page and item colours from the list tokens.

## 0.4.2 (unreleased)

- The app now asks the launcher for the module's status and ART+ plate (through the launcher's settings provider)
  instead of the launcher reporting to the app, which ColorOS blocked (the launcher may not start the app).

## 0.4.1 (unreleased)

- Settings app rebuilt with Jetpack Compose Material 3 Expressive.
- Restart launcher from the app (through the module, root as fallback); previews use the launcher's real ART+
  plate once it reports it; dark colour roles a ROM leaves at their light value are repaired.
- The root-manager module only installs its bundled app when the installed one is missing or older (a boot no
  longer rolls back an app updated on its own).

## 0.4.0 (unreleased)

- New name: HomeTint (module id `hometint`).
- libxposed API 102 (modern LSPosed API) instead of the legacy Xposed API.
- Settings app built with Jetpack Compose Material 3 Expressive (MaterialExpressiveTheme, segmented lists, flexible
  and search app bars, connected button groups): per-app source and size, source order, global size and
  generation method, icon libraries (zip import with name matching), icon-pack and image based generation,
  monochrome image import, colour spec choice (system / 2021 / 2025 / 2026), palette style, theme, language,
  hideable launcher icon, backup and restore.
- Configuration is published through LSPosed remote preferences/files and applied live (no launcher restart).
- Crash guard can be re-armed from the app; the launcher reports a tripped guard or an incompatible launcher.
- Default configuration is the plain source order with no per-app rules.
