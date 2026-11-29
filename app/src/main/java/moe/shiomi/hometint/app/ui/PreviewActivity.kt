// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package moe.shiomi.hometint.app.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import moe.shiomi.hometint.R
import moe.shiomi.hometint.app.LauncherBridge
import moe.shiomi.hometint.app.data.AppEntry
import moe.shiomi.hometint.app.data.Apps
import moe.shiomi.hometint.app.data.Previews
import moe.shiomi.hometint.app.data.Store
import moe.shiomi.hometint.core.Rules

/**
 * Every app's home-screen icon at once, as HomeTint draws them now: how a change looks together before it reaches the
 * launcher. Behind them the home screen's own wallpaper, which the module reads inside the launcher (apps can't read
 * it since Android 13); a plain card when there is none to show (a live wallpaper, the module not loaded there).
 */
class PreviewActivity : ComposeActivity() {
    override val dest get() = Dest.Preview

    @Composable
    override fun Content() = PreviewScreen(ActivityNav(this))
}

private class PreviewData(val apps: List<AppEntry>, val rules: Rules, val revision: Long)

/** The wallpaper behind the icons: the picture, the colour of its bottom edge (below it), the label colour on it. */
private class Wallpaper(val image: ImageBitmap, val below: Color, val label: Color)

@Composable
fun PreviewScreen(nav: Nav) {
    val ctx = LocalContext.current
    val tick = Store.tick.intValue
    val resumed = LocalResumeCount.current
    val data by produceState<PreviewData?>(null, tick, resumed) {
        value = withContext(Dispatchers.IO) {
            runCatching { PreviewData(Apps.load(ctx), Store.previewRules(), Store.revision) }.getOrNull()
        }
    }
    val width = LocalResources.current.displayMetrics.widthPixels
    val wallpaper by produceState<Wallpaper?>(null, resumed) {
        value = withContext(Dispatchers.IO) { LauncherBridge.wallpaper(ctx, width)?.let(::wallpaperOf) }
    }
    val wp = wallpaper
    val loading = stringResource(R.string.loading)
    Page(title = stringResource(R.string.home_preview), onBack = nav.back) {
        item(contentType = "preview") {
            val d = data
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(top = Spacing.Space100)
                    .clip(MaterialTheme.shapes.extraLarge)
                    .background(wp?.below ?: MaterialTheme.colorScheme.surfaceBright),
            ) {
                // (Fitted to the width and anchored at the top, like the home screen; a longer list continues on the
                // colour of its bottom edge.)
                if (wp != null) {
                    Image(wp.image, contentDescription = null, contentScale = ContentScale.FillWidth, alignment = Alignment.TopCenter,
                        modifier = Modifier.matchParentSize())
                }
                if (d == null) {
                    LoadingIndicator(Modifier.align(Alignment.Center).padding(Spacing.Space700))
                    return@Box
                }
                BoxWithConstraints(Modifier.fillMaxWidth().padding(vertical = Spacing.Space200)) {
                    // As many columns as fit cells of the launcher's size (80 dp), at least four as on phones.
                    val columns = maxOf(4, (maxWidth / CELL).toInt())
                    val cell = maxWidth / columns
                    val rows = d.apps.chunked(columns)
                    val label = wp?.label ?: MaterialTheme.colorScheme.onSurface
                    Column(verticalArrangement = Arrangement.spacedBy(Spacing.Space200)) {
                        for (row in rows) {
                            Row {
                                for (e in row) HomeCell(e, d, label, Modifier.width(cell))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeCell(e: AppEntry, d: PreviewData, label: Color, modifier: Modifier) {
    val ctx = LocalContext.current
    val size = LocalResources.current.getDimensionPixelSize(R.dimen.list_icon)
    // One stop per app for screen readers, read by its name once (the label below the icon names it).
    Column(modifier.semantics(mergeDescendants = true) {}, horizontalAlignment = Alignment.CenterHorizontally) {
        // Its Monet icon, else (no glyph: the launcher keeps it) its own icon.
        PreviewImage("app:${e.activityTarget}:${d.revision}:false", Spacing.Space700, { Previews.drawerIcon(ctx, e, size) }) {
            Previews.forApp(ctx, e, d.rules, size).bitmap
        }
        Text(
            e.label,
            style = MaterialTheme.typography.labelMedium,
            color = label,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = Spacing.Space50, start = Spacing.Space50, end = Spacing.Space50),
        )
    }
}

/**
 * [b] as the background: labels in white or black, whichever contrasts more with the picture's average colour (WCAG
 * contrast ratios: equal at a relative luminance of about 0.179), and the colour of its bottom edge for below it.
 */
private fun wallpaperOf(b: Bitmap): Wallpaper {
    val average = Color(Bitmap.createScaledBitmap(b, 1, 1, true).getPixel(0, 0))
    val edge = maxOf(1, b.height / 20)
    val bottom = Color(Bitmap.createScaledBitmap(Bitmap.createBitmap(b, 0, b.height - edge, b.width, edge), 1, 1, true).getPixel(0, 0))
    val l = average.luminance()
    val label = if ((l + 0.05f) / 0.05f > 1.05f / (l + 0.05f)) Color.Black else Color.White
    return Wallpaper(b.asImageBitmap(), bottom, label)
}

/** A launcher cell's width. */
private val CELL = 80.dp
