// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package moe.shiomi.hometint.app.ui

import android.app.WallpaperManager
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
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
import moe.shiomi.hometint.app.data.AppEntry
import moe.shiomi.hometint.app.data.Apps
import moe.shiomi.hometint.app.data.Previews
import moe.shiomi.hometint.app.data.Store
import moe.shiomi.hometint.core.Rules

/**
 * Every app's home-screen icon at once, as HomeTint draws them now, on the wallpaper's colours: how a change looks
 * together before it reaches the launcher. (Apps can't read the wallpaper picture itself since Android 13; its colours
 * are open to every app.)
 */
class PreviewActivity : ComposeActivity() {
    override val dest get() = Dest.Preview

    @Composable
    override fun Content() = PreviewScreen(ActivityNav(this))
}

private class PreviewData(val apps: List<AppEntry>, val rules: Rules, val revision: Long)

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
    // The wallpaper's main colours, top to bottom (the first alone when it has one).
    val wallpaper = remember(resumed) {
        runCatching { WallpaperManager.getInstance(ctx).getWallpaperColors(WallpaperManager.FLAG_SYSTEM) }.getOrNull()
    }
    val stops = listOfNotNull(wallpaper?.primaryColor, wallpaper?.secondaryColor, wallpaper?.tertiaryColor)
        .map { Color(it.toArgb()) }.ifEmpty { listOf(MaterialTheme.colorScheme.primaryContainer) }
    val loading = stringResource(R.string.loading)
    Page(title = stringResource(R.string.home_preview), onBack = nav.back) {
        item(contentType = "preview") {
            val d = data
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(top = Spacing.Space100)
                    .clip(MaterialTheme.shapes.extraLarge)
                    .background(if (stops.size > 1) Brush.verticalGradient(stops) else Brush.linearGradient(stops + stops)),
            ) {
                if (d == null) {
                    LoadingIndicator(Modifier.align(Alignment.Center).padding(Spacing.Space700))
                    return@Box
                }
                BoxWithConstraints(Modifier.fillMaxWidth().padding(vertical = Spacing.Space200)) {
                    // As many columns as fit cells of the launcher's size (80 dp), at least four as on phones.
                    val columns = maxOf(4, (maxWidth / CELL).toInt())
                    val cell = maxWidth / columns
                    val rows = d.apps.chunked(columns)
                    Column(verticalArrangement = Arrangement.spacedBy(Spacing.Space200)) {
                        for ((i, row) in rows.withIndex()) {
                            // Labels in white or black, whichever contrasts more with the colour behind this row
                            // (WCAG contrast ratios: equal at a relative luminance of about 0.179).
                            val behind = colourAt(stops, (i + 0.5f) / rows.size)
                            val label = if ((behind.luminance() + 0.05f) / 0.05f > 1.05f / (behind.luminance() + 0.05f)) Color.Black else Color.White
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

/** The colour of a top-to-bottom gradient through [stops] at [f] (0 top, 1 bottom). */
private fun colourAt(stops: List<Color>, f: Float): Color {
    if (stops.size == 1) return stops[0]
    val x = f.coerceIn(0f, 1f) * (stops.size - 1)
    val i = x.toInt().coerceAtMost(stops.size - 2)
    return lerp(stops[i], stops[i + 1], x - i)
}

/** A launcher cell's width. */
private val CELL = 80.dp
