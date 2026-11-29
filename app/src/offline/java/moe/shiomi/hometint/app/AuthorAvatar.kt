// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
package moe.shiomi.hometint.app

import android.content.Context
import android.graphics.Bitmap

/** The author's avatar: the offline build has no network access, so About shows the initial instead. */
@Suppress("UNUSED_PARAMETER", "FunctionOnlyReturningConstant")
object AuthorAvatar {
    fun cached(ctx: Context): Bitmap? = null

    fun refresh(ctx: Context): Bitmap? = null
}
