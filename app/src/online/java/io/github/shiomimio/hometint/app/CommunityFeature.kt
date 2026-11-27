// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
package io.github.shiomimio.hometint.app

import android.content.Context
import android.content.Intent
import io.github.shiomimio.hometint.app.ui.CommunityActivity
import io.github.shiomimio.hometint.app.ui.UploadActivity

/** The community libraries, as the shared code reaches them; the offline build has the same object doing nothing. */
object CommunityFeature {
    const val AVAILABLE = true

    fun browse(ctx: Context) = ctx.startActivity(Intent(ctx, CommunityActivity::class.java))

    fun upload(ctx: Context, libraryId: String) =
        ctx.startActivity(Intent(ctx, UploadActivity::class.java).putExtra(UploadActivity.EXTRA_LIBRARY, libraryId))
}
