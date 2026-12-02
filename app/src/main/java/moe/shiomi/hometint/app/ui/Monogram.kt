// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
package moe.shiomi.hometint.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp

/**
 * A person's picture where none is kept: the first letter of how they are shown, on a primary-container circle (as on
 * the community's web pages). Decorative: their name is said next to it.
 */
@Composable
fun Monogram(shown: String, size: Dp, style: TextStyle = MaterialTheme.typography.titleMedium) {
    val name = shown.removePrefix("@")
    val first = if (name.isEmpty()) "?" else String(Character.toChars(name.codePointAt(0))).uppercase()
    Box(
        Modifier.size(size).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer).clearAndSetSemantics {},
        contentAlignment = Alignment.Center,
    ) { Text(first, style = style, color = MaterialTheme.colorScheme.onPrimaryContainer) }
}
