// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package io.github.shiomimio.hometint.app.ui

import android.content.Context
import androidx.annotation.WorkerThread
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndSelectAll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.SmallExtendedFloatingActionButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TriStateCheckbox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.input.ImeAction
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
 * A new icon library made from apps' current glyphs, to share: pick the apps (the customized ones are picked
 * already), name it, create. It is built in the background like an import, and the library page offers to share it.
 */
class CreateLibraryActivity : ComposeActivity() {
    @Composable
    override fun Content() = CreateLibraryScreen(ActivityNav(this)) { finish() }
}

private class Candidate(val entry: AppEntry, val source: Resolver.Source)

private class Candidates(val custom: List<Candidate>, val other: List<Candidate>, val rules: Rules, val revision: Long)

/** Apps that have a glyph now (any source but the ART+ icon), customized ones apart. */
@WorkerThread
private fun loadCandidates(ctx: Context): Candidates {
    val rules = Store.previewRules()
    val revision = Store.revision
    val c = Store.config
    val custom = ArrayList<Candidate>()
    val other = ArrayList<Candidate>()
    Apps.load(ctx).forEach { e ->
        val source = Sources.of(ctx, e, rules)
        if (source == Resolver.Source.ORIGINAL) return@forEach
        if (Apps.ruleFor(c, e).second != null) custom += Candidate(e, source) else other += Candidate(e, source)
    }
    return Candidates(custom, other, rules, revision)
}

@Composable
fun CreateLibraryScreen(nav: Nav, done: () -> Unit) {
    val ctx = LocalContext.current
    val tick = Store.tick.intValue
    val data by produceState<Candidates?>(null, tick, localeKey()) { value = withContext(Dispatchers.IO) { loadCandidates(ctx) } }
    // Picked apps (activity targets), kept across rotation; null until the customized ones are picked for a start.
    var picked by rememberSaveable { mutableStateOf<List<String>?>(null) }
    var naming by rememberSaveable { mutableStateOf(false) }
    val d = data
    LaunchedEffect(d) {
        if (d != null && picked == null) picked = d.custom.map { it.entry.activityTarget }
    }
    val chosen = picked.orEmpty().toSet()
    val all = d?.let { it.custom + it.other }.orEmpty()
    val busy = Libraries.Task.running
    val loading = stringResource(R.string.loading)

    Page(
        title = stringResource(R.string.new_library),
        onBack = nav.back,
        fabSpace = true,
        fab = {
            // Shown once something is picked; one library job at a time (an import may be running).
            if (chosen.isNotEmpty() && !busy) SmallExtendedFloatingActionButton(
                text = { Text(stringResource(R.string.create)) },
                icon = { Icon(painterResource(R.drawable.ic_library_add), contentDescription = stringResource(R.string.create)) },
                onClick = { naming = true },
            )
        },
    ) {
        if (d == null) {
            item(contentType = "loading") {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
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
            val state = when (chosen.size) {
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
                supportingContent = { Text(pluralStringResource(R.plurals.selected_count, chosen.size, chosen.size)) },
                trailingContent = { TriStateCheckbox(state = state, onClick = null) },
            ) { Text(stringResource(R.string.select_all)) }
        }
        for ((header, list) in listOf(R.string.filter_custom to d.custom, R.string.section_other to d.other)) {
            if (list.isEmpty()) continue
            group(ctx.getString(header), list.size, key = { list[it].entry.activityTarget }, id = "h$header") { i, shapes ->
                val cand = list[i]
                val target = cand.entry.activityTarget
                val on = target in chosen
                val size = ctx.resources.getDimensionPixelSize(R.dimen.list_icon)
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

    if (naming) {
        val field = rememberTextFieldState()
        val defaultName = stringResource(R.string.default_library_name)
        var filled by rememberSaveable { mutableStateOf(false) }
        LaunchedEffect(Unit) {
            if (!filled) field.setTextAndSelectAll(defaultName)
            filled = true
        }
        val name = field.text.toString().trim()
        fun confirm() {
            if (name.isEmpty() || Libraries.Task.running) return
            val apps = all.filter { it.entry.activityTarget in chosen }.map { it.entry }
            Libraries.Task.create(ctx, name, apps)
            naming = false
            done()
        }
        AlertDialog(
            onDismissRequest = { naming = false },
            title = { Text(stringResource(R.string.library_name)) },
            text = {
                // The field is what the dialog is for: focused (keyboard up) when it opens; Done confirms.
                val focus = remember { FocusRequester() }
                OutlinedTextField(
                    state = field,
                    lineLimits = TextFieldLineLimits.SingleLine,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    onKeyboardAction = { confirm() },
                    modifier = Modifier.focusRequester(focus),
                )
                LaunchedEffect(Unit) { focus.requestFocus() }
            },
            confirmButton = {
                TextButton(shapes = ButtonDefaults.shapes(), enabled = name.isNotEmpty(), onClick = { confirm() }) {
                    Text(stringResource(R.string.create))
                }
            },
            dismissButton = { TextButton(shapes = ButtonDefaults.shapes(), onClick = { naming = false }) { Text(stringResource(android.R.string.cancel)) } },
        )
    }
}
