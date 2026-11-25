// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint, licensed under the GNU GPL v3 (see LICENSE).
@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package io.github.shiomimio.hometint.app.ui

import androidx.compose.material3.ButtonDefaults
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import io.github.shiomimio.hometint.R
import io.github.shiomimio.hometint.app.ColorMode
import io.github.shiomimio.hometint.app.LauncherControl
import io.github.shiomimio.hometint.app.LogExport
import io.github.shiomimio.hometint.app.NightMode
import io.github.shiomimio.hometint.app.SchemeStyle
import io.github.shiomimio.hometint.app.UiPrefs
import io.github.shiomimio.hometint.app.data.Backup
import io.github.shiomimio.hometint.app.data.Config
import io.github.shiomimio.hometint.app.data.Store

class SettingsActivity : ComposeActivity() {
    @Composable
    override fun Content() = SettingsScreen(ActivityNav(this))
}

private enum class SettingsDialog { STYLE, LANGUAGE, RESET, IMPORT }

/** Languages offered in the app (system per-app language); the names are endonyms. */
private val LANGUAGES = listOf(
    "en-US" to "English (US)", "en-GB" to "English (UK)", "ja" to "日本語",
    "zh-CN" to "简体中文", "zh-TW" to "繁體中文（台灣）", "zh-HK" to "繁體中文（香港）",
)

/** The offered language closest to a per-app locale tag ("en" -> en-US, "zh-Hant-TW" -> zh-TW); "" if none. */
private fun nearestLanguage(tag: String): String {
    if (tag.isEmpty()) return ""
    val l = java.util.Locale.forLanguageTag(tag)
    val offered = LANGUAGES.map { it.first to java.util.Locale.forLanguageTag(it.first) }
    offered.firstOrNull { (_, o) -> o.language == l.language && o.country == l.country }?.let { return it.first }
    if (l.language == "zh") {
        val hant = l.script == "Hant" || l.country in setOf("TW", "HK", "MO")
        return when {
            !hant -> "zh-CN"
            l.country == "HK" || l.country == "MO" -> "zh-HK"
            else -> "zh-TW"
        }
    }
    return offered.firstOrNull { (_, o) -> o.language == l.language }?.first ?: tag
}

