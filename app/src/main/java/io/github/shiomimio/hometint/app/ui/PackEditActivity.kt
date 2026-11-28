// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package io.github.shiomimio.hometint.app.ui

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.SmallExtendedFloatingActionButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.core.content.edit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import io.github.shiomimio.hometint.R
import io.github.shiomimio.hometint.app.data.IconPackExport
import io.github.shiomimio.hometint.app.data.IconPackExport.Record
import io.github.shiomimio.hometint.app.data.IconPackExport.Style
import io.github.shiomimio.hometint.app.data.LibraryRef
import io.github.shiomimio.hometint.format.Safe

/**
 * A new icon pack, or another version of one: its name; who made it and what it is (shown on the pack's page); which
 * icons it holds; whether it updates by itself; its launcher entry (when it is made: afterwards the pack switches that
 * itself); and its page: shown or not (a small dialog instead), and with the icons, the author and such, and how to
 * use it, each as chosen.
 */
class PackEditActivity : ComposeActivity() {
    @Composable
    override fun Content() = PackEditScreen(ActivityNav(this), intent.getStringExtra(EXTRA_PACKAGE)) { finish() }

    companion object {
        /** The pack (package) to make another version of; none: a new pack. */
        const val EXTRA_PACKAGE = "package"

        fun open(ctx: Context, pkg: String? = null) =
            ctx.startActivity(Intent(ctx, PackEditActivity::class.java).putExtra(EXTRA_PACKAGE, pkg))
    }
}

private fun authorPrefs(ctx: Context) = ctx.getSharedPreferences("ui", Context.MODE_PRIVATE)

@Composable
fun PackEditScreen(nav: Nav, pkg: String?, done: () -> Unit) {
    val ctx = LocalContext.current
    // The pack being edited and the names of the others (read off the main thread).
    val loaded by produceState<Pair<Record?, Set<String>>?>(null, pkg) {
        value = withContext(Dispatchers.IO) {
            val records = IconPackExport.records(ctx)
            records.firstOrNull { it.pkg == pkg } to records.map { it.name }.toSet()
        }
    }
    val data = loaded ?: run {
        Page(title = stringResource(if (pkg == null) R.string.new_icon_pack else R.string.edit), onBack = nav.back) {}
        return
    }
    PackForm(nav, data.first, data.second, done)
}

