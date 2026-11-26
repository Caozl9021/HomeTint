#!/system/bin/sh
# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
# Boot: keep the app installed; a changed APK needs a launcher restart (the launcher loaded the old one).
MODDIR=${0%/*}
. "$MODDIR/common.sh"

until [ "$(getprop sys.boot_completed)" = "1" ]; do sleep 2; done
sleep 5

install_apk "$MODDIR" >/dev/null
[ "$APK_UPDATED" = 1 ] && refresh_launcher