@Composable
fun SettingsScreen(nav: Nav) {
    val ctx = LocalContext.current
    val tick = Store.tick.intValue
    val c = remember(tick) { Store.config }
    var dialog by rememberSaveable { mutableStateOf<SettingsDialog?>(null) }
    var importUri by rememberSaveable { mutableStateOf<Uri?>(null) }
    var hidden by remember { mutableStateOf(UiPrefs.iconHidden(ctx)) }
    var language by remember { mutableStateOf(UiPrefs.language(ctx)) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    fun say(id: Int) = scope.launch { snackbar.showSnackbar(ctx.getString(id)) }
    fun io(ok: Int, fail: Int, block: () -> Unit) = scope.launch {
        val r = withContext(Dispatchers.IO) { runCatching(block).isSuccess }
        say(if (r) ok else fail)
    }

    val exportDoc = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) io(R.string.exported, R.string.export_failed) {
            ctx.contentResolver.openOutputStream(uri)?.use { Backup.export(it) } ?: error("no stream")
        }
    }
    val exportLog = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri != null) io(R.string.exported, R.string.export_failed) {
            ctx.contentResolver.openOutputStream(uri)?.use { LogExport.write(ctx, it) } ?: error("no stream")
        }
    }
    val importDoc = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            importUri = uri
            dialog = SettingsDialog.IMPORT
        }
    }

    val languages = listOf("" to stringResource(R.string.follow_system)) + LANGUAGES
    val generalHeader = stringResource(R.string.section_general)
    val backupHeader = stringResource(R.string.section_backup)
    val advancedHeader = stringResource(R.string.section_advanced)

    Page(title = stringResource(R.string.settings), onBack = nav.back, snackbar = snackbar) {
        item(contentType = "header") { GroupHeader(stringResource(R.string.theme)) }
        item(contentType = "choice") {
            ConnectedChoice(
                listOf(
                    NightMode.SYSTEM to stringResource(R.string.follow_system),
                    NightMode.LIGHT to stringResource(R.string.theme_light),
                    NightMode.DARK to stringResource(R.string.theme_dark),
                ),
                UiPrefs.night,
            ) { UiPrefs.setNight(ctx, it) }
        }
        item(contentType = "header") { GroupHeader(stringResource(R.string.color_mode)) }
        item(contentType = "choice") {
            // Short labels so the four options fit one row; the header says what they are.
            ConnectedChoice(
                ColorMode.entries.map { it to if (it == ColorMode.SYSTEM) Labels.colorMode(ctx, it) else it.key },
                UiPrefs.colorMode,
            ) { UiPrefs.setColorMode(ctx, it) }
        }
        // The palette style only applies to generated colours; hidden while the system colours are used.
        if (UiPrefs.colorMode != ColorMode.SYSTEM) {
            group(null, 1) { _, shapes ->
                NavItem(R.drawable.ic_palette, stringResource(R.string.scheme_style), Labels.style(ctx, UiPrefs.style), shapes) { dialog = SettingsDialog.STYLE }
            }
        }

        val general = buildList {
            if (UiPrefs.languageSupported) add("lang")
            add("hide")
        }
        group(generalHeader, general.size) { i, shapes ->
            if (general[i] == "lang") {
                NavItem(R.drawable.ic_language, stringResource(R.string.language),
                    languages.firstOrNull { it.first == nearestLanguage(language) }?.second ?: language, shapes) { dialog = SettingsDialog.LANGUAGE }
            } else {
                SegmentedListItem(
                    onClick = {
                        UiPrefs.setIconHidden(ctx, !hidden)
                        hidden = !hidden
                    },
                    shapes = shapes,
                    colors = segmentedColors(),
                    modifier = Modifier.switchRow(hidden),
                    leadingContent = { IconRes(R.drawable.ic_visibility_off) },
                    supportingContent = { Text(stringResource(R.string.hide_icon_summary)) },
                    trailingContent = { SettingSwitch(hidden) },
                ) { Text(stringResource(R.string.hide_icon)) }
            }
        }

        group(backupHeader, 3) { i, shapes ->
            when (i) {
                0 -> NavItem(R.drawable.ic_upload, stringResource(R.string.export_backup), null, shapes) {
                    exportDoc.launch("hometint-backup-" + SimpleDateFormat("yyyyMMdd", Locale.ROOT).format(Date()) + ".zip")
                }
                1 -> NavItem(R.drawable.ic_download, stringResource(R.string.import_backup), null, shapes) {
                    importDoc.launch(arrayOf("application/zip", "application/octet-stream"))
                }
                else -> NavItem(R.drawable.ic_delete, stringResource(R.string.reset_all), null, shapes) { dialog = SettingsDialog.RESET }
            }
        }

        group(advancedHeader, 5) { i, shapes ->
            when (i) {
                0 -> NavItem(R.drawable.ic_restart_alt, stringResource(R.string.restart_launcher), null, shapes) {
                    scope.launch {
                        val r = withContext(Dispatchers.IO) { LauncherControl.restart() }
                        say(if (r == LauncherControl.Result.FAILED) R.string.restart_failed else R.string.restarting)
                    }
                }
                1 -> NavItem(R.drawable.ic_refresh, stringResource(R.string.refresh_icons), null, shapes) {
                    Store.refreshLauncher()
                    say(R.string.refreshed)
                }
                2 -> NavItem(R.drawable.ic_health_and_safety, stringResource(R.string.rearm_guard), null, shapes) {
                    Store.rearmGuard()
                    say(R.string.rearmed)
                }
                3 -> SegmentedListItem(
                    onClick = { Store.update { it.copy(debug = !c.debug) } },
                    shapes = shapes,
                    colors = segmentedColors(),
                    modifier = Modifier.switchRow(c.debug),
                    leadingContent = { IconRes(R.drawable.ic_bug_report) },
                    supportingContent = { Text(stringResource(R.string.debug_log_summary)) },
                    trailingContent = { SettingSwitch(c.debug) },
                ) { Text(stringResource(R.string.debug_log)) }
                else -> NavItem(R.drawable.ic_receipt_long, stringResource(R.string.export_log), stringResource(R.string.export_log_summary), shapes) {
                    exportLog.launch(LogExport.fileName())
                }
            }
        }
    }

    when (dialog) {
        SettingsDialog.STYLE -> ChoiceDialog(
            title = stringResource(R.string.scheme_style),
            options = SchemeStyle.entries.map { it to Labels.style(ctx, it) },
            selected = UiPrefs.style,
            confirm = stringResource(R.string.apply),
            onDismiss = { dialog = null },
        ) { UiPrefs.setStyle(ctx, it); dialog = null }
        SettingsDialog.LANGUAGE -> ChoiceDialog(
            title = stringResource(R.string.language),
            options = languages,
            selected = languages.firstOrNull { it.first == nearestLanguage(language) }?.first ?: "",
            confirm = stringResource(R.string.apply),
            onDismiss = { dialog = null },
        ) {
            dialog = null
            language = it
            UiPrefs.setLanguage(ctx, it)
        }
        SettingsDialog.RESET -> ConfirmDialog(stringResource(R.string.reset_all_confirm), stringResource(R.string.reset), { dialog = null }) {
            dialog = null
            Store.update { Config() }
        }
        SettingsDialog.IMPORT -> ConfirmDialog(stringResource(R.string.import_confirm), stringResource(R.string.import_backup), { dialog = null }) {
            dialog = null
            val uri = importUri ?: return@ConfirmDialog
            io(R.string.imported, R.string.import_failed) {
                ctx.contentResolver.openInputStream(uri)?.use { Backup.import(it) } ?: error("no stream")
            }
        }
        null -> Unit
    }
}

