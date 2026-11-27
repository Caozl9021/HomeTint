// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
package io.github.shiomimio.hometint.app

import android.content.Context

/** The offline build has no community libraries (and no network code): the entries for them are not shown. */
object CommunityFeature {
    const val AVAILABLE = false

    @Suppress("UNUSED_PARAMETER")
    fun browse(ctx: Context) = Unit

    @Suppress("UNUSED_PARAMETER")
    fun upload(ctx: Context, libraryId: String) = Unit
}
