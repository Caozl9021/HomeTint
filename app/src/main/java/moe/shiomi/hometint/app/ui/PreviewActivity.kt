// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package moe.shiomi.hometint.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import moe.shiomi.hometint.R
import moe.shiomi.hometint.app.Theming
import moe.shiomi.hometint.app.UiPrefs
import moe.shiomi.hometint.app.data.AppEntry
import moe.shiomi.hometint.app.data.Apps
import moe.shiomi.hometint.app.data.Previews
import moe.shiomi.hometint.app.data.Store
import moe.shiomi.hometint.core.Rules

/**
 * Every app's icon at once, as HomeTint draws them now: its Monet icons (light or dark, as the launcher colours them
 * in each mode) or its colour icons (those of the applied libraries and the ones set app by app, else the app's own),
 * so a change can be judged together before it reaches the launcher. Tapping an icon opens that app's page to change
 * it; the preview follows when coming back.
 */
class PreviewActivity : ComposeActivity() {
    override val dest get() = Dest.Preview

    @Composable
    override fun Content() = PreviewScreen(ActivityNav(this))
}

private class PreviewData(val apps: List<AppEntry>, val rules: Rules, val colors: Map<String, String>, val revision: Long)

@Composable
fun PreviewScreen(nav: Nav) {
    val ctx = LocalContext.current
    val tick = Store.tick.intValue
    val resumed = LocalResumeCount.current
    val data by produceState<PreviewData?>(null, tick, resumed) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val c = Store.config
                PreviewData(Apps.load(ctx), Store.previewRules(c), Store.colorMap(c, null), Store.revision)
            }.getOrNull()
        }
    }
    var color by rememberSaveable { mutableStateOf(false) }
    val appDark = isDark()
    var dark by rememberSaveable { mutableStateOf(appDark) }
    Page(title = stringResource(R.string.home_preview), onBack = nav.back) {
        // Monet or colour icons; Monet ones in light or dark (the colour icons look the same in both).
        group(null, if (color) 1 else 2, id = "choices") { i, shapes ->
            if (i == 0) {
                ChoiceRow(
                    stringResource(R.string.pack_style), shapes,
                    listOf(false to stringResource(R.string.section_mono), true to stringResource(R.string.section_color)),
                    color,
                ) { color = it }
            } else {
                ChoiceRow(
                    stringResource(R.string.theme), shapes,
                    listOf(false to stringResource(R.string.theme_light), true to stringResource(R.string.theme_dark)),
                    dark,
                ) { dark = it }
            }
        }
        item(contentType = "preview") {
            // The icons on the list items' colour, in the scheme of the mode they are shown for.
            val showDark = !color && dark
            val scheme = remember(showDark, UiPrefs.colorMode, UiPrefs.style) { Theming.scheme(ctx, showDark, UiPrefs.colorMode, UiPrefs.style) }
            MaterialExpressiveTheme(colorScheme = scheme) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .padding(top = Spacing.Space200)
                        .clip(MaterialTheme.shapes.extraLarge)
                        .background(MaterialTheme.colorScheme.surfaceBright),
                ) {
                    val d = data
                    if (d == null) {
                        LoadingIndicator(Modifier.align(Alignment.Center).padding(Spacing.Space700))
                        return@Box
                    }
                    BoxWithConstraints(Modifier.fillMaxWidth().padding(vertical = Spacing.Space200)) {
                        // As many columns as fit cells of the launcher's size (80 dp), at least four as on phones.
                        val columns = maxOf(4, (maxWidth / CELL).toInt())
                        val cell = maxWidth / columns
                        Column(verticalArrangement = Arrangement.spacedBy(Spacing.Space100)) {
                            for (row in d.apps.chunked(columns)) {
                                Row {
                                    for (e in row) {
                                        IconCell(e, d, color, showDark, Modifier.width(cell)) {
                                            nav.open(Dest.AppDetail(e.component.flattenToString()))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** One app: its icon and name, a single stop for screen readers ("Gmail", double-tap to edit) that opens its page. */
@Composable
private fun IconCell(e: AppEntry, d: PreviewData, color: Boolean, dark: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val ctx = LocalContext.current
    val size = LocalResources.current.getDimensionPixelSize(R.dimen.list_icon)
    Column(
        modifier
            .clip(MaterialTheme.shapes.medium)
            .clickable(onClickLabel = stringResource(R.string.edit), role = Role.Button, onClick = onClick)
            .padding(vertical = Spacing.Space100),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (color) {
            PreviewImage("color:${e.activityTarget}:${d.revision}", Spacing.Space700) { Previews.colorIcon(ctx, e, d.colors, size) }
        } else {
            // Its Monet icon, else (no glyph: the launcher keeps it) its own icon.
            PreviewImage("app:${e.activityTarget}:${d.revision}:$dark", Spacing.Space700, { Previews.drawerIcon(ctx, e, size) }) {
                Previews.forApp(ctx, e, d.rules, size, dark).bitmap
            }
        }
        Text(
            e.label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = Spacing.Space50, start = Spacing.Space50, end = Spacing.Space50),
        )
    }
}

/** A launcher cell's width. */
private val CELL = 80.dp
