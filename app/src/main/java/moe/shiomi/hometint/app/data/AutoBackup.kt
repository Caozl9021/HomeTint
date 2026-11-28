// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
package moe.shiomi.hometint.app.data

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.DocumentsContract
import android.util.Log
import androidx.annotation.WorkerThread
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import java.util.concurrent.Executors

/**
 * A backup kept up to date in a folder the user chose (the system's folder picker; the permission is kept): after each
 * change, [NAME] there is written again (the same file a manual backup writes), so settings come back after a reinstall
 * or a move to a new package with Restore settings.
 */
object AutoBackup {
    private const val TAG = "HomeTint"
    private const val PREFS = "auto_backup"
    const val NAME = "hometint-backup.zip"
    private const val DELAY_MS = 5_000L

    private val main = Handler(Looper.getMainLooper())
    private val io = Executors.newSingleThreadExecutor()
    // (The application itself: it lives as long as the process.)
    private var app: Application? = null

    /** The last write failed (the folder is gone, or its permission was taken back). */
    var failed by mutableStateOf(false)
        private set

    /** The chosen folder's name, for the settings row. */
    var folderName by mutableStateOf<String?>(null)
        private set

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun folder(ctx: Context): Uri? = prefs(ctx).getString("tree", null)?.let(Uri::parse)

    fun start(ctx: Context) {
        val c = ctx.applicationContext as Application
        app = c
        failed = prefs(c).getBoolean("failed", false)
        folderName = prefs(c).getString("name", null)
        Store.observe { schedule() }
    }

    /** Backs up into folder [tree] (from the folder picker) from now on, starting now. */
    fun enable(ctx: Context, tree: Uri) {
        val c = ctx.applicationContext
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        runCatching { c.contentResolver.takePersistableUriPermission(tree, flags) }
        folder(c)?.takeIf { it != tree }?.let { old -> runCatching { c.contentResolver.releasePersistableUriPermission(old, flags) } }
        val name = runCatching { displayName(c, DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))) }.getOrNull()
        prefs(c).edit { putString("tree", tree.toString()); putString("name", name); putBoolean("failed", false) }
        folderName = name
        failed = false
        main.removeCallbacks(task)
        io.execute { write(c) }
    }

    fun disable(ctx: Context) {
        val c = ctx.applicationContext
        folder(c)?.let { runCatching { c.contentResolver.releasePersistableUriPermission(it, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION) } }
        prefs(c).edit { clear() }
        folderName = null
        failed = false
    }

    private val task = Runnable { app?.let { c -> io.execute { write(c) } } }

    private fun schedule() {
        val c = app ?: return
        if (folder(c) == null) return
        main.removeCallbacks(task)
        main.postDelayed(task, DELAY_MS)
    }

    @WorkerThread
    private fun write(ctx: Context) {
        val tree = folder(ctx) ?: return
        val ok = runCatching {
            val resolver = ctx.contentResolver
            val parent = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
            val doc = find(ctx, tree, parent) ?: DocumentsContract.createDocument(resolver, parent, "application/zip", NAME)
                ?: error("couldn't create the file")
            // ("wt": the file written anew, not appended to or left longer than the new backup.)
            resolver.openOutputStream(doc, "wt")?.use { Backup.export(it) } ?: error("no stream")
        }.onFailure { Log.w(TAG, "auto backup failed", it) }.isSuccess
        if (ok) Log.i(TAG, "auto backup written")
        prefs(ctx).edit { putBoolean("failed", !ok) }
        main.post { failed = !ok }
    }

    /** The backup file already in the folder, if any (the first child named [NAME]). */
    private fun find(ctx: Context, tree: Uri, parent: Uri): Uri? {
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, DocumentsContract.getDocumentId(parent))
        ctx.contentResolver.query(children, arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME),
            null, null, null)?.use { c ->
            while (c.moveToNext()) {
                if (c.getString(1) == NAME) return DocumentsContract.buildDocumentUriUsingTree(tree, c.getString(0))
            }
        }
        return null
    }

    private fun displayName(ctx: Context, doc: Uri): String? =
        ctx.contentResolver.query(doc, arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
}
