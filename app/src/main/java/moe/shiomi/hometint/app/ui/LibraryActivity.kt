// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package moe.shiomi.hometint.app.ui

import androidx.compose.ui.platform.LocalDensity
import androidx.core.graphics.drawable.toBitmap
import androidx.compose.runtime.produceState
import androidx.core.graphics.scale
import moe.shiomi.hometint.app.data.ColorShape
import androidx.compose.ui.semantics.Role
import androidx.compose.material3.RadioButton
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxDefaults
import androidx.compose.material3.SwipeToDismissBoxState
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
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
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import moe.shiomi.hometint.R
import moe.shiomi.hometint.app.CommunityFeature
import moe.shiomi.hometint.app.data.Covers
import moe.shiomi.hometint.app.data.IconPacks
import moe.shiomi.hometint.app.data.LauncherOverrides
import moe.shiomi.hometint.app.data.Libraries
import moe.shiomi.hometint.app.data.LibSource
import moe.shiomi.hometint.app.data.LibraryRef
import moe.shiomi.hometint.app.data.Store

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

    /**
     * A zip another app hands over. Only content addresses: a file path would have this app open a file the sender may
     * not be able to read itself.
     */
    private fun incomingZip(i: Intent?): Uri? = when (i?.action) {
        Intent.ACTION_VIEW -> i.data
        Intent.ACTION_SEND -> androidx.core.content.IntentCompat.getParcelableExtra(i, Intent.EXTRA_STREAM, Uri::class.java)
        else -> null
    }?.takeIf { it.scheme == android.content.ContentResolver.SCHEME_CONTENT }
}

/** A zip handed to the page and when it arrived. */
data class Incoming(val uri: Uri, val at: Long)

/** Open dialog, kept across rotation and window changes. */
private sealed interface LibDialog {
    /** Renaming library [libId], whose name is [initial]. */
    data class Name(val libId: String, val initial: String) : LibDialog

    /** Turning a library on: how its colour icons are drawn, and what happens to apps set one by one. */
    data class Apply(val libId: String) : LibDialog
}

private val libDialogSaver = listSaver<LibDialog?, Any?>(
    save = { d ->
        when (d) {
            is LibDialog.Name -> listOf("name", d.libId, d.initial)
            is LibDialog.Apply -> listOf("apply", d.libId)
            null -> emptyList()
        }
    },
    restore = { l ->
        when (l.firstOrNull()) {
            // (Counted from the end: states saved by earlier builds carry an unused address before these two.)
            "name" -> (l[l.size - 2] as? String)?.let { LibDialog.Name(it, l.last() as? String ?: "") }
            "apply" -> LibDialog.Apply(l[1] as String)
            else -> null
        }
    },
)

