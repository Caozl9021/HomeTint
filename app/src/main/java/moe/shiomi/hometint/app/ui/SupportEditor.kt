// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package moe.shiomi.hometint.app.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.WorkerThread
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import moe.shiomi.hometint.R
import moe.shiomi.hometint.app.data.PackSupport
import moe.shiomi.hometint.format.Safe
import moe.shiomi.hometint.format.Support

/*
 * Ways to support an author, as icon packs and community accounts both have them: the list that edits them, the dialog
 * for one entry, and the sheet that shows them to others.
 */

@Composable
internal fun supportKindName(kind: PackSupport.Kind): String = stringResource(when (kind) {
    PackSupport.Kind.CODE -> R.string.support_kind_code
    PackSupport.Kind.ADDRESS -> R.string.support_kind_address
    PackSupport.Kind.PAGE -> R.string.support_kind_page
})

internal fun supportIcon(kind: PackSupport.Kind): Int = when (kind) {
    PackSupport.Kind.CODE -> R.drawable.ic_qr_code
    PackSupport.Kind.ADDRESS -> R.drawable.ic_content_copy
    PackSupport.Kind.PAGE -> R.drawable.ic_language
}

/** Kept across rotation: kind, name, value, kind, … */
internal val SupportSaver = Saver<List<PackSupport.Entry>, ArrayList<String>>(
    save = { l -> ArrayList<String>().apply { l.forEach { add(it.kind.id); add(it.label); add(it.value) } } },
    restore = { l ->
        l.chunked(3).mapNotNull { c -> if (c.size == 3) PackSupport.Kind.of(c[0])?.let { PackSupport.Entry(it, c[1], c[2]) } else null }
    },
)

/**
 * The ways to support the author as a list group: one row each (tap to edit, the bin to remove), and one to add another
 * while there is room ([Support.MAX_ENTRIES]).
 */
internal fun LazyListScope.supportGroup(
    header: String?,
    support: List<PackSupport.Entry>,
    id: String = "support",
    enabled: Boolean = true,
    onEdit: (Int) -> Unit,
    onRemove: (Int) -> Unit,
    onAdd: () -> Unit,
) {
    val canAdd = support.size < Support.MAX_ENTRIES
    group(header, support.size + if (canAdd) 1 else 0, id = id) { i, shapes ->
        if (i < support.size) {
            val e = support[i]
            val removeText = stringResource(R.string.remove)
            SegmentedListItem(
                onClick = { onEdit(i) },
                enabled = enabled,
                shapes = shapes,
                colors = segmentedColors(),
                verticalAlignment = listItemAlignment(),
                leadingContent = { IconRes(supportIcon(e.kind)) },
                supportingContent = {
                    Text(if (e.kind == PackSupport.Kind.CODE) supportKindName(e.kind) else e.value, maxLines = 2, overflow = TextOverflow.Ellipsis)
                },
                trailingContent = {
                    IconButton(shapes = IconButtonDefaults.shapes(), enabled = enabled, onClick = { onRemove(i) }) {
                        Icon(painterResource(R.drawable.ic_delete), contentDescription = removeText)
                    }
                },
            ) { Text(e.label) }
        } else {
            NavItem(R.drawable.ic_add, stringResource(R.string.support_add), null, shapes, onClick = onAdd)
        }
    }
}

/** The kind of a new entry; payment codes only while there are fewer than [Support.MAX_CODES]. */
@Composable
internal fun SupportKindDialog(support: List<PackSupport.Entry>, onDismiss: () -> Unit, onPick: (PackSupport.Kind) -> Unit) {
    val codes = support.count { it.kind == PackSupport.Kind.CODE }
    val kinds = PackSupport.Kind.entries.filter { it != PackSupport.Kind.CODE || codes < Support.MAX_CODES }.map { it to supportKindName(it) }
    ChoiceDialog(stringResource(R.string.support_add), kinds, null, stringResource(R.string.add), onDismiss = onDismiss, onSelect = onPick)
}

/**
 * One way to support the author, as typed in: its name, and the payment code (a picture from the photo picker, stored
 * as HomeTint's own PNG), the address or the https page. Saved once complete and changed. [image] draws a code this
 * device doesn't hold (one at a community server); the others are read from where [PackSupport.saveCode] put them.
 */
