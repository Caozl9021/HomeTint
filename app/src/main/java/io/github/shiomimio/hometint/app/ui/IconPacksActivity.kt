// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package io.github.shiomimio.hometint.app.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.SmallExtendedFloatingActionButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import io.github.shiomimio.hometint.R
import io.github.shiomimio.hometint.app.Launchers
import io.github.shiomimio.hometint.app.data.IconPackExport
import io.github.shiomimio.hometint.app.data.IconPackExport.Record
import io.github.shiomimio.hometint.app.data.IconPackExport.State
import io.github.shiomimio.hometint.app.data.IconPackExport.Style
import io.github.shiomimio.hometint.app.data.LibraryRef
import io.github.shiomimio.hometint.app.data.Store
import io.github.shiomimio.hometint.core.Keys

/**
 * Icon packs made from HomeTint's icons (app/data/IconPackExport.kt): each one an app of its own that launchers using
 * icon packs apply, without root. Made and installed from here, updated when the icons have changed since, opened
 * (its own screen hides its launcher entry), removed.
 */
class IconPacksActivity : ComposeActivity() {
    override val dest get() = Dest.IconPacks

    @Composable
    override fun Content() = IconPacksScreen(ActivityNav(this))
}

/** One row: a pack this phone made (with its record), or one installed without a record here. */
private class PackRow(val pkg: String, val record: Record?, val installed: IconPackExport.Installed?, val changed: Boolean)