@Composable
private fun PackForm(nav: Nav, r: Record?, names: Set<String>, done: () -> Unit) {
    val ctx = LocalContext.current
    // A new pack gets a name none of the others has ("… 2", "… 3"), so launchers' lists tell them apart.
    val base = stringResource(R.string.default_pack_name)
    val defaultName = generateSequence(1) { it + 1 }.map { if (it == 1) base else "$base $it" }.first { it !in names }
    val name = rememberTextFieldState(r?.name ?: defaultName)
    val author = rememberTextFieldState(r?.author ?: authorPrefs(ctx).getString("author", "").orEmpty())
    val description = rememberTextFieldState(r?.description.orEmpty())
    val homepage = rememberTextFieldState(r?.homepage.orEmpty())
    var style by rememberSaveable { mutableStateOf(r?.style ?: Style.MONET) }
    var auto by rememberSaveable { mutableStateOf(r?.auto ?: true) }
    var hidden by rememberSaveable { mutableStateOf(r?.hidden ?: true) }
    var page by rememberSaveable { mutableStateOf(r?.page ?: true) }
    var preview by rememberSaveable { mutableStateOf(r?.preview ?: true) }
    var about by rememberSaveable { mutableStateOf(r?.about ?: true) }
    var guide by rememberSaveable { mutableStateOf(r?.guide ?: true) }
    var advanced by rememberSaveable { mutableStateOf(false) }
    val nameText = name.text.toString().trim()
    val homepageText = homepage.text.toString().trim()
    val homepageOk = homepageText.isEmpty() || Safe.https(homepageText) != null
    val busy = IconPackExport.Task.running != null
    val ready = nameText.isNotEmpty() && homepageOk && !busy
    val action = stringResource(if (r == null) R.string.create else R.string.update)
    val pageHeader = stringResource(R.string.pack_page)

    Page(
        title = stringResource(if (r == null) R.string.new_icon_pack else R.string.edit),
        onBack = nav.back,
        fabSpace = true,
        fab = {
            if (ready) SmallExtendedFloatingActionButton(
                text = { Text(action) },
                icon = { Icon(painterResource(if (r == null) R.drawable.ic_add else R.drawable.ic_refresh), contentDescription = action) },
                onClick = {
                    val a = Safe.text(author.text.toString(), LibraryRef.AUTHOR_MAX)
                    authorPrefs(ctx).edit { putString("author", a) }
                    val made = (r ?: Record(IconPackExport.newPackage(), nameText, 0, style, hidden, 0, "", 0)).copy(
                        name = nameText.take(LibraryRef.NAME_MAX),
                        versionCode = (r?.versionCode ?: 0) + 1,
                        style = style,
                        hidden = if (r == null) hidden else r.hidden,
                        auto = auto,
                        author = a,
                        description = Safe.text(description.text.toString(), LibraryRef.DESCRIPTION_MAX, multiline = true),
                        homepage = Safe.https(homepageText),
                        page = page,
                        preview = preview,
                        about = about,
                        guide = guide,
                    )
                    IconPackExport.Task.export(ctx, made)
                    done()
                },
            )
        },
    ) {
        // What the pack's page says about it.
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
        group(null, 1, id = "advanced") { _, shapes ->
            val label = stringResource(R.string.advanced_options)
            val state = stringResource(if (advanced) R.string.state_expanded else R.string.state_collapsed)
            SegmentedListItem(
                onClick = { advanced = !advanced },
                shapes = shapes,
                colors = segmentedColors(),
                verticalAlignment = listItemAlignment(),
                modifier = Modifier.semantics { stateDescription = state },
                trailingContent = { IconRes(if (advanced) R.drawable.ic_expand_less else R.drawable.ic_expand_more) },
            ) { Text(label) }
        }
        if (advanced) {
            item(contentType = "field", key = "homepage") {
                OutlinedTextField(
                    state = homepage,
                    label = { Text(stringResource(R.string.library_homepage)) },
                    lineLimits = TextFieldLineLimits.SingleLine,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
                    isError = !homepageOk,
                    supportingText = if (!homepageOk) ({ Text(stringResource(R.string.homepage_invalid)) }) else null,
                    modifier = Modifier.fillMaxWidth().padding(top = Spacing.Space100),
                )
            }
        }

        // What it holds and how it behaves.
        val behaviour = buildList {
            add("style")
            add("auto")
            if (r == null) add("hidden")
        }
        group(null, behaviour.size, id = "pack") { i, shapes ->
            when (behaviour[i]) {
                "style" -> ChoiceRow(
                    stringResource(R.string.pack_style), shapes,
                    listOf(Style.MONET to stringResource(R.string.section_mono), Style.COLOR to stringResource(R.string.section_color)),
                    style,
                ) { style = it }
                "auto" -> SwitchItem(stringResource(R.string.pack_auto_update), auto, shapes) { auto = it }
                // (When it is made: afterwards the pack switches its launcher entry itself.)
                else -> SwitchItem(stringResource(R.string.hide_icon), hidden, shapes) { hidden = it }
            }
        }

        // The pack's page, and what it shows (without it, opening the pack shows a small dialog).
        val pageRows = if (page) 4 else 1
        group(pageHeader, pageRows, id = "page") { i, shapes ->
            when (i) {
                0 -> SwitchItem(stringResource(R.string.pack_page_show), page, shapes) { page = it }
                1 -> SwitchItem(stringResource(R.string.pack_page_preview), preview, shapes) { preview = it }
                2 -> SwitchItem(stringResource(R.string.pack_page_about), about, shapes) { about = it }
                else -> SwitchItem(stringResource(R.string.pack_page_guide), guide, shapes) { guide = it }
            }
        }
    }
}

/** A row that is a switch (the row's click changes it), as on HomeTint's other pages. */
@Composable
private fun SwitchItem(label: String, on: Boolean, shapes: androidx.compose.material3.ListItemShapes, change: (Boolean) -> Unit) {
    SegmentedListItem(
        onClick = { change(!on) },
        shapes = shapes,
        colors = segmentedColors(),
        verticalAlignment = listItemAlignment(),
        modifier = Modifier.switchRow(on),
        trailingContent = { SettingSwitch(on) },
    ) { Text(label) }
}
