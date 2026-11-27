// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package io.github.shiomimio.hometint.app.ui

import android.content.Context
import android.content.Intent
import android.graphics.drawable.BitmapDrawable
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.SmallExtendedFloatingActionButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import io.github.shiomimio.hometint.R
import io.github.shiomimio.hometint.app.data.Libraries
import io.github.shiomimio.hometint.app.data.Previews

/**
 * A library zip before it is installed: its info, how many apps here it covers, and every icon (Monet icons drawn
 * in the theme's colours, colour icons as they are). Nothing is stored until Install.
 */
class ImportPreviewActivity : ComposeActivity() {
    private var installing = false

    @Composable
    override fun Content() {
        val uri = intent.data
        if (uri == null) {
            finish()
            return
        }
        ImportPreviewScreen(ActivityNav(this), uri, intent.getStringExtra(EXTRA_NAME).orEmpty()) {
            installing = true
            finish()
        }
    }

    override fun onDestroy() {
        // Left without installing: the copy in the cache goes (a rotation keeps it for the next instance).
        if (isFinishing && !installing) Inspections.drop(intent.data)
        super.onDestroy()
    }

    companion object {
        const val EXTRA_NAME = "name"

        fun open(ctx: Context, uri: Uri, fallbackName: String) {
            ctx.startActivity(Intent(ctx, ImportPreviewActivity::class.java).setData(uri).putExtra(EXTRA_NAME, fallbackName)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
        }
    }
}

/** Inspected zips by address, so a rotation doesn't copy and read the zip again. */
private object Inspections {
    private val map = HashMap<String, Result<Libraries.Inspection>>()

    @Synchronized
    fun get(ctx: Context, uri: Uri, name: String): Result<Libraries.Inspection> {
        map[uri.toString()]?.let { return it }
        val r = runCatching { Libraries.inspect(ctx, uri, name) }
        // (A failure isn't kept: opening the same file again tries again.)
        if (r.isSuccess) map[uri.toString()] = r
        return r
    }

    @Synchronized
    fun drop(uri: Uri?) {
        map.remove(uri.toString())?.getOrNull()?.file?.delete()
    }

    /** Handed to install (which deletes the copy when it is done). */
    @Synchronized
    fun take(uri: Uri) {
        map.remove(uri.toString())
    }
}

@Composable
fun ImportPreviewScreen(nav: Nav, uri: Uri, fallbackName: String, installed: () -> Unit) {
    val ctx = LocalContext.current
    val result by produceState<Result<Libraries.Inspection>?>(null, uri) {
        value = withContext(Dispatchers.IO) { Inspections.get(ctx.applicationContext, uri, fallbackName) }
    }
    val s = result?.getOrNull()
    val busy = Libraries.Task.running
    val loading = stringResource(R.string.loading)
    val install = stringResource(R.string.install)
    // Cells per row from the pane's width: 64 dp images with 8 dp between them inside the margins.
    val width = LocalConfiguration.current.screenWidthDp - 2 * windowMargin().value.toInt()
    val columns = maxOf(4, (width + 8) / 72)

    Page(
        title = s?.name ?: stringResource(R.string.import_title),
        onBack = nav.back,
        fabSpace = true,
        fab = {
            if (s != null && !busy) SmallExtendedFloatingActionButton(
                text = { Text(install) },
                icon = { Icon(painterResource(R.drawable.ic_download), contentDescription = install) },
                onClick = {
                    Inspections.take(uri)
                    Libraries.Task.install(ctx, s)
                    installed()
                },
            )
        },
    ) {
        val r = result
        if (r == null) {
            item(contentType = "loading") {
                Box(Modifier.fillMaxWidth().padding(top = Spacing.Space700), contentAlignment = Alignment.Center) {
                    LoadingIndicator(Modifier.semantics { contentDescription = loading })
                }
            }
            return@Page
        }
        if (s == null) {
            val e = r.exceptionOrNull()
            item(contentType = "empty") {
                NoResults(stringResource(if (e is Libraries.NoIconsException) R.string.import_no_icons else R.string.import_failed))
            }
            return@Page
        }
        // Info: what it is and who made it, what it holds, what it covers here.
        val rows = buildList<Pair<Int, String>> {
            if (s.meta.author.isNotEmpty()) add(R.string.library_author to s.meta.author)
            if (s.meta.version.isNotEmpty()) add(R.string.library_version to s.meta.version)
            if (s.meta.description.isNotEmpty()) add(R.string.library_description to s.meta.description)
        }
        group(null, rows.size + 1, id = "info") { i, shapes ->
            if (i < rows.size) {
                SegmentedListItem(shapes = shapes, colors = segmentedColors(), verticalAlignment = listItemAlignment(),
                    supportingContent = { Text(rows[i].second) }) { Text(stringResource(rows[i].first)) }
            } else {
                val parts = buildList {
                    if (s.mono.isNotEmpty()) add(pluralStringResource(R.plurals.mono_count, s.mono.size, s.mono.size))
                    if (s.color.isNotEmpty()) add(pluralStringResource(R.plurals.color_count, s.color.size, s.color.size))
                }
                SegmentedListItem(
                    shapes = shapes, colors = segmentedColors(), verticalAlignment = listItemAlignment(),
                    leadingContent = s.cover?.let { path ->
                        {
                            PreviewImage("zipc:${s.file.name}:$path", Spacing.Space700) { Libraries.thumbnail(s.file, path, 256) }
                        }
                    },
                    supportingContent = { Text(pluralStringResource(R.plurals.covers_apps, s.matched, s.matched)) },
                ) { Text(parts.joinToString(" · ")) }
            }
        }
        fun grid(header: Int, list: List<Libraries.Entry>, color: Boolean) {
            if (list.isEmpty()) return
            item(contentType = "header", key = "h$header") { GroupHeader(ctx.getString(header)) }
            items(list.chunked(columns), contentType = { "row" }, key = { "r$header:" + it.first().path }) { row ->
                Row(Modifier.fillMaxWidth().padding(vertical = Spacing.Space50), horizontalArrangement = Arrangement.spacedBy(Spacing.Space100)) {
                    row.forEach { e -> Cell(s, e, color) }
                }
            }
        }
        grid(R.string.section_mono, s.mono, false)
        grid(R.string.section_color, s.color, true)
    }
}

@Composable
private fun Cell(s: Libraries.Inspection, e: Libraries.Entry, color: Boolean) {
    val ctx = LocalContext.current
    val px = (64 * ctx.resources.displayMetrics.density).toInt()
    // (Named for screen readers: the app or file it is for.)
    Box(Modifier.size(64.dp)) {
        PreviewImage("zip:${s.file.name}:${e.path}", 64.dp, description = e.name) {
            val b = Libraries.thumbnail(s.file, e.path, if (color) px else 432) ?: return@PreviewImage null
            if (color) b else Previews.themed(ctx, BitmapDrawable(ctx.resources, b), px)
        }
    }
}
