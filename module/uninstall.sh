#!/system/bin/sh
# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
# Runs early during boot after the module is removed; finish once the system is up.
nohup sh -c '
  until [ "$(getprop sys.boot_completed)" = "1" ]; do sleep 2; done
  sleep 5
  pm uninstall io.github.shiomimio.hometint >/dev/null 2>&1
  D=/data/user_de/0/com.android.launcher
  rm -rf "$D/files/hometint"
  # The launcher restarts without the hook; icon cache entries made with it rebuild by themselves.
  am force-stop com.android.launcher
' >/dev/null 2>&1 &
