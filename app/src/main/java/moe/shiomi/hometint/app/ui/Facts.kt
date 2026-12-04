// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
package moe.shiomi.hometint.app.ui

import android.icu.text.ListFormatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import java.text.NumberFormat
import java.util.Locale

/*
 * Text made of several facts, instead of one run joined by dots. Like things (counts of icons, contacts, ways to
 * support) make one phrase, listed the way the language lists them ("118 Monet icons and 4 color icons", "118 个莫奈图标和
 * 4 个彩色图标"); facts of different kinds go one per line; a detail of one fact goes after it in brackets
 * (R.string.value_detail).
 */

/** [items] as one phrase in the shown language's own list form; empty when there are none. */
@Composable
fun listPhrase(items: List<String>): String = listPhrase(LocalConfiguration.current.locales[0], items)

fun listPhrase(locale: Locale, items: List<String>): String = when (items.size) {
    0 -> ""
    1 -> items[0]
    else -> ListFormatter.getInstance(locale).format(items)
}

/** Each fact on a line of its own (missing or empty ones left out). */
fun lines(vararg facts: String?): String = lines(facts.asList())

fun lines(facts: List<String?>): String = facts.filterNot { it.isNullOrEmpty() }.joinToString("\n")

/**
 * Figures, each number over what it counts (m3 type scale: a title for the number, body text in the variant colour for
 * its label), read as one ("5 Libraries"). Two to a row in equal columns, so they line up the same in every language
 * and text size (four in a row left the last one alone on a second row where the words are long).
 */
@Composable
fun Figures(figures: List<Pair<Long, Int>>, modifier: Modifier = Modifier) {
    val locale = LocalConfiguration.current.locales[0]
    val format = remember(locale) { NumberFormat.getIntegerInstance(locale) }
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(Spacing.Space200), verticalArrangement = Arrangement.spacedBy(Spacing.Space150),
        maxItemsInEachRow = 2) {
        figures.forEach { (value, label) ->
            Column(Modifier.weight(1f).semantics(mergeDescendants = true) {}) {
                Text(format.format(value), style = MaterialTheme.typography.titleLarge)
                Text(stringResource(label), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
