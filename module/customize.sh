#!/system/bin/sh
# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
# Installer (KernelSU / Magisk / APatch)
. "$MODPATH/common.sh"
out() { ui_print "$1"; }

ui_print "*************************"
ui_print "  HomeTint"
ui_print "*************************"

# Flashed while the system isn't running (recovery) the package manager is unavailable: service.sh installs the
# app on the next boot instead of failing the whole module.
install_apk "$MODPATH" || msg "- 应用将在开机后安装" "- The app will be installed at the next boot"
reset_crash_guard
set_perm_recursive "$MODPATH" 0 0 0755 0644

ui_print "-"
msg "1. LSPosed → 模块 → 启用 HomeTint（作用域：系统桌面）" "1. LSPosed → Modules → enable HomeTint (scope: System Launcher)"
msg "2. 系统图标风格保持 ART+" "2. Keep the system icon style on ART+"
msg "3. 重启手机，或在模块页点「执行」重启桌面" "3. Reboot, or tap Action here to restart the launcher"
