// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
package moe.shiomi.hometint.app

import android.content.Context
import android.content.Intent
import androidx.annotation.WorkerThread
import moe.shiomi.hometint.app.data.Community
import moe.shiomi.hometint.app.data.LibraryRef
import moe.shiomi.hometint.app.data.Store
import moe.shiomi.hometint.app.ui.ImportPreviewActivity
import moe.shiomi.hometint.app.ui.CommunityActivity
import moe.shiomi.hometint.app.ui.UploadActivity

/**
 * The community libraries, as the rest of the app reaches them. Settings can switch them off: no community entries then,
 * and nothing here connects (libraries installed from a community keep working).
 */
object CommunityFeature {
    /** On unless switched off in Settings (Compose state: pages follow the switch). */
    val enabled: Boolean get() = UiPrefs.community

    fun browse(ctx: Context) = ctx.startActivity(Intent(ctx, CommunityActivity::class.java))

    fun upload(ctx: Context, libraryId: String) =
        ctx.startActivity(Intent(ctx, UploadActivity::class.java).putExtra(UploadActivity.EXTRA_LIBRARY, libraryId))

    /** Libraries from a community catalog with a newer version there, from the catalogs' last copies: id -> version. */
    @WorkerThread
    fun updates(ctx: Context, libraries: List<LibraryRef>): Map<String, String> = if (!enabled) emptyMap() else
        runCatching { Community.cachedUpdates(ctx, libraries).mapValues { it.value.second.version } }.getOrDefault(emptyMap())

    /**
     * The newer version of library [libraryId] downloaded (size and SHA-256 checked) and ready for the import preview,
     * which shows it before anything is installed: the intent that opens it, or null if it couldn't be downloaded.
     */
    @WorkerThread
    fun downloadUpdate(ctx: Context, libraryId: String): Intent? = if (!enabled) null else runCatching {
        val (source, e) = Community.cachedUpdates(ctx, Store.config.libraries)[libraryId] ?: return null
        val f = Community.download(ctx, source, e) { }
        ImportPreviewActivity.intent(ctx, Community.uriOf(ctx, f), e.name, e.id)
    }.getOrNull()
}
