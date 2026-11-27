// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package io.github.shiomimio.hometint.app.ui

import android.text.format.Formatter
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import io.github.shiomimio.hometint.BuildConfig
import io.github.shiomimio.hometint.R
import io.github.shiomimio.hometint.app.data.Community
import io.github.shiomimio.hometint.app.data.Store
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The community libraries: a source's catalog, signing in with GitHub, the user's own uploads. Online build only. */
class CommunityActivity : ComposeActivity() {
    @Composable
    override fun Content() = CommunityScreen(ActivityNav(this))
}

@Composable
fun CommunityScreen(nav: Nav) {
    val ctx = LocalContext.current
    val resources = LocalResources.current
    val locale = LocalConfiguration.current.locales[0]
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    // Bumped to read sources, the account and the catalog again.
    var reload by remember { mutableIntStateOf(0) }
    val sources = remember(reload) { Community.sources(ctx) }
    val source = remember(reload) { Community.current(ctx) }
    val login = remember(reload, source) { source?.let { Community.login(ctx, it) } }
    val catalog by produceState<Result<Community.Catalog>?>(null, reload, source) {
        value = null
        value = source?.let { s -> withContext(Dispatchers.IO) { runCatching { Community.catalog(ctx, s) } } }
    }
    val me by produceState<Community.Me?>(null, reload, source, login) {
        value = null
        if (source != null && login != null) {
            value = withContext(Dispatchers.IO) { runCatching { Community.me(ctx, source) } }.onFailure {
                if (it is Community.ApiException && it.code == "signed_out") reload++
            }.getOrNull()
        }
    }
    var dialog by rememberSaveable { mutableStateOf<String?>(null) }
    // The entry a dialog is about (report, delete).
    var target by rememberSaveable { mutableStateOf<String?>(null) }
    var downloading by remember { mutableStateOf<String?>(null) }
    var progress by remember { mutableFloatStateOf(0f) }
    val tick = Store.tick.intValue
    val installed = remember(tick) { Store.config.libraries.filter { it.community != null } }

    fun message(text: String) = scope.launch {
        snackbar.currentSnackbarData?.dismiss()
        snackbar.showSnackbar(text, withDismissAction = true, duration = SnackbarDuration.Long)
    }
    fun failed(e: Throwable) {
        if (e is Community.ApiException && e.code == "signed_out") reload++
        message(communityError(resources, e))
    }
    val signIn = rememberSignIn(source, onError = ::failed) { reload++ }

    fun get(s: String, e: Community.Entry) {
        if (downloading != null) return
        downloading = e.id
        progress = 0f
        scope.launch {
            val r = withContext(Dispatchers.IO) {
                runCatching {
                    var shown = 0
                    Community.download(ctx, s, e) { p ->
                        val pct = (p * 100).toInt()
                        if (pct != shown) {
                            shown = pct
                            progress = p
                        }
                    }
                }
            }
            downloading = null
            r.onSuccess { f -> ImportPreviewActivity.open(ctx, Community.uriOf(ctx, f), e.title(locale), e.id) }.onFailure(::failed)
        }
    }

    val mineHeader = stringResource(R.string.community_mine)
    val catalogHeader = stringResource(R.string.libraries)
    Page(title = stringResource(R.string.community), onBack = nav.back, snackbar = snackbar) {
        // Where the libraries come from, and who is signed in there.
        group(null, if (source == null) 1 else 2, id = "account") { i, shapes ->
            if (i == 0) {
                val name = catalog?.getOrNull()?.name
                SegmentedListItem(
                    verticalAlignment = listItemAlignment(),
                    onClick = { dialog = if (sources.isEmpty()) "add" else "sources" },
                    shapes = shapes,
                    colors = segmentedColors(),
                    leadingContent = { IconRes(R.drawable.ic_language) },
                    supportingContent = {
                        Text(source?.let { s -> listOfNotNull(name, s.removePrefix("https://").removeSuffix("/")).distinct().joinToString(" · ") }
                            ?: stringResource(R.string.community_no_source))
                    },
                ) { Text(stringResource(R.string.community_source)) }
            } else {
                SegmentedListItem(
                    verticalAlignment = listItemAlignment(),
                    onClick = { if (login == null) signIn.start() else dialog = "account" },
                    enabled = !signIn.waiting,
                    shapes = shapes,
                    colors = segmentedColors(),
                    leadingContent = { IconRes(R.drawable.ic_info) },
                    supportingContent = {
                        Text(when {
                            signIn.waiting -> stringResource(R.string.community_signing_in)
                            login != null -> stringResource(R.string.community_signed_in_as, login)
                            else -> stringResource(R.string.community_sign_in)
                        })
                    },
                    trailingContent = { if (signIn.waiting) LoadingIndicator(Modifier.size(Spacing.Space300)) },
                ) { Text(stringResource(R.string.community_account)) }
            }
        }
        if (source == null) {
            item(contentType = "empty") {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                    NoResults(stringResource(R.string.community_no_source), icon = R.drawable.ic_language)
                    FilledTonalButton(shapes = ButtonDefaults.shapes(), onClick = { dialog = "add" }, modifier = Modifier.padding(top = Spacing.Space300)) {
                        Text(stringResource(R.string.community_add_source))
                    }
                }
            }
            return@Page
        }
        // The user's own uploads (hidden ones too: the owner sees why).
        val mine = me?.libraries.orEmpty()
        group(mineHeader, mine.size, key = { mine[it].id }, id = "mine") { i, shapes ->
            val e = mine[i]
            Box {
                var menu by remember { mutableStateOf(false) }
                SegmentedListItem(
                    verticalAlignment = listItemAlignment(),
                    onClick = { menu = true },
                    shapes = shapes,
                    colors = segmentedColors(),
                    supportingContent = {
                        Text(if (e.hidden) stringResource(R.string.community_hidden) else Formatter.formatShortFileSize(ctx, e.size),
                            color = if (e.hidden) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
                    },
                ) { Text(e.title(locale)) }
                DropdownMenuPopup(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuGroup(shapes = MenuDefaults.groupShape(0, 1)) {
                        DropdownMenuItem(
                            onClick = {
                                menu = false
                                target = e.id
                                dialog = "delete"
                            },
                            text = { Text(stringResource(R.string.delete)) },
                            leadingIcon = { Icon(painterResource(R.drawable.ic_delete), contentDescription = null) },
                            shape = MenuDefaults.itemShape(0, 1).shape,
                        )
                    }
                }
            }
        }
        val r = catalog
        if (r == null) {
            item(contentType = "loading") {
                val loading = stringResource(R.string.loading)
                Box(Modifier.fillMaxWidth().padding(top = Spacing.Space700), contentAlignment = Alignment.Center) {
                    LoadingIndicator(Modifier.semantics { contentDescription = loading })
                }
            }
            return@Page
        }
        val c = r.getOrNull()
        if (c == null) {
            item(contentType = "empty") {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                    NoResults(stringResource(R.string.community_unavailable), icon = R.drawable.ic_error)
                    FilledTonalButton(shapes = ButtonDefaults.shapes(), onClick = { reload++ }, modifier = Modifier.padding(top = Spacing.Space300)) {
                        Text(stringResource(R.string.retry))
                    }
                }
            }
            return@Page
        }
        // Said first, so it is read before the list it qualifies.
        listOfNotNull(R.string.community_offline.takeIf { c.stale }, R.string.community_newer.takeIf { c.newer }).forEach { n ->
            item(contentType = "notice", key = "notice:$n") {
                Text(stringResource(n), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = Spacing.Space200))
            }
        }
        val entries = c.entries
        if (entries.isEmpty()) {
            item(contentType = "empty") { NoResults(stringResource(R.string.community_empty), icon = R.drawable.ic_collections) }
            return@Page
        }
        group(catalogHeader, entries.size, key = { entries[it].id }, id = "catalog") { i, shapes ->
            val e = entries[i]
            val local = installed.filter { it.community == e.id }
            val current = local.any { it.version == e.version }
            val busy = downloading == e.id
            val px = with(LocalDensity.current) { Spacing.Space700.roundToPx() }
            Box {
                var menu by remember { mutableStateOf(false) }
                SegmentedListItem(
                    verticalAlignment = listItemAlignment(),
                    onClick = { menu = true },
                    enabled = downloading == null || busy,
                    shapes = shapes,
                    colors = segmentedColors(),
                    leadingContent = {
                        val preview = e.previews.firstOrNull()
                        if (preview != null) PreviewImage("community:${e.sha256}:$px", Spacing.Space700) { Community.preview(ctx, source, preview, px) }
                        else IconRes(R.drawable.ic_collections, Modifier.size(Spacing.Space700).padding(Spacing.Space150))
                    },
                    supportingContent = {
                        val parts = buildList {
                            e.owner?.let { add("@$it") }
                            if (e.mono > 0 || e.color == 0) add(pluralStringResource(R.plurals.mono_count, e.mono, e.mono))
                            if (e.color > 0) add(pluralStringResource(R.plurals.color_count, e.color, e.color))
                            if (e.license.isNotEmpty()) add(e.license)
                            add(Formatter.formatShortFileSize(ctx, e.size))
                            if (local.isNotEmpty() && !current) add(stringResource(R.string.community_update))
                        }
                        Text(parts.joinToString(" · "))
                    },
                    trailingContent = {
                        when {
                            busy -> {
                                val label = stringResource(R.string.downloading)
                                CircularWavyProgressIndicator(
                                    progress = { progress },
                                    modifier = Modifier.size(Spacing.Space300).semantics {
                                        contentDescription = label
                                        liveRegion = LiveRegionMode.Polite
                                    },
                                )
                            }
                            current -> Icon(painterResource(R.drawable.ic_check_circle), contentDescription = stringResource(R.string.installed))
                            else -> Icon(painterResource(R.drawable.ic_cloud_download), contentDescription = stringResource(R.string.download))
                        }
                    },
                ) { Text(e.title(locale)) }
                // Expressive menu, as on the library page: download first; report; delete for its owner or an admin.
                val actions = buildList<Triple<Int, Int, () -> Unit>> {
                    add(Triple(R.string.download, R.drawable.ic_cloud_download) { get(source, e) })
                    val own = login != null && e.owner.equals(login, ignoreCase = true)
                    if (!own) add(Triple(R.string.community_report, R.drawable.ic_error) {
                        if (login == null) signIn.start() else {
                            target = e.id
                            dialog = "report"
                        }
                    })
                    if (own || (login != null && me?.admin == true)) add(Triple(R.string.delete, R.drawable.ic_delete) {
                        target = e.id
                        dialog = "delete"
                    })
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
        item(contentType = "footer") {
            Text(stringResource(R.string.community_notice), style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = Spacing.Space300, bottom = Spacing.Space100))
        }
    }

    val entryName = (catalog?.getOrNull()?.entries.orEmpty() + me?.libraries.orEmpty()).firstOrNull { it.id == target }?.title(locale).orEmpty()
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
        "report" -> ChoiceDialog(
            title = stringResource(R.string.community_report_reason),
            options = REPORT_REASONS.map { (code, label) -> code to stringResource(label) },
            selected = null,
            confirm = stringResource(R.string.community_report),
            onDismiss = { dialog = null },
        ) { reason ->
            dialog = null
            val s = source ?: return@ChoiceDialog
            val id = target ?: return@ChoiceDialog
            scope.launch {
                withContext(Dispatchers.IO) { runCatching { Community.report(ctx, s, id, reason) } }
                    .onSuccess { message(resources.getString(R.string.community_reported)) }.onFailure(::failed)
            }
        }
        "delete" -> AlertDialog(
            onDismissRequest = { dialog = null },
            title = { Text(stringResource(R.string.community_delete_title, entryName)) },
            text = { Text(stringResource(R.string.community_delete_body)) },
            confirmButton = {
                TextButton(shapes = ButtonDefaults.shapes(), onClick = {
                    dialog = null
                    val s = source ?: return@TextButton
                    val id = target ?: return@TextButton
                    scope.launch {
                        withContext(Dispatchers.IO) { runCatching { Community.delete(ctx, s, id) } }
                            .onSuccess {
                                message(resources.getString(R.string.community_deleted))
                                reload++
                            }.onFailure(::failed)
                    }
                }) { Text(stringResource(R.string.delete)) }
            },
            dismissButton = { TextButton(shapes = ButtonDefaults.shapes(), onClick = { dialog = null }) { Text(stringResource(android.R.string.cancel)) } },
        )
    }
}
