// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package moe.shiomi.hometint.app.ui

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.ListItemShapes
import moe.shiomi.hometint.format.Search
import android.text.format.Formatter
import androidx.core.net.toUri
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
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.text.withLink
import moe.shiomi.hometint.BuildConfig
import moe.shiomi.hometint.R
import moe.shiomi.hometint.app.data.Community
import moe.shiomi.hometint.app.data.Store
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
    // Signing in at a source asks first, once: what the server keeps and where (its privacy policy; PIPL's separate
    // consent to a transfer abroad).
    fun signInAsked() {
        val s = source ?: return
        if (Community.consented(ctx, s)) signIn.start() else dialog = "consent"
    }
    fun open(url: String?) {
        if (url != null) runCatching { ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, url.toUri())) }
    }
    val privacy = catalog?.getOrNull()?.privacy ?: source?.let { "${it}privacy" }

    // Likes and kept libraries as the user sets them (shown at once; the server's answer follows).
    var liked by remember(me) { mutableStateOf(me?.liked.orEmpty()) }
    var kept by remember(me) { mutableStateOf(me?.favorites.orEmpty()) }
    var counts by remember(catalog) { mutableStateOf(mapOf<String, Int>()) }
    var sort by rememberSaveable { mutableStateOf("new") }
    fun sorted(list: List<Community.Entry>): List<Community.Entry> = when (sort) {
        "likes" -> list.sortedByDescending { counts[it.id] ?: it.likes }
        "name" -> list.sortedWith(compareBy(java.text.Collator.getInstance(locale)) { it.title(locale) })
        else -> list.sortedByDescending { it.updated }
    }
    var keptOnly by rememberSaveable { mutableStateOf(false) }
    fun like(e: Community.Entry, on: Boolean) {
        val s = source ?: return
        if (login == null) return signInAsked()
        liked = if (on) liked + e.id else liked - e.id
        counts = counts + (e.id to ((counts[e.id] ?: e.likes) + if (on) 1 else -1).coerceAtLeast(0))
        scope.launch {
            withContext(Dispatchers.IO) { runCatching { Community.like(ctx, s, e.id, on) } }
                .onSuccess { n -> counts = counts + (e.id to n) }
                .onFailure {
                    liked = if (on) liked - e.id else liked + e.id
                    counts = counts - e.id
                    failed(it)
                }
        }
    }
    fun keep(e: Community.Entry, on: Boolean) {
        val s = source ?: return
        if (login == null) return signInAsked()
        kept = if (on) kept + e.id else kept - e.id
        scope.launch {
            withContext(Dispatchers.IO) { runCatching { Community.favorite(ctx, s, e.id, on) } }.onFailure {
                kept = if (on) kept - e.id else kept + e.id
                failed(it)
            }
        }
    }
    // The account: deleting it takes effect at once, with Undo (the server keeps it for its grace period).
    fun deleteAccount() {
        val s = source ?: return
        scope.launch {
            withContext(Dispatchers.IO) { runCatching { Community.deleteAccount(ctx, s) } }.onSuccess { at ->
                reload++
                snackbar.currentSnackbarData?.dismiss()
                val text = resources.getString(R.string.community_deleting, java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM).format(java.util.Date(at)))
                val r = snackbar.showSnackbar(text, actionLabel = resources.getString(R.string.undo), duration = SnackbarDuration.Long)
                if (r == androidx.compose.material3.SnackbarResult.ActionPerformed) {
                    withContext(Dispatchers.IO) { runCatching { Community.restoreAccount(ctx, s) } }.onFailure(::failed)
                    reload++
                }
            }.onFailure(::failed)
        }
    }
    fun restoreAccount() {
        val s = source ?: return
        scope.launch {
            withContext(Dispatchers.IO) { runCatching { Community.restoreAccount(ctx, s) } }.onFailure(::failed)
            reload++
        }
    }
    val exportJson = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        val s = source ?: return@rememberLauncherForActivityResult
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            withContext(Dispatchers.IO) {
                runCatching { ctx.contentResolver.openOutputStream(uri)?.use { Community.export(ctx, s, it) } ?: error("no stream") }
            }.onSuccess { message(resources.getString(R.string.community_exported)) }.onFailure(::failed)
        }
    }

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
    val accountHeader = stringResource(R.string.community_account)
    val catalogHeader = stringResource(R.string.libraries)
    // One catalog library, its row and its menu: the same in the catalog and in the search view.
    val catalogRow: @Composable (String, Community.Entry, ListItemShapes) -> Unit = { src, e, shapes ->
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
                    if (preview != null) PreviewImage("community:${e.sha256}:$px", Spacing.Space700) { Community.preview(ctx, src, preview, px) }
                    else IconRes(R.drawable.ic_collections, Modifier.size(Spacing.Space700).padding(Spacing.Space150))
                },
                supportingContent = {
                    val parts = buildList {
                        e.owner?.let { add("@$it") }
                        (counts[e.id] ?: e.likes).takeIf { it > 0 }?.let { add(pluralStringResource(R.plurals.community_likes, it, it)) }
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
                add(Triple(R.string.download, R.drawable.ic_cloud_download) { get(src, e) })
                val own = login != null && e.owner.equals(login, ignoreCase = true)
                if (!own) {
                    val on = e.id in liked
                    add(Triple(if (on) R.string.community_unlike else R.string.community_like, if (on) R.drawable.ic_favorite_fill else R.drawable.ic_favorite) { like(e, !on) })
                }
                val isKept = e.id in kept
                add(Triple(if (isKept) R.string.community_unfavorite else R.string.community_favorite, if (isKept) R.drawable.ic_bookmark_fill else R.drawable.ic_bookmark) { keep(e, !isKept) })
                e.tip?.let { url -> add(Triple(R.string.community_tip, R.drawable.ic_volunteer_activism) { open(url) }) }
                if (!own) add(Triple(R.string.community_report, R.drawable.ic_error) {
                    if (login == null) signInAsked() else {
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
    // What each library is searched by (folded once per catalog): its names and descriptions in every language, author,
    // uploader and licence. Searching happens here, on the catalog already downloaded: what is typed never leaves the
    // device, and is compared as plain text only (Search).
    val haystacks = remember(catalog) {
        catalog?.getOrNull()?.entries.orEmpty().associate { e ->
            e.id to Search.haystack(listOf(e.name, e.description, e.author, e.owner?.let { "@$it" }, e.license) +
                e.translations.values.flatMap { listOf(it.name, it.description) })
        }
    }
    SearchPage(
        hint = stringResource(R.string.community_search),
        onBack = nav.back,
        snackbar = snackbar,
        results = { terms ->
            val c = catalog?.getOrNull()
            val s = source
            if (c != null && s != null) {
                // Libraries whose name holds the words first, then the others, each in the catalog's order.
                val found = sorted(c.entries.filter { Search.matches(terms, haystacks[it.id].orEmpty()) })
                    .sortedBy { if (Search.matches(terms, Search.haystack(listOf(it.title(locale), it.name)))) 0 else 1 }
                if (found.isEmpty()) NoResults(stringResource(R.string.no_matching_libraries))
                else LazyColumn(contentPadding = PaddingValues(horizontal = windowMargin(), vertical = Spacing.Space100)) {
                    group(null, found.size, key = { found[it].id }, id = "found") { i, shapes -> catalogRow(s, found[i], shapes) }
                }
            }
        },
    ) {
        // Where the libraries come from, signing in there (once signed in, the account has its own group), its privacy policy.
        group(null, if (source == null) 1 else if (login != null) 2 else 3, id = "account") { i, shapes ->
            if (i == (if (login != null) 1 else 2)) {
                NavItem(R.drawable.ic_gavel, stringResource(R.string.community_privacy), null, shapes) { open(privacy) }
                return@group
            }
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
                    onClick = { signInAsked() },
                    enabled = !signIn.waiting,
                    shapes = shapes,
                    colors = segmentedColors(),
                    leadingContent = { IconRes(R.drawable.ic_account_circle) },
                    supportingContent = {
                        Text(when {
                            signIn.waiting -> stringResource(R.string.community_signing_in)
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
            return@SearchPage
        }
        // Signed in: what the user can do with their account (docs/PRIVACY.md §8).
        val account = me
        if (login != null) {
            val rows = buildList {
                if (account != null && account.deleteAt > 0) add("deleting")
                if (account != null) { add("tip"); add("export") }
                add("sign_out")
                if (account != null && account.deleteAt == 0L) add("delete")
            }
            group(accountHeader, rows.size, key = { rows[it] }, id = "me") { i, shapes ->
                when (rows[i]) {
                    "deleting" -> SegmentedListItem(
                        verticalAlignment = listItemAlignment(),
                        shapes = shapes,
                        colors = segmentedColors(),
                        leadingContent = { IconRes(R.drawable.ic_error) },
                        trailingContent = {
                            FilledTonalButton(shapes = ButtonDefaults.shapes(), onClick = ::restoreAccount) { Text(stringResource(R.string.undo)) }
                        },
                    ) {
                        Text(stringResource(R.string.community_deleting, java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM).format(java.util.Date(account!!.deleteAt))),
                            color = MaterialTheme.colorScheme.error)
                    }
                    "tip" -> NavItem(R.drawable.ic_volunteer_activism, stringResource(R.string.community_tip_link),
                        account?.tip?.removePrefix("https://")?.removeSuffix("/"), shapes) { dialog = "tip" }
                    "export" -> NavItem(R.drawable.ic_download, stringResource(R.string.community_export), null, shapes) {
                        exportJson.launch("hometint-community-$login.json")
                    }
                    "sign_out" -> NavItem(R.drawable.ic_close, stringResource(R.string.community_sign_out),
                        stringResource(R.string.community_signed_in_as, login), shapes) {
                        val s = source
                        scope.launch {
                            withContext(Dispatchers.IO) { Community.logout(ctx, s) }
                            reload++
                        }
                    }
                    else -> NavItem(R.drawable.ic_delete, stringResource(R.string.community_delete_account), null, shapes) { deleteAccount() }
                }
            }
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
            return@SearchPage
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
            return@SearchPage
        }
        // Said first, so it is read before the list it qualifies.
        listOfNotNull(R.string.community_offline.takeIf { c.stale }, R.string.community_newer.takeIf { c.newer }).forEach { n ->
            item(contentType = "notice", key = "notice:$n") {
                Text(stringResource(n), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = Spacing.Space200))
            }
        }
        if (c.entries.isEmpty()) {
            item(contentType = "empty") { NoResults(stringResource(R.string.community_empty), icon = R.drawable.ic_collections) }
            return@SearchPage
        }
        // Under the catalog's header: newest, most liked or by name; the kept ones alone (once there are some). The chips
        // wrap rather than scroll, so none is cut off at the margin.
        item(contentType = "header", key = "catalog:header") { GroupHeader(catalogHeader) }
        item(contentType = "chips", key = "sort") {
            androidx.compose.foundation.layout.FlowRow(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(Spacing.Space100)) {
                val options = listOf("new" to R.string.community_sort_new, "likes" to R.string.community_sort_likes, "name" to R.string.community_sort_name)
                options.forEach { (key, label) ->
                    FilterChip(shapes = FilterChipDefaults.shapes(), selected = sort == key, onClick = { sort = key },
                        label = { Text(stringResource(label)) }, leadingIcon = filterCheck(sort == key))
                }
                if (kept.isNotEmpty() || keptOnly) {
                    FilterChip(shapes = FilterChipDefaults.shapes(), selected = keptOnly, onClick = { keptOnly = !keptOnly },
                        label = { Text(stringResource(R.string.community_kept)) }, leadingIcon = filterCheck(keptOnly))
                }
            }
        }
        val all = c.entries.filter { !keptOnly || it.id in kept }
        val entries = sorted(all)
        group(null, entries.size, key = { entries[it].id }, id = "catalog") { i, shapes -> catalogRow(source, entries[i], shapes) }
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
        "consent" -> AlertDialog(
            onDismissRequest = { dialog = null },
            title = { Text(stringResource(R.string.community_consent_title)) },
            text = {
                val body = stringResource(R.string.community_consent_body)
                val policy = stringResource(R.string.community_privacy)
                val link = androidx.compose.ui.text.TextLinkStyles(androidx.compose.ui.text.SpanStyle(
                    color = MaterialTheme.colorScheme.primary, textDecoration = androidx.compose.ui.text.style.TextDecoration.Underline))
                Text(androidx.compose.ui.text.buildAnnotatedString {
                    append(body)
                    if (privacy != null) {
                        append("\n\n")
                        withLink(androidx.compose.ui.text.LinkAnnotation.Clickable("privacy", link) { open(privacy) }) { append(policy) }
                    }
                })
            },
            confirmButton = {
                TextButton(shapes = ButtonDefaults.shapes(), onClick = {
                    dialog = null
                    source?.let { Community.consent(ctx, it) }
                    signIn.start()
                }) { Text(stringResource(R.string.community_consent_agree)) }
            },
            dismissButton = { TextButton(shapes = ButtonDefaults.shapes(), onClick = { dialog = null }) { Text(stringResource(android.R.string.cancel)) } },
        )
        "tip" -> TextInputDialog(
            title = stringResource(R.string.community_tip_link), initial = me?.tip ?: "https://", confirm = stringResource(R.string.save),
            invalid = stringResource(R.string.community_tip_invalid), url = true,
            // (Emptied: no link.)
            check = { t -> t.trim().let { if (it.isEmpty() || it == "https://") "" else moe.shiomi.hometint.format.Safe.https(it) } },
            onDismiss = { dialog = null },
        ) { link ->
            dialog = null
            val s = source ?: return@TextInputDialog
            scope.launch {
                withContext(Dispatchers.IO) { runCatching { Community.setTip(ctx, s, link.ifEmpty { null }) } }.onFailure(::failed)
                reload++
            }
        }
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
