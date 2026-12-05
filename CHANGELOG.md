# Changelog

Versions below 1.0.0 are pre-releases; 1.0.0 is the first public release.

## 1.0.0 (2026-12-05)

0.5.0 and 0.6.0 were not released: their changes are part of 1.0.0.

- Ratings and reviews (online build): someone who downloaded a community library while signed in can rate it,
  Recommended or Not recommended, with an optional review of up to 500 characters and 10 lines, under their name or
  anonymously (named to administrators only); editing and deleting with Undo. Each library has a Ratings and reviews
  page (from its preview, right under the summary, and from the row's menu): the figures, your own review and the
  others, filtered by All / Recommended / Not recommended. The library's author can answer each review once, and the
  reviewer sees the answer as new. Reviews and answers can be reported.
- A library's ratings in Steam's nine review-summary words (Overwhelmingly Positive … Mixed … Overwhelmingly Negative;
  none under 5 ratings) as a coloured label: in the community list, on the ratings page and on the preview. The
  community list also sorts by Best rated. After 3 days of use the start page asks to rate a community library in use
  (at most once a week).
- Community › You: reviews of my libraries and my reviews, each with how many are new (only the author sees which
  reviews are new, only the writer which answers are; nobody else sees what anyone read), and my figures (daily
  downloads, likes, followers, ratings). The site owner invites administrators, who accept or decline and can give it
  up; names carry Site owner / Administrator labels. The administrators page asks an administrator whose sign-in is
  older than 24 hours to sign in again. Signing in from another page goes back there afterwards.
- Payment codes named just after their service (支付宝, Alipay, 微信支付 …) show as Alipay or WeChat Pay in the app's language.
  An author's page shows its four figures as numbers over their labels; lists of like things read as one phrase in the
  language's own list form, and facts of different kinds go one per line.
- Community server: reviews only from signed-in downloaders, hidden after reports, removable by administrators as a
  decision that can be appealed and counted in an account's risk; ?filter=up|down; one answer per review from the
  library's author; a deleted review stays as a copy for administrators for 30 days; /me/stats; owner and administrator
  titles and invitations. The policies describe all of it (POLICIES_VERSION 2026-12-04.3 asks signed-in users again).
- Updates from GitHub: Settings › Updates checks the repository's releases (Check for updates; Check automatically, on
  by default: when HomeTint opens, at most once a day; Update channel: Stable, or Test for the newest version, test
  versions included). A newer version shows on the start page. Its page lists what changed since the installed version,
  from the changelogs on shiomi.moe in the app's language (else English), and Update downloads this edition's APK from
  the release and hands it to the system installer, only when it is the same app, a higher version and signed with the
  same key. A build for a store sets hometint.selfUpdate=false. CHANGELOG.zh-Hans.md is the changelog in Simplified
  Chinese.
- Two editions from the same code, both named HomeTint (About says which): the LSPosed edition (the module, as
  before, package moe.shiomi.hometint) and a no-root edition (moe.shiomi.hometint.noroot) without the module, its
  launcher-side features or any root code, for phones without LSPosed: icons go to the launcher as icon packs.
  distApk writes HomeTint-v<version>.apk and HomeTint-v<version>-noroot.apk.
- The LSPosed edition without the module loaded: options that only work through it (where Monet icons show, hiding the
  launcher icon, restarting and refreshing the launcher) are hidden; the start page names no framework (LSPosed,
  Vector or another one with API 102), suggests the no-root edition and moves settings over to it (a backup, restored
  there with Undo; only apps signed with HomeTint's key may hand settings over). "Don't show again", undone in
  Settings › General.
- A HomeTint backup opened or shared from another app offers to restore it. Restoring shows its progress (a wavy
  progress bar); the start page waits for the framework with M3E's loading indicator.
- Icon packs open the HomeTint that made them.
- Icon packs for sharing and selling: the pack template (iconpack/) is now Apache-2.0 (HomeTint stays GPL), and every
  pack carries the template's notice and licence (its page › About › Open-source licenses). Packs can offer ways to
  support their author (payment codes, addresses on a chain, sponsor pages) and take icon requests by e-mail.
- A new pack can have its own package name (lower-case, not reserved by the system, Google, phone makers or HomeTint,
  not an app on the phone) and any pack a version name; packs are recognised by the template's page, not by name.
  Icon packs › a pack › "Share installer" shares its APK (checked by PackGuard again), after naming applied libraries
  whose licence is missing or forbids commercial use or changes (a reminder; the author decides).
- Icon packs › a pack › "Save installer" makes the pack from the icons as they are now and saves its APK where the user
  picks, without installing it (same licence reminder). It takes the next version number, so the next version made
  here updates it. The message after exporting an Android project no longer disappears at once.
- Icon packs › a pack › Verify: PackGuard on the installed APK says whether it is unchanged (HomeTint's template and
  data only, no permissions), has another HomeTint version's template (or was changed), or holds what no HomeTint pack
  has (named).
- Packs credit the icon libraries their icons come from (pack page › Icon sources: name, author, licence, page),
  as CC BY / BY-SA ask of whoever shares their icons.
- Packs that update by themselves follow apps installed or removed while HomeTint is closed (a periodic job that
  first asks the system whether any app changed). Updates without asking are spaced 31 seconds apart (Android's
  silent-update throttle made a quick second one wait for the user), and install sessions left by an earlier run are
  given up at start.
- Icon preview is App icons' grid view now (the button beside the search bar switches list and grid, and the choice
  is kept); the separate page and its start page row are gone.
