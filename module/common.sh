# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
# Shared helpers; sourced by customize.sh / service.sh / action.sh.
MODID=hometint
APK_PKG=io.github.shiomimio.hometint
APK_NAME=HomeTint.apk
LAUNCHER=com.android.launcher
LAUNCHER_DE=/data/user_de/0/$LAUNCHER
GUARD_DIR=$LAUNCHER_DE/files/hometint

case "$(getprop persist.sys.locale)$(getprop ro.product.locale)" in
  zh*) ZH=1 ;;
  *) ZH=0 ;;
esac

# msg "中文" "English"
msg() {
  if [ "$ZH" = 1 ]; then out "$1"; else out "$2"; fi
}
out() { echo "$1"; }

installed_code() {
  dumpsys package $APK_PKG 2>/dev/null | grep -m1 'versionCode=' | sed 's/.*versionCode=\([0-9]*\).*/\1/'
}

bundled_code() {
  grep -m1 '^versionCode=' "$1/module.prop" | cut -d= -f2 | tr -cd '0-9'
}

# Installs the bundled APK when the app is missing or older. An equal or newer installed version is kept: the app
# may have been updated on its own (APK from a release), and a boot must never roll it back.
# Sets APK_UPDATED=1 after an install.
install_apk() {
  apk="$1/$APK_NAME"
  APK_UPDATED=0
  [ -f "$apk" ] || { msg "! 缺少 $APK_NAME" "! $APK_NAME missing"; return 1; }
  cur=$(installed_code)
  want=$(bundled_code "$1")
  if [ -n "$cur" ] && [ -n "$want" ] && [ "$cur" -ge "$want" ]; then
    return 0
  fi
  size=$(stat -c %s "$apk")
  res=$(cat "$apk" | pm install -r -S "$size" 2>&1)
  case "$res" in
    *Success*) APK_UPDATED=1; msg "- 已安装 $APK_PKG" "- Installed $APK_PKG"; return 0 ;;
    *) msg "! 安装失败: $res" "! Install failed: $res"; return 1 ;;
  esac
}

reset_crash_guard() {
  rm -f "$GUARD_DIR/crash_guard" "$GUARD_DIR/crash_mark" "$GUARD_DIR/reported"
}

guard_tripped() {
  grep -q '^disabled=1' "$GUARD_DIR/crash_guard" 2>/dev/null
}

# Package of the default home app; empty when none is chosen.
default_home() {
  cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME 2>/dev/null \
    | tail -n 1 | grep '/' | cut -d/ -f1 | grep -v '^android$'
}

# Restarts the launcher so it loads the current hook. Its icon cache is left alone: entries carry the module's
# config stamp and rebuild by themselves, while deleting the cache makes ColorOS rebuild every ART+ icon at once.
refresh_launcher() {
  am force-stop $LAUNCHER
}

open_app() {
  am start -n $APK_PKG/$APK_PKG.app.ui.MainActivity >/dev/null 2>&1
}
