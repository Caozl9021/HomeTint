// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
package moe.shiomi.hometint.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import moe.shiomi.hometint.R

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

/**
 * Where no one is named (an anonymous review): the person symbol on a neutral circle the size of a picture, so it lines
 * up with the pictures and monograms beside it (a bare symbol in a picture-sized box sat further in and lower than
 * them). Decorative: "Anonymous" is said next to it.
 */
@Composable
fun AnonymousAvatar(size: Dp) {
    Box(
        Modifier.size(size).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHighest).clearAndSetSemantics {},
        contentAlignment = Alignment.Center,
    ) { Icon(painterResource(R.drawable.ic_person), contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(Spacing.Space300)) }
}
