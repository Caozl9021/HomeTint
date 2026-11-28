// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
package moe.shiomi.hometint.app

import android.content.Context
import android.content.Intent
import moe.shiomi.hometint.app.data.LibraryRef

/** The offline build has no community libraries (and no network code): the entries for them are not shown. */
object CommunityFeature {
    const val AVAILABLE = false

    @Suppress("UNUSED_PARAMETER")
    fun browse(ctx: Context) = Unit

    @Suppress("UNUSED_PARAMETER")
    fun upload(ctx: Context, libraryId: String) = Unit

    @Suppress("UNUSED_PARAMETER")
    fun updates(ctx: Context, libraries: List<LibraryRef>): Map<String, String> = emptyMap()

    @Suppress("UNUSED_PARAMETER")
    fun downloadUpdate(ctx: Context, libraryId: String): Intent? = null
}
