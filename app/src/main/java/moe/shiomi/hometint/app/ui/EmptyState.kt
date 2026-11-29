// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

// A page with nothing in it (or nothing it could show): an expressive shape, the page's symbol and one line.
package moe.shiomi.hometint.app.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.toPath
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.Morph
import kotlinx.coroutines.launch

/** The shape's size: the large FAB's container (m3 FAB specs, 96 dp), with its 36 dp icon. */
private val SHAPE_SIZE = 96.dp

/**
 * A page with nothing to show: a Material shape holding the page's [icon], then [text], then an optional [action] (a
 * button that fills the page). m3 Shape: abstract shapes belong on decorative, non-interactive UI; this one is
 * decorative (screen readers read the line). The shape morphs from a circle into a nine-sided cookie when the empty
 * state comes into view (shape morph for a change in what the page shows, on the expressive spatial spring) and then stays
 * still: a shape that keeps turning or morphing reads as progress (the loading indicator), which this isn't. With
 * animations off (developer options, accessibility) it shows the end at once. [error]: something went wrong rather
 * than nothing being there (error container colours).
 */
@Composable
fun EmptyState(text: String, icon: Int, error: Boolean = false, action: (@Composable () -> Unit)? = null) {
    val colors = MaterialTheme.colorScheme
    val container = if (error) colors.errorContainer else colors.primaryContainer
    val onContainer = if (error) colors.onErrorContainer else colors.onPrimaryContainer
    val morph = remember { Morph(MaterialShapes.Circle, MaterialShapes.Cookie9Sided) }
    val progress = remember { Animatable(0f) }
    val shown = remember { Animatable(0f) }
    val spatial = MaterialTheme.motionScheme.slowSpatialSpec<Float>()
    val effects = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
    // (Started once the window has animated in: before that the activity doesn't draw, and the morph would be over
    // unseen. An empty state that appears later, after the last item went, starts at once.)
    val entered = LocalEntered.current
    LaunchedEffect(entered) {
        if (!entered) return@LaunchedEffect
        launch { progress.animateTo(1f, spatial) }
        shown.animateTo(1f, effects)
    }
    Column(
        Modifier.fillMaxWidth().padding(top = Spacing.Space700, start = Spacing.Space200, end = Spacing.Space200),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.size(SHAPE_SIZE).drawWithCache {
                val path = Path()
                val scale = Matrix().apply { scale(size.width, size.height) }
                onDrawBehind {
                    path.rewind()
                    // (The spring overshoots; the shapes don't go past the cookie.)
                    morph.toPath(progress.value.coerceIn(0f, 1f), path)
                    path.transform(scale)
                    drawPath(path, container)
                }
            },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painterResource(icon), contentDescription = null, tint = onContainer,
                modifier = Modifier.size(FloatingActionButtonDefaults.LargeIconSize).graphicsLayer { alpha = shown.value },
            )
        }
        Text(
            text, style = MaterialTheme.typography.bodyLarge, color = colors.onSurfaceVariant, textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = Spacing.Space300).semantics { liveRegion = LiveRegionMode.Polite },
        )
        if (action != null) Box(Modifier.padding(top = Spacing.Space300)) { action() }
    }
}
