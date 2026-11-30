// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
package moe.shiomi.hometint.app

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import androidx.annotation.WorkerThread
import androidx.core.content.FileProvider
import java.io.File
import moe.shiomi.hometint.app.data.Backup

/**
 * Settings moving over to the other edition: a backup of everything (Backup), handed to the other edition's Settings,
 * which restores it with Undo. The way in there ([ENTRY]) only opens to apps signed with HomeTint's key (a signature
 * permission both editions declare), so no other app can replace settings this way. Icon packs stay with the edition
 * that made them (each signs its packs with a key of its own).
 */
object MoveSettings {
    /** The other edition's way in: an alias of its Settings, behind the signature permission. */
    const val ENTRY = "moe.shiomi.hometint.app.ui.MoveIn"

    /** Opens the other edition's Settings with a fresh backup of this one's, readable by it alone. */
    @WorkerThread
    fun intent(ctx: Context): Intent {
        // (In the folder FileProvider shares; replaced each time.)
        val dir = File(ctx.cacheDir, "shared/move").apply { deleteRecursively(); mkdirs() }
        val file = File(dir, "hometint-backup.zip")
        file.outputStream().use { Backup.export(it) }
        val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".files", file)
        return Intent(Intent.ACTION_VIEW).setComponent(ComponentName(Edition.OTHER, ENTRY))
            .setDataAndType(uri, "application/zip")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    }
}
