// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package moe.shiomi.hometint.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import moe.shiomi.hometint.R
import moe.shiomi.hometint.app.CommunityFeature
import moe.shiomi.hometint.app.data.Community
import moe.shiomi.hometint.format.Search

/** The authors at the current source: ranked, searched on the device; each opens their page. */
class AuthorsActivity : ComposeActivity() {
    @Composable
    override fun Content() = CommunityFeature.Page(this) { AuthorsScreen(ActivityNav(this)) }
}

/** Ways the authors can be ranked (the server's names) and their labels. */
private val AUTHOR_SORTS = listOf(
    "popular" to R.string.community_sort_popular,
    "likes" to R.string.community_sort_likes,
    "downloads" to R.string.community_sort_downloads,
    "followers" to R.string.community_sort_followers,
    "libraries" to R.string.community_sort_libraries,
    "new" to R.string.community_sort_new,
)

/** m3 Lists: a leading avatar is 40 dp (md.comp.list.list-item.leading-avatar.size). */
private val AVATAR = 40.dp

@Composable
fun AuthorsScreen(nav: Nav) {
    val ctx = LocalContext.current
    val source = remember { Community.current(ctx) }
    if (source == null) {
        LaunchedEffect(Unit) { nav.back?.invoke() }
        return
    }
    var sort by rememberSaveable { mutableStateOf("popular") }
    var reload by remember { mutableIntStateOf(0) }
    val list by produceState<Result<List<Community.Author>>?>(null, sort, reload) {
        value = null
        value = withContext(Dispatchers.IO) { runCatching { Community.authors(ctx, source, sort) } }
    }
    val haystacks = remember(list) {
        list?.getOrNull().orEmpty().associate { it.login to Search.haystack(listOf(it.login, "@" + it.login, it.name)) }
    }

    /** One author: their name, user name and counts (the one ranked by first); opens their page. */
    @Composable
    fun AuthorRow(a: Community.Author, shapes: ListItemShapes) {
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
            leadingContent = { Monogram(a.who, AVATAR) },
            supportingContent = { Text((listOfNotNull(a.name?.let { "@" + a.login }) + counts).joinToString(" · ")) },
        ) { Text(a.who) }
    }

    SearchPage(
        title = stringResource(R.string.community_authors),
        hint = stringResource(R.string.community_authors_search),
        onBack = nav.back,
        results = { terms ->
            val found = list?.getOrNull().orEmpty().filter { Search.matches(terms, haystacks[it.login].orEmpty()) }
            if (found.isEmpty()) NoResults(stringResource(R.string.no_matching_authors))
            else LazyColumn(contentPadding = PaddingValues(horizontal = windowMargin(), vertical = Spacing.Space100)) {
                group(null, found.size, key = { found[it].login }, id = "found") { i, shapes -> AuthorRow(found[i], shapes) }
            }
        },
    ) {
        // The ranking first: the chips wrap rather than scroll, so none is cut off at the margin.
        item(contentType = "chips", key = "sort") {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.Space100), modifier = Modifier.padding(top = Spacing.Space100)) {
                AUTHOR_SORTS.forEach { (key, label) ->
                    FilterChip(shapes = FilterChipDefaults.shapes(), selected = sort == key, onClick = { sort = key },
                        label = { ChipLabel(stringResource(label)) }, leadingIcon = filterCheck(sort == key))
                }
            }
        }
        val r = list
        when {
            r == null -> item(contentType = "loading") {
                val loading = stringResource(R.string.loading)
                Box(Modifier.fillMaxWidth().padding(top = Spacing.Space700), contentAlignment = Alignment.Center) {
                    LoadingIndicator(Modifier.semantics { contentDescription = loading })
                }
            }
            r.isFailure -> item(contentType = "empty") {
                EmptyState(communityError(androidx.compose.ui.platform.LocalResources.current, r.exceptionOrNull()!!), R.drawable.ic_error, error = true) {
                    FilledTonalButton(shapes = ButtonDefaults.shapes(), onClick = { reload++ }) { Text(stringResource(R.string.retry)) }
                }
            }
            r.getOrThrow().isEmpty() -> item(contentType = "empty") { EmptyState(stringResource(R.string.no_matching_authors), R.drawable.ic_group) }
            else -> {
                val all = r.getOrThrow()
                group(null, all.size, key = { all[it].login }, id = "authors") { i, shapes -> AuthorRow(all[i], shapes) }
            }
        }
    }
}
