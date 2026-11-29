// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

// A page with nothing in it (or nothing it could show): an expressive shape, the page's symbol and one line.
package moe.shiomi.hometint.app.ui

import androidx.compose.foundation.background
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
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/** The shape's size: the large FAB's container (m3 FAB specs, 96 dp), with its 36 dp icon. */
private val SHAPE_SIZE = 96.dp

/**
 * A page with nothing to show: a Material shape holding the page's [icon], then [text], then an optional [action] (a
 * button that fills the page). m3 Shape: abstract shapes belong on decorative, non-interactive UI; this one is
 * decorative (screen readers read the line). Still, and there at once: the owner found the entrance morph late and
 * abrupt, and a moving shape reads as progress. [error]: something went wrong rather than nothing being there (error
 * container colours).
 */
@Composable
fun EmptyState(text: String, icon: Int, error: Boolean = false, action: (@Composable () -> Unit)? = null) {
    val colors = MaterialTheme.colorScheme
    val container = if (error) colors.errorContainer else colors.primaryContainer
    val onContainer = if (error) colors.onErrorContainer else colors.onPrimaryContainer
    Column(
        Modifier.fillMaxWidth().padding(top = Spacing.Space700, start = Spacing.Space200, end = Spacing.Space200),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(SHAPE_SIZE).background(container, MaterialShapes.Cookie9Sided.toShape()), contentAlignment = Alignment.Center) {
            Icon(painterResource(icon), contentDescription = null, tint = onContainer, modifier = Modifier.size(FloatingActionButtonDefaults.LargeIconSize))
        }
        Text(
            text, style = MaterialTheme.typography.bodyLarge, color = colors.onSurfaceVariant, textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = Spacing.Space300).semantics { liveRegion = LiveRegionMode.Polite },
        )
        if (action != null) Box(Modifier.padding(top = Spacing.Space300)) { action() }
    }
}
