// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package io.github.shiomimio.hometint.app.ui

import android.content.Context
import androidx.annotation.WorkerThread
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.SmallExtendedFloatingActionButton
import androidx.compose.material3.Text
import androidx.compose.material3.TriStateCheckbox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.input.ImeAction
import androidx.core.content.edit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import io.github.shiomimio.hometint.R
import io.github.shiomimio.hometint.app.data.AppEntry
import io.github.shiomimio.hometint.app.data.Apps
import io.github.shiomimio.hometint.app.data.IconPacks
import io.github.shiomimio.hometint.app.data.Libraries
import io.github.shiomimio.hometint.app.data.LibraryRef
import io.github.shiomimio.hometint.app.data.Previews
import io.github.shiomimio.hometint.app.data.Sources
import io.github.shiomimio.hometint.app.data.Store
import io.github.shiomimio.hometint.core.Resolver
import io.github.shiomimio.hometint.core.Rules

/**
 * A new icon library to share: its info (name, author, description), where its icons come from (the apps' current
 * icons, or an installed icon pack), what it holds and the apps. It is built in the background like an install, and
 * the library page offers to share it. Converting an icon pack says whose icons they are.
 */
class CreateLibraryActivity : ComposeActivity() {
    @Composable
    override fun Content() = CreateLibraryScreen(ActivityNav(this), intent.getBooleanExtra(EXTRA_FROM_PACK, false)) { finish() }

    companion object {
        /** Start with an icon pack as the source (the library page's "Convert icon pack"). */
        const val EXTRA_FROM_PACK = "from_pack"
    }
}

/** Where a new library's icons come from. */
private enum class IconSource { CURRENT, PACK }

private class Candidate(val entry: AppEntry, val source: Resolver.Source)

private class Candidates(val custom: List<Candidate>, val other: List<Candidate>, val rules: Rules, val revision: Long)

/** The apps on this phone an icon pack has an icon for, and the pack's items (read once). */
private class PackCandidates(val pack: String, val items: List<IconPacks.Item>, val apps: List<AppEntry>)

/** Every app; the ones set one by one apart. (Colour icons exist for every app, Monet icons for most.) */
@WorkerThread
private fun loadCandidates(ctx: Context): Candidates {
    val rules = Store.previewRules()
    val revision = Store.revision
    val c = Store.config
    val custom = ArrayList<Candidate>()
    val other = ArrayList<Candidate>()
    Apps.load(ctx).forEach { e ->
        val source = Sources.of(ctx, e, rules)
        if (Apps.ruleFor(c, e).second != null) custom += Candidate(e, source) else other += Candidate(e, source)
    }
    return Candidates(custom, other, rules, revision)
}

@WorkerThread
private fun loadPackCandidates(ctx: Context, pack: String): PackCandidates {
    val items = runCatching { IconPacks.items(ctx, pack) }.getOrDefault(emptyList())
    val apps = Apps.load(ctx).filter { e -> items.any { IconPacks.matches(it, e.pkg, e.component.className) } }
    return PackCandidates(pack, items, apps)
}

private fun authorPrefs(ctx: Context) = ctx.getSharedPreferences("ui", Context.MODE_PRIVATE)