/** Single choice in a dialog: a selectable segmented list with radio buttons, as in the official samples. */
@Composable
fun <T> ChoiceDialog(
    title: String,
    options: List<Pair<T, String>>,
    selected: T?,
    confirm: String,
    onDismiss: () -> Unit,
    onSelect: (T) -> Unit,
) {
    // m3 dialogs: with two actions one confirms and one dismisses; the confirming one waits for a choice.
    var choice by rememberSaveable { mutableStateOf(selected) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(
                Modifier.selectableGroup().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
            ) {
                options.forEachIndexed { i, (value, label) ->
                    SegmentedListItem(
                        selected = value == choice,
                        onClick = { choice = value },
                        shapes = ListItemDefaults.segmentedShapes(index = i, count = options.size),
                        colors = segmentedColors(),
                        leadingContent = { RadioButton(selected = value == choice, onClick = null) },
                    ) { Text(label) }
                }
            }
        },
        confirmButton = {
            val c = choice
            TextButton(shapes = ButtonDefaults.shapes(), enabled = c != null, onClick = { if (c != null) onSelect(c) }) { Text(confirm) }
        },
        dismissButton = { TextButton(shapes = ButtonDefaults.shapes(), onClick = onDismiss) { Text(stringResource(android.R.string.cancel)) } },
    )
}

@Composable
fun ConfirmDialog(title: String, confirm: String, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        confirmButton = { TextButton(shapes = ButtonDefaults.shapes(), onClick = onConfirm) { Text(confirm) } },
        dismissButton = { TextButton(shapes = ButtonDefaults.shapes(), onClick = onDismiss) { Text(stringResource(android.R.string.cancel)) } },
    )
}
