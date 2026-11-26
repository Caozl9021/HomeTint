#!/system/bin/sh
# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
# Action button: re-arm the crash guard, rebuild the launcher icon cache, report whether the module loaded.
MODDIR=${0%/*}
. "$MODDIR/common.sh"

install_apk "$MODDIR"
reset_crash_guard

HOME_PKG=$(default_home)
if [ -n "$HOME_PKG" ] && [ "$HOME_PKG" != "$LAUNCHER" ]; then
  msg "! 默认桌面是 $HOME_PKG，本模块只作用于系统桌面" "! Default home app is $HOME_PKG; HomeTint only themes the system launcher"
fi

since="$(date +%s).000"
msg "- 重启桌面..." "- Restarting the launcher..."
refresh_launcher

# The restarted launcher writes crash_guard as soon as it loads the module.
G="$GUARD_DIR/crash_guard"
i=0
while [ $i -lt 20 ] && [ ! -f "$G" ]; do
  sleep 1
  i=$((i + 1))
done
[ -f "$G" ] && sleep 5
CRASH=$(logcat -d -b crash -T "$since" 2>/dev/null | grep -E "Process: $LAUNCHER, |>>> $LAUNCHER <<<")

if guard_tripped; then
  msg "! 桌面反复崩溃，模块已自动停用" "! The launcher kept crashing; the module turned itself off"
elif [ -n "$CRASH" ]; then
  msg "! 桌面重启后崩溃过：" "! The launcher crashed after the restart:"
  echo "$CRASH" | head -n 3
elif [ -f "$G" ]; then
  msg "- 完成" "- Done"
elif [ -z "$(pidof $LAUNCHER)" ]; then
  msg "- 回到桌面后生效" "- Takes effect when you go home"
else
  msg "! 未加载：在 LSPosed 启用 HomeTint 并勾选系统桌面" "! Not loaded: enable HomeTint in LSPosed with the System Launcher in scope"
fi