@Composable
internal fun SupportDialog(
    kind: PackSupport.Kind,
    initial: PackSupport.Entry?,
    image: (suspend (String) -> Bitmap?)? = null,
    onDismiss: () -> Unit,
    onSave: (PackSupport.Entry) -> Unit,
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val label = rememberTextFieldState(initial?.label.orEmpty())
    val field = rememberTextFieldState(if (kind == PackSupport.Kind.CODE) "" else initial?.value.orEmpty())
    var code by rememberSaveable { mutableStateOf(initial?.value?.takeIf { kind == PackSupport.Kind.CODE }) }
    var failed by rememberSaveable { mutableStateOf(false) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            val id = withContext(Dispatchers.IO) { runCatching { PackSupport.saveCode(ctx, uri) }.getOrNull() }
            failed = id == null
            if (id != null) code = id
        }
    }
    val preview by produceState<ImageBitmap?>(null, code) {
        value = code?.let { id ->
            withContext(Dispatchers.IO) {
                val local = PackSupport.codeFile(ctx, id)
                (if (local.isFile) BitmapFactory.decodeFile(local.path) else image?.invoke(id))?.asImageBitmap()
            }
        }
    }
    val name = PackSupport.label(label.text.toString())
    val raw = field.text.toString().trim()
    val checked = when (kind) {
        PackSupport.Kind.CODE -> code
        PackSupport.Kind.ADDRESS -> PackSupport.address(raw)
        PackSupport.Kind.PAGE -> Safe.https(raw)
    }
    val entry = checked?.takeIf { name.isNotEmpty() }?.let { PackSupport.Entry(kind, name, it) }
    val bad = kind != PackSupport.Kind.CODE && raw.isNotEmpty() && checked == null
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(supportKindName(kind)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(Spacing.Space100)) {
                OutlinedTextField(
                    state = label,
                    label = { Text(stringResource(R.string.support_name)) },
                    supportingText = { Text(stringResource(R.string.support_name_hint)) },
                    lineLimits = TextFieldLineLimits.SingleLine,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                    modifier = Modifier.fillMaxWidth().focusRequester(focus),
                )
                if (kind == PackSupport.Kind.CODE) {
                    // (The picture small beside its button, as the pack's page shows it in the row: a large one pushed the
                    // dialog's buttons under the keyboard.)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.Space200)) {
                        preview?.let { Image(it, contentDescription = name.ifEmpty { null }, modifier = Modifier.size(Spacing.Space700)) }
                        FilledTonalButton(shapes = ButtonDefaults.shapes(), onClick = {
                            pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        }) { Text(stringResource(if (code == null) R.string.support_pick_image else R.string.support_change_image)) }
                    }
                    if (failed) Text(stringResource(R.string.support_image_failed), color = MaterialTheme.colorScheme.error)
                } else {
                    OutlinedTextField(
                        state = field,
                        label = { Text(stringResource(if (kind == PackSupport.Kind.ADDRESS) R.string.support_address else R.string.support_page)) },
                        isError = bad,
                        supportingText = if (bad) ({
                            Text(stringResource(if (kind == PackSupport.Kind.ADDRESS) R.string.support_address_invalid else R.string.homepage_invalid))
                        }) else null,
                        lineLimits = TextFieldLineLimits.SingleLine,
                        keyboardOptions = KeyboardOptions(keyboardType = if (kind == PackSupport.Kind.PAGE) KeyboardType.Uri else KeyboardType.Ascii),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(shapes = ButtonDefaults.shapes(), enabled = entry != null && entry != initial, onClick = { entry?.let(onSave) }) {
                Text(stringResource(R.string.save))
            }
        },
        dismissButton = { TextButton(shapes = ButtonDefaults.shapes(), onClick = onDismiss) { Text(stringResource(android.R.string.cancel)) } },
    )
}

/**
 * Someone's ways to be supported, for others, in a bottom sheet (m3 Bottom sheets: supplementary content), as a list
 * group: a page opens in the browser, an address is copied, a code opens large with a way to save it (a code on this
 * very phone can only be scanned from the gallery). [image] draws a code by its value.
 */
