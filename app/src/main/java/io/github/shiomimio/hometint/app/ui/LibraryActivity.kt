// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package io.github.shiomimio.hometint.app.ui

import androidx.compose.ui.semantics.contentDescription
import androidx.compose.material3.ToggleFloatingActionButtonDefaults.animateIcon
import androidx.compose.material3.ToggleFloatingActionButton
import androidx.compose.material3.FloatingActionButtonMenuItem
import androidx.compose.material3.FloatingActionButtonMenu
import androidx.activity.compose.BackHandler
import androidx.compose.material3.ButtonDefaults
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndSelectAll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.ui.res.painterResource
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.SmallExtendedFloatingActionButton
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxDefaults
import androidx.compose.material3.SwipeToDismissBoxState
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import io.github.shiomimio.hometint.R
import io.github.shiomimio.hometint.app.data.Libraries
import io.github.shiomimio.hometint.app.data.LibraryRef
import io.github.shiomimio.hometint.app.data.Store

/** Icon libraries: enable, order (first match wins), browse, rename, delete; import a zip. */
class LibraryActivity : ComposeActivity() {
    override val dest get() = Dest.Libraries

    /**
     * A zip opened or shared from another app (Files), with when it arrived: each one is asked about once, also one
     * that arrives while this page is open, and the same file shared again.
     */
    private val incoming = androidx.compose.runtime.mutableStateOf<Incoming?>(null)

    override fun onCreate(savedInstanceState: android.os.Bundle?) {
        // After rotating: the zip and arrival kept, so it isn't asked about again.
        val savedUri = savedInstanceState?.let { androidx.core.os.BundleCompat.getParcelable(it, KEY_URI, Uri::class.java) }
        incoming.value = if (savedUri != null) Incoming(savedUri, savedInstanceState.getLong(KEY_AT))
        else incomingZip(intent)?.let { Incoming(it, android.os.SystemClock.elapsedRealtimeNanos()) }
        super.onCreate(savedInstanceState)
    }

    override fun onSaveInstanceState(outState: android.os.Bundle) {
        super.onSaveInstanceState(outState)
        incoming.value?.let {
            outState.putParcelable(KEY_URI, it.uri)
            outState.putLong(KEY_AT, it.at)
        }
    }

    // (Shared while this page is open: the system hands the zip to it instead of opening another page.)
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        incomingZip(intent)?.let { incoming.value = Incoming(it, android.os.SystemClock.elapsedRealtimeNanos()) }
    }

    @Composable
    override fun Content() {
        LibraryScreen(ActivityNav(this), incoming.value)
    }

    private companion object {
        const val KEY_URI = "incoming_uri"
        const val KEY_AT = "incoming_at"
    }

    private fun incomingZip(i: Intent?): Uri? = when (i?.action) {
        Intent.ACTION_VIEW -> i.data
        Intent.ACTION_SEND -> androidx.core.content.IntentCompat.getParcelableExtra(i, Intent.EXTRA_STREAM, Uri::class.java)
        else -> null
    }
}

/** A zip handed to the page and when it arrived. */
data class Incoming(val uri: Uri, val at: Long)

/** Open dialog; [libId] names the library being renamed. Kept across rotation and window changes. */
private sealed interface LibDialog {
    data class Name(val uri: Uri?, val libId: String?, val initial: String) : LibDialog
}

private val libDialogSaver = listSaver<LibDialog?, Any?>(
    save = { d ->
        when (d) {
            is LibDialog.Name -> listOf("name", d.uri, d.libId, d.initial)
            null -> emptyList()
        }
    },
    restore = { l ->
        when (l.firstOrNull()) {
            "name" -> LibDialog.Name(l[1] as Uri?, l[2] as String?, l[3] as String)
            else -> null
        }
    },
)

