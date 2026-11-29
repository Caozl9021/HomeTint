// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package moe.shiomi.hometint.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import moe.shiomi.hometint.BuildConfig
import moe.shiomi.hometint.R
import moe.shiomi.hometint.app.CommunityFeature
import moe.shiomi.hometint.app.data.Community
import moe.shiomi.hometint.app.data.LibraryRef
import moe.shiomi.hometint.app.data.Store
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Uploading one library to a community source; published as soon as the server's checks pass. */
class UploadActivity : ComposeActivity() {
    @Composable
    override fun Content() = CommunityFeature.Page(this) { UploadScreen(ActivityNav(this), intent.getStringExtra(EXTRA_LIBRARY)) }

    companion object {
        const val EXTRA_LIBRARY = "library"
    }
}

/** Licences offered; "other" lets the user write their own terms. */
private val LICENSES = listOf("CC0 1.0", "CC BY 4.0", "CC BY-SA 4.0", "CC BY-NC 4.0", "CC BY-NC-SA 4.0")
private const val OTHER = ""

@Composable
fun UploadScreen(nav: Nav, libraryId: String?) {
    val ctx = LocalContext.current
    val resources = LocalResources.current
    val locale = LocalConfiguration.current.locales[0]
    val tick = Store.tick.intValue
    val lib = remember(tick, libraryId) { Store.config.libraries.firstOrNull { it.id == libraryId } }
    if (lib == null) {
        LaunchedEffect(Unit) { nav.back?.invoke() }
        return
    }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var reload by remember { mutableIntStateOf(0) }
    val sources = remember(reload) { Community.sources(ctx) }
    val source = remember(reload) { Community.current(ctx) }
    val login = remember(reload, source) { source?.let { Community.login(ctx, it) } }
    val uploaded = remember(reload, source, lib.id) { source?.let { Community.uploaded(ctx, lib.id, it) } }
    var dialog by rememberSaveable { mutableStateOf<String?>(null) }
    var uploading by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(0f) }

    fun message(text: String) = scope.launch {
        snackbar.currentSnackbarData?.dismiss()
        snackbar.showSnackbar(text, withDismissAction = true, duration = SnackbarDuration.Long)
    }
    fun failed(e: Throwable) {
        if (e is Community.ApiException && e.code == "signed_out") reload++
        message(communityError(resources, e))
    }
    val signIn = rememberSignIn(source, onError = ::failed) { reload++ }
    fun update(change: (LibraryRef) -> LibraryRef) = Store.update { c -> c.copy(libraries = c.libraries.map { if (it.id == lib.id) change(it) else it }) }

    fun upload() {
        val s = source ?: return
        if (uploading) return
        uploading = true
        progress = 0f
        scope.launch {
            val current = Store.config.libraries.firstOrNull { it.id == lib.id }
            val r = withContext(Dispatchers.IO) {
                runCatching {
                    var shown = 0
                    Community.upload(ctx, s, current ?: lib, uploaded) { p ->
                        val pct = (p * 100).toInt()
                        if (pct != shown) {
                            shown = pct
                            progress = p
                        }
                    }
                }
            }
            uploading = false
            r.onSuccess {
                reload++
                message(resources.getString(R.string.uploaded, lib.title(locale)))
            }.onFailure(::failed)
        }
    }

    val libraryHeader = stringResource(R.string.libraries)
    val settingsHeader = stringResource(R.string.upload_settings)
    Page(title = stringResource(R.string.upload_title), onBack = nav.back, snackbar = snackbar) {
        group(libraryHeader, 1, id = "library") { _, shapes ->
            SegmentedListItem(
                verticalAlignment = listItemAlignment(),
                shapes = shapes,
                colors = segmentedColors(),
                supportingContent = {
                    val parts = buildList {
                        if (lib.count > 0 || lib.color == 0) add(pluralStringResource(R.plurals.mono_count, lib.count, lib.count))
                        if (lib.color > 0) add(pluralStringResource(R.plurals.color_count, lib.color, lib.color))
                    }
                    Text(parts.joinToString(" · "))
                },
            ) { Text(lib.title(locale)) }
        }
        group(settingsHeader, 4, id = "settings") { i, shapes ->
            data class Row(val title: Int, val value: String, val error: Boolean, val onClick: () -> Unit)
            val row = when (i) {
                0 -> Row(R.string.community_source, source?.removePrefix("https://")?.removeSuffix("/") ?: stringResource(R.string.community_no_source), source == null) {
                    dialog = if (sources.isEmpty()) "add" else "sources"
                }
                1 -> Row(
                    R.string.community_account,
                    when {
                        signIn.waiting -> stringResource(R.string.community_signing_in)
                        login != null -> stringResource(R.string.community_signed_in_as, login)
                        else -> stringResource(R.string.community_sign_in)
                    },
                    login == null && !signIn.waiting,
                ) { if (login == null) signIn.start() else dialog = "account" }
                2 -> Row(R.string.library_author, lib.author.ifEmpty { stringResource(R.string.not_set) }, false) { dialog = "author" }
                else -> Row(R.string.library_license, lib.license.ifEmpty { stringResource(R.string.required) }, lib.license.isEmpty()) { dialog = "license" }
            }
            SegmentedListItem(
                verticalAlignment = listItemAlignment(),
                onClick = row.onClick,
                enabled = !uploading && !(i == 1 && signIn.waiting),
                shapes = shapes,
                colors = segmentedColors(),
                supportingContent = { Text(row.value, color = if (row.error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant) },
                trailingContent = { if (i == 1 && signIn.waiting) LoadingIndicator(Modifier.size(Spacing.Space300)) },
            ) { Text(stringResource(row.title)) }
        }
        item(contentType = "upload") {
            Column(Modifier.fillMaxWidth().padding(top = Spacing.Space300), verticalArrangement = Arrangement.spacedBy(Spacing.Space200)) {
                Text(stringResource(R.string.upload_rules), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (uploading) {
                    val label = stringResource(R.string.uploading)
                    LinearWavyProgressIndicator(
                        progress = { progress },
                        modifier = Modifier.fillMaxWidth().semantics {
                            contentDescription = label
                            liveRegion = LiveRegionMode.Polite
                        },
                    )
                }
                Button(
                    shapes = ButtonDefaults.shapes(),
                    enabled = !uploading && source != null && login != null && lib.license.isNotEmpty(),
                    onClick = { upload() },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(painterResource(R.drawable.ic_backup), contentDescription = null, modifier = Modifier.padding(end = Spacing.Space100))
                    Text(stringResource(if (uploaded != null) R.string.upload_update else R.string.upload))
                }
            }
        }
    }

    when (dialog) {
        "sources" -> SourceDialog(
            sources = sources, selected = source, builtIn = Community.normalize(BuildConfig.COMMUNITY_SERVER),
            onDismiss = { dialog = null }, onAdd = { dialog = "add" },
            onRemove = { s ->
                Community.removeSource(ctx, s)
                reload++
            },
        ) { s ->
            Community.setCurrent(ctx, s)
            dialog = null
            reload++
        }
        "add" -> TextInputDialog(
            title = stringResource(R.string.community_add_source), initial = "https://", confirm = stringResource(R.string.community_add_source),
            invalid = stringResource(R.string.community_source_invalid), url = true, check = { Community.normalize(it) },
            onDismiss = { dialog = null },
        ) { address ->
            Community.addSource(ctx, address)?.let { Community.setCurrent(ctx, it) }
            dialog = null
            reload++
        }
        "account" -> AlertDialog(
            onDismissRequest = { dialog = null },
            title = { Text(stringResource(R.string.community_account)) },
            text = { Text(stringResource(R.string.community_signed_in_as, login.orEmpty())) },
            confirmButton = {
                TextButton(shapes = ButtonDefaults.shapes(), onClick = {
                    dialog = null
                    val s = source ?: return@TextButton
                    scope.launch {
                        withContext(Dispatchers.IO) { Community.logout(ctx, s) }
                        reload++
                    }
                }) { Text(stringResource(R.string.community_sign_out)) }
            },
            dismissButton = { TextButton(shapes = ButtonDefaults.shapes(), onClick = { dialog = null }) { Text(stringResource(R.string.close)) } },
        )
        "author" -> TextInputDialog(
            title = stringResource(R.string.library_author), initial = lib.author, confirm = stringResource(R.string.save),
            check = { cleanLine(it, LibraryRef.AUTHOR_MAX) }, onDismiss = { dialog = null },
        ) { text ->
            update { it.copy(author = text) }
            dialog = null
        }
        "license" -> ChoiceDialog(
            title = stringResource(R.string.library_license),
            options = LICENSES.map { it to it } + (OTHER to stringResource(R.string.license_other)),
            selected = lib.license.takeIf { it in LICENSES } ?: if (lib.license.isNotEmpty()) OTHER else null,
            confirm = stringResource(R.string.select),
            onDismiss = { dialog = null },
        ) { choice ->
            if (choice == OTHER) dialog = "license_other"
            else {
                update { it.copy(license = choice) }
                dialog = null
            }
        }
        "license_other" -> TextInputDialog(
            title = stringResource(R.string.library_license), initial = lib.license.takeIf { it !in LICENSES }.orEmpty(),
            confirm = stringResource(R.string.save), check = { cleanLine(it, LibraryRef.LICENSE_MAX) }, onDismiss = { dialog = null },
        ) { text ->
            update { it.copy(license = text) }
            dialog = null
        }
    }
}