@Composable
internal fun SupportEntriesSheet(
    title: String,
    entries: List<PackSupport.Entry>,
    image: suspend (String) -> Bitmap?,
    onDismiss: () -> Unit,
    message: (String) -> Unit,
) {
    val ctx = LocalContext.current
    var showing by rememberSaveable { mutableStateOf<Int?>(null) }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(horizontal = Spacing.Space200).padding(bottom = Spacing.Space300).navigationBarsPadding()) {
            Text(
                title,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(start = Spacing.Space200, bottom = Spacing.Space200),
            )
            entries.forEachIndexed { i, e ->
                Box(Modifier.padding(bottom = if (i < entries.size - 1) ListItemDefaults.SegmentedGap else 0.dp)) {
                    SupportEntryItem(e, ListItemDefaults.segmentedShapes(index = i, count = entries.size), message) { showing = i }
                }
            }
        }
    }
    val e = showing?.let(entries::getOrNull)
    if (e != null) {
        val scope = rememberCoroutineScope()
        val picture by produceState<Bitmap?>(null, e.value) { value = withContext(Dispatchers.IO) { runCatching { image(e.value) }.getOrNull() } }
        val saved = stringResource(R.string.image_saved)
        val failed = stringResource(R.string.support_image_failed)
        AlertDialog(
            onDismissRequest = { showing = null },
            title = { Text(e.label) },
            text = {
                Box(Modifier.fillMaxWidth().aspectRatio(1f), contentAlignment = Alignment.Center) {
                    val p = picture
                    if (p != null) Image(p.asImageBitmap(), contentDescription = e.label, modifier = Modifier.fillMaxWidth().aspectRatio(1f))
                    else LoadingIndicator()
                }
            },
            confirmButton = {
                TextButton(shapes = ButtonDefaults.shapes(), enabled = picture != null, onClick = {
                    val p = picture ?: return@TextButton
                    scope.launch {
                        val ok = withContext(Dispatchers.IO) { runCatching { saveToPictures(ctx, p, e.label) }.getOrDefault(false) }
                        message(if (ok) saved else failed)
                    }
                }) { Text(stringResource(R.string.save_image)) }
            },
            dismissButton = { TextButton(shapes = ButtonDefaults.shapes(), onClick = { showing = null }) { Text(stringResource(R.string.close)) } },
        )
    }
}

/** One entry in [SupportEntriesSheet] (Android 13 and later confirm a copy themselves: [message] only before that). */
@Composable
private fun SupportEntryItem(e: PackSupport.Entry, shapes: ListItemShapes, message: (String) -> Unit, showCode: () -> Unit) {
    val ctx = LocalContext.current
    val copied = stringResource(R.string.copied)
    when (e.kind) {
        PackSupport.Kind.PAGE -> NavItem(R.drawable.ic_volunteer_activism, e.label, e.value.toUri().host, shapes) {
            runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, e.value.toUri())) }
        }
        PackSupport.Kind.CODE -> NavItem(R.drawable.ic_qr_code, e.label, null, shapes, onClick = showCode)
        PackSupport.Kind.ADDRESS -> SegmentedListItem(
            onClick = {
                ctx.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText(e.label, e.value))
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) message(copied)
            },
            verticalAlignment = listItemAlignment(),
            shapes = shapes,
            colors = segmentedColors(),
            leadingContent = { IconRes(R.drawable.ic_content_copy) },
            // (An address is one long word: its middle gives way, both ends stay readable to compare.)
            supportingContent = { Text(e.value, maxLines = 1, overflow = TextOverflow.MiddleEllipsis) },
        ) { Text(e.label) }
    }
}

/** [bitmap] as a PNG in Pictures/HomeTint (no permission needed for the app's own pictures); whether it worked. */
@WorkerThread
internal fun saveToPictures(ctx: Context, bitmap: Bitmap, name: String): Boolean {
    val resolver = ctx.contentResolver
    // (A name the file system takes as it is: letters, digits and a few marks.)
    val file = name.map { if (it.isLetterOrDigit() || it in " -_()") it else '_' }.joinToString("").trim().ifEmpty { "HomeTint" }
    val values = ContentValues().apply {
        put(MediaStore.Images.Media.DISPLAY_NAME, "$file.png")
        put(MediaStore.Images.Media.MIME_TYPE, "image/png")
        put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/HomeTint")
        put(MediaStore.Images.Media.IS_PENDING, 1)
    }
    val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return false
    return try {
        resolver.openOutputStream(uri)?.use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) } ?: error("no stream")
        resolver.update(uri, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null)
        true
    } catch (e: Exception) {
        resolver.delete(uri, null, null)
        false
    }
}
