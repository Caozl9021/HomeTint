// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package moe.shiomi.hometint.app.ui

import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.SmallExtendedFloatingActionButton
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.core.content.edit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import moe.shiomi.hometint.R
import moe.shiomi.hometint.app.data.IconPackExport
import moe.shiomi.hometint.app.data.IconPackExport.Record
import moe.shiomi.hometint.app.data.IconPackExport.Style
import moe.shiomi.hometint.app.data.LibraryRef
import moe.shiomi.hometint.app.data.PackKeys
import moe.shiomi.hometint.app.data.PackNames
import moe.shiomi.hometint.app.data.PackSupport
import moe.shiomi.hometint.format.Safe
import java.util.Locale

/**
 * A new icon pack, or another version of one: its name; who made it and what it is (shown on the pack's page); which
 * icons it holds; whether it updates by itself; its launcher entry (when it is made: afterwards the pack switches that
 * itself); and its page: shown or not (a small dialog instead), and with the icons, the author and such, and how to
 * use it, each as chosen. Name and description can be given in other languages too, which launchers show in those.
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
    val loaded by produceState<Pair<Record?, List<Record>>?>(null, pkg) {
        value = withContext(Dispatchers.IO) {
            val records = IconPackExport.records(ctx) + IconPackExport.pending(ctx)
            records.firstOrNull { it.pkg == pkg } to records
        }
    }
    val data = loaded ?: run {
        Page(title = stringResource(if (pkg == null) R.string.new_icon_pack else R.string.edit), onBack = nav.back) {}
        return
    }
    PackForm(nav, data.first, data.second, done)
}

@Composable
private fun PackForm(nav: Nav, r: Record?, others: List<Record>, done: () -> Unit) {
    val ctx = LocalContext.current
    val names = others.map { it.name }.toSet()
    // A new pack gets a name none of the others has ("… 2", "… 3"), so launchers' lists tell them apart.
    val base = stringResource(R.string.default_pack_name)
    val defaultName = generateSequence(1) { it + 1 }.map { if (it == 1) base else "$base $it" }.first { it !in names }
    val name = rememberTextFieldState(r?.name ?: defaultName)
    val author = rememberTextFieldState(r?.author ?: authorPrefs(ctx).getString("author", "").orEmpty())
    val description = rememberTextFieldState(r?.description.orEmpty())
    val homepage = rememberTextFieldState(r?.homepage.orEmpty())
    // Its package (chosen once, when it is made: another one is another app) and the version name it shows.
    val packageName = rememberTextFieldState(r?.pkg ?: remember { IconPackExport.newPackage() })
    val versionName = rememberTextFieldState(r?.versionName.orEmpty())
    val ownPackages = others.mapTo(HashSet()) { it.pkg }
    // A new pack is signed with the author's key when there is one, else this phone's (PackKeys).
    val newSigner by produceState<String?>(null) { value = withContext(Dispatchers.IO) { runCatching { PackKeys.forNewPack(ctx) }.getOrNull() } }
    var style by rememberSaveable { mutableStateOf(r?.style ?: Style.MONET) }
    var auto by rememberSaveable { mutableStateOf(r?.auto ?: true) }
    // (A new pack keeps its launcher entry: the pack's page is an app of its own; its switch hides it.)
    var hidden by rememberSaveable { mutableStateOf(r?.hidden ?: false) }
    var page by rememberSaveable { mutableStateOf(r?.page ?: true) }
    var preview by rememberSaveable { mutableStateOf(r?.preview ?: true) }
    var about by rememberSaveable { mutableStateOf(r?.about ?: true) }
    var guide by rememberSaveable { mutableStateOf(r?.guide ?: true) }
    var advanced by rememberSaveable { mutableStateOf(false) }
    // Name and description in other languages; the language being added or edited in a dialog.
    var translations by rememberSaveable(stateSaver = TranslationsSaver) { mutableStateOf(r?.translations ?: emptyMap()) }
    var picking by rememberSaveable { mutableStateOf(false) }
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    // Ways to support the author and where icon requests go (both optional, shown on the pack's page).
    var support by rememberSaveable(stateSaver = SupportSaver) { mutableStateOf(r?.support ?: emptyList()) }
    val request = rememberTextFieldState(r?.request.orEmpty())
    var choosingKind by rememberSaveable { mutableStateOf(false) }
    // The support entry in its dialog: its kind, and its place (-1: a new one).
    var supportKind by rememberSaveable { mutableStateOf<PackSupport.Kind?>(null) }
    var supportAt by rememberSaveable { mutableIntStateOf(-1) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val resources = LocalResources.current
    val uiLocale = LocalConfiguration.current.locales[0]
    fun languageName(tag: String) = Locale.forLanguageTag(tag).getDisplayName(uiLocale)
    val nameText = name.text.toString().trim()
    val homepageText = homepage.text.toString().trim()
    val homepageOk = homepageText.isEmpty() || Safe.https(homepageText) != null
    val requestText = request.text.toString().trim()
    val requestOk = requestText.isEmpty() || PackSupport.email(requestText) != null
    val busy = IconPackExport.Task.running != null
    val pkgText = packageName.text.toString().trim()
    fun packageOk(p: String) = r != null || (p !in ownPackages && PackNames.free(ctx, p))
    val versionText = versionName.text.toString().trim()
    val versionOk = versionText.isEmpty() || PackNames.version(versionText) != null
    val ready = nameText.isNotEmpty() && homepageOk && requestOk && packageOk(pkgText) && versionOk && !busy && (r != null || newSigner != null)
    val action = stringResource(if (r == null) R.string.create else R.string.update)
    val pageHeader = stringResource(R.string.pack_page)
    val supportHeader = stringResource(R.string.support_author)
    val requestsHeader = stringResource(R.string.pack_requests)
    val languagesHeader = stringResource(R.string.pack_languages)

    Page(
        title = stringResource(if (r == null) R.string.new_icon_pack else R.string.edit),
        onBack = nav.back,
        snackbar = snackbar,
        fabSpace = true,
        fab = {
            if (ready) SmallExtendedFloatingActionButton(
                text = { Text(action) },
                icon = { Icon(painterResource(if (r == null) R.drawable.ic_add else R.drawable.ic_refresh), contentDescription = action) },
                onClick = {
                    val a = Safe.text(author.text.toString(), LibraryRef.AUTHOR_MAX)
                    authorPrefs(ctx).edit { putString("author", a) }
                    val made = (r ?: Record(pkgText, nameText, 0, style, hidden, 0, "", 0)).copy(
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
                        translations = translations,
                        request = PackSupport.email(requestText),
                        versionName = PackNames.version(versionText),
                        signer = r?.signer ?: newSigner,
                        support = support,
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
                // (Said, not only shown in the error colour: the create button waits for a name.)
                supportingText = if (nameText.isEmpty()) ({ Text(stringResource(R.string.name_required)) }) else null,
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
        // The same in other languages: one row each (its name, else its description), and one to add another.
        val languages = translations.keys.sortedBy { languageName(it) }
        val canAdd = languages.size < IconPackExport.LANGUAGES.size
        group(languagesHeader, languages.size + if (canAdd) 1 else 0, id = "languages") { i, shapes ->
            if (i < languages.size) {
                val t = translations.getValue(languages[i])
                NavItem(R.drawable.ic_language, languageName(languages[i]), t.name.ifEmpty { t.description }, shapes) { editing = languages[i] }
            } else {
                NavItem(R.drawable.ic_add, stringResource(R.string.add_language), null, shapes) { picking = true }
            }
        }
        // Less used: the homepage, folded away in an expandable group.
        // (The package only while the pack is new; the version name is shown in place of the version code.)
        val advancedRows = buildList {
            if (r == null) add("package")
            add("version")
            add("homepage")
        }
        expandableGroup("advanced", R.string.advanced_options, advanced, { advanced = !advanced }, advancedRows.size) { i, shapes ->
            when (advancedRows[i]) {
                "package" -> TextFieldRow(
                    stringResource(R.string.pack_package), packageName, shapes, KeyboardType.Ascii,
                    error = stringResource(R.string.pack_package_invalid),
                ) { packageOk(it.trim()) }
                "version" -> TextFieldRow(
                    stringResource(R.string.pack_version_name), versionName, shapes, KeyboardType.Ascii,
                    error = stringResource(R.string.pack_version_invalid),
                ) { it.isEmpty() || PackNames.version(it) != null }
                else -> TextFieldRow(
                    stringResource(R.string.library_homepage), homepage, shapes, KeyboardType.Uri,
                    error = stringResource(R.string.homepage_invalid),
                ) { it.isEmpty() || Safe.https(it) != null }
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

        // Ways to support the author, for whoever has the pack: one row each (tap to edit, the bin to remove, with
        // Undo), and one to add another.
        val canAddSupport = support.size < PackSupport.MAX_ENTRIES
        group(supportHeader, support.size + if (canAddSupport) 1 else 0, id = "support") { i, shapes ->
            if (i < support.size) {
                val e = support[i]
                val removeText = stringResource(R.string.remove)
                SegmentedListItem(
                    onClick = { supportKind = e.kind; supportAt = i },
                    shapes = shapes,
                    colors = segmentedColors(),
                    verticalAlignment = listItemAlignment(),
                    leadingContent = { IconRes(supportIcon(e.kind)) },
                    supportingContent = {
                        Text(if (e.kind == PackSupport.Kind.CODE) supportKindName(e.kind) else e.value, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    },
                    trailingContent = {
                        IconButton(shapes = IconButtonDefaults.shapes(), onClick = {
                            val before = support
                            support = support.filterIndexed { j, _ -> j != i }
                            scope.launch {
                                snackbar.currentSnackbarData?.dismiss()
                                val a = snackbar.showSnackbar(resources.getString(R.string.support_removed, e.label),
                                    actionLabel = resources.getString(R.string.undo), duration = SnackbarDuration.Long)
                                if (a == SnackbarResult.ActionPerformed) support = before
                            }
                        }) { Icon(painterResource(R.drawable.ic_delete), contentDescription = removeText) }
                    },
                ) { Text(e.label) }
            } else {
                NavItem(R.drawable.ic_add, stringResource(R.string.support_add), null, shapes) { choosingKind = true }
            }
        }
        // Icon requests: the address they go to (empty: the pack takes none).
        group(requestsHeader, 1, id = "requests") { _, shapes ->
            TextFieldRow(
                stringResource(R.string.pack_request_email), request, shapes, KeyboardType.Email,
                error = stringResource(R.string.email_invalid),
            ) { it.isEmpty() || PackSupport.email(it) != null }
        }
    }
    if (picking) {
        val options = IconPackExport.LANGUAGES.filter { it !in translations }.map { it to languageName(it) }.sortedBy { it.second }
        ChoiceDialog(stringResource(R.string.add_language), options, null, stringResource(R.string.add), onDismiss = { picking = false }) {
            picking = false
            editing = it
        }
    }
    editing?.let { tag ->
        TranslationDialog(languageName(tag), translations[tag], onDismiss = { editing = null }) { t ->
            translations = if (t == null) translations - tag else translations + (tag to t)
            editing = null
        }
    }
    if (choosingKind) {
        val kinds = PackSupport.Kind.entries.map { it to supportKindName(it) }
        ChoiceDialog(stringResource(R.string.support_add), kinds, null, stringResource(R.string.add), onDismiss = { choosingKind = false }) {
            choosingKind = false
            supportKind = it
            supportAt = -1
        }
    }
    supportKind?.let { kind ->
        SupportDialog(kind, support.getOrNull(supportAt), onDismiss = { supportKind = null }) { e ->
            support = if (supportAt in support.indices) support.mapIndexed { j, old -> if (j == supportAt) e else old } else support + e
            supportKind = null
        }
    }
}

@Composable
private fun supportKindName(kind: PackSupport.Kind): String = stringResource(when (kind) {
    PackSupport.Kind.CODE -> R.string.support_kind_code
    PackSupport.Kind.ADDRESS -> R.string.support_kind_address
    PackSupport.Kind.PAGE -> R.string.support_kind_page
})

private fun supportIcon(kind: PackSupport.Kind): Int = when (kind) {
    PackSupport.Kind.CODE -> R.drawable.ic_qr_code
    PackSupport.Kind.ADDRESS -> R.drawable.ic_content_copy
    PackSupport.Kind.PAGE -> R.drawable.ic_language
}

/** Kept across rotation: kind, name, value, kind, … */
private val SupportSaver = Saver<List<PackSupport.Entry>, ArrayList<String>>(
    save = { l -> ArrayList<String>().apply { l.forEach { add(it.kind.id); add(it.label); add(it.value) } } },
    restore = { l ->
        l.chunked(3).mapNotNull { c -> if (c.size == 3) PackSupport.Kind.of(c[0])?.let { PackSupport.Entry(it, c[1], c[2]) } else null }
    },
)