@Composable
fun CreateLibraryScreen(nav: Nav, fromPack: Boolean, done: () -> Unit) {
    val ctx = LocalContext.current
    val resources = LocalResources.current
    val tick = Store.tick.intValue
    var source by rememberSaveable { mutableStateOf(if (fromPack) IconSource.PACK else IconSource.CURRENT) }
    var pack by rememberSaveable { mutableStateOf<String?>(null) }
    var choosingPack by rememberSaveable { mutableStateOf(false) }
    // Opened from "Convert icon pack": the pack choice comes up once by itself.
    var packAsked by rememberSaveable { mutableStateOf(false) }
    val packs by produceState<List<IconPacks.Pack>?>(null) {
        value = withContext(Dispatchers.IO) { runCatching { IconPacks.list(ctx) }.getOrDefault(emptyList()) }
    }
    val current by produceState<Candidates?>(null, tick, localeKey()) { value = withContext(Dispatchers.IO) { loadCandidates(ctx) } }
    val packData by produceState<PackCandidates?>(null, pack) { value = pack?.let { p -> withContext(Dispatchers.IO) { loadPackCandidates(ctx, p) } } }
    // Picked apps (activity targets) for each source, kept across rotation; null until a first choice is made for it.
    var pickedCurrent by rememberSaveable { mutableStateOf<List<String>?>(null) }
    var pickedPack by rememberSaveable { mutableStateOf<List<String>?>(null) }
    var contentCurrent by rememberSaveable { mutableStateOf(Libraries.Content.MONO) }
    var contentPack by rememberSaveable { mutableStateOf(Libraries.Content.COLOR) }
    val defaultName = stringResource(R.string.default_library_name)
    val name = rememberTextFieldState(defaultName)
    val author = rememberTextFieldState(authorPrefs(ctx).getString("author", "").orEmpty())
    val description = rememberTextFieldState()
    val packLabel = packs?.firstOrNull { it.pkg == pack }?.label
    val cur = current
    val pd = packData?.takeIf { it.pack == pack }

    LaunchedEffect(packs) {
        if (fromPack && !packAsked && pack == null && !packs.isNullOrEmpty()) {
            packAsked = true
            choosingPack = true
        }
    }
    LaunchedEffect(cur) { if (cur != null && pickedCurrent == null) pickedCurrent = cur.custom.map { it.entry.activityTarget } }
    // A pack just chosen: all of its apps, and its name and where it came from as the library's info.
    LaunchedEffect(pd) {
        if (pd != null && pickedPack == null) pickedPack = pd.apps.map { it.activityTarget }
    }

    val content = if (source == IconSource.PACK) contentPack else contentCurrent
    // Current icons: a Monet icon needs a glyph (any source but the ART+ icon); a colour icon every app has.
    val currentApps = cur?.let { it.custom + it.other }.orEmpty().filter { content.color || it.source != Resolver.Source.ORIGINAL }
    val shownTargets = if (source == IconSource.PACK) pd?.apps.orEmpty().map { it.activityTarget } else currentApps.map { it.entry.activityTarget }
    val picked = if (source == IconSource.PACK) pickedPack else pickedCurrent
    val chosen = picked.orEmpty().toSet()
    val chosenShown = shownTargets.count { it in chosen }
    fun setPicked(list: List<String>) = if (source == IconSource.PACK) pickedPack = list else pickedCurrent = list
    val busy = Libraries.Task.running
    val loading = stringResource(R.string.loading)
    val create = stringResource(R.string.create)
    val nameText = name.text.toString().trim()
    val ready = chosenShown > 0 && nameText.isNotEmpty() && !busy && (source == IconSource.CURRENT || pd != null)

    Page(
        title = stringResource(R.string.new_library),
        onBack = nav.back,
        fabSpace = true,
        fab = {
            // Once it has a name and an app; one library job at a time (an install may be running).
            if (ready) SmallExtendedFloatingActionButton(
                text = { Text(create) },
                icon = { Icon(painterResource(R.drawable.ic_library_add), contentDescription = create) },
                onClick = {
                    val a = author.text.toString().trim()
                    authorPrefs(ctx).edit { putString("author", a) }
                    val info = Libraries.NewLibrary(nameText.take(LibraryRef.NAME_MAX), a.take(LibraryRef.AUTHOR_MAX),
                        description.text.toString().trim().take(LibraryRef.DESCRIPTION_MAX))
                    if (source == IconSource.PACK && pd != null) {
                        Libraries.Task.create(ctx, info, content, pd.apps.filter { it.activityTarget in chosen }, pd.pack)
                    } else {
                        Libraries.Task.create(ctx, info, content, currentApps.filter { it.entry.activityTarget in chosen }.map { it.entry })
                    }
                    done()
                },
            )
        },
    ) {
        // The library's info, as the format carries it (docs/LIBRARY_FORMAT.md).
        item(contentType = "field", key = "name") {
            OutlinedTextField(
                state = name,
                label = { Text(stringResource(R.string.library_name)) },
                lineLimits = TextFieldLineLimits.SingleLine,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                isError = nameText.isEmpty(),
                modifier = Modifier.fillMaxWidth().padding(top = Spacing.Space100),
            )
        }
        item(contentType = "field", key = "author") {
            OutlinedTextField(
                state = author,
                label = { Text(stringResource(R.string.library_author)) },
                lineLimits = TextFieldLineLimits.SingleLine,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                modifier = Modifier.fillMaxWidth().padding(top = Spacing.Space100),
            )
        }
        item(contentType = "field", key = "description") {
            OutlinedTextField(
                state = description,
                label = { Text(stringResource(R.string.library_description)) },
                lineLimits = TextFieldLineLimits.MultiLine(minHeightInLines = 2, maxHeightInLines = 5),
                modifier = Modifier.fillMaxWidth().padding(top = Spacing.Space100),
            )
        }
        // Where the icons come from (with the pack, when it is one), and what the library holds.
        val sourceRows = if (source == IconSource.PACK) 3 else 2
        group(null, sourceRows, id = "source") { i, shapes ->
            when {
                i == 0 -> ChoiceRow(
                    stringResource(R.string.library_source), shapes,
                    listOf(IconSource.CURRENT to stringResource(R.string.source_current), IconSource.PACK to stringResource(R.string.source_pack)),
                    source,
                ) { source = it }
                i == 1 && source == IconSource.PACK -> {
                    val none = packs?.isEmpty() == true
                    SegmentedListItem(
                        onClick = { if (!none) choosingPack = true },
                        enabled = !none,
                        shapes = shapes,
                        colors = segmentedColors(),
                        verticalAlignment = listItemAlignment(),
                        supportingContent = {
                            Text(packLabel ?: stringResource(if (none) R.string.no_icon_packs else R.string.pack_not_chosen))
                        },
                    ) { Text(stringResource(R.string.source_pack)) }
                }
                else -> if (source == IconSource.PACK) {
                    ChoiceRow(
                        stringResource(R.string.library_content), shapes,
                        listOf(
                            Libraries.Content.COLOR to stringResource(R.string.section_color),
                            Libraries.Content.BOTH to stringResource(R.string.content_color_and_mono),
                        ),
                        contentPack,
                    ) { contentPack = it }
                } else {
                    ChoiceRow(
                        stringResource(R.string.library_content), shapes,
                        listOf(
                            Libraries.Content.MONO to stringResource(R.string.section_mono),
                            Libraries.Content.COLOR to stringResource(R.string.section_color),
                            Libraries.Content.BOTH to stringResource(R.string.content_both),
                        ),
                        contentCurrent,
                    ) { contentCurrent = it }
                }
            }
        }
        if (source == IconSource.PACK) {
            // Whose icons they are, before any is taken (shown as long as a pack is the source).
            item(contentType = "notice", key = "copyright") {
                Text(
                    stringResource(R.string.pack_copyright),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = Spacing.Space200),
                )
            }
            if (pack == null) return@Page
        }
        val waiting = if (source == IconSource.PACK) pd == null else cur == null
        if (waiting) {
            item(contentType = "loading") {
                Box(Modifier.fillMaxWidth().padding(top = Spacing.Space700), contentAlignment = Alignment.Center) {
                    LoadingIndicator(Modifier.semantics { contentDescription = loading })
                }
            }
            return@Page
        }
        if (shownTargets.isEmpty()) {
            item(contentType = "empty") {
                NoResults(stringResource(if (source == IconSource.PACK) R.string.no_pack_apps else R.string.no_glyph_apps))
            }
            return@Page
        }
        group(null, 1, id = "all") { _, shapes ->
            val state = when (chosenShown) {
                0 -> ToggleableState.Off
                shownTargets.size -> ToggleableState.On
                else -> ToggleableState.Indeterminate
            }
            SegmentedListItem(
                checked = state == ToggleableState.On,
                onCheckedChange = { on -> setPicked(if (on) shownTargets else emptyList()) },
                shapes = shapes,
                colors = segmentedColors(),
                verticalAlignment = listItemAlignment(),
                supportingContent = { Text(pluralStringResource(R.plurals.selected_count, chosenShown, chosenShown)) },
                trailingContent = { TriStateCheckbox(state = state, onClick = null) },
            ) { Text(stringResource(R.string.select_all)) }
        }
        val size = resources.getDimensionPixelSize(R.dimen.list_icon)
        if (source == IconSource.PACK && pd != null) {
            val apps = pd.apps
            group(resources.getString(R.string.pack_apps), apps.size, key = { apps[it].activityTarget }, id = "pack") { i, shapes ->
                val e = apps[i]
                val target = e.activityTarget
                val on = target in chosen
                SegmentedListItem(
                    checked = on,
                    onCheckedChange = { now -> setPicked(if (now) picked.orEmpty() + target else picked.orEmpty() - target) },
                    shapes = shapes,
                    colors = segmentedColors(),
                    verticalAlignment = listItemAlignment(),
                    leadingContent = {
                        PreviewImage("pack:${pd.pack}:$target:$size", Spacing.Space700) { Libraries.packIcon(ctx, pd.pack, pd.items, e, size) }
                    },
                    trailingContent = { Checkbox(checked = on, onCheckedChange = null) },
                ) { Text(e.label) }
            }
        } else if (cur != null) {
            val custom = currentApps.filter { c -> cur.custom.any { it === c } }
            val other = currentApps.filter { c -> cur.other.any { it === c } }
            for ((header, list) in listOf(R.string.filter_custom to custom, R.string.section_other to other)) {
                if (list.isEmpty()) continue
                group(resources.getString(header), list.size, key = { list[it].entry.activityTarget }, id = "h$header") { i, shapes ->
                    val cand = list[i]
                    val target = cand.entry.activityTarget
                    val on = target in chosen
                    SegmentedListItem(
                        checked = on,
                        onCheckedChange = { now -> setPicked(if (now) picked.orEmpty() + target else picked.orEmpty() - target) },
                        shapes = shapes,
                        colors = segmentedColors(),
                        verticalAlignment = listItemAlignment(),
                        leadingContent = {
                            // Same key as the apps list: the previews are shared.
                            PreviewImage("app:$target:${cur.revision}:false", Spacing.Space700, { Previews.drawerIcon(ctx, cand.entry, size) }) {
                                Previews.forApp(ctx, cand.entry, cur.rules, size).bitmap
                            }
                        },
                        supportingContent = { Text(Labels.source(ctx, cand.source)) },
                        trailingContent = { Checkbox(checked = on, onCheckedChange = null) },
                    ) { Text(cand.entry.label) }
                }
            }
        }
    }

    val list = packs
    if (choosingPack && !list.isNullOrEmpty()) {
        ChoiceDialog(
            title = stringResource(R.string.choose_pack),
            options = list.map { it.pkg to it.label },
            selected = pack,
            confirm = stringResource(R.string.select),
            onDismiss = { choosingPack = false },
        ) { chosenPack ->
            choosingPack = false
            if (chosenPack != pack) {
                pack = chosenPack
                pickedPack = null
                // Its name, and where it came from, as the library's info (both can still be changed).
                val label = list.firstOrNull { it.pkg == chosenPack }?.label ?: chosenPack
                name.setTextAndPlaceCursorAtEnd(label)
                description.setTextAndPlaceCursorAtEnd(resources.getString(R.string.pack_description, label))
            }
        }
    }
}