@Composable
fun LibraryScreen(nav: Nav, incoming: Incoming? = null) {
    val ctx = LocalContext.current
    val tick = Store.tick.intValue
    val libs = remember(tick) { Store.config.libraries }
    var dialog by rememberSaveable(stateSaver = libDialogSaver) { mutableStateOf<LibDialog?>(null) }
    val importing = Libraries.Task.running
    val imported = Libraries.Task.progress
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val failedText = stringResource(R.string.import_failed)
    // The name a shared library carries, else the file's name (both read off the main thread).
    fun askName(uri: Uri) = scope.launch {
        val name = withContext(Dispatchers.IO) { Libraries.sharedName(ctx, uri) ?: displayName(ctx, uri) }
        dialog = LibDialog.Name(uri, null, name ?: ctx.getString(R.string.libraries))
    }
    val pickZip = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) askName(uri)
    }
    // A zip opened or shared from another app: asked about once (not again after rotating).
    var asked by rememberSaveable { mutableStateOf(0L) }
    LaunchedEffect(incoming) {
        if (incoming != null && asked != incoming.at) {
            asked = incoming.at
            askName(incoming.uri)
        }
    }
    val shareText = stringResource(R.string.share)
    val exportFailed = stringResource(R.string.export_failed)
    /** Shares a library as a zip through the system share sheet. */
    fun share(lib: LibraryRef) = scope.launch {
        val uri = withContext(Dispatchers.IO) { runCatching { Libraries.shareFile(ctx, lib.id, lib.name) }.getOrNull() }
        if (uri == null) {
            snackbar.currentSnackbarData?.dismiss()
            snackbar.showSnackbar(exportFailed, withDismissAction = true, duration = SnackbarDuration.Long)
            return@launch
        }
        val send = Intent(Intent.ACTION_SEND).setType("application/zip").putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        send.clipData = android.content.ClipData.newRawUri(lib.name, uri)
        runCatching { ctx.startActivity(Intent.createChooser(send, lib.name)) }
    }
    // Export: the library being saved while the file picker is open (by id, kept across rotation).
    var exporting by rememberSaveable { mutableStateOf<String?>(null) }
    val exportZip = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        val lib = Store.config.libraries.firstOrNull { it.id == exporting }
        exporting = null
        if (uri == null || lib == null) return@rememberLauncherForActivityResult
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching { ctx.contentResolver.openOutputStream(uri)?.use { Libraries.writeZip(lib.id, lib.name, it) } ?: error("no stream") }.isSuccess
            }
            snackbar.currentSnackbarData?.dismiss()
            if (ok) snackbar.showSnackbar(ctx.getString(R.string.log_exported))
            else snackbar.showSnackbar(exportFailed, withDismissAction = true, duration = SnackbarDuration.Long)
        }
    }

    LaunchedEffect(Unit) {
        // Matched-app counts change when apps are installed or removed.
        val counts = withContext(Dispatchers.IO) { Store.config.libraries.associate { it.id to Libraries.matchedCount(ctx, it.id) } }
        Store.update { c -> c.copy(libraries = c.libraries.map { l -> counts[l.id]?.let { l.copy(matched = it) } ?: l }) }
    }

    fun import(uri: Uri, name: String) {
        dialog = null
        Libraries.Task.start(ctx, uri, name)
    }

    val done = Libraries.Task.result
    LaunchedEffect(done) {
        if (done == null) return@LaunchedEffect
        // Cleared only after it is shown: clearing first changes the key and cancels this effect mid-message.
        done.onSuccess { ref ->
            if (Libraries.Task.creating) {
                // Made to be shared: offer it at once.
                val r = snackbar.showSnackbar(ctx.getString(R.string.library_created, ref.name), actionLabel = shareText,
                    duration = SnackbarDuration.Long)
                if (r == SnackbarResult.ActionPerformed) Store.config.libraries.firstOrNull { it.id == ref.id }?.let { share(it) }
                return@onSuccess
            }
            // Nothing matched: say how files are matched (the requirement that wasn't met).
            snackbar.showSnackbar(
                if (ref.matched == 0) ctx.getString(R.string.import_no_match, ref.count)
                else ctx.getString(R.string.imported_summary, ref.count, ref.matched),
            )
        }.onFailure { e ->
            snackbar.showSnackbar(if (e is Libraries.NoIconsException) ctx.getString(R.string.import_no_icons) else failedText)
        }
        if (Libraries.Task.result == done) Libraries.Task.result = null
    }

    val undoText = stringResource(R.string.undo)
    // Removing (swipe or menu) takes effect at once; the snackbar offers Undo (m3 lists: swipe, snackbar: undo).
    fun delete(lib: LibraryRef) {
        val removed = Store.deleteLibrary(lib.id) ?: return
        scope.launch {
            snackbar.currentSnackbarData?.dismiss()
            val r = snackbar.showSnackbar(ctx.getString(R.string.library_deleted, lib.name), actionLabel = undoText, duration = SnackbarDuration.Long)
            if (r == SnackbarResult.ActionPerformed) Store.restoreLibrary(removed)
        }
    }

    fun reorder(lib: LibraryRef, by: Int) = Store.update { c ->
        val l = c.libraries.toMutableList()
        val i = l.indexOfFirst { it.id == lib.id }
        val j = i + by
        if (i < 0 || j !in l.indices) c else c.copy(libraries = l.apply { add(j, removeAt(i)) })
    }

    // Drag and drop: a zip dropped on the page is imported like a picked one.
    DropTarget(accept = { it.endsWith("zip") || it == "application/octet-stream" }, onDrop = { uri -> askName(uri) }) {
    Page(
        title = stringResource(R.string.libraries),
        onBack = nav.back,
        snackbar = snackbar,
        fab = {
            // Two ways to add a library: the Expressive FAB menu (official sample). One job at a time: the button
            // returns when the running import or creation ends.
            if (!importing) {
                var fabMenu by rememberSaveable { mutableStateOf(false) }
                BackHandler(fabMenu) { fabMenu = false }
                val toggleLabel = stringResource(R.string.library_actions)
                FloatingActionButtonMenu(
                    expanded = fabMenu,
                    button = {
                        ToggleFloatingActionButton(
                            checked = fabMenu,
                            onCheckedChange = { fabMenu = it },
                            modifier = Modifier.semantics { contentDescription = toggleLabel },
                        ) {
                            Icon(
                                painterResource(if (checkedProgress > 0.5f) R.drawable.ic_close else R.drawable.ic_add),
                                contentDescription = null,
                                modifier = Modifier.animateIcon({ checkedProgress }),
                            )
                        }
                    },
                ) {
                    FloatingActionButtonMenuItem(
                        onClick = {
                            fabMenu = false
                            ctx.startActivity(Intent(ctx, CreateLibraryActivity::class.java))
                        },
                        icon = { Icon(painterResource(R.drawable.ic_library_add), contentDescription = null) },
                        text = { Text(stringResource(R.string.new_library)) },
                    )
                    FloatingActionButtonMenuItem(
                        onClick = {
                            fabMenu = false
                            pickZip.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream"))
                        },
                        icon = { Icon(painterResource(R.drawable.ic_file_open), contentDescription = null) },
                        text = { Text(stringResource(R.string.import_zip)) },
                    )
                }
            }
        },
    ) {
        if (importing) {
            group(null, 1, id = "importing") { _, shapes ->
                SegmentedListItem(
                    verticalAlignment = listItemAlignment(),
                    shapes = shapes,
                    colors = segmentedColors(),
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    leadingContent = { LoadingIndicator(Modifier.size(Spacing.Space300)) },
                ) {
                    Text(when {
                        imported > 0 -> pluralStringResource(R.plurals.icon_count, imported, imported)
                        Libraries.Task.creating -> stringResource(R.string.creating)
                        else -> stringResource(R.string.importing)
                    })
                }
            }
        }
        group(null, libs.size, key = { libs[it].id }, id = "libraries") { i, shapes ->
            val lib = libs[i]
            var menu by remember { mutableStateOf(false) }
            // Not saveable: a library brought back with Undo has the same key and must not come back dismissed.
            val positional = SwipeToDismissBoxDefaults.positionalThreshold
            val swipe = remember(lib.id) { SwipeToDismissBoxState(SwipeToDismissBoxValue.Settled, positional) }
            SwipeToDismissBox(
                state = swipe,
                enableDismissFromStartToEnd = false,
                onDismiss = { delete(lib) },
                // Only while swiping: the row's pressed shape would show it at the corners otherwise.
                backgroundContent = {
                    if (swipe.dismissDirection == SwipeToDismissBoxValue.EndToStart) SwipeAction(R.drawable.ic_delete, stringResource(R.string.delete)) { delete(lib) }
                },
            ) {
            Box {
                SegmentedListItem(
                    verticalAlignment = listItemAlignment(),
                    onClick = { menu = true },
                    // Secondary click (mouse, trackpad) opens the same menu.
                    modifier = Modifier.secondaryClick { menu = true },
                    shapes = shapes,
                    colors = segmentedColors(),
                    leadingContent = { IconRes(if (lib.saved) R.drawable.ic_library_add else R.drawable.ic_collections) },
                    supportingContent = {
                        Text(pluralStringResource(R.plurals.icon_count, lib.count, lib.count) + " · " +
                            pluralStringResource(R.plurals.app_count, lib.matched, lib.matched))
                    },
                    trailingContent = {
                        SettingSwitch(lib.enabled, label = lib.name) { on ->
                            Store.update { c -> c.copy(libraries = c.libraries.map { if (it.id == lib.id) it.copy(enabled = on) else it }) }
                        }
                    },
                ) { Text(lib.name) }
                // Expressive menu: DropdownMenuPopup + DropdownMenuGroup + position-shaped items (official sample).
                // (label, icon, action); every item carries its icon (owner's choice, as in NavTint).
                val actions = buildList<Triple<Int, Int, () -> Unit>> {
                    add(Triple(R.string.browse, R.drawable.ic_grid_view) {
                        ctx.startActivity(Intent(ctx, IconPickerActivity::class.java)
                            .putExtra(IconPickerActivity.EXTRA_MODE, IconPickerActivity.MODE_BROWSE)
                            .putExtra(IconPickerActivity.EXTRA_LIBRARY, lib.id))
                    })
                    add(Triple(R.string.rename, R.drawable.ic_edit) { dialog = LibDialog.Name(null, lib.id, lib.name) })
                    add(Triple(R.string.share, R.drawable.ic_share) { share(lib) })
                    add(Triple(R.string.export, R.drawable.ic_download) {
                        exporting = lib.id
                        exportZip.launch(Libraries.fileName(lib.name))
                    })
                    if (i > 0) add(Triple(R.string.move_up, R.drawable.ic_arrow_upward) { reorder(lib, -1) })
                    if (i < libs.lastIndex) add(Triple(R.string.move_down, R.drawable.ic_arrow_downward) { reorder(lib, 1) })
                    add(Triple(R.string.delete, R.drawable.ic_delete) { delete(lib) })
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
    }

    }

    when (val d = dialog) {
        is LibDialog.Name -> {
            val field = rememberTextFieldState()
            var filled by rememberSaveable(d) { mutableStateOf(false) }
            LaunchedEffect(d) {
                if (!filled) field.setTextAndSelectAll(d.initial)
                filled = true
            }
            val name = field.text.toString().trim()
            fun confirm() {
                if (name.isEmpty()) return
                if (d.uri != null) import(d.uri, name) else {
                    Store.update { c -> c.copy(libraries = c.libraries.map { if (it.id == d.libId) it.copy(name = name) else it }) }
                    dialog = null
                }
            }
            AlertDialog(
                onDismissRequest = { dialog = null },
                title = { Text(stringResource(if (d.libId != null) R.string.rename else R.string.library_name)) },
                text = {
                    // The field is what the dialog is for: focused (keyboard up) when it opens; Done confirms.
                    val focus = remember { FocusRequester() }
                    OutlinedTextField(
                        state = field,
                        lineLimits = androidx.compose.foundation.text.input.TextFieldLineLimits.SingleLine,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        onKeyboardAction = { confirm() },
                        modifier = Modifier.focusRequester(focus),
                    )
                    LaunchedEffect(Unit) { focus.requestFocus() }
                },
                confirmButton = {
                    TextButton(shapes = ButtonDefaults.shapes(), enabled = name.isNotEmpty(), onClick = { confirm() }) {
                        Text(stringResource(if (d.uri != null) R.string.import_zip else R.string.rename))
                    }
                },
                dismissButton = { TextButton(shapes = ButtonDefaults.shapes(), onClick = { dialog = null }) { Text(stringResource(android.R.string.cancel)) } },
            )
        }
        null -> Unit
    }
}

private fun displayName(ctx: Context, uri: Uri): String? = runCatching {
    ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
        if (c.moveToFirst()) c.getString(0) else null
    }
}.getOrNull()?.substringBeforeLast('.')