@Composable
fun IconPacksScreen(nav: Nav) {
    val ctx = LocalContext.current
    val tick = Store.tick.intValue
    val resumed = LocalResumeCount.current
    val running = IconPackExport.Task.running
    val states = IconPackExport.Task.states
    var reload by remember { mutableIntStateOf(0) }
    // What is installed and whether each pack still matches HomeTint's icons, read off the main thread (again after
    // returning from the installer, or when a make-and-install ends).
    val recordsTick = IconPackExport.recordsTick.intValue
    val rows by produceState<List<PackRow>?>(null, tick, resumed, running, reload, recordsTick, states.values.toList()) {
        value = withContext(Dispatchers.IO) {
            val records = IconPackExport.records(ctx)
            val stamps = HashMap<Style, String>()
            records.map { r ->
                PackRow(r.pkg, r, IconPackExport.installed(ctx, r.pkg), stamps.getOrPut(r.style) { IconPackExport.stamp(ctx, r.style) } != r.stamp)
            } +
                // A new pack still being installed.
                IconPackExport.pending(ctx).filter { p -> records.none { it.pkg == p.pkg } }.map { PackRow(it.pkg, it, null, false) } +
                IconPackExport.unmanaged(ctx).filter { p -> records.none { it.pkg == p } }.map { PackRow(it, null, IconPackExport.installed(ctx, it), false) }
        }
    }
    // The system's confirmation of a first install, started here when the page is in front.
    LaunchedEffect(resumed, states.values.toList()) {
        states.entries.filter { it.value is State.Confirm }.map { it.key to it.value as State.Confirm }.forEach { (pkg, s) ->
            states[pkg] = State.Installing
            runCatching { ctx.startActivity(s.intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
                .onFailure { states[pkg] = State.Failed(it.message ?: it.toString(), false) }
        }
    }
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    var creating by rememberSaveable { mutableStateOf(false) }
    val newText = stringResource(R.string.new_icon_pack)
    // A launcher HomeTint hooks (ColorOS, Pixel, AOSP) has no icon pack support: said, since then a pack does nothing here.
    val home = remember(resumed) { Launchers.current(ctx) }
    val unsupported = home in Keys.LAUNCHERS && runCatching { ctx.packageManager.getPackageInfo(home, 0) }.isSuccess

    Page(
        title = stringResource(R.string.icon_packs),
        onBack = nav.back,
        fabSpace = true,
        fab = {
            if (running == null) SmallExtendedFloatingActionButton(
                text = { Text(newText) },
                icon = { Icon(painterResource(R.drawable.ic_add), contentDescription = newText) },
                onClick = { creating = true },
            )
        },
    ) {
        if (unsupported) {
            item(contentType = "notice", key = "unsupported") {
                Text(
                    stringResource(R.string.packs_launcher_unsupported),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = Spacing.Space200),
                )
            }
        }
        val list = rows.orEmpty()
        group(null, list.size, key = { list[it].pkg }, id = "packs") { i, shapes ->
            val row = list[i]
            val r = row.record
            val inst = row.installed
            var menu by remember { mutableStateOf(false) }
            // (A failure from before no longer counts once that version is installed, by HomeTint or otherwise.)
            val state = states[row.pkg]?.takeUnless { it is State.Failed && r != null && inst != null && inst.versionCode >= r.versionCode }
            Box {
                SegmentedListItem(
                    onClick = { menu = true },
                    modifier = Modifier.secondaryClick { menu = true },
                    shapes = shapes,
                    colors = segmentedColors(),
                    verticalAlignment = listItemAlignment(),
                    leadingContent = {
                        val px = with(LocalDensity.current) { Spacing.Space700.roundToPx() }
                        if (inst != null) PreviewImage("pack-app:${row.pkg}:${inst.versionCode}", Spacing.Space700) {
                            runCatching { ctx.packageManager.getApplicationIcon(row.pkg).toBitmap(px, px) }.getOrNull()
                        } else IconRes(R.drawable.ic_grid_view)
                    },
                    supportingContent = {
                        val parts = buildList {
                            when (state) {
                                State.Building -> add(if (running == row.pkg && IconPackExport.Task.progress > 0) pluralStringResource(R.plurals.icon_count, IconPackExport.Task.progress, IconPackExport.Task.progress) else stringResource(R.string.creating))
                                State.Installing, is State.Confirm -> add(stringResource(R.string.pack_installing))
                                is State.Failed -> add(if (state.conflict) stringResource(R.string.pack_conflict) else stringResource(R.string.pack_failed, state.message.ifEmpty { "—" }))
                                else -> {
                                    if (r != null) add(stringResource(R.string.pack_version, r.versionCode.toInt()))
                                    if (r != null) add(pluralStringResource(R.plurals.icon_count, r.icons, r.icons))
                                    when {
                                        inst == null -> add(stringResource(R.string.pack_not_installed))
                                        r == null -> add(stringResource(R.string.pack_unmanaged))
                                        !inst.ours -> add(stringResource(R.string.pack_conflict))
                                        inst.versionCode < r.versionCode -> add(stringResource(R.string.pack_not_installed))
                                        row.changed -> add(stringResource(R.string.pack_changed))
                                    }
                                }
                            }
                        }
                        Text(parts.joinToString(" · "))
                    },
                ) { Text(r?.name ?: inst?.label ?: row.pkg) }
                val actions = buildList<Triple<Int, Int, () -> Unit>> {
                    val busy = running != null
                    if (r != null && !busy && (inst == null || inst.ours)) {
                        // Made again from the icons as they are now, as its next version.
                        add(Triple(if (inst == null) R.string.install else R.string.update, R.drawable.ic_refresh) {
                            IconPackExport.Task.export(ctx, r.copy(versionCode = maxOf(r.versionCode, inst?.versionCode ?: 0) + 1))
                        })
                        add(Triple(R.string.edit, R.drawable.ic_edit) { editing = r.pkg })
                    }
                    if (inst != null) {
                        add(Triple(R.string.open, R.drawable.ic_grid_view) { IconPackExport.Installer.open(ctx, row.pkg) })
                        add(Triple(R.string.uninstall, R.drawable.ic_delete) { IconPackExport.Installer.uninstall(ctx, row.pkg) })
                    } else if (r != null && !busy) {
                        add(Triple(R.string.delete, R.drawable.ic_delete) {
                            IconPackExport.forget(ctx, row.pkg)
                            states.remove(row.pkg)
                            reload++
                        })
                    }
                }
                DropdownMenuPopup(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuGroup(shapes = MenuDefaults.groupShape(0, 1)) {
                        actions.forEachIndexed { index, (label, icon, run) ->
                            DropdownMenuItem(
                                onClick = {
                                    menu = false
                                    run()
                                },
                                text = { Text(stringResource(label)) },
                                leadingIcon = { Icon(painterResource(icon), contentDescription = null) },
                                shape = MenuDefaults.itemShape(index, actions.size).shape,
                            )
                        }
                    }
                }
            }
        }
    }

    // A new pack, or another name, style or launcher entry for one (made again at once, as its next version).
    val edited = editing?.let { pkg -> rows?.firstOrNull { it.pkg == pkg }?.record }
    if (creating || edited != null) {
        val names = rows.orEmpty().mapNotNull { it.record?.name }.toSet()
        PackDialog(edited, names, onDismiss = { creating = false; editing = null }) { name, style, hidden, auto ->
            creating = false
            editing = null
            val r = edited?.let { it.copy(name = name, style = style, hidden = hidden, auto = auto, versionCode = it.versionCode + 1) }
                ?: Record(IconPackExport.newPackage(), name, 1, style, hidden, 0, "", 0, auto)
            IconPackExport.Task.export(ctx, r)
        }
    }
}

/** Name, style and launcher entry of a pack. */
@Composable
private fun PackDialog(r: Record?, names: Set<String>, onDismiss: () -> Unit, confirm: (String, Style, Boolean, Boolean) -> Unit) {
    // A new pack gets a name none of the others has ("… 2", "… 3"), so launchers' lists tell them apart.
    val base = stringResource(R.string.default_pack_name)
    val defaultName = remember(names) { generateSequence(1) { it + 1 }.map { if (it == 1) base else "$base $it" }.first { it !in names } }
    val name = rememberTextFieldState(r?.name ?: defaultName)
    var style by rememberSaveable { mutableStateOf(r?.style ?: Style.MONET) }
    var hidden by rememberSaveable { mutableStateOf(r?.hidden ?: true) }
    var auto by rememberSaveable { mutableStateOf(r?.auto ?: true) }
    val text = name.text.toString().trim()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (r == null) R.string.new_icon_pack else R.string.edit)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(
                    state = name,
                    label = { Text(stringResource(R.string.library_name)) },
                    lineLimits = TextFieldLineLimits.SingleLine,
                    isError = text.isEmpty(),
                    modifier = Modifier.fillMaxWidth(),
                )
                Column(Modifier.selectableGroup()) {
                    ChoiceLabel(stringResource(R.string.pack_style))
                    RadioRow(stringResource(R.string.section_mono), style == Style.MONET) { style = Style.MONET }
                    RadioRow(stringResource(R.string.section_color), style == Style.COLOR) { style = Style.COLOR }
                }
                // The pack's own launcher entry, when it is made: afterwards the pack switches it itself (HomeTint can't).
                if (r == null) Row(
                    Modifier.fillMaxWidth().heightIn(min = Spacing.Space700)
                        .toggleable(value = hidden, role = Role.Switch, onValueChange = { hidden = it }),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(stringResource(R.string.hide_icon), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                    // The app's one switch (icon in the thumb), as on every other page.
                    SettingSwitch(hidden)
                }
                // Made again by itself when HomeTint's icons change.
                Row(
                    Modifier.fillMaxWidth().heightIn(min = Spacing.Space700)
                        .toggleable(value = auto, role = Role.Switch, onValueChange = { auto = it }),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(stringResource(R.string.pack_auto_update), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                    SettingSwitch(auto)
                }
            }
        },
        confirmButton = {
            TextButton(shapes = ButtonDefaults.shapes(), enabled = text.isNotEmpty(), onClick = {
                confirm(text.take(LibraryRef.NAME_MAX), style, hidden, auto)
            }) { Text(stringResource(if (r == null) R.string.create else R.string.update)) }
        },
        dismissButton = { TextButton(shapes = ButtonDefaults.shapes(), onClick = onDismiss) { Text(stringResource(android.R.string.cancel)) } },
    )
}
