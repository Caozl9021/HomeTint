@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package io.github.shiomimio.hometint.app.ui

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
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndSelectAll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.SmallExtendedFloatingActionButton
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
    @Composable
    override fun Content() = LibraryScreen(ActivityNav(this))
}

private sealed interface LibDialog {
    data class Name(val uri: Uri?, val lib: LibraryRef?, val initial: String) : LibDialog
    data class Delete(val lib: LibraryRef) : LibDialog
    data object Importing : LibDialog
}

@Composable
fun LibraryScreen(nav: Nav) {
    val ctx = LocalContext.current
    val tick = Store.tick.intValue
    val libs = remember(tick) { Store.config.libraries }
    var dialog by remember { mutableStateOf<LibDialog?>(null) }
    var imported by remember { mutableIntStateOf(0) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val failedText = stringResource(R.string.import_failed)
    val pickZip = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) dialog = LibDialog.Name(uri, null, displayName(ctx, uri) ?: ctx.getString(R.string.libraries))
    }

    LaunchedEffect(Unit) {
        // Matched-app counts change when apps are installed or removed.
        val counts = withContext(Dispatchers.IO) { Store.config.libraries.associate { it.id to Libraries.matchedCount(ctx, it.id) } }
        Store.update { c -> c.copy(libraries = c.libraries.map { l -> counts[l.id]?.let { l.copy(matched = it) } ?: l }) }
    }

    fun import(uri: Uri, name: String) {
        dialog = LibDialog.Importing
        imported = 0
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { Libraries.import(ctx, uri, name) { n -> imported = n } }
            }
            dialog = null
            result.onSuccess { ref ->
                Store.update { it.copy(libraries = it.libraries + ref) }
                snackbar.showSnackbar(ctx.getString(R.string.imported_summary, ref.count, ref.matched))
            }.onFailure { snackbar.showSnackbar(failedText) }
        }
    }

    fun reorder(lib: LibraryRef, by: Int) = Store.update { c ->
        val l = c.libraries.toMutableList()
        val i = l.indexOfFirst { it.id == lib.id }
        val j = i + by
        if (i < 0 || j !in l.indices) c else c.copy(libraries = l.apply { add(j, removeAt(i)) })
    }

    Page(
        title = stringResource(R.string.libraries),
        onBack = nav.back,
        snackbar = snackbar,
        fab = {
            SmallExtendedFloatingActionButton(
                text = { Text(stringResource(R.string.import_zip)) },
                icon = { IconRes(R.drawable.ic_add) },
                onClick = { pickZip.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream")) },
            )
        },
    ) {
        group(null, libs.size, key = { libs[it].id }) { i, shapes ->
            val lib = libs[i]
            var menu by remember { mutableStateOf(false) }
            Box {
                SegmentedListItem(
                    onClick = { menu = true },
                    shapes = shapes,
                    colors = segmentedColors(),
                    leadingContent = { IconRes(if (lib.saved) R.drawable.ic_library_add else R.drawable.ic_collections) },
                    supportingContent = {
                        Text(pluralStringResource(R.plurals.icon_count, lib.count, lib.count) + " · " +
                            pluralStringResource(R.plurals.app_count, lib.matched, lib.matched))
                    },
                    trailingContent = {
                        SettingSwitch(lib.enabled) { on ->
                            Store.update { c -> c.copy(libraries = c.libraries.map { if (it.id == lib.id) it.copy(enabled = on) else it }) }
                        }
                    },
                ) { Text(lib.name) }
                // Expressive menu: DropdownMenuPopup + DropdownMenuGroup + position-shaped items (official sample).
                val actions = buildList<Pair<Int, () -> Unit>> {
                    add(R.string.browse to {
                        ctx.startActivity(Intent(ctx, IconPickerActivity::class.java)
                            .putExtra(IconPickerActivity.EXTRA_MODE, IconPickerActivity.MODE_BROWSE)
                            .putExtra(IconPickerActivity.EXTRA_LIBRARY, lib.id))
                    })
                    add(R.string.rename to { dialog = LibDialog.Name(null, lib, lib.name) })
                    if (i > 0) add(R.string.move_up to { reorder(lib, -1) })
                    if (i < libs.lastIndex) add(R.string.move_down to { reorder(lib, 1) })
                    add(R.string.delete to { dialog = LibDialog.Delete(lib) })
                }
                DropdownMenuPopup(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuGroup(shapes = MenuDefaults.groupShape(0, 1)) {
                        actions.forEachIndexed { index, (label, run) ->
                            DropdownMenuItem(
                                onClick = {
                                    menu = false
                                    run()
                                },
                                text = { Text(stringResource(label)) },
                                shape = MenuDefaults.itemShape(index, actions.size).shape,
                            )
                        }
                    }
                }
            }
        }
    }

    when (val d = dialog) {
        is LibDialog.Name -> {
            val field = rememberTextFieldState()
            LaunchedEffect(d) { field.setTextAndSelectAll(d.initial) }
            AlertDialog(
                onDismissRequest = { dialog = null },
                title = { Text(stringResource(if (d.lib != null) R.string.rename else R.string.library_name)) },
                text = { OutlinedTextField(state = field, lineLimits = androidx.compose.foundation.text.input.TextFieldLineLimits.SingleLine) },
                confirmButton = {
                    TextButton(shapes = ButtonDefaults.shapes(), onClick = {
                        val name = field.text.toString().trim()
                        if (name.isEmpty()) return@TextButton
                        if (d.uri != null) import(d.uri, name) else {
                            Store.update { c -> c.copy(libraries = c.libraries.map { if (it.id == d.lib?.id) it.copy(name = name) else it }) }
                            dialog = null
                        }
                    }) { Text(stringResource(android.R.string.ok)) }
                },
                dismissButton = { TextButton(shapes = ButtonDefaults.shapes(), onClick = { dialog = null }) { Text(stringResource(android.R.string.cancel)) } },
            )
        }
        is LibDialog.Delete -> AlertDialog(
            onDismissRequest = { dialog = null },
            title = { Text(stringResource(R.string.delete_library, d.lib.name)) },
            confirmButton = {
                TextButton(shapes = ButtonDefaults.shapes(), onClick = {
                    Store.deleteLibrary(d.lib.id)
                    dialog = null
                }) { Text(stringResource(R.string.delete)) }
            },
            dismissButton = { TextButton(shapes = ButtonDefaults.shapes(), onClick = { dialog = null }) { Text(stringResource(android.R.string.cancel)) } },
        )
        LibDialog.Importing -> AlertDialog(
            onDismissRequest = {},
            confirmButton = {},
            text = {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    LoadingIndicator()
                    Text(if (imported == 0) stringResource(R.string.importing) else pluralStringResource(R.plurals.icon_count, imported, imported),
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                }
            },
        )
        null -> Unit
    }
}

private fun displayName(ctx: Context, uri: Uri): String? = runCatching {
    ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
        if (c.moveToFirst()) c.getString(0) else null
    }
}.getOrNull()?.substringBeforeLast('.')
