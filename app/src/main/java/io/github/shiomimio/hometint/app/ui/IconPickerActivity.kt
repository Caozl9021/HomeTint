// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package io.github.shiomimio.hometint.app.ui

import androidx.compose.material3.FilterChipDefaults
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.AppBarWithSearch
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SearchBarDefaults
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import io.github.shiomimio.hometint.R
import io.github.shiomimio.hometint.app.data.IconPacks
import io.github.shiomimio.hometint.app.data.Previews
import io.github.shiomimio.hometint.app.data.Store
import io.github.shiomimio.hometint.core.Rules
import io.github.shiomimio.hometint.core.Resolver

/**
 * Grid of icons to choose from: an imported library (masks), an installed icon pack (coloured icons, turned into a
 * mask by the caller) or the system redraw set (by package). MODE_BROWSE only shows a library.
 */
class IconPickerActivity : ComposeActivity() {
    /** A grid cell; search matches [terms] (the label plus, e.g., the file name behind it). */
    private class Cell(
        val key: String,
        val label: String,
        val suggested: Boolean,
        val result: Intent?,
        val terms: String = label,
        val load: () -> Bitmap?,
    )
    private class Groups(val options: List<Pair<String, String>>, val cells: List<Cell>)

    private val mode get() = intent.getStringExtra(EXTRA_MODE) ?: MODE_LIBRARY
    private val target get() = intent.getStringExtra(EXTRA_TARGET)?.let(ComponentName::unflattenFromString)

