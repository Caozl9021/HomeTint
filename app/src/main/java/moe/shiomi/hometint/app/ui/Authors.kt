// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package moe.shiomi.hometint.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import moe.shiomi.hometint.R
import moe.shiomi.hometint.app.CommunityFeature
import moe.shiomi.hometint.app.data.Community

/** Ways the authors can be ranked (the server's names) and their labels. */
internal val AUTHOR_SORTS = listOf(
    "popular" to R.string.community_sort_popular,
    "likes" to R.string.community_sort_likes,
    "downloads" to R.string.community_sort_downloads,
    "followers" to R.string.community_sort_followers,
    "libraries" to R.string.community_sort_libraries,
    "new" to R.string.community_sort_new,
)

/** The authors' ranking, as chips that wrap rather than scroll, so none is cut off at the margin. */
internal fun LazyListScope.authorSorts(sort: String, onSort: (String) -> Unit) {
    item(contentType = "chips", key = "authors:sort") {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.Space100), modifier = Modifier.padding(top = Spacing.Space100)) {
            AUTHOR_SORTS.forEach { (key, label) ->
                FilterChip(shapes = FilterChipDefaults.shapes(), selected = sort == key, onClick = { onSort(key) },
                    label = { ChipLabel(stringResource(label)) }, leadingIcon = filterCheck(sort == key))
            }
        }
    }
}

/** One author: their name, user name and counts (the one ranked by first); opens their page. */
@Composable
internal fun AuthorRow(a: Community.Author, sort: String, source: String, shapes: ListItemShapes) {
    val ctx = LocalContext.current
    val counts = buildList {
        when (sort) {
            "downloads" -> add(pluralStringResource(R.plurals.community_downloads, a.downloads.toInt().coerceAtLeast(0), a.downloads))
            "followers" -> add(pluralStringResource(R.plurals.community_followers, a.followers, a.followers))
            "libraries" -> add(pluralStringResource(R.plurals.library_count, a.libraries, a.libraries))
            else -> add(pluralStringResource(R.plurals.community_likes, a.likes, a.likes))
        }
        if (sort != "libraries") add(pluralStringResource(R.plurals.library_count, a.libraries, a.libraries))
    }
    SegmentedListItem(
        verticalAlignment = listItemAlignment(),
        onClick = { CommunityFeature.author(ctx, a.login) },
        shapes = shapes,
        colors = segmentedColors(),
        leadingContent = { CommunityAvatar(a.who, a.avatar, LIST_AVATAR, source = source) },
        supportingContent = { Text((listOfNotNull(a.name?.let { "@" + a.login }) + counts).joinToString(" · ")) },
    ) { Text(a.who) }
}