/**
 * One way to support the author, as typed in: its name, and the payment code (a picture from the photo picker, stored
 * as HomeTint's own PNG), the address or the https page. Saved once complete and changed.
 */
@Composable
private fun SupportDialog(kind: PackSupport.Kind, initial: PackSupport.Entry?, onDismiss: () -> Unit, onSave: (PackSupport.Entry) -> Unit) {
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
        value = code?.let { id -> withContext(Dispatchers.IO) { BitmapFactory.decodeFile(PackSupport.codeFile(ctx, id).path)?.asImageBitmap() } }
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

/** Kept across rotation: tag, name, description, tag, … */
private val TranslationsSaver = Saver<Map<String, IconPackExport.Text>, ArrayList<String>>(
    save = { m -> ArrayList<String>().apply { m.forEach { (tag, t) -> add(tag); add(t.name); add(t.description) } } },
    restore = { l -> l.chunked(3).filter { it.size == 3 }.associate { (tag, name, description) -> tag to IconPackExport.Text(name, description) } },
)

/**
 * The pack's name and description in one language ([title]): saved once either is filled in and something changed;
 * with both cleared, an added language is removed again.
 */
@Composable
private fun TranslationDialog(title: String, initial: IconPackExport.Text?, onDismiss: () -> Unit, onSave: (IconPackExport.Text?) -> Unit) {
    val name = rememberTextFieldState(initial?.name.orEmpty())
    val description = rememberTextFieldState(initial?.description.orEmpty())
    val n = Safe.text(name.text.toString(), LibraryRef.NAME_MAX)
    val d = Safe.text(description.text.toString(), LibraryRef.DESCRIPTION_MAX, multiline = true)
    val empty = n.isEmpty() && d.isEmpty()
    val changed = n != initial?.name.orEmpty() || d != initial?.description.orEmpty()
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.Space100)) {
                OutlinedTextField(
                    state = name,
                    label = { Text(stringResource(R.string.library_name)) },
                    lineLimits = TextFieldLineLimits.SingleLine,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                    modifier = Modifier.fillMaxWidth().focusRequester(focus),
                )
                OutlinedTextField(
                    state = description,
                    label = { Text(stringResource(R.string.library_description)) },
                    lineLimits = TextFieldLineLimits.MultiLine(minHeightInLines = 2, maxHeightInLines = 5),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            if (empty && initial != null) {
                TextButton(shapes = ButtonDefaults.shapes(), onClick = { onSave(null) }) { Text(stringResource(R.string.remove)) }
            } else {
                TextButton(shapes = ButtonDefaults.shapes(), enabled = !empty && changed, onClick = { onSave(IconPackExport.Text(n, d)) }) {
                    Text(stringResource(R.string.save))
                }
            }
        },
        dismissButton = { TextButton(shapes = ButtonDefaults.shapes(), onClick = onDismiss) { Text(stringResource(android.R.string.cancel)) } },
    )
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
