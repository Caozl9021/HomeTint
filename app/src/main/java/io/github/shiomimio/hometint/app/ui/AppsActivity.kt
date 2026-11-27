// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package io.github.shiomimio.hometint.app.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.AppBarWithSearch
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.SearchBarDefaults
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.material3.rememberContainedSearchBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import io.github.shiomimio.hometint.R
import io.github.shiomimio.hometint.app.data.AppEntry
import io.github.shiomimio.hometint.app.data.Apps
import io.github.shiomimio.hometint.app.data.Previews
import io.github.shiomimio.hometint.app.data.Sources
import io.github.shiomimio.hometint.app.data.Store
import io.github.shiomimio.hometint.core.Resolver
import io.github.shiomimio.hometint.core.Rules

/** All launcher apps with their home-screen icon; also used to pick an app to borrow a layer from. */
class AppsActivity : ComposeActivity() {
    override val dest get() = if (intent.getBooleanExtra(EXTRA_PICK, false)) null else Dest.Apps

    @Composable
    override fun Content() {
        val pick = intent.getBooleanExtra(EXTRA_PICK, false)
        AppsScreen(ActivityNav(this), pick) { component ->
            setResult(Activity.RESULT_OK, Intent().putExtra(EXTRA_COMPONENT, component))
            finish()
        }
    }

    companion object {
        const val EXTRA_PICK = "pick"
        const val EXTRA_COMPONENT = "component"
    }
}

private class AppItem(val entry: AppEntry, val source: Resolver.Source, val custom: Boolean, val scale: Float)

private enum class AppFilter(val label: Int) {
    ALL(R.string.filter_all), CUSTOM(R.string.filter_custom), NATIVE(R.string.stage_native),
    LIBRARY(R.string.stage_library), SYSTEM(R.string.stage_system), GENERATED(R.string.stage_generated),
    ORIGINAL(R.string.source_art),
}

private class AppsData(val items: List<AppItem>, val rules: Rules, val revision: Long)

/** [pick]: choose an app with its own monochrome layer and hand its component to [onPick]. */
@Composable
fun AppsScreen(nav: Nav, pick: Boolean = false, onPick: (String) -> Unit = {}) {
    val ctx = LocalContext.current
    val tick = Store.tick.intValue
    // Again on every return to the page: apps may have been installed or removed meanwhile (cheap when not).
    val resumed = LocalResumeCount.current
    val data by produceState<AppsData?>(null, tick, localeKey(), resumed) {
        value = withContext(Dispatchers.IO) { runCatching { loadApps(ctx, pick) }.getOrNull() }
    }
    var filter by rememberSaveable { mutableStateOf(AppFilter.ALL) }
    val text = rememberTextFieldState()
    val searchState = rememberContainedSearchBarState()
    SearchShortcutEffect(searchState)
    val scope = rememberCoroutineScope()
    val scrollBehavior = SearchBarDefaults.enterAlwaysSearchBarScrollBehavior()
    val (colors, expandedColors) = searchBarColors(searchState)
    val hint = stringResource(if (pick) R.string.pick_app else R.string.search_apps)
    val loading = stringResource(R.string.loading)
    val open: (AppItem) -> Unit = { item ->
        if (pick) onPick(item.entry.component.flattenToString()) else nav.open(Dest.AppDetail(item.entry.component.flattenToString()))
    }
    val inputField = @Composable {
        SearchBarDefaults.InputField(
            textFieldState = text,
            searchBarState = searchState,
            colors = colors.searchBarColors.inputFieldColors,
            onSearch = { scope.launch { searchState.animateToCollapsed() } },
            placeholder = { Text(hint, modifier = Modifier.clearAndSetSemantics {}) },
            leadingIcon = { SearchLeading(searchState) },
            trailingIcon = searchTrailing(text),
        )
    }
    Box {
    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = pageColor(),
        contentWindowInsets = ScaffoldDefaults.contentWindowInsets,
        topBar = {
            AppBarWithSearch(
                state = searchState,
                inputField = inputField,
                colors = colors,
                windowInsets = SearchBarDefaults.windowInsets,
                scrollBehavior = scrollBehavior,
                navigationIcon = nav.back?.takeIf { showsBack() }?.let { back -> { BackButton(back) } },
            )
            ExpandedSearch(state = searchState, inputField = inputField, colors = expandedColors) {
                val q = text.text.toString().trim()
                val d = data
                val results = if (q.isEmpty() || d == null) emptyList() else d.items.filter {
                    it.entry.label.contains(q, true) || it.entry.pkg.contains(q, true)
                }
                if (q.isNotEmpty() && d != null && results.isEmpty()) NoResults(stringResource(R.string.no_matching_apps))
                else LazyColumn(contentPadding = PaddingValues(horizontal = windowMargin(), vertical = Spacing.Space100)) {
                    appGroup(results, d, pick, open)
                }
            }
        },
    ) { padding ->
        val d = data
        if (d == null) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                LoadingIndicator(Modifier.semantics { contentDescription = loading })
            }
            return@Scaffold
        }
        val shown = d.items.filter { matches(it, filter) }
        // Filters that would show nothing are left out.
        val filters = AppFilter.entries.filter { f -> f == AppFilter.ALL || f == filter || d.items.any { matches(it, f) } }
        val listState = rememberLazyListState()
        LazyColumn(state = listState, contentPadding = listPadding(padding), modifier = Modifier.scrollbar(listState)) {
            if (!pick) {
                item(contentType = "chips") {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(Spacing.Space100)) {
                        items(filters) { f ->
                            FilterChip(shapes = FilterChipDefaults.shapes(), selected = f == filter, onClick = { filter = f }, label = { Text(stringResource(f.label)) },
                                leadingIcon = filterCheck(f == filter))
                        }
                    }
                }
            }
            appGroup(shown, d, pick, open)
        }
    }
    StatusBarProtection()
    }
}

