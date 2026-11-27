// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
package io.github.shiomimio.hometint.app

import android.app.Application
import io.github.shiomimio.hometint.app.data.IconPackExport
import io.github.shiomimio.hometint.app.data.Store
import io.github.shiomimio.hometint.app.ui.Embedding

class HomeTintApp : Application() {
    override fun onCreate() {
        super.onCreate()
        UiPrefs.load(this)
        Store.init(this)
        Launchers.init(this)
        Xposed.init()
        Embedding.setUp(this)
        IconPackExport.startAuto(this)
    }
}