- Signing keys for packs (Icon packs › Signing key): HomeTint can generate the author's key (EC P-256, self-signed,
  valid 30 years) or import one from a .p12 file (EC 256+ or RSA 2048+, valid, really the certificate's key), and
  export it to a .p12 with a password to keep updating shared packs from another phone; kept encrypted with a key of
  the Android Keystore; removing or replacing it can be undone. New packs are signed with it; each pack remembers its
  signer and is only made again with that key (packs from before keep this phone's key).
- PackGuard checks every pack before it is installed: the template's code unchanged, only HomeTint's own data, no
  permission or component beyond the template's pages; anything else is refused.
- Icon packs › a pack › Export Android project: the pack as an Android Studio / Gradle project, to build an app bundle
  for Google Play (or an APK) and sign it with the author's key (signing.properties or Android Studio). It holds the
  template's sources (Apache-2.0) and the pack's own files written as source from the same build as its APK (icons,
  icon maps, texts in its languages, manifest); the build scripts take only its checked package name and version.
  Built from an exported project, a pack's resources and icon maps equal HomeTint's (checked with aapt2).
  The project's manifest removes what the libraries' manifests would add (androidx.core's permission, androidx.startup's
  provider, profileinstaller's receiver), its build keeps the languages the pack's own name and description are in, app
  names that aapt2 would read as references or typed values ("2048", "#abc", " @x") stay text, and an export carries on
  when the page is made again (turning the phone).
- A pack's page says how many apps it has icons for, and how it covers the apps on the phone it is on ("Apps on this
  device: 25 have an icon · 5 don't"); a tap there opens the list of apps without an icon and goes to it. HomeTint's
  pack list says how many apps on this phone a pack had no icon for when it was made.
- A pack's page lists the icons of the apps on the phone first, then, under "Apps not on this device", the rest.
- Packs the other edition of HomeTint made on this phone say so in the pack list ("Managed by HomeTint's LSPosed
  edition"), and packs made with HomeTint are no longer offered as icon sources to move over.
- Settings move both ways: Settings › Backup › Move settings to the LSPosed / no-root edition, whenever the other
  edition is installed. The edition that received them then offers, on its start page, to uninstall the one they came
  from (saying how many of its icon packs would no longer be updated) or keep it.
- Icon libraries leave the phone as small as they can be (export, share, community upload): every picture is encoded
  again losslessly by PngCompress (:format) in the smallest PNG form that holds it (palette, grey, grey with alpha, RGB
  or RGBA; the best filter and zlib level; no metadata), on several threads and cached; pictures are stored in the zip
  as they are, the info file compact at zlib's best level. On HomeTint's icons pictures are 30 % smaller (a library of
  14,379 icons: 42.7 MB of pictures down to 29.9 MB); a second export of the same library takes seconds.
  An app whose icons are all the same as another app's is written as an alias of it (the format's existing
  "aliases") instead of a second copy; readers take up to 20,000 aliases and an info file of 1 MB (were 2,000 and
  64 KB), and the community server counts aliased icons. LIBRARY_FORMAT.md also says PNGs may be of any standard
  colour type.
  Icon packs too: their pictures go through the same compression (cached by content, on every core), and the same
  bytes are one file in the APK, icons with the same glyph one resource (on the emulator, a pack of 29 apps: pictures
  188 KB in 62 files before, 104 KB in 56 now).
- Faster restores: images are decoded again on several threads, and those already here are kept (on the emulator,
  10,248 images: 46 s before, 32 s now from an empty phone, 0.2 s when they are all here). Settings moving over from
  the other edition keep HomeTint's own files as they are once their content hash and PNG header check out (16 s);
  backups from anywhere else are still decoded in full.
  A picture that can't be saved (a full disk) stops the restore before anything is replaced, as before.
- No-root edition: "Get started" on the start page shows the next step to icons on the home screen, one at a time:
  install a launcher that uses icon packs (when there is none), make an icon pack, then open that launcher's settings
  (ColorOS: the theme editor) to choose it; then, when that launcher isn't the default one, a last step opens the
  system's choice of home app (the pack shows only there). "Create" opens the editor over the icon packs page, which
  starts the system's install confirmation when the pack is made.
- Store listing texts for the no-root edition (fastlane/metadata/android: English, Simplified and Traditional
  Chinese) and tools/store_shots.sh for its screenshots; RELEASING.md notes Google Play's install-permission policy.

- One build again: the online and offline builds are merged (both requested permissions since icon pack export, so
  the offline one no longer spared a hidden launcher icon its stand-in). The community libraries can be switched
  off in Settings › General: no community entries and no connection to community servers then (a community page
  still open, or brought back from Recents, closes). distApk writes dist/HomeTint-v<version>.apk.
- About: the app's icon, name and version at the top, then the author on a card (name in emphasized type, a
  two-layer avatar that morphs when pressed, GitHub and, once there are any, ways to support the author in a
  bottom sheet). The avatar is loaded from the author's GitHub profile (not part of the APK; at most once a week);
  until then, or without network, their initial.
- The back button is a round filled icon button in neutral colours.
- Tablets and unfolded foldables: two panes also when HomeTint is opened from its launcher icon (the icon starts it
  through an alias the pane rules didn't name, so only one pane showed).
- Icon preview: only the rows on screen are drawn; filters All / No Monet icon (No color icon) / Custom; "Generate
  for these apps" gives every app without a Monet icon a generated one at once (Undo); apps without one show the
  launcher's icon in the system shape, as on the home screen.
- Icon packs: name and description in other languages (21 to choose from), which launchers and the pack's page show
  in the phone's language.
- Choice rows: the overflow button has a tooltip.
- Tools: hook_precheck.py checks the hook targets (hook_targets.json) against a launcher APK before a restart;
  ui_langs.sh shoots every page in every language and lists page titles cut short; design_sync.py compares the UI
  pieces shared with NavTint.

- Start page: when HomeTint itself fails in the launcher (anything but a launcher lacking what the hooks need), the
  card says it is HomeTint's problem, not the launcher's, shows the error and offers Export logs; a launcher
  version that lacks a hook target still says it isn't supported.
- The module logs whether icon states are kept per app ("icon cache state: …"), and docs/DEVICE_CHECKS.md lists
  what to check on a ColorOS phone, mostly from the LSPosed log.
- Official wording from the apps the text names: Pixel's Wallpaper & style (its name, Icons, Minimal, the themed
  icons switch) and ColorOS' launcher label in LSPosed's scope list (es, pt-BR, ru, tr, vi, id differed).
- About › Report a translation problem: an e-mail to the author with the language and version.
- tools/glossary_check.py: words the glossary says to avoid (its new "Words not to use" table), in HomeTint's text
  and, with --res, NavTint's.
- Icon packs on ColorOS: its launcher does use icon packs (in the theme editor, Home screen › Icons; owner-tested),
  so Icon packs no longer says the current launcher doesn't (only the Pixel and AOSP launchers, which don't), and a
  pack's page lists the system launcher under "Use in a launcher", opening the theme editor. Packs that update by
  themselves are made again after a HomeTint update, so they get the new page template (languages, fixes).
- Empty states: one centred block, the message in title medium with an optional supporting line in body medium
  under it; alone on a page (Icon libraries, Icon packs with nothing in them) it sits in the middle of the list, and
  Icon packs puts "the current launcher doesn't use icon packs" under it instead of a separate start-aligned
  paragraph above (that one stays above the list once there are packs).
- Empty states: the shape turns slowly (one turn in 20 s) while the symbol stays upright (m3 Shape: "apply motion and
  shape differently on each layer"; rotation is spatial motion); it is there and turning from the first frame and
  still with animations off.
- Home screen preview became Icon preview: every app's icon as HomeTint draws it, Monet icons (in light or dark, as
  the launcher colours them in each mode, on a card of that mode's colours) or colour icons (from the applied
  libraries and those set app by app, cut to the system shape when asked, else the app's own), switched with two
  choice rows. Tapping an icon opens the app's page to change it; the preview follows on coming back. No wallpaper
  behind the icons any more (the WallpaperColors gradient wasn't recognisable as anything).
- Fixed: on ColorOS 17 the module didn't start at all ("Cannot hook abstract methods": the per-app icon state getter
  is abstract in BaseIconCache there; IconCache has the body). The getter is now hooked in IconCache, abstract methods
  are never hooked, and an optional hook that fails is left out with a line in the log instead of stopping every
  hook. Tested on the phone: hooks installed, launcher started, themed bitmaps active, nothing skipped.
- Empty pages show an Expressive shape (EmptyState): the page's symbol in a Material shape that morphs from a circle
  into a nine-sided cookie when it comes into view (m3 Shape: abstract shapes on decorative UI; shape morph on the
  expressive spatial spring), then stays still, so it never reads as loading. Error pages use the error container
  colours. Icon libraries and Icon packs with nothing in them say so now ("No icon libraries yet", "No icon packs
  yet"; before, only the add button showed); the community page's empty catalog, missing source and failed
  connection, a converted pack that was uninstalled, a library with no apps to make icons for and an import that
  failed use it too. Searches and filters that find nothing keep the small search-off line. The morph starts once the
  window has animated in (an activity can't draw before onEnterAnimationComplete), or at once with animations off.
- Ten more languages: 한국어, Deutsch, Español, Français, Português (Brasil), Русский, Türkçe, العربية (right to left),
  Tiếng Việt and Bahasa Indonesia, in the app, the exported icon packs' pages, Settings › Language and the system's
  per-app language list. Text now lives in one file per language (tools/i18n/*.json, notes for translators in
  NOTES.md); tools/strings_gen.py refuses a language with a missing entry, placeholders unlike English's or plural
  forms Android doesn't use for it, and also writes locales_config.xml and the community server's page text. A unit
  test keeps the language lists (string folders, locales_config, Settings, localeFilters) the same. The LSPosed switch
  quoted in Hide launcher icon uses the LSPosed manager's own translation in each language. Korean breaks lines
  between words, not inside them (phrase-based line breaking, Android 13+), in the app and on the icon pack page.
  Checked on the emulator in German, Arabic (mirrored layout), Russian and Korean.
- Words shared with NavTint in every language: tools/i18n/GLOSSARY.md (tone per language and about 40 terms).
- Copy review of the existing languages: one word per thing (account 账号 / 帳號 / 帳戶, licence 许可协议 / 授權條款,
  shape 形状, "device" not "phone", ランチャー and ログイン in Japanese, LSPosed's own word for scope: 範圍 in zh-TW/HK,
  適用範囲 in Japanese); the three "starts with https://" messages say it the same way; "Bookmark" instead of "Keep"
  for the community's private list; "Icons set for individual apps"; "Icon range"; "Where Monet icons show"; Chinese
  snackbars end without 。 and quotes are “” in zh-CN; translations that said more or other than English fixed
  (单色图片, 安装为新图标库, the empty list when making a library).
- Community server pages (sign-in, privacy) answer in the browser's language (Accept-Language, any of the app's 16);
  the privacy policy shows the browser's language first (it is written in English and Chinese).
- Community page: a search bar (as on App icons) finds libraries by name and description in every language, author,
  uploader and licence; libraries whose name holds the words come first. It searches the catalog already on the
  device, so what is typed never reaches the server, and compares plain text only (`:format` Search: never a regular
  expression or a query; NFKC, case and invisible characters folded; at most 100 characters and 8 words). Tested
  with patterns, SQL and markup as queries.
- Community server: a malformed %-escape in a query or form is a 400, not a server error; the error log writes the
  path as sent with control characters replaced (no forged lines); the development sign-in goes back only to the
  server's own callback.
- Community page (online build): a library's menu likes it (a heart; not one's own) and keeps it (a bookmark), and
  offers Support the author where its uploader set a tip link; its line says how many likes it has, after the
  uploader. Filter chips under the catalog's header sort it by newest, most liked or name, and show the kept ones alone
  (they wrap to a second line rather than being cut off). Signed in, an account group sets the tip link (shown in the
  row), exports one's data (a JSON file), signs out (the row says who is signed in) and deletes the account at once
  with Undo (while the deletion is pending, a row says when, with Undo). The privacy policy is a row of its own.
  Before the first sign-in at a source, a dialog says what the server keeps and where, links its privacy policy in the
  text and asks to agree (PIPL's separate consent to a transfer abroad). Tested on the emulator against a local
  server: consent, sign-in, like, keep, sorting, the kept filter, tip link (an http link refused), export, deletion
  with Undo, signed-out like asking to sign in.
- Community server: likes (one per user, never one's own; only the count is public, kept by GitHub user number),
  favourites (private), a tip link per account (https only, shown with that user's libraries; HomeTint handles no
  money), and the catalog carries each library's likes and tip link. A new version of a library keeps its likes.
- Privacy: docs/PRIVACY.zh-Hans.md and PRIVACY.md, one policy, served by every community server at /privacy with its
  own operator and contact (config keys `operator`, `contact`). The catalog links it. Account deletion (DELETE
  /api/v1/me): the user's libraries leave the catalog and their other sessions end at once, everything is deleted after
  `deleteAfterDays` (14) days, which the user can take back (restore, or by signing in again); their reports stay
  without their name. Data export (GET /api/v1/me/export): everything kept about the user as JSON, no secrets.
  docs/COMMUNITY.md has the deployment checklist (no access logs, backups at most 30 days, storage location).
- App icons: a filter left with no apps (after changing them) says "No matching apps" instead of showing an empty
  page; so does picking an app to borrow from when none has a monochrome layer of its own.
- Home screen preview: screen readers stop once per app and read its name once (the icon and its label each read the
  name before).
- App page › Add to icon library: when only one kind of icon can be saved (often just the generated one), the row
  says which and saves it at once, instead of asking in a dialog with that single choice.
- Icon libraries › Browse: the search bar names the library being browsed, instead of "Icon library".
- Icon libraries › Browse: the menu on an icon is the Expressive menu the library rows use (rounded group, an icon
  per item), not the older square one.
- Source order › Reset and Settings › Reset to defaults show only while there is something to reset.
- Text settings edited in a dialog (licence, website): the keyboard's Done saves, as in the rename dialog; it did
  nothing.
- An empty name (new library, icon pack, renaming a library) says "Enter a name" under the field; the field only
  turned red, while the create button went away.
- App icons, choosing several apps: unticking the last one ends choosing (there was a "0 selected" bar with a
  greyed-out button); Select all shows only while it would change the choice; the change button names itself on long
  press, like the other icon buttons.
- Choice rows whose last choices fold into a ⋮ menu (Generation, Color spec): the ⋮ button is as tall as the choices
  beside it, at every font size; it was as tall as their 48 dp touch targets.
- Start page: the status card's button (Restart launcher, Request, Turn back on…) sits under its text instead of
  beside it, so the text keeps the card's width; at larger font sizes it broke into a word or two per line.
- tools/ui_regress.sh: screenshot regression for the settings app on a userdebug emulator (every page, light and
  dark; `baseline`, then `check` lists the pages that look different, the status bar left out).
- Package name `moe.shiomi.hometint` (the author's domain, shiomi.moe), and `moe.shiomi.hometint.iconpack.*` for
  exported icon packs. It is a new app for Android: settings move over with a backup (or, with root, by copying the
  app's data). Icon packs made by earlier builds keep working; HomeTint lists and updates only packs it made under the
  new name. The LSPosed module repository asks for a TXT record on shiomi.moe (RELEASING.md).
- Icon libraries, format 2 (docs/LIBRARY_FORMAT.md): a library can hold Monet icons and colour icons (like an icon
  pack's), with a name, author, description and version. Importing shows a preview first (info, the apps it covers
  here, every icon); installed libraries start switched off, and turning one on asks how its colour icons are drawn
  (as made, or cut to the system shape) and whether apps set one by one keep their settings. New libraries can hold
  Monet icons, colour icons or both. Zips without the info import as before.
- Colour icons in the launcher: from applied libraries, or chosen per app (from a library, an icon pack or an image),
  in the drawer, search, recents, and on the home screen where an app has no Monet icon.
- Cut to the system shape now really cuts: the image's opaque part fills the shape (the plate the Monet icons use)
  and is cut to it, instead of the whole image shrinking onto a plain plate. Colour icons for system screens are
  cropped the same way. Tested on the phone: as made, cut, switched off, all live in the drawer and search.
- Colour icons in system screens (Settings › Icons, needs root): the colour icons are also written as ColorOS' own icon
  files (/data/oplus/uxicons), which Settings, the share sheet and other system screens draw, cut to the system icon
  shape. Files that were there are backed up to /data/adb/hometint and put back (with their owner, mode and label)
  when the switch is turned off or an app no longer has a colour icon; every step is journalled, so a run that stops
  half-way is still undone. The row says when root is missing, ART+ is off or a third-party theme or icon pack is in
  use. Tested on the phone: Chrome (system's folder, backed up) and LocalSend (new folder) show the colour icons in
  Settings' app list and the share sheet; turning it off left all 4389 files exactly as before (contents, owner,
  mode, label).
- Monet icons can follow the system's themed-icon switch instead of showing on the home screen only.
- Library rows show the library's cover, or one made from its first icons (colour icons first, Monet icons themed).
- Library format 2, extended without breaking older readers (docs/LIBRARY_FORMAT.md): optional license, homepage
  (https only, opened only when tapped), suggested colour-icon shape (preselected when the library is turned on),
  names and descriptions per language (picked by the app language, with Simplified/Traditional Chinese fallbacks) and
  aliases (an app using another app's folder). Unknown fields are ignored and a higher format is read as far as it is
  understood; a library zipped together with its folder is read the same; an unreadable info file is still read as
  format 2 and the preview says so. Guides for icon creators: docs/CREATING_LIBRARIES.zh-Hans.md and
  docs/CREATING_LIBRARIES.md.
- Convert an icon pack into a library (Icon libraries › + › Convert icon pack): the pack's colour icons, optionally
  with Monet icons generated from them. The screen says the icons belong to the pack's author, and the new library
  is not offered for sharing.
- Imports are treated as untrusted (libraries, backups, images, zips shared from other apps): every image is decoded
  within limits (4096 px, 2 MB per file) and stored as HomeTint's own PNG, so nothing else in the file is kept; names
  that reach the launcher's configuration (packages, activities, rule arguments, file ids) are checked, so a crafted
  name cannot add lines to it; text loses control and invisible direction characters and is cut to length; a zip
  with an entry pointing outside it is refused with a message on every Android version (Android 14 and later refuse
  it anyway); other apps can hand over content:// files only; restoring a backup never turns on system icons, and
  restored images get new ids.
- The import preview counts only icons that will install (images too large or too small are left out up front).
- App page: App info shows the package name and, for apps with several entries, the launcher activity; tap to copy.
- Wording reviewed in every language: formal, plain, and the same terms throughout.
- Pixel Launcher and AOSP Launcher3 (Launcher3Hooks; scope now also com.google.android.apps.nexuslauncher and
  com.android.launcher3): HomeTint's glyph becomes an app's monochrome layer through the launcher's own themed icons
  (AdaptiveIconDrawable.getMonochrome answers for that drawable, so the icon is otherwise untouched), colour icons
  replace the icon on an opaque plate, and the config stamp plus the module build join the icon cache's state, so
  changes rebuild icons live (cache memory cleared, model reloaded). Verified on an Android 17 Pixel Launcher emulator
  with Vector (LSPosed): rules, library glyphs and colour icons, live refresh, apps without their own monochrome
  layer get HomeTint's glyph instead of Pixel's auto-made one, glyph size in line with Pixel's own, turning the module
  off restores the stock icons, dark mode recolours. The settings page hides ColorOS-only options there, and the
  source order leaves out the system icon files (ColorOS' own; kept in the saved order). The app reaches the module
  through the launcher's grid provider (its settings provider needs a permission apps can't hold), so status, the
  launcher's icon shape for previews, "restart the launcher" and the log export work on Launcher3 too.
- Library versions and updates (docs/LIBRARY_FORMAT.md §4.4, §9): libraries carry an `id` (made by HomeTint for its own;
  authors may set one) and their version is compared number by number. Importing a newer version of an installed library
  (same `id`, or the same community entry) updates it in place: switch, chosen shape, place in the list and a name the
  user gave stay, apps set to one of its icons move to the new icon, and Undo brings everything back; an older version is
  pointed out, "Install as a new library" stays possible, a same-name-and-author library without an `id` is offered as an
  update. Libraries made here have Update in their menu (made again from the same apps or pack, version raised by one);
  those converted from an icon pack say when the pack app has a newer version. Community downloads of an installed
  library now update it instead of adding a second copy.
- New-library page: a version field, and Advanced options (license, homepage, suggested color icon shape); `id`,
  translations and aliases stay for authors who write the info file.
- Compatible import of icon libraries from open-source projects: converting an installed icon pack reads its name and
  version, and the author, description and homepage icon-pack dashboards keep (CandyBar and the packs built on it, e.g.
  Arcticons); for the open-source libraries HomeTint knows (Lawnicons, Arcticons and its variants, Snow, Ameixa
  Monochrome) the license too. Monochrome packs (those, or any pack with a themed-icon map like Lawnicons') become Monet
  icons as they are, not regenerated, and may bring every icon they have (matched by package, so apps installed later
  are covered) instead of only this phone's apps. Tested on the emulator with a Lawnicons-style test pack built locally.
- Icon packs (start page › Icon packs): HomeTint's icons as an icon pack app that launchers using icon packs (Lawnchair,
  Nova and others) apply on any phone without root. Each pack holds what HomeTint shows for every app (Monet icons as
  adaptive icons in the system's theme colors by day and at night, with the glyph as their monochrome layer, or color
  icons), is written on the phone (:apk: binary XML, resource table, APK signature v2/v3 with a key kept in the Android
  Keystore) and installed with the system installer (first install confirmed by the user; later versions update it).
  Packs are listed with their version, whether they still match HomeTint's icons, and can be updated, opened, edited,
  uninstalled. A pack's own screen (a Material 3 Expressive dialog from the :iconpack template) has a switch that hides
  its launcher entry, done by the pack itself; a hidden pack requests no permission, so Android adds no stand-in icon.
  HomeTint now requests REQUEST_INSTALL_PACKAGES and REQUEST_DELETE_PACKAGES (both builds). Tested in Kvaesitso
  1.41.0 and Lawnchair 15 Beta 3 on the Android 17 emulator: both list and apply the pack, show HomeTint's rules and
  library icons, and its night colours; both keep icons they have loaded until they restart, so a dark-mode switch shows
  after the launcher reloads (Monet packs declare org.icontheme.CHANGES_WITH_DARK_MODE / _MATERIAL_YOU_COLORS, as
  Lawnicons does, for launchers that refresh on it).
- Icon packs update themselves: each pack has "Update automatically" (on by default); ten seconds after HomeTint's
  icons last changed, and when HomeTint starts (apps installed or removed meanwhile), a pack that no longer matches is
  made again and installed without the system asking (UPDATE_PACKAGES_WITHOUT_USER_ACTION; only packs HomeTint installed
  itself). Launchers pick up a new pack version by themselves (seen in Kvaesitso). The first install's confirmation is
  started by the icon pack page when it is in front; a pack's record changes only once the system has installed it;
  each build has its own folder; rows keep their place; a new pack gets a name the others don't have; editing a pack no
  longer offers the launcher-entry switch (the pack switches that itself).
- Icon pack page: a pack now opens a full Material 3 Expressive page (MDC Views in the :iconpack template, large-title
  app bar, segmented list items): the pack's icon and icon count with its description; the switch that hides its
  launcher entry and a way back to HomeTint; about (author, homepage, made with, made on); a guide written by HomeTint
  in each of its languages (how to apply the pack, that Monet icons follow the wallpaper and dark mode, that HomeTint
  can update it); and every icon with its app's name. From 600 dp the margins are 24 dp; from 840 dp the icons have a
  pane of their own beside a fixed 360 dp pane (412 dp from 1200 dp). Making or editing a pack is a page of its own
  (name, author, description, homepage under advanced options, icon style, automatic updates, launcher entry when it is
  made, and the pack page: shown or a small dialog instead, with the preview, about and guide each optional). The pack's
  app icon is made from its first four icons (2x2, themed for Monet packs, with a monochrome layer). Launchers that read
  CandyBar's fields get the name, author, description and homepage too. The template grew from 1.38 to 1.69 MB inside
  HomeTint, so nothing is downloaded. "Manage in HomeTint" now opens the icon pack page also when HomeTint is already
  open (CLEAR_TOP | SINGLE_TOP; before, its task only came to the front). Tested on the Android 17 emulator: silent
  update after an edit, light and dark, 800 dp and 1380 dp windows, compact dialog, hide switch both ways, Manage from
  a running and a cold HomeTint, the composed icon in HomeTint's list and Lawnchair's icon style picker.
- Performance, measured on the Android 17 emulator where it could be, reviewed line by line for the launcher side:
  - Inside the launcher: a publish (nine config keys at once) reloads the config once instead of once per key; masks
    and colour icons stay cached across config changes (their ids are content hashes; only "missing" is forgotten), in
    a 12 MB mask cache instead of 4 MB (a rebuild had read nearly every mask again); a missing colour file is
    remembered instead of asked for at every icon build; field reflection looks up without building a string key
    (several times per icon on the UI thread); the plate is handed out without a lock for the usual size; colour icon
    bounds are read a row at a time (one native call per row, not per pixel: ~16 000 fewer per icon); generated glyphs
    reuse their working bitmaps and arrays from a small pool (some 130 MB less garbage in a full rebuild).
  - ColorOS: the first ART+ plate of a launcher start is rendered on a thread of its own at the size of the last start,
    not on the UI thread while the home screen binds; a themed composite whose colours changed meanwhile is cancelled
    instead of finished; masks read back from the GPU are kept as alpha-only copies (once per mask, not per colour
    change) and finished composites are uploaded to the GPU ahead of the animation that draws them.
  - Pixel/Launcher3: an app whose own monochrome layer comes first (no rule, no colour icon) is left as it is without
    resolving anything (the result was discarded), and otherwise the icon the launcher just loaded is reused instead
    of loaded from the app again.
  - Icon pack export: 480 → 350–415 ms for 24 apps on the emulator (the template's dex and compressed entries are
    copied as stored instead of inflated and deflated again; the template is unpacked once per HomeTint version;
    generated files stay in memory; glyphs render on every core, which matters on phones with hundreds of apps).
  - Lists: preview bitmaps start their GPU upload when made, not in the frame that first shows them (the apps page
    had 7 slow bitmap uploads in 12 flings).
  - Kept on purpose: the crash guard still syncs its state file at every launcher start (a crash loop can make ColorOS
    reboot the phone, which is exactly when an unsynced count would be lost).
- Systems without a style picker (some AOSP-based ones have no Minimal or Themed icons switch): the start page's
  notice offers "Turn on", and the module turns the launcher's own themed icons on from inside it (its preference,
  icon_theme_id on Android 17, themed_icons before) and restarts it; still the launcher's own path, HomeTint only
  supplies the glyphs. Verified on the Android 17 emulator with the picker lookup disabled: Default → Turn on → the
  launcher restarts with icon_themed=1, the home screen themed, the notice gone.
- Measured on the phone (ColorOS 17, build 202 vs 154): themed composites 2.2 ms each instead of 3.5 ms; from hooks
  installed to "launcher started" 0.94 s with the plate warmed up (1.42 s without, 1.72 s on 154; few samples).
- Pixel and other Launcher3-based launchers show HomeTint's Monet icons only while their own themed icons are on
  (Android 17 Pixel: Wallpaper & style › Icons › Minimal, which themes the home screen and leaves the drawer in
  colour). The start page now says so when they are off, naming the setting as Pixel does in each language, with a
  button that opens the launcher's own style picker (its wallpaper_picker_package: the Pixel emulator also has AOSP's
  ThemePicker, which closes at once). The module tells the app from inside the launcher (Launcher3's preferences:
  "icon_theme_id" mono-icons:… on Android 17, "themed_icons" before), since the launcher's grid provider needs
  BIND_WALLPAPER even from the launcher itself. Verified on the Android 17 emulator: Default → notice → button →
  Minimal → notice gone.
- Icon pack page: the apps the pack has no icon for are found and sorted by name off the main thread.
- Back button: its round tonal container now starts on the page's content edge, in line with the title and the list
  (16 dp on phones, 24 dp from 600 dp). The app bar's 4 dp padding and 48 dp target had put it 8 dp from the window
  edge, outside the content. Measured on the emulator: container 16–56 dp, title and cards at 16 dp, collapsed title
  at 64 dp. The large title follows the content edge too (Compose starts it 16 dp in, also where the content starts
  at 24 dp or beside another pane), and so does the collapsed title on pages without a back button: 24 dp on an
  800 dp window and in the list pane, on the cards' edge in the other pane; phones unchanged.
- Icon pack page, more helpful: "Use in a launcher" lists the launchers on the phone that take icon packs, each opening
  its own settings (where the pack is chosen; ACTION_APPLICATION_PREFERENCES, verified with Lawnchair and Kvaesitso;
  ColorOS, Pixel and AOSP Launcher3 have no icon pack support and are left out). App names in the preview follow the
  phone's language (read from the apps at run time; the name HomeTint wrote only for apps not on the phone), which is
  why they were in HomeTint's own language before. Monet packs preview their icons by day or at night (a connected
  button group, as HomeTint's choice rows). A collapsed row says how many apps on the phone the pack has no icon for and
  shows them with their own icons. Rows follow m3's list item heights (56 dp one line, 72 dp two); the hide row's
  switch only shows the state, the row is the switch for touch and TalkBack (RowCard: MaterialCardView overwrites an
  accessibility delegate's class). Packs with a page declare package visibility for launchable apps and launchers
  (<queries> intents, :apk Manifests.queryIntents). Template javac warnings on (-Xlint:all), clean.
- Icon pack page, checked against M3 Expressive: the guide is one list item per point (how to choose it, colours,
  updates) instead of one item with three paragraphs (m3 Lists: one to three lines of supporting text); supporting text
  stops at three lines, and a row cut short shows the whole text in a dialog (a long description, large font). The
  collapsed title sits 16 dp from the edge like the expanded one (MDC's toolbar adds a 4 dp title margin; Compose's
  TopAppBar puts it at 16 dp) and both follow the 24 dp margin from 600 dp; the two panes start at the same height. The
  day/night choice is a connected button group on its own above the grid (a list item has no place for one), tonal,
  since the default buttons' unselected colour is the page's own. Launcher rows no longer repeat "Open settings"; the
  current launcher says so.
- Search in the icon pack page: apps by their name on the phone or HomeTint's, or by package when the query has a dot;
  the pack's apps, then the phone's apps the pack has no icon for.
- Icon pack page, second pass against the m3 measurements and HomeTint's own pages:
  - Packs now declare android:supportsRtl. Without it Android runs the app in RTL compatibility mode, where
    paddingStart/End lose to a paddingLeft/Right from a parent style, so MDC's Expressive buttons had Material3's 24 dp
    padding (the back button was a 72 dp pill).
  - The large title sat about 10 dp low: MDC measures a lone title's bottom margin to its baseline, m3 and Compose to
    the text. The margin is now 12 dp plus the type's descent (computed for the font size), and the title starts at
    56 dp, so the bar is 120 dp as specified (MDC's 72 dp start made it 126 dp). The title baseline is now where
    HomeTint's is (151 dp on the emulator).
  - Headerless groups get HomeTint's 16 dp gap before them, including the first one.
  - Back button: HomeTint's round tonal icon button on the content edge, with the collapsed title 8 dp after it. It
    shows when another app opened the page, not from the pack's own launcher entry.
  - Search is a search bar below the title (m3 Search: a search bar below a title for specific content). It is 24 dp
    from the edges and 56 dp tall, flat surface bright (its 6 dp elevation would tint it to surface container high),
    and stays under the collapsed title. On wide windows it sits at the top of the icons pane. It opens the contained
    SearchView (m3 Expressive marks the divided style "not recommended").
  - The day/night choice is back in HomeTint's choice row, a card with standard toggle buttons (checked = primary), as
    the owner's settings look has it.
- Icon pack page: 2 dp between the items of a group (Compose's ListItemDefaults.SegmentedGap, MDC's catalog
  cat_list_item_margin). The items were drawn as one block. The "apps not in this icon pack" row has the expandable
  item's indicator: the arrow in a round 32 × 40 dp container, surface when collapsed and surface container when
  expanded (ExpandedListTokens).
- New icon pack and new library pages: "Advanced options" is an expandable list item (m3 Lists, expand & collapse). It
  opens folder-like into list items in its group, with the motion scheme's spatial spring, and its indicator turns in a
  round container. The licence and homepage are list items edited in a dialog with a text field, as system settings
  do. Save is enabled only for a valid, changed value; a homepage must start with https://.
- New icon packs keep their launcher entry. The page is an app of its own now; the pack's switch hides the entry.
- Move over from other apps: Icon libraries lists the installed themed-icon sources no library was made from yet, under
  "From other apps", with author and licence. Lawnicons and Arcticons are among them, and packs that answer Lawnchair's
  THEMED_ICON filter are now found too. Tapping one opens the create page with the pack chosen and its details filled
  in, and for a monochrome pack all its icons, so Create is the only step left. When the library is made, the snackbar
  offers Apply. The start page's Icon libraries row says when there is something to move over. Verified on the
  emulator: Lawnicons 2.19.0, 14,379 icons, 105 s; Apply opens the usual apply dialog.
- About: open-source items have a short label; what they bundle goes in the supporting text.
- Changing one app's icon now rebuilds only that app's icon in the launcher. The icon cache stores HomeTint's config
  as each app's icon state, compared per package. The state has a global part (HomeTint's build, stage order, size,
  generation mode, where Monet icons show) and the app's own rule, library and colour-icon lines (core/IconStamps).
  Before, the whole config's stamp was in the cache's system state, so any change redrew every icon.
  - Pixel/Launcher3: IconProvider.getStateForApp.
  - ColorOS: the global part in BaseIconCache's system state and the app's part through
    IconProvider.getSystemStateForPackage, which IconCache.getIconSystemState(pkg) calls (read from the ColorOS 17
    launcher's dex).
  - Without that hook it falls back to the old way.
  - Verified on the Pixel emulator: after setting Clock to generated, 11 of the launcher's 115 cached entries changed,
    all Clock's.
- Move over icons set app by app in Lawnchair (icon overrides) and Kvaesitso (custom icons): both launchers are listed
  under Icon libraries › From other apps when installed. Tapping one reads its database through root (a copy in
  HomeTint's cache; nothing of theirs changes) and sets the apps at once, with Undo in the message:
  - an icon pack's drawable becomes the app's Monet icon, generated as when it is picked on the app's page, and from a
    colour pack also its colour icon (Kvaesitso's older form, naming the app it was mapped to, is found in the pack's
    list);
  - another app's icon (Lawnchair's system icons, Kvaesitso's themed icon of another app) borrows that app's Monet
    layer, when it has one;
  - Kvaesitso's "force themed" becomes a generated icon, its "default icon" the original icon.
  - Left out and counted in the message: calendar icons (they change by the day), text and placeholder icons, other
    users' apps, apps, packs or drawables missing here. Every value is checked (they come from another app).
  - The start page's Icon libraries row names such a launcher until it was read once.
  - Verified on the emulator with rows written into both databases: Lawnchair 3 set, 2 left out; Kvaesitso 3 set, 1 left
    out; Undo restored the config exactly; root refused says that root is needed.
- Root refused by Magisk (exit 13) now counts as refused, so screens say root is needed instead of a general failure.
- Icon packs answer apps that ask for one of their icons: Nova's and Lawnchair's "open in the icon pack" (Nova's
  CUSTOM_ICON_PICKER category, which Lawnchair sends to the pack's launcher entry) and ADW's ACTION_PICK_ICON. The page
  then shows only its icons (each once, by app, with search; one pane on wide windows) and a tap answers with the icon
  as a resource of the pack (EXTRA_SHORTCUT_ICON_RESOURCE: Monet icons keep following the wallpaper) and as a 48 dp
  picture ("icon"). Packs without a page hand such a request to it. Verified on the emulator: Lawnchair 15 › Customize
  › icon › pack › Open external picker › Maps stored the pack's Maps icon for Chrome. (With Lawnchair's themed icons
  on, Lawnchair draws the app's own themed glyph over any icon picked for it: its icon provider wraps the pick in the
  app's theme data.)
- Start page: libraries converted from an icon pack that has been updated since are listed under "Update available",
  each with an Update button. One tap makes the new version as the create page would start it (the library's info,
  the pack's new version, what it was made with and the apps it covers); the start page then says how it went, with
  Undo (the libraries page no longer says it too when both are on screen). Verified on the emulator with a test pack's
  recorded version lowered: the row showed, Update made the library again in under a second with its choices
  unchanged, and the row went away. (Community libraries are not included: finding their updates needs the server.)
- Create library: each app's icon on the page is the icon the library will hold. With Monet icons it is the Monet
  icon made as the library makes it (a monochrome pack's glyph, or one generated from a colour pack's icon) in the
  wallpaper's themed colours; with colour icons only, the pack's drawable or the app's own colour icon. Before, a pack
  always showed its drawable and current icons always their Monet icon, whatever the library would take.
- Pack page: group headers are as tall as HomeTint's (52 dp: label large's 20 sp line, from the theme's text
  appearance, with the text centred in it as Compose sets it; a TextView's single line was only as tall as its font,
  1.4 dp less). Measured on the emulator: 182 px at 3.5x on both.
- Lawnchair and Kvaesitso are listed under "From other apps" until their icons were read once; then Icon libraries › +
  › Move over from a launcher reads them again. Root refused no longer counts as read. The start page's update keeps
  its spinner and the library's name across a rotation. On a pack's page, where Lawnchair is installed, the switch that
  hides the pack's launcher icon says Lawnchair then can't open the pack to pick an icon.
- Settings › Back up automatically: choose a folder once (the system's folder picker; the permission is kept) and
  after each change HomeTint writes hometint-backup.zip there again (the same file as Back up settings, restored with
  Restore settings). If a backup fails (the folder is gone, the permission was taken back), the row says so. Verified on
  the emulator: the file appears when it is turned on and is written again 5 s after a change.
- Fixes after a review of this version's changes:
  - Refresh launcher icons draws every icon again (a forced republish raises Keys.REBUILD, part of every app's icon
    state); it had stopped doing so with per-app states. It also heals apps that borrow another app's icon.
  - ColorOS: the cache's per-package getter adds the app's part too when the IconProvider hook didn't (a provider
    subclass that answers without the base class).
  - An update from the start page runs whole on the library job's thread (rotating or leaving doesn't stop it or leave
    a spinner behind); a job's outcome carries its kind, page and library, and a new job drops an outcome nobody saw.
  - Moving over from a launcher runs outside the page (its message and Undo survive a rotation), one at a time, each
    read in a folder of its own; the root copy follows no links and copies at most the limit, write-ahead log included.
    A launcher counts as read only once its icons were applied.
  - Pack icons are named per app (package, and a hash of the activity where an app has several), each app with its own
    drawable, so a name keeps meaning the same app's icon in every version.
  - Create page previews are made again when the generation mode or the pack's version changes.
- Start page, online build: libraries installed from a community catalog are listed under "Update available" too when
  the catalog's copy from the last visit lists a newer version (nothing is fetched for this). Update downloads it (size
  and SHA-256 checked) and opens the import preview, as every download does. Verified on the emulator with a cached
  catalog listing 3.0 for an installed 2.0: the row showed "2.0 → 3.0"; with the server down, Update said it couldn't.
- App icons: change several apps at once. A long press starts choosing (checkboxes; the bar says how many, with
  Select all and Change Monet icons, and closes with ✕ or back); the change sets every chosen app to Auto, the app's
  own icon, a generated icon or the original icon, each keeping its size, with Undo. Verified on the emulator: two apps
  set to generated, Undo put both rules back exactly.
- Icon libraries › Browse: tapping an icon opens what can be done to it: a Monet icon can be generated from an image
  or taken from a monochrome image, a colour icon replaced with an image. Only that icon changes (read and drawn again
  within the import limits), with Undo; the launcher gets the library again. Verified on the emulator: both Monet ways
  and Undo (a black glyph on transparency can't be generated from, as on an app's page: Monochrome image takes it).
- Home screen preview (start page › Icons): every app's home-screen icon as HomeTint draws it now (the app's own icon
  where it has no Monet icon, as on the launcher), on a gradient of the wallpaper's colours (apps can't read the
  wallpaper picture since Android 13, only its colours), labels in white or black by contrast with each row's colour,
  as many columns as launcher cells fit (at least four).
- Calendars with an icon per day (meta-data "<package>.dynamic_icons" on the launcher activity, as launchers read it;
  Google Calendar has it) show today's date: their own Monet icon is taken from today's icon, in the launcher and in
  the app. The day is part of such an app's icon state and the launcher's module refreshes on a date, time or time
  zone change, so only the calendar is drawn again. Exported Monet packs give such a calendar 31 icons with a
  <calendar prefix> entry (launchers add the day). Verified on the Pixel emulator: the calendar's cached state carried
  -d28, and moving the clock past midnight rebuilt it with -d29. (Clocks stay as drawn: an animated themed clock is
  the launcher's own drawable, which HomeTint's still picture replaces.)
- Neo Launcher (com.saggitt.omega, .neo, .alpha) is a source to move icons over from too: a Lawnchair fork with the
  same IconOverride table, in NeoLauncher.db (read from its source; not tried with the app installed). Nova, Niagara and
  Smart Launcher keep theirs in closed formats, which can't be read without them.
- Launcher memory: colour icons are decoded for the launcher's icon size (sampled down while at least that big; at most
  512 px), not always at up to 512 px: a 512 px colour icon for a 192 px launcher icon now takes a quarter of the
  memory in the module's cache.
- Icons in packs are named by their app (ht_a_<package>, ht_c_<package> for colour icons) instead of numbered in order:
  a number moved whenever an app was added, so an icon picked app by app in a launcher, which keeps the name, became
  another one after an update. Launchers' own pickers show and search these names. (An icon picked in a launcher from a
  pack made before this is lost once, with the first update: the launcher shows its default icon for that app again.)
- Monet packs are also a themed-icon source: res/xml/grayscale_icon_map (package, and component where an app has more
  than one entry) with each glyph drawn at its monochrome-layer size (an inset of -75 %: launchers inset the map's
  drawable by 20 % in the icon), and the app.lawnchair.icons.THEMED_ICON filter. Verified on the emulator: Lawnchair 15
  lists the pack under Icon style › Themed icon source and draws its glyphs as themed icons on the home screen.
  Kvaesitso reads themed maps only from Lawnicons and its own packages. Monet packs also say
  org.icontheme.FALLBACK_TO_THEMED_ICON (apps without an icon in the pack get the launcher's themed icon), as
  Lawnicons does.
- Library updates, hardened after a review: a same-id zip from another author (or another community entry) is only
  offered, with the authors shown; an update bringing colour icons switches the library off until it is applied again;
  per-app settings follow their own app's new icon when several apps shared a file; Undo puts back only what the update
  changed; an update is published even when the library's entry looks the same; a zip update drops how a library was made
  here; a new version of a converted pack takes the pack's version, and says so when the pack is gone; switching packs on
  the create page no longer fills in the previous pack's details. "All icons" says how many; a whole-pack library counts
  only this phone's apps.
- Tested on the emulator: the real Lawnicons 2.19.0 (name, author, version, Apache-2.0 read; all 14,379 icons as Monet
  icons in 87 s), a community library updated in place through a local server, packs installed and updated through the
  system installer, two panes and dark theme of the new pages.
- Start page: no red "not enabled" while LSPosed's service is still binding. The last active state is cached and shown
  from the first frame (the same text the live answer gives), "checking" only the very first time; "not enabled" only
  after 3 s of the process without a service (as NavTint).
- Two builds with the same package, signature and data: **offline** (no network code or network permission) and
  **online** (adds the community libraries). Installing one over the
  other keeps every setting and library. distApk writes HomeTint-v<version>-offline.apk and -online.apk.
- Community libraries (online build, docs/COMMUNITY.md): browse a community server's catalog, download (size and
  SHA-256 checked, then the usual import preview), sign in with GitHub through the server (the app never sees a GitHub
  token; the server's session is kept encrypted with an Android Keystore key), upload a library in one tap (a license
  is required; published at once), update or delete your own uploads, report others'. Several servers can be added
  as sources. When the launcher entry is hidden but Android would still show a stand-in "App info" icon (permission
  requested and show_hidden_icon_apps_enabled not 0), Settings names the LSPosed manager switch to turn off.
- Community server (:server, `gradlew :server:serverJar`): one jar on the JDK's own HTTP server, no other libraries.
  Uploads are checked with the same code the app imports with and published when they pass; reports from several
  users hide a library until an admin decides; quotas, upload and request limits; sessions stored as hashes, GitHub
  tokens revoked right after reading the user name, no IP addresses kept. A development stand-in for GitHub sign-in
  lets everything run on one machine (end-to-end tests over real HTTP).
- The library format and every input check are a shared plain-Kotlin module (:format) with its own strict JSON reader
  (nesting and size limited), used by the app and the server alike. Shown text keeps the zero-width joiner and
  non-joiner (emoji sequences, Persian and Indic scripts) and loses invisible operators too; paths and links still
  refuse all of them.
- Android 12 / 12L: an app's own monochrome layer is no longer asked for there (the call exists from Android 13).
- Build: compileSdk 37.2, AGP 9.5.3, Kotlin 2.4.21, Gradle 9.9.2 (wrapper checksum pinned), Compose BOM 2026.11.01,
  core-ktx 1.19.1; no compiler or lint warnings left; the vendored material-color-utilities is its own Gradle module (its
  sources untouched), UI text is generated from tools/strings_gen.py, and the shared UI pieces live in files by topic.
- Themed bitmaps for open/close animations are drawn on a background thread instead of where the launcher binds its
  icons (the UI thread at start).
- Make and share icon libraries: "New icon library" (next to Import) builds one from the apps' current icons, the
  customized ones already picked; Share and Export in a library's menu give a zip that matches the apps on the other
  phone by itself and carries the library's name. A zip shared while the library page is open is asked about too.
- HomeTint is a plain LSPosed module now, like NavTint: install the APK. The KernelSU / Magisk / APatch zip is gone;
  all it did was install the app, restart the launcher from its Action button and uninstall the app with it, which the
  app and LSPosed do themselves, and it no longer runs a script at every boot. Coming from the zip: removing it in the
  root manager also uninstalls the app, so back up the settings first (Settings › Back up) and restore them after
  installing the APK.
- Restart launcher works right after HomeTint is updated, without root: the app asks the module inside the launcher
  directly. LSPosed stops passing settings to a launcher still running the old version, so before this the button
  did nothing there and only a reboot helped. A restart is counted only once the launcher process has actually gone;
  if it can't be done, the app says to allow root or restart the phone.
- Status card: the title says what to do ("Restart the launcher to apply", "System Launcher isn't in the scope",
  "Paused automatically"…), the line under it says why, and the button does it; framework details only show once
  everything works. The card follows the launcher after a restart. The separate crash-guard reset in Settings is gone
  (the card's button does it).
- No more "are you sure?" dialogs: deleting an icon library (swipe it away, or Delete in its menu), restoring a
  backup, resetting to defaults, resetting the source order and resetting one app happen at once with Undo in the
  snackbar; files they need are kept until Undo can no longer be used.
- Fixed: the app's page crashed when scrolled to the bottom (two list groups shared item keys); single-choice
  button groups crashed once an option no longer fit (large font, long translations); the icon picker crashed on
  libraries or icon packs that use one image for several apps.
- Icon picker: library and icon-pack icons that match an installed app are labelled with its name (the activity's
  own label first, e.g. Dialer and Contacts of one package); search finds that name and the file or drawable name.
- Launcher: icon masks are decoded at most 432 px and alpha-only (one byte per pixel), and imported icons are stored
  at most 432 px: a library of large PNGs used for many apps could have held hundreds of MB inside the launcher.
  Plates and field access in hooks can no longer throw into the launcher's own code; an app's icon is loaded once
  per icon (its own monochrome layer, then generation); generation allocates half as much.
- App: generating, regenerating, borrowing and saving icons on an app's page, and list previews, no longer end
  the app when the work fails (a broken drawable, storage full): the page says the image can't be used, or nothing
  changes. Icon-pack lists close the files they read.
- TalkBack: the libraries page's Import button and each library's switch are named (the expanded FAB hides its
  text from accessibility services, and the switch said only "on"/"off"); an automated pass over every page finds no
  other unnamed control.
- Licences open on their own page instead of a scrolling dialog. Single-choice button groups stay on one line;
  options that don't fit go into the group's overflow menu. The rename and name dialogs focus the field and confirm
  with the keyboard's action key. The window background matches the pages (no flash when a page opens).
- Changing the app language takes effect in place, without the pages being recreated (no flash).
- List items keep their icon centred until they reach the three-line height (88 dp), as the m3 lists spec says,
  instead of jumping to the top at 80 dp with larger text.
- Design language shared with NavTint (same author), each point checked against the official M3 pages first:
  the Back button's tooltip below it (app bar); selected filter chips show a check mark; two panes as in NavTint, through
  Android's activity embedding, in windows at least 840 dp wide (not on phones turned sideways): the start page beside
  the page opened from it, the apps list beside an app's page, split at a fold, with the system's divider (drag it to
  resize, or to one pane) in the page colour; swiping a library reveals a "Delete" button at the
  end; searches with no results say so; the status card shows "Checking…" until it knows, and uses NavTint's wording;
  icons: back up = backup, restore = settings_backup_restore, reset = reset_settings, restart = restart_alt only,
  export logs = download, licences = gavel.
- New icon in NavTint's style: flat, three tones of the wallpaper's accent colour, a home-screen grid of four icons with
  the first one in the accent (the icon being tinted); the themed icon draws that one as an outline.
- Single choices (theme, colour spec, generation) are list rows with the title in the row and the buttons under it, as in
  NavTint: button widths follow the labels, extra-small buttons when they don't fit, then an overflow menu whose button
  shows the selected colours while the current choice is in it, at the buttons' height with large fonts; TalkBack reads
  each button as "Title: Option". Settings groups theme, colour spec and palette style under Appearance; "Color" is now
  "Color spec" (Follow system, 2026, 2025, 2021).
- "Follow system" and "Default" say what they mean now: "System uses light theme", "System uses 2025" (the colour
  spec measured from the system's own colours, as NavTint does), "Default: Auto" on an app page. Ctrl+F opens the
  search on the apps list and the icon picker.
- Licence text can be selected and copied, and sits on the page margins like other running text.
- More from the exchange with NavTint: Ctrl+Z does the Undo of the message showing; the open search has Back and
  Clear buttons; a restore says how many custom apps and libraries came back; asking LSPosed for the scope says it
  was asked, or why it failed and where to tick the launcher instead; failed saves say to pick another place, and a
  failed restart says to allow HomeTint in the root manager; menu items and the swipe button carry icons; Settings
  uses the gear icon; choice dialogs list plain rows with radio buttons; backups are named down to the second;
  Hong Kong Chinese uses 記錄 / 新增 / 剔選; every Material Symbols file says what was changed in it.
- Compose Material 3 1.5.0 (was 1.5.0-rc01) and WindowManager 1.5.1. The Apache License page first names each bundled component with its version,
  holder and what was changed (Material Symbols, Material Color Utilities), since the files' own notices don't survive
  compiling; About lists the same components. kotlinx.serialization (pulled in by AndroidX) was missing and is listed.
- Licence stated as GPL-3.0-or-later ("version 3 or any later version") in every source file (SPDX header), About,
  README and NOTICE; before, it only said "GPL v3".
- Wording reviewed in all six languages (backup / restore settings, Export logs, Debug logging, Open source
  licenses, Follow system…), aligned with the author's other module; unused strings removed.
- Every document in docs/ and CONTRIBUTING, SECURITY and RELEASING in English (X.md), Simplified Chinese (X.zh-Hans.md),
  Traditional Chinese (X.zh-Hant.md) and Japanese (X.ja.md), each linking the other languages under its title (the
  community server's privacy and usage pages leave that line out: they have their own language links). hometint-libtools
  links its guide in the language of its messages, or of the system for Japanese and Traditional Chinese.

## 0.4.9 (unreleased)

- Launcher: glyph masks are rendered by replaying the recorded ART+ drawing on the CPU instead of a GPU render and
  read-back (checked against the GPU result once); a full icon rebuild after a settings change takes less than half
  the time. The log export shows the module's start-up cost and the rebuild timings.
- App: the apps list caches which apps have their own monochrome layer (first load ~0.3 s, then a few ms); the app
  page no longer loads the app list on the main thread; refresh and re-arm requests made before LSPosed connects
  are carried out once it does; icon-library imports run outside the page, so leaving or rotating doesn't lose them.
- Material 3 dialogs: single-choice dialogs confirm with a named action and cancel; name dialogs confirm with
  "Import" / "Rename" and stay disabled while empty; the import progress is a list row, not a blocking dialog;
  import errors say what was missing (no PNG/WebP, or no file named after a package).
- Adaptive (Google's adaptive app quality, tiers 3 to 1 where they apply to a settings app): dialogs, choices and
  edits survive rotation, folding and resizing; two panes from 600 dp with the official drag handle to resize them;
  official scrollbars; Ctrl+Up/Down reorders the source order; right-click opens a library's menu; zips dropped on
  the libraries page or opened from the Files app are imported, images dropped on an app's page are used for it.
- Layout values use Material's spacing tokens (space25–space700) instead of hard-coded numbers; the pane drag
  handle collapses and expands the menu pane as the m3 layout guidance describes (drag past halfway, or tap).
- The module installs its app at the next boot when flashed while the system isn't running, instead of failing.
- Licences: About shows the copyright and that the program is free to share and change with no warranty (GPL-3.0);
  every bundled library is listed; vendored and modified Apache-2.0 files carry modification notices; the module
  zip includes LICENSE and NOTICE; every own source file and script carries a copyright line; NOTICE lists the
  Gradle wrapper kept in the repository.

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
