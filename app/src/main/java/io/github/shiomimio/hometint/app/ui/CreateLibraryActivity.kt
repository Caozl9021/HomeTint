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
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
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
import io.github.shiomimio.hometint.app.data.Libraries
import io.github.shiomimio.hometint.app.data.Previews
import io.github.shiomimio.hometint.app.data.Sources
import io.github.shiomimio.hometint.app.data.Store
import io.github.shiomimio.hometint.core.Resolver
import io.github.shiomimio.hometint.core.Rules

/**
 * A new icon library to share: its info (name, author, description), what it holds (Monet icons, colour icons or
 * both) and the apps (the customized ones are picked already). It is built in the background like an install, and
 * the library page offers to share it.
 */
class CreateLibraryActivity : ComposeActivity() {
    @Composable
    override fun Content() = CreateLibraryScreen(ActivityNav(this)) { finish() }
}

private class Candidate(val entry: AppEntry, val source: Resolver.Source)

private class Candidates(val custom: List<Candidate>, val other: List<Candidate>, val rules: Rules, val revision: Long)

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

private fun authorPrefs(ctx: Context) = ctx.getSharedPreferences("ui", Context.MODE_PRIVATE)

@Composable
fun CreateLibraryScreen(nav: Nav, done: () -> Unit) {
    val ctx = LocalContext.current
    val resources = LocalResources.current
    val tick = Store.tick.intValue
    val data by produceState<Candidates?>(null, tick, localeKey()) { value = withContext(Dispatchers.IO) { loadCandidates(ctx) } }
    // Picked apps (activity targets), kept across rotation; null until the customized ones are picked for a start.
    var picked by rememberSaveable { mutableStateOf<List<String>?>(null) }
    var content by rememberSaveable { mutableStateOf(Libraries.Content.MONO) }
    val defaultName = stringResource(R.string.default_library_name)
    val name = rememberTextFieldState(defaultName)
    val author = rememberTextFieldState(authorPrefs(ctx).getString("author", "").orEmpty())
    val description = rememberTextFieldState()
    val d = data
    LaunchedEffect(d) {
        if (d != null && picked == null) picked = d.custom.map { it.entry.activityTarget }
    }
    val chosen = picked.orEmpty().toSet()
    // A Monet icon needs a glyph (any source but the ART+ icon); a colour icon every app has.
    val all = d?.let { it.custom + it.other }.orEmpty().filter { content.color || it.source != Resolver.Source.ORIGINAL }
    val chosenShown = all.count { it.entry.activityTarget in chosen }
    val busy = Libraries.Task.running
    val loading = stringResource(R.string.loading)
    val create = stringResource(R.string.create)
    val nameText = name.text.toString().trim()

    Page(
        title = stringResource(R.string.new_library),
        onBack = nav.back,
        fabSpace = true,
        fab = {
            // Once it has a name and an app; one library job at a time (an install may be running).
            if (chosenShown > 0 && nameText.isNotEmpty() && !busy) SmallExtendedFloatingActionButton(
                text = { Text(create) },
                icon = { Icon(painterResource(R.drawable.ic_library_add), contentDescription = create) },
                onClick = {
                    val apps = all.filter { it.entry.activityTarget in chosen }.map { it.entry }
                    val a = author.text.toString().trim()
                    authorPrefs(ctx).edit { putString("author", a) }
                    Libraries.Task.create(ctx, Libraries.NewLibrary(nameText.take(80), a.take(80), description.text.toString().trim().take(500)), content, apps)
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
        group(null, 1, id = "content") { _, shapes ->
            ChoiceRow(
                stringResource(R.string.library_content), shapes,
                listOf(
                    Libraries.Content.MONO to stringResource(R.string.section_mono),
                    Libraries.Content.COLOR to stringResource(R.string.section_color),
                    Libraries.Content.BOTH to stringResource(R.string.content_both),
                ),
                content,
            ) { content = it }
        }
        if (d == null) {
            item(contentType = "loading") {
                Box(Modifier.fillMaxWidth().padding(top = Spacing.Space700), contentAlignment = Alignment.Center) {
                    LoadingIndicator(Modifier.semantics { contentDescription = loading })
                }
            }
            return@Page
        }
        if (all.isEmpty()) {
            item(contentType = "empty") { NoResults(stringResource(R.string.no_glyph_apps)) }
            return@Page
        }
        group(null, 1, id = "all") { _, shapes ->
            val state = when (chosenShown) {
                0 -> ToggleableState.Off
                all.size -> ToggleableState.On
                else -> ToggleableState.Indeterminate
            }
            SegmentedListItem(
                checked = state == ToggleableState.On,
                onCheckedChange = { on -> picked = if (on) all.map { it.entry.activityTarget } else emptyList() },
                shapes = shapes,
                colors = segmentedColors(),
                verticalAlignment = listItemAlignment(),
                supportingContent = { Text(pluralStringResource(R.plurals.selected_count, chosenShown, chosenShown)) },
                trailingContent = { TriStateCheckbox(state = state, onClick = null) },
            ) { Text(stringResource(R.string.select_all)) }
        }
        val custom = all.filter { c -> d.custom.any { it === c } }
        val other = all.filter { c -> d.other.any { it === c } }
        for ((header, list) in listOf(R.string.filter_custom to custom, R.string.section_other to other)) {
            if (list.isEmpty()) continue
            group(resources.getString(header), list.size, key = { list[it].entry.activityTarget }, id = "h$header") { i, shapes ->
                val cand = list[i]
                val target = cand.entry.activityTarget
                val on = target in chosen
                val size = resources.getDimensionPixelSize(R.dimen.list_icon)
                SegmentedListItem(
                    checked = on,
                    onCheckedChange = { now -> picked = if (now) picked.orEmpty() + target else picked.orEmpty() - target },
                    shapes = shapes,
                    colors = segmentedColors(),
                    verticalAlignment = listItemAlignment(),
                    leadingContent = {
                        // Same key as the apps list: the previews are shared.
                        PreviewImage("app:$target:${d.revision}:false", Spacing.Space700, { Previews.drawerIcon(ctx, cand.entry, size) }) {
                            Previews.forApp(ctx, cand.entry, d.rules, size).bitmap
                        }
                    },
                    supportingContent = { Text(Labels.source(ctx, cand.source)) },
                    trailingContent = { Checkbox(checked = on, onCheckedChange = null) },
                ) { Text(cand.entry.label) }
            }
        }
    }
}