@Composable
fun LibraryScreen(nav: Nav, incoming: Incoming? = null) {
    val ctx = LocalContext.current
    val resources = LocalResources.current
    // Library names and descriptions in the app's language, where their authors translated them.
    val locale = LocalConfiguration.current.locales[0]
    val tick = Store.tick.intValue
    val libs = remember(tick) { Store.config.libraries }
    var dialog by rememberSaveable(stateSaver = libDialogSaver) { mutableStateOf<LibDialog?>(null) }
    val importing = Libraries.Task.running
    val imported = Libraries.Task.progress
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val failedText = stringResource(R.string.import_failed)
    // A zip to import: shown first (its info and icons); installed only when confirmed there. The file's name (read
    // off the main thread) stands in for a library without a name of its own.
    fun preview(uri: Uri) = scope.launch {
        val name = withContext(Dispatchers.IO) { displayName(ctx, uri) } ?: resources.getString(R.string.libraries)
        ImportPreviewActivity.open(ctx, uri, name)
    }
    val pickZip = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) preview(uri)
    }
    // A zip opened or shared from another app: asked about once (not again after rotating).
    var asked by rememberSaveable { mutableLongStateOf(0L) }
    LaunchedEffect(incoming) {
        if (incoming != null && asked != incoming.at) {
            asked = incoming.at
            preview(incoming.uri)
        }
    }
    val shareText = stringResource(R.string.share)
    val applyText = stringResource(R.string.apply)
    val exportFailed = stringResource(R.string.export_failed)
    /** Shares a library as a zip through the system share sheet. */
    fun share(lib: LibraryRef) = scope.launch {
        val uri = withContext(Dispatchers.IO) { runCatching { Libraries.shareFile(ctx, lib) }.getOrNull() }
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
                runCatching { ctx.contentResolver.openOutputStream(uri)?.use { Libraries.writeZip(lib, it) } ?: error("no stream") }.isSuccess
            }
            snackbar.currentSnackbarData?.dismiss()
            if (ok) snackbar.showSnackbar(resources.getString(R.string.log_exported))
            else snackbar.showSnackbar(exportFailed, withDismissAction = true, duration = SnackbarDuration.Long)
        }
    }

    // Installed themed-icon sources (Lawnicons, Arcticons…) no library was made from yet: offered to move over.
    val migratable by produceState<List<Pair<IconPacks.Pack, IconPacks.Meta>>>(emptyList(), tick) {
        value = withContext(Dispatchers.IO) {
            val converted = Store.config.libraries.mapNotNullTo(HashSet()) { l -> l.source?.takeIf { it.kind == LibSource.PACK }?.pack }
            runCatching { IconPacks.migratable(ctx, converted) }.getOrDefault(emptyList())
        }
    }

    // Launchers with icons set app by app (Lawnchair, Kvaesitso): offered as a row until read once, then from the
    // menu (to read again after more were set there).
    var readTick by remember { mutableIntStateOf(0) }
    val installedLaunchers by produceState<List<Pair<LauncherOverrides.Launcher, Boolean>>>(emptyList(), tick, readTick) {
        value = withContext(Dispatchers.IO) {
            runCatching { LauncherOverrides.installed(ctx).map { it to LauncherOverrides.isRead(ctx, it) } }.getOrDefault(emptyList())
        }
    }
    val launchers = installedLaunchers.filter { !it.second }.map { it.first }
    val readLaunchers = installedLaunchers.filter { it.second }.map { it.first }
    var choosingLauncher by rememberSaveable { mutableStateOf(false) }
    // The launcher being read (one at a time, outside the page: LauncherOverrides.Job), and what it gave.
    val reading = LauncherOverrides.Job.running
    fun moveOver(l: LauncherOverrides.Launcher) = LauncherOverrides.Job.start(ctx, l)
    val moved = LauncherOverrides.Job.finished
    LaunchedEffect(moved) {
        if (moved == null) return@LaunchedEffect
        val l = moved.launcher
        val outcome = moved.outcome
        val applied = moved.applied
        readTick++
        run {
            snackbar.currentSnackbarData?.dismiss()
            when {
                outcome is LauncherOverrides.Outcome.NoRoot ->
                    snackbar.showSnackbar(resources.getString(R.string.system_icons_no_root), withDismissAction = true, duration = SnackbarDuration.Long)
                applied == null ->
                    snackbar.showSnackbar(resources.getString(R.string.migrate_failed, l.label), withDismissAction = true, duration = SnackbarDuration.Long)
                applied.applied == 0 && applied.skipped == 0 -> snackbar.showSnackbar(resources.getString(R.string.migrate_none, l.label))
                else -> {
                    val text = resources.getQuantityString(R.plurals.migrated_count, applied.applied, applied.applied) +
                        if (applied.skipped > 0) resources.getQuantityString(R.plurals.migrate_skipped, applied.skipped, applied.skipped) else ""
                    if (applied.applied == 0) {
                        snackbar.showSnackbar(text, withDismissAction = true, duration = SnackbarDuration.Long)
                    } else {
                        val r = snackbar.showSnackbar(text, actionLabel = resources.getString(R.string.undo), duration = SnackbarDuration.Long)
                        if (r == SnackbarResult.ActionPerformed) LauncherOverrides.undo(applied.before)
                    }
                }
            }
        }
        // (Cleared only after it is shown: clearing first changes the key and cancels this effect mid-message.)
        if (LauncherOverrides.Job.finished === moved) LauncherOverrides.Job.finished = null
    }

    // Libraries converted from an icon pack that has been updated since: offered a new version (pack -> its version).
    var packUpdates by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    LaunchedEffect(Unit) {
        // Matched-app counts change when apps are installed or removed.
        val counts = withContext(Dispatchers.IO) { Store.config.libraries.associate { it.id to Libraries.matchedCount(ctx, it.id) } }
        Store.update { c -> c.copy(libraries = c.libraries.map { l -> counts[l.id]?.let { l.copy(matched = it) } ?: l }) }
    }
    LaunchedEffect(tick) {
        packUpdates = withContext(Dispatchers.IO) { Libraries.packUpdates(ctx, Store.config.libraries) }
    }
    /** A new version of a library made here: the create page with its info and choices, the version raised. */
    fun update(lib: LibraryRef) = ctx.startActivity(Intent(ctx, CreateLibraryActivity::class.java).putExtra(CreateLibraryActivity.EXTRA_UPDATE, lib.id))

    /**
     * Turns a library on. Asked first when there is a choice to make: how its colour icons are drawn, and whether
     * apps set one by one keep their settings (the owner's rule: ask, don't decide).
     */
    fun apply(lib: LibraryRef) {
        val (mono, color) = conflictsOf(lib)
        if (lib.color > 0 || mono.isNotEmpty() || color.isNotEmpty()) {
            dialog = LibDialog.Apply(lib.id)
        } else {
            Store.update { cfg -> cfg.copy(libraries = cfg.libraries.map { if (it.id == lib.id) it.copy(enabled = true) else it }) }
        }
    }

    // (Not an update started on the start page: that page says how it went.)
    val done = Libraries.Task.finished?.takeIf { it.owner == null }
    LaunchedEffect(done) {
        if (done == null) return@LaunchedEffect
        // Cleared only after it is shown: clearing first changes the key and cancels this effect mid-message.
        done.result.onSuccess { ref ->
            val title = ref.title(resources.configuration.locales[0])
            when (done.kind) {
                Libraries.Task.Kind.CREATE -> {
                    // Made to be shared: offer it at once.
                    val r = snackbar.showSnackbar(resources.getString(R.string.library_created, title), actionLabel = shareText,
                        duration = SnackbarDuration.Long)
                    if (r == SnackbarResult.ActionPerformed) Store.config.libraries.firstOrNull { it.id == ref.id }?.let { share(it) }
                    return@onSuccess
                }
                // Someone else's icons: not offered for sharing (the screen said why); offered to apply, the step a pack
                // moved over from another app is made for (it comes switched off, like an installed library).
                Libraries.Task.Kind.CONVERT -> {
                    val r = snackbar.showSnackbar(resources.getString(R.string.library_created, title), actionLabel = applyText,
                        duration = SnackbarDuration.Long)
                    if (r == SnackbarResult.ActionPerformed) Store.config.libraries.firstOrNull { it.id == ref.id }?.let { apply(it) }
                    return@onSuccess
                }
                // Updated in place: Undo brings back the library and the settings as they were.
                Libraries.Task.Kind.UPDATE -> {
                    // (Cleared once the message is gone: shown again after a rotation, Undo is still there.)
                    val before = Libraries.Task.undo
                    val text = if (ref.version.isNotEmpty()) resources.getString(R.string.library_updated_to, title, ref.version)
                    else resources.getString(R.string.library_updated, title)
                    val r = snackbar.showSnackbar(text, actionLabel = if (before != null) resources.getString(R.string.undo) else null, duration = SnackbarDuration.Long)
                    if (Libraries.Task.undo === before) Libraries.Task.undo = null
                    if (r == SnackbarResult.ActionPerformed && before != null) withContext(Dispatchers.IO) { Libraries.undo(before) }
                    return@onSuccess
                }
                Libraries.Task.Kind.INSTALL -> Unit
            }
            // Installed (switched off, like a downloaded theme): offer to apply it.
            val r = snackbar.showSnackbar(resources.getString(R.string.library_installed, title), actionLabel = applyText,
                duration = SnackbarDuration.Long)
            if (r == SnackbarResult.ActionPerformed) Store.config.libraries.firstOrNull { it.id == ref.id }?.let { apply(it) }
        }.onFailure { e ->
            snackbar.showSnackbar(if (e is Libraries.NoIconsException) resources.getString(R.string.import_no_icons) else failedText)
        }
        if (Libraries.Task.finished === done) Libraries.Task.finished = null
    }

    val undoText = stringResource(R.string.undo)
    // Removing (swipe or menu) takes effect at once; the snackbar offers Undo (m3 lists: swipe, snackbar: undo).
    fun delete(lib: LibraryRef) {
        val removed = Store.deleteLibrary(lib.id) ?: return
        scope.launch {
            snackbar.currentSnackbarData?.dismiss()
            val r = snackbar.showSnackbar(resources.getString(R.string.library_deleted, lib.title(resources.configuration.locales[0])), actionLabel = undoText, duration = SnackbarDuration.Long)
            if (r == SnackbarResult.ActionPerformed) Store.restoreLibrary(removed)
        }
    }

    fun reorder(lib: LibraryRef, by: Int) = Store.update { c ->
        val l = c.libraries.toMutableList()
        val i = l.indexOfFirst { it.id == lib.id }
        val j = i + by
        if (i < 0 || j !in l.indices) c else c.copy(libraries = l.apply { add(j, removeAt(i)) })
    }

    val migrateHeader = stringResource(R.string.migrate_header)
    if (choosingLauncher) {
        ChoiceDialog(
            title = stringResource(R.string.migrate_from_launcher),
            options = readLaunchers.map { it.pkg to it.label },
            selected = null,
            confirm = stringResource(R.string.select),
            onDismiss = { choosingLauncher = false },
        ) { pkg ->
            choosingLauncher = false
            readLaunchers.firstOrNull { it.pkg == pkg }?.let { moveOver(it) }
        }
    }
    val librariesHeader = stringResource(R.string.libraries)
    // Drag and drop: a zip dropped on the page is imported like a picked one.
    DropTarget(accept = { it.endsWith("zip") || it == "application/octet-stream" }, onDrop = { uri -> preview(uri) }) {
    Page(
        title = stringResource(R.string.libraries),
        onBack = nav.back,
        snackbar = snackbar,
        // (Room under the last row: its switch stays clear of the FAB.)
        fabSpace = true,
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
                    // (Unless the community libraries are switched off.)
                    if (CommunityFeature.enabled) FloatingActionButtonMenuItem(
                        onClick = {
                            fabMenu = false
                            CommunityFeature.browse(ctx)
                        },
                        icon = { Icon(painterResource(R.drawable.ic_cloud_download), contentDescription = null) },
                        text = { Text(stringResource(R.string.community)) },
                    )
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
                            ctx.startActivity(Intent(ctx, CreateLibraryActivity::class.java).putExtra(CreateLibraryActivity.EXTRA_FROM_PACK, true))
                        },
                        icon = { Icon(painterResource(R.drawable.ic_grid_view), contentDescription = null) },
                        text = { Text(stringResource(R.string.convert_pack)) },
                    )
                    FloatingActionButtonMenuItem(
                        onClick = {
                            fabMenu = false
                            pickZip.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream"))
                        },
                        icon = { Icon(painterResource(R.drawable.ic_file_open), contentDescription = null) },
                        text = { Text(stringResource(R.string.import_zip)) },
                    )
                    // A launcher read before: its icons set app by app again (after more were set there).
                    if (readLaunchers.isNotEmpty() && reading == null) FloatingActionButtonMenuItem(
                        onClick = {
                            fabMenu = false
                            if (readLaunchers.size == 1) moveOver(readLaunchers[0]) else choosingLauncher = true
                        },
                        icon = { Icon(painterResource(R.drawable.ic_apps), contentDescription = null) },
                        text = { Text(stringResource(R.string.migrate_from_launcher)) },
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
                        Libraries.Task.kind != Libraries.Task.Kind.INSTALL -> stringResource(R.string.creating)
                        else -> stringResource(R.string.importing)
                    })
                }
            }
        }
        // Each opens the create page with the pack chosen and its details filled in: creating is the last step. (Its
        // licence, when HomeTint knows it, is said here and on that page; converted libraries aren't offered for
        // sharing.)
        val moving = migratable.size + launchers.size
        if (!importing && moving > 0) {
            group(migrateHeader, moving, key = { if (it < migratable.size) migratable[it].first.pkg else "launcher:" + launchers[it - migratable.size].pkg },
                id = "migrate") { i, shapes ->
                if (i >= migratable.size) {
                    // Its icons set app by app become HomeTint's per-app settings at once (Undo in the message).
                    val l = launchers[i - migratable.size]
                    SegmentedListItem(
                        verticalAlignment = listItemAlignment(),
                        onClick = { moveOver(l) },
                        enabled = reading == null,
                        shapes = shapes,
                        colors = segmentedColors(),
                        leadingContent = {
                            val px = with(LocalDensity.current) { Spacing.Space700.roundToPx() }
                            PreviewImage("launcher-app:${l.pkg}", Spacing.Space700) {
                                runCatching { ctx.packageManager.getApplicationIcon(l.pkg).toBitmap(px, px) }.getOrNull()
                            }
                        },
                        trailingContent = if (reading == l.pkg) ({ LoadingIndicator(Modifier.size(Spacing.Space300)) }) else null,
                        supportingContent = { Text(stringResource(R.string.migrate_launcher)) },
                    ) { Text(l.label) }
                    return@group
                }
                val (p, meta) = migratable[i]
                SegmentedListItem(
                    verticalAlignment = listItemAlignment(),
                    onClick = {
                        ctx.startActivity(Intent(ctx, CreateLibraryActivity::class.java).putExtra(CreateLibraryActivity.EXTRA_PACK, p.pkg))
                    },
                    shapes = shapes,
                    colors = segmentedColors(),
                    leadingContent = {
                        val px = with(LocalDensity.current) { Spacing.Space700.roundToPx() }
                        PreviewImage("pack-app:${p.pkg}:${meta.versionCode}", Spacing.Space700) {
                            runCatching { ctx.packageManager.getApplicationIcon(p.pkg).toBitmap(px, px) }.getOrNull()
                        }
                    },
                    supportingContent = {
                        val parts = listOf(meta.author, meta.license).filter { it.isNotEmpty() }
                        if (parts.isNotEmpty()) Text(parts.joinToString(" · "))
                    },
                ) { Text(meta.name.ifEmpty { p.label }) }
            }
        }
        // Nothing yet (no library, nothing to move over): the empty state above the add button.
        if (!importing && moving == 0 && libs.isEmpty()) {
            item(contentType = "empty") {
                EmptyState(stringResource(R.string.libraries_empty), R.drawable.ic_collections, modifier = Modifier.fillParentMaxHeight())
            }
        }
        group(if (!importing && moving > 0 && libs.isNotEmpty()) librariesHeader else null, libs.size,
            key = { libs[it].id }, id = "libraries") { i, shapes ->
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
                    leadingContent = {
                        // The author's cover (56 dp, as in the import preview), else one made of its icons.
                        val cover = lib.cover
                        val px = with(LocalDensity.current) { Spacing.Space700.roundToPx() }
                        when {
                            cover != null -> PreviewImage("color:$cover:$px", Spacing.Space700) { Store.color(cover)?.scale(px, px) }
                            lib.count + lib.color > 0 -> PreviewImage("auto:${lib.id}:$px:${lib.count}:${lib.color}", Spacing.Space700) {
                                Covers.forLibrary(ctx, lib, px)
                            }
                            else -> IconRes(if (lib.saved) R.drawable.ic_library_add else R.drawable.ic_collections)
                        }
                    },
                    supportingContent = {
                        // Who made it, what it holds, what it covers here.
                        val parts = buildList {
                            if (lib.author.isNotEmpty()) add(lib.author)
                            packUpdates[lib.id]?.let { add(stringResource(R.string.update_available)) }
                            if (lib.count > 0 || lib.color == 0) add(pluralStringResource(R.plurals.mono_count, lib.count, lib.count))
                            if (lib.color > 0) add(pluralStringResource(R.plurals.color_count, lib.color, lib.color))
                            add(pluralStringResource(R.plurals.app_count, lib.matched, lib.matched))
                        }
                        Text(parts.joinToString(" · "))
                    },
                    trailingContent = {
                        SettingSwitch(lib.enabled, label = lib.title(locale)) { on ->
                            if (on) apply(lib)
                            else Store.update { c -> c.copy(libraries = c.libraries.map { if (it.id == lib.id) it.copy(enabled = false) else it }) }
                        }
                    },
                ) { Text(lib.title(locale)) }
                // Expressive menu: DropdownMenuPopup + DropdownMenuGroup + position-shaped items (official sample).
                // (label, icon, action); every item carries its icon (owner's choice, as in NavTint).
                val actions = buildList<Triple<Int, Int, () -> Unit>> {
                    add(Triple(R.string.browse, R.drawable.ic_grid_view) {
                        ctx.startActivity(Intent(ctx, IconPickerActivity::class.java)
                            .putExtra(IconPickerActivity.EXTRA_MODE, IconPickerActivity.MODE_BROWSE)
                            .putExtra(IconPickerActivity.EXTRA_LIBRARY, lib.id))
                    })
                    // Made here: a new version can be made (from the same apps or the same pack, which may be newer).
                    if (lib.source != null) add(Triple(R.string.update, R.drawable.ic_refresh) { update(lib) })
                    add(Triple(R.string.rename, R.drawable.ic_edit) { dialog = LibDialog.Name(lib.id, lib.title(locale)) })
                    add(Triple(R.string.share, R.drawable.ic_share) { share(lib) })
                    // Unless switched off; one installed from the community is there already.
                    if (CommunityFeature.enabled && lib.community == null) add(Triple(R.string.upload_title, R.drawable.ic_backup) {
                        CommunityFeature.upload(ctx, lib.id)
                    })
                    add(Triple(R.string.export, R.drawable.ic_download) {
                        exporting = lib.id
                        exportZip.launch(Libraries.fileName(lib.title(locale)))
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
                // (A name the user gives wins over the author's translations of the old one.)
                Store.update { c ->
                    c.copy(libraries = c.libraries.map {
                        if (it.id != d.libId) it
                        else it.copy(name = name, renamed = true, translations = it.translations.mapValues { (_, t) -> t.copy(name = null) }.filterValues { t -> t.description != null })
                    })
                }
                dialog = null
            }
            AlertDialog(
                onDismissRequest = { dialog = null },
                title = { Text(stringResource(R.string.rename)) },
                text = {
                    // The field is what the dialog is for: focused (keyboard up) when it opens; Done confirms.
                    val focus = remember { FocusRequester() }
                    OutlinedTextField(
                        state = field,
                        lineLimits = androidx.compose.foundation.text.input.TextFieldLineLimits.SingleLine,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        onKeyboardAction = { confirm() },
                        isError = name.isEmpty(),
                        supportingText = if (name.isEmpty()) ({ Text(stringResource(R.string.name_required)) }) else null,
                        modifier = Modifier.focusRequester(focus),
                    )
                    LaunchedEffect(Unit) { focus.requestFocus() }
                },
                confirmButton = {
                    TextButton(shapes = ButtonDefaults.shapes(), enabled = name.isNotEmpty(), onClick = { confirm() }) {
                        Text(stringResource(R.string.rename))
                    }
                },
                dismissButton = { TextButton(shapes = ButtonDefaults.shapes(), onClick = { dialog = null }) { Text(stringResource(android.R.string.cancel)) } },
            )
        }
        is LibDialog.Apply -> {
            val lib = libs.firstOrNull { it.id == d.libId }
            if (lib == null) {
                dialog = null
                return
            }
            val (monoConflicts, colorConflicts) = remember(lib.id, tick) { conflictsOf(lib) }
            val conflicting = monoConflicts.map { it.substringBefore('/') }.toSet() + colorConflicts.map { it.substringBefore('/') }
            var shape by rememberSaveable { mutableStateOf(lib.shape) }
            var keep by rememberSaveable { mutableStateOf(true) }
            AlertDialog(
                onDismissRequest = { dialog = null },
                title = { Text(stringResource(R.string.apply_library, lib.title(locale))) },
                text = {
                    Column(Modifier.selectableGroup().verticalScroll(rememberScrollState())) {
                        if (lib.color > 0) {
                            ChoiceLabel(stringResource(R.string.color_shape))
                            RadioRow(stringResource(R.string.shape_keep), shape == ColorShape.KEEP) { shape = ColorShape.KEEP }
                            RadioRow(stringResource(R.string.shape_system), shape == ColorShape.SYSTEM) { shape = ColorShape.SYSTEM }
                        }
                        if (conflicting.isNotEmpty()) {
                            ChoiceLabel(pluralStringResource(R.plurals.set_apps, conflicting.size, conflicting.size))
                            RadioRow(stringResource(R.string.keep_app_settings), keep) { keep = true }
                            RadioRow(stringResource(R.string.use_library_for_all), !keep) { keep = false }
                        }
                    }
                },
                confirmButton = {
                    TextButton(shapes = ButtonDefaults.shapes(), onClick = {
                        dialog = null
                        // Each kind is replaced only where this library has that kind of icon.
                        val beforeMono = Store.config.rules.filterKeys { it in monoConflicts }
                        val beforeColor = Store.config.colorRules.filterKeys { it in colorConflicts }
                        val replacing = !keep && (beforeMono.isNotEmpty() || beforeColor.isNotEmpty())
                        if (replacing) Store.keepFilesForUndo()
                        Store.update { cfg ->
                            cfg.copy(
                                libraries = cfg.libraries.map { if (it.id == lib.id) it.copy(enabled = true, shape = shape) else it },
                                rules = if (keep) cfg.rules else cfg.rules.filterKeys { it !in monoConflicts },
                                colorRules = if (keep) cfg.colorRules else cfg.colorRules.filterKeys { it !in colorConflicts },
                            )
                        }
                        // Settings replaced: Undo brings them back.
                        if (replacing) scope.launch {
                            snackbar.currentSnackbarData?.dismiss()
                            val r = snackbar.showSnackbar(resources.getString(R.string.library_applied, lib.title(resources.configuration.locales[0])), actionLabel = undoText,
                                duration = SnackbarDuration.Long)
                            if (r == SnackbarResult.ActionPerformed) {
                                Store.update { cfg -> cfg.copy(rules = cfg.rules + beforeMono, colorRules = cfg.colorRules + beforeColor) }
                            }
                        }
                    }) { Text(stringResource(R.string.apply)) }
                },
                dismissButton = { TextButton(shapes = ButtonDefaults.shapes(), onClick = { dialog = null }) { Text(stringResource(android.R.string.cancel)) } },
            )
        }
        null -> Unit
    }
}

