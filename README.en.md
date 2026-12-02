# HomeTint

English · [简体中文](README.md)

Themed (Monet) icons on the **home screen, home-screen folders and the dock only**. The app drawer, search, recents
and the rest of the system keep the ART+ icons.

For the ColorOS / OxygenOS system launcher (`com.android.launcher`). LSPosed module (libxposed API 102). Also works
with Launcher3-based launchers: Pixel Launcher (`com.google.android.apps.nexuslauncher`) and AOSP Launcher3
(`com.android.launcher3`), with Monet icons (HomeTint's rules, libraries and source order) and colour icons; there the
system's themed-icon switch decides where Monet icons show, and "home screen only" and colour icons in system screens
are ColorOS only.

## Features

- **Home screen only**: dock and desktop folders (including folder previews) are themed, the drawer is not; app
  open/close animations use the themed icon too.
- **Default source order**: the app's own monochrome layer (roundIcon included) → icon library → system redraw
  `monochrome.png` → generated. No original icon appears on the home screen unless you pick "Original" for an app.
- **Per app**: automatic / app's own / system redraw / generated (four methods) / icon library / generated from an
  icon-pack icon / generated from an image / monochrome image / another app's layer / another package's redraw /
  original, each with its own size (30–150 %).
- **Icon libraries**: import a zip of monochrome icons; matched by name (`<package>/monochrome.png`,
  `<package>/<Activity>_monochrome.png`, `<package>.png`), the rest can be picked by hand. No third-party icons are
  bundled. An app's page can add its own, redraw, generated or current icon to the "Saved icons" library; icons
  borrowed from another app or redraw are saved there automatically and keep working if the source goes away.
- **Colour icons**: colour icons from libraries (like an icon pack) or chosen per app (from a library, an icon pack or
  an image), in the drawer, search, recents and on the home screen where an app has no Monet icon; drawn as made or
  cut to the system shape.
- **Colour icons in system screens** (optional, needs root): written as ColorOS' own icon files
  (`/data/oplus/uxicons`), so Settings, the share sheet and other system screens show them too, always cut to the
  system icon shape. Files that were there are backed up and come back when the switch is turned off. Needs ART+
  icons on; not used with a third-party theme or icon pack; preinstalled apps whose system theme has an icon keep it;
  other apps show them after they restart.
- **Make and share libraries**: build a library from your apps' current icons (customized apps picked already) or
  convert an installed icon pack (for personal use), and share it or export it as a zip; on the other device it
  matches apps by package name. To make one by hand, see [Creating icon libraries](docs/CREATING_LIBRARIES.en.md).
- **Export as an icon pack**: HomeTint's current icons as an icon pack app, made and installed on the phone, for
  launchers that use icon packs (Lawnchair, Nova, Kvaesitso and others) without root; it updates itself when the icons
  change. The pack has its own Material 3 Expressive page with an icon preview, author and other details, and how to use
  it (what it shows is chosen when it is made, or just a small dialog), and hides its own launcher icon.
- **Community libraries**: browse and download libraries others share, and upload your own in one tap after signing
  in with GitHub; add several community servers as sources. Anyone can run a server; see
  [the community notes](docs/COMMUNITY.md) (Chinese). They can be switched off in Settings.
- **Live**: settings reach the launcher through LSPosed remote preferences and the icons refresh in place, without a
  restart; the settings app needs no root.
- **Crash guard**: the module turns itself off if the launcher keeps crashing; one tap in the app turns it back on.
- **Settings UI**: official Jetpack Compose Material 3 Expressive components, Monet colours with a choice of system / Material 2021 /
  2025 / 2026 colour specs, palette styles, light/dark, hideable launcher icon (open it from
  LSPosed); two panes on tablets and unfolded foldables (system activity embedding, split at a hinge, the divider
  drags to resize or to one pane); keyboard,
  right-click and drag-and-drop import; state kept across rotation and resizing; TalkBack and other accessibility
  services supported.
- **Languages**: English (US / UK), 简体中文, 繁體中文 (Taiwan / Hong Kong), 日本語, 한국어, Deutsch, Español, Français, Português (Brasil), Русский, Türkçe, العربية, Tiếng Việt, Bahasa Indonesia. Exported icon packs' pages too.
- **Log export**: Settings › Advanced writes device and launcher versions, LSPosed state, the module's state and log
  inside the launcher, the last launcher crash and the configuration to a text file for bug reports.
- **Backup**: configuration and custom icons in one zip.

## Install

Download: [GitHub Releases](https://github.com/ShiomiMio/HomeTint/releases), or the LSPosed module repository
(`moe.shiomi.hometint`).

HomeTint comes in two editions, both called HomeTint (About says which); both can be installed at once:

- **LSPosed edition** (`HomeTint-v*.apk`): the LSPosed module itself, drawing Monet icons right in the launcher, with
  the features that need root (colour icons in system screens, reading other launchers' per-app icons). Without the
  module loaded the rest works as usual, and the start page suggests the no-root edition ("Don't show again"; it can
  be turned back on in Settings › General).
- **No-root edition** (`HomeTint-v*-noroot.apk`): no module and no root code, no LSPosed needed. Your icons become an
  icon pack, applied in launchers that take icon packs (Lawnchair, Nova, ColorOS' theme editor and others).

Moving between the editions: install the other one, then use Settings › Backup › Move settings to … (or, while the
LSPosed edition has no framework loading it, its start page); settings and icon libraries go over as a backup the other
edition restores (with Undo). Icon packs stay with the edition that made them. Afterwards the edition that received the
settings offers, on its start page, to uninstall the one they came from or keep it; once it's uninstalled, the packs it
made can't be updated.

The LSPosed edition works with any framework that has the modern Xposed API 102, such as LSPosed or Vector:

1. Install LSPosed or Vector (API 102 or newer).
2. Install `HomeTint-v*.apk`.
3. LSPosed → Modules → enable HomeTint with the launcher you use in scope (ColorOS' System Launcher, or Pixel
   Launcher / Launcher3).
4. Keep the system icon style on ART+, then tap "Restart launcher" on HomeTint's start page, or reboot.

Uninstall: uninstall the app, then restart the launcher or reboot; the icons go back to how they were. If "Colour
icons in system screens" was on, turn it off first (it puts the system's icon files back).

## Build

JDK 17+ and the Android SDK (compileSdk 37.2: `platforms/android-37.2`).

```bash
./gradlew distApk
```

The APKs go to `dist/`: `HomeTint-v<version>.apk` (LSPosed edition) and `HomeTint-v<version>-noroot.apk` (no-root
edition), both from the same code (Gradle flavours `lsposed` and `noroot`).
`./gradlew :format:test :server:test :app:testLsposedDebugUnitTest :app:testNorootDebugUnitTest` runs the unit tests; `./gradlew :server:serverJar` builds
the community server; add `-Phometint.serverOnly=true` where there is no Android SDK (see
[hosting a community server](docs/SELF_HOSTING.md), Chinese, and [the community notes](docs/COMMUNITY.md)).

UI text: one file per language in `tools/i18n/<language>.json` (`en.json` is the source, `NOTES.md` is for translators, shared
terms are in `tools/i18n/GLOSSARY.md`). Edit them and run `python tools/strings_gen.py`: it checks for missing
entries, placeholders and plural forms, then writes the `strings.xml` files (also the icon pack template's and the
community server's page text). Don't edit generated files.

Release signing: `keystore.properties` in the project root (`storeFile`, `storePassword`, `keyAlias`, `keyPassword`)
or the environment variables `HOMETINT_STORE_FILE`, `HOMETINT_STORE_PASSWORD`, `HOMETINT_KEY_ALIAS`,
`HOMETINT_KEY_PASSWORD`. Without either, the debug key is used.

## How it works

- `hook/`: hooks in the launcher process. They attach a monochrome layer and an ART+-shaped plate to the icons the
  launcher caches, and let the launcher draw its own themed icon only on the home screen, in folders and the dock.
- `core/`: source resolution and rendering shared by the launcher and the settings app, so previews match.
- `app/`: the settings app. The configuration lives in the app and is published to the launcher through LSPosed
  remote preferences and remote files.

## Licence

© 2026 汐見未央 (ShiomiMio). [GPL-3.0-or-later](LICENSE). Third-party components: [NOTICE](NOTICE).

The icon pack template (`iconpack/`: the page and code inside every pack HomeTint makes) is licensed separately under
[Apache-2.0](iconpack/LICENSE), see [iconpack/NOTICE](iconpack/NOTICE). Icon packs made with HomeTint may be shared,
published and sold under the terms their authors choose (see [Publishing icon packs](docs/PUBLISHING_PACKS.en.md)), keeping the notice every pack carries (the pack's page ›
About › Open-source licenses). A pack's icons and texts are its author's; icons taken from other icon libraries
keep those libraries' licences.