private fun LazyListScope.appGroup(list: List<AppItem>, d: AppsData?, pick: Boolean, open: (AppItem) -> Unit) {
    if (d == null) return
    group(null, list.size, key = { list[it].entry.activityTarget }) { i, shapes ->
        val item = list[i]
        val ctx = LocalContext.current
        val resources = LocalResources.current
        val selected = !pick && openBeside(Dest.AppDetail(item.entry.component.flattenToString())) == true
        val parts = mutableListOf(Labels.source(ctx, item.source))
        if (item.scale != 1f && item.source != Resolver.Source.ORIGINAL) parts += Labels.percent(item.scale)
        if (item.custom) parts += stringResource(R.string.filter_custom)
        SegmentedListItem(
            selected = selected,
            verticalAlignment = listItemAlignment(),
            onClick = { open(item) },
            shapes = shapes,
            colors = segmentedColors(),
            leadingContent = {
                val size = resources.getDimensionPixelSize(R.dimen.list_icon)
                PreviewImage("app:${item.entry.activityTarget}:${d.revision}:$pick", Spacing.Space700, { Previews.drawerIcon(ctx, item.entry, size) }) {
                    if (pick) Previews.themed(ctx, Resolver.nativeMono(ctx.packageManager, item.entry.info), size)
                    else Previews.forApp(ctx, item.entry, d.rules, size).bitmap
                }
            },
            supportingContent = { Text(if (pick) item.entry.pkg else parts.joinToString(" · ")) },
        ) { Text(item.entry.label) }
    }
}

private fun matches(i: AppItem, f: AppFilter) = when (f) {
    AppFilter.ALL -> true
    AppFilter.CUSTOM -> i.custom
    AppFilter.NATIVE -> i.source == Resolver.Source.NATIVE
    AppFilter.LIBRARY -> i.source == Resolver.Source.LIBRARY
    AppFilter.SYSTEM -> i.source == Resolver.Source.SYSTEM
    AppFilter.GENERATED -> i.source == Resolver.Source.GENERATED
    AppFilter.ORIGINAL -> i.source == Resolver.Source.ORIGINAL
}

private fun loadApps(ctx: Context, pick: Boolean): AppsData {
    val t0 = android.os.SystemClock.elapsedRealtime()
    val rules = Store.previewRules()
    val revision = Store.revision
    val c = Store.config
    val items = Apps.load(ctx).mapNotNull { e ->
        if (pick) {
            if (!Sources.hasNative(ctx, e)) null else AppItem(e, Resolver.Source.NATIVE, false, 1f)
        } else {
            val rule = Apps.ruleFor(c, e).second
            AppItem(e, Sources.of(ctx, e, rules), rule != null, rules.scale * (rule?.scale ?: 1f))
        }
    }
    android.util.Log.i("HomeTint", "apps list: ${items.size} apps in ${android.os.SystemClock.elapsedRealtime() - t0} ms")
    return AppsData(items, rules, revision)
}