    @Composable
    override fun Content() {
        val ctx = LocalContext.current
        var group by rememberSaveable { mutableStateOf<String?>(null) }
        val data by produceState<Groups?>(null, group, localeKey()) { value = withContext(Dispatchers.IO) { load(ctx, group) } }
        val title = stringResource(
            when (mode) {
                MODE_PACK -> R.string.opt_pack
                MODE_COLOR -> R.string.section_color
                MODE_REDRAW -> R.string.source_borrow_redraw
                else -> R.string.stage_library
            },
        )
        val text = rememberTextFieldState()
        val searchState = rememberContainedSearchBarState()
        SearchShortcutEffect(searchState)
        val scope = rememberCoroutineScope()
        val scrollBehavior = SearchBarDefaults.enterAlwaysSearchBarScrollBehavior()
        val (colors, expandedColors) = searchBarColors(searchState)
        val inputField = @Composable {
            SearchBarDefaults.InputField(
                textFieldState = text,
                searchBarState = searchState,
                colors = colors.searchBarColors.inputFieldColors,
                onSearch = { scope.launch { searchState.animateToCollapsed() } },
                placeholder = { Text(title, modifier = Modifier.clearAndSetSemantics {}) },
                leadingIcon = { SearchLeading(searchState) },
                trailingIcon = searchTrailing(text),
            )
        }
        val loading = stringResource(R.string.loading)
        Box {
        Scaffold(
            modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
            containerColor = pageColor(),
            topBar = {
                AppBarWithSearch(
                    state = searchState,
                    inputField = inputField,
                    colors = colors,
                    scrollBehavior = scrollBehavior,
                    navigationIcon = { BackButton { finish() } },
                )
                ExpandedSearch(state = searchState, inputField = inputField, colors = expandedColors) {
                    val q = text.text.toString().trim()
                    val cells = if (q.isEmpty()) emptyList() else data?.cells.orEmpty().filter { it.terms.contains(q, true) }
                    if (q.isNotEmpty() && data != null && cells.isEmpty()) NoResults(stringResource(R.string.no_matching_icons))
                    else LazyVerticalGrid(
                        columns = GridCells.Adaptive(CELL),
                        contentPadding = PaddingValues(horizontal = windowMargin(), vertical = Spacing.Space100),
                    ) { cells(cells, suggestedHeaders = false) }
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
            val gridState = rememberLazyGridState()
            LazyVerticalGrid(columns = GridCells.Adaptive(CELL), state = gridState, contentPadding = listPadding(padding),
                modifier = Modifier.scrollbar(gridState)) {
                if (d.options.size > 1) {
                    item(span = { GridItemSpan(maxLineSpan) }, contentType = "chips") {
                        val selected = group ?: d.options.first().first
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(Spacing.Space100)) {
                            items(d.options) { (key, label) ->
                                FilterChip(shapes = FilterChipDefaults.shapes(), selected = key == selected, onClick = { group = key }, label = { Text(label) },
                                    leadingIcon = FilterCheck(key == selected))
                            }
                        }
                    }
                }
                cells(d.cells, suggestedHeaders = true)
            }
        }
        StatusBarProtection()
        }
    }

    private fun LazyGridScope.cells(all: List<Cell>, suggestedHeaders: Boolean) {
        val suggested = all.filter { it.suggested }
        val rest = all.filter { !it.suggested }
        fun section(header: Int?, list: List<Cell>) {
            if (list.isEmpty()) return
            if (header != null) item(span = { GridItemSpan(maxLineSpan) }, contentType = "header") { GroupHeader(stringResource(header)) }
            // Libraries and icon packs often use one image for several apps, so the image key alone repeats (the
            // grid throws on a repeated key): the section and position make it unique.
            items(list.size, key = { "$header:$it:${list[it].key}" }, contentType = { "icon" }) { i -> IconCell(list[i]) }
        }
        if (suggestedHeaders && suggested.isNotEmpty()) {
            section(R.string.suggested, suggested)
            section(R.string.all_icons, rest)
        } else {
            section(null, suggested + rest)
        }
    }

    @Composable
    private fun IconCell(c: Cell) {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(MaterialTheme.shapes.medium)
                .then(if (c.result != null) Modifier.clickable(role = Role.Button) { pick(c) } else Modifier)
                .padding(vertical = Spacing.Space100),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            PreviewImage(c.key + ":" + Store.revision, Spacing.Space700, task = c.load)
            Text(
                c.label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.MiddleEllipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = Spacing.Space50, start = Spacing.Space50, end = Spacing.Space50),
            )
        }
    }

    private fun pick(c: Cell) {
        setResult(RESULT_OK, c.result)
        finish()
    }

    private fun suggestedFor(t: String?): Boolean {
        val cn = target ?: return false
        return t == cn.packageName || t == cn.packageName + "/" + cn.className
    }

    private fun load(ctx: Context, selected: String?): Groups {
        val size = ctx.resources.getDimensionPixelSize(R.dimen.grid_icon)
        return when (mode) {
            MODE_PACK -> {
                val packs = IconPacks.list(ctx)
                val pkg = selected?.takeIf { s -> packs.any { it.pkg == s } } ?: packs.firstOrNull()?.pkg
                    ?: return Groups(emptyList(), emptyList())
                val cn = target
                // An icon mapped to an installed app is named after it ("Phone", not app_phone); search finds both.
                // Labels only for installed launcher apps: packs map thousands of components.
                // The activity's own label first (on ColorOS the dialer and contacts share one package), else the app's.
                val pm = ctx.packageManager
                val launchers = pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
                val byActivity = launchers.associateBy { it.activityInfo.packageName + "/" + it.activityInfo.name }
                val byPackage = launchers.associateBy { it.activityInfo.packageName }
                val labels = HashMap<String, String>()
                fun appLabel(item: IconPacks.Item): String? {
                    val targets = item.components.map { Rules.normalizeTarget(it.removePrefix("ComponentInfo{").removeSuffix("}")) }
                    val ri = targets.firstNotNullOfOrNull { byActivity[it] }
                        ?: targets.firstNotNullOfOrNull { byPackage[it.substringBefore('/')] } ?: return null
                    val key = ri.activityInfo.packageName + "/" + ri.activityInfo.name
                    return labels.getOrPut(key) { ri.loadLabel(pm).toString() }
                }
                val cells = runCatching { IconPacks.items(ctx, pkg) }.getOrElse { emptyList() }.map { item ->
                    val label = appLabel(item) ?: item.drawable
                    Cell("pack:$pkg:${item.drawable}", label, cn != null && IconPacks.matches(item, cn.packageName, cn.className),
                        Intent().putExtra(EXTRA_PACK, pkg).putExtra(EXTRA_DRAWABLE, item.drawable), terms = label + " " + item.drawable) {
                        IconPacks.drawable(ctx, pkg, item.drawable)?.let { d ->
                            Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888).also { b ->
                                d.setBounds(0, 0, size, size)
                                d.draw(Canvas(b))
                            }
                        }
                    }
                }
                Groups(packs.map { it.pkg to it.label }, cells)
            }
            MODE_REDRAW -> {
                val pkgs = LinkedHashSet<String>()
                for (dir in Resolver.REDRAW_DIRS) File(dir).listFiles()?.forEach { f -> if (File(f, "monochrome.png").isFile) pkgs += f.name }
                if (pkgs.isEmpty()) {
                    ctx.packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
                        .forEach { if (Resolver.systemRedrawFile(it.activityInfo.packageName, null) != null) pkgs += it.activityInfo.packageName }
                }
                val pm = ctx.packageManager
                val cells = pkgs.sorted().map { pkg ->
                    val label = runCatching { pm.getApplicationInfo(pkg, 0).loadLabel(pm).toString() }.getOrDefault(pkg)
                    Cell("redraw:$pkg", label, pkg == target?.packageName, Intent().putExtra(EXTRA_PKG, pkg)) {
                        Resolver.systemRedrawFile(pkg, null)?.let { BitmapFactory.decodeFile(it.path) }?.let {
                            Previews.themed(ctx, BitmapDrawable(ctx.resources, it), size)
                        }
                    }
                }
                Groups(emptyList(), cells)
            }
            else -> {
                val only = intent.getStringExtra(EXTRA_LIBRARY)
                val libs = Store.config.libraries.filter {
                    (only == null || it.id == only) && when (mode) {
                        MODE_COLOR -> it.color > 0
                        MODE_BROWSE -> true
                        else -> it.count > 0
                    }
                }
                val lib = libs.firstOrNull { it.id == selected } ?: libs.firstOrNull() ?: return Groups(emptyList(), emptyList())
                // A matched icon is named after its app ("Phone", not com.google.android.dialer); search finds both.
                val pm = ctx.packageManager
                val appLabels = HashMap<String, String?>()
                fun appLabel(target: String?): String? = target?.substringBefore('/')?.let { p ->
                    appLabels.getOrPut(p) { runCatching { pm.getApplicationInfo(p, 0).loadLabel(pm).toString() }.getOrNull() }
                }
                // Colour mode: the colour icons; Monet mode: the Monet icons; browsing: both.
                val icons = Store.libraryIcons(lib.id).filter {
                    when (mode) {
                        MODE_COLOR -> it.color
                        MODE_BROWSE -> true
                        else -> !it.color
                    }
                }
                val cells = icons.map { icon ->
                    val res = when (mode) {
                        MODE_BROWSE -> null
                        MODE_COLOR -> Intent().putExtra(EXTRA_COLOR_FILE, icon.file).putExtra(EXTRA_NAME, lib.name)
                        else -> Intent().putExtra(EXTRA_FILE, icon.file).putExtra(EXTRA_NAME, icon.name).putExtra(EXTRA_LIBRARY, lib.id)
                    }
                    val label = appLabel(icon.target) ?: icon.name
                    Cell("lib:${icon.file}", label, suggestedFor(icon.target), res, terms = label + " " + icon.name) {
                        if (icon.color) Store.color(icon.file)?.let { Bitmap.createScaledBitmap(it, size, size, true) }
                        else Store.mask(icon.file)?.let { Previews.themed(ctx, BitmapDrawable(ctx.resources, it), size) }
                    }
                }
                Groups(libs.map { it.id to it.name }, cells)
            }
        }
    }

    companion object {
        /** Minimum grid cell: the 56 dp icon (space700) with space150 on each side. */
        private val CELL = Spacing.Space700 + Spacing.Space150 * 2
        const val EXTRA_MODE = "mode"
        const val EXTRA_TARGET = "target"
        const val EXTRA_LIBRARY = "library"
        const val EXTRA_FILE = "file"
        const val EXTRA_NAME = "name"
        const val EXTRA_PACK = "pack"
        const val EXTRA_DRAWABLE = "drawable"
        const val EXTRA_PKG = "pkg"
        const val MODE_LIBRARY = "library"
        const val MODE_BROWSE = "browse"
        /** A colour icon from the libraries (result: [EXTRA_COLOR_FILE], [EXTRA_NAME] = the library's name). */
        const val MODE_COLOR = "color"
        const val EXTRA_COLOR_FILE = "color_file"
        const val MODE_PACK = "pack"
        const val MODE_REDRAW = "redraw"
    }
}