/**
 * Apps set one by one that a library covers: Monet rules where it has Monet icons, colour choices where it has colour
 * icons (an entry for a package covers its activities and the other way round).
 */
private fun conflictsOf(lib: LibraryRef): Pair<List<String>, List<String>> {
    val c = Store.config
    val icons = Store.libraryIcons(lib.id)
    fun covered(keys: Set<String>, targets: Set<String>): List<String> {
        val pkgs = targets.mapTo(HashSet()) { it.substringBefore('/') }
        return keys.filter { it in targets || it.substringBefore('/') in targets || it in pkgs }
    }
    val mono = icons.filter { !it.color }.mapNotNullTo(HashSet()) { it.target }
    val color = icons.filter { it.color }.mapNotNullTo(HashSet()) { it.target }
    return covered(c.rules.keys, mono) to covered(c.colorRules.keys, color)
}

/** A heading above a group of choices in a dialog. */
@Composable
internal fun ChoiceLabel(text: String) {
    Text(text, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = Spacing.Space200, bottom = Spacing.Space50))
}

/** One choice in a dialog: a plain 56 dp row with its radio button (as the other choice dialogs). */
@Composable
internal fun RadioRow(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = Spacing.Space700).selectable(selected = selected, role = Role.RadioButton, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null)
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(start = Spacing.Space200))
    }
}

private fun displayName(ctx: Context, uri: Uri): String? = runCatching {
    ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
        if (c.moveToFirst()) c.getString(0) else null
    }
}.getOrNull()?.substringBeforeLast('.')
