// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package moe.shiomi.hometint.app.ui

import android.content.Context
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.core.graphics.drawable.toBitmap
import androidx.core.net.toUri
import io.github.libxposed.service.HookedTarget
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import moe.shiomi.hometint.BuildConfig
import moe.shiomi.hometint.R
import moe.shiomi.hometint.app.CommunityFeature
import moe.shiomi.hometint.app.Edition
import moe.shiomi.hometint.app.LauncherBridge
import moe.shiomi.hometint.app.LauncherControl
import moe.shiomi.hometint.app.Launchers
import moe.shiomi.hometint.app.LogExport
import moe.shiomi.hometint.app.MoveSettings
import moe.shiomi.hometint.app.UiPrefs
import moe.shiomi.hometint.app.Xposed
import moe.shiomi.hometint.app.data.Covers
import moe.shiomi.hometint.app.data.Libraries
import moe.shiomi.hometint.app.data.LibraryMaker
import moe.shiomi.hometint.app.data.LibraryRef
import moe.shiomi.hometint.app.data.Store

/** Start page. On large screens it is the list pane, with the page opened from it beside it (see [Embedding]). */
class MainActivity : ComposeActivity() {
    @Composable
    override fun Content() = MainScreen(ActivityNav(this))

    override fun onCreate(savedInstanceState: android.os.Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) openFrom(intent)
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        openFrom(intent)
    }

    /** An exported icon pack's "Manage in HomeTint" opens the icon pack page (the extra only picks that page). */
    private fun openFrom(i: android.content.Intent?) {
        if (i?.getStringExtra(EXTRA_OPEN) == "icon_packs") ActivityNav(this).open(Dest.IconPacks)
    }

    companion object {
        const val EXTRA_OPEN = "moe.shiomi.hometint.extra.OPEN"
    }
}

/** HIDDEN: no card (the LSPosed edition without LSPosed, once its hint is dismissed). */
private enum class Tone { CHECKING, GOOD, WARN, BAD, HIDDEN }
private enum class StatusAction(val label: Int) {
    REARM(R.string.rearm), SCOPE(R.string.status_scope_action), RESTART(R.string.restart_launcher), ICON_STYLE(R.string.open),
    THEMED_ON(R.string.turn_on), EXPORT_LOG(R.string.export_log),
    MOVE(R.string.move_to_noroot), GET(R.string.get_noroot), NOT_AGAIN(R.string.dont_show_again),
}
/**
 * The no-root edition's next step to icons on the home screen, until it is taken: a launcher that applies icon packs,
 * then a pack, then choosing the pack in that launcher, then (when it isn't already) making that launcher the home app.
 */
private sealed interface Guide {
    data object Launcher : Guide
    data object Make : Guide
    class Apply(val launcher: moe.shiomi.hometint.app.Launchers.PackLauncher, val pack: String) : Guide
    class Home(val launcher: moe.shiomi.hometint.app.Launchers.PackLauncher, val open: Intent) : Guide

    companion object {
        fun of(ctx: android.content.Context): Guide? {
            if (Edition.MODULE) return null
            val launcher = moe.shiomi.hometint.app.Launchers.forPacks(ctx).firstOrNull()
            if (!UiPrefs.guideDone(ctx)) {
                launcher ?: return Launcher
                val pack = moe.shiomi.hometint.app.data.IconPackExport.records(ctx)
                    .firstOrNull { moe.shiomi.hometint.app.data.IconPackExport.installed(ctx, it.pkg) != null } ?: return Make
                return Apply(launcher, pack.name)
            }
            // (The pack shows only on the home screen of the launcher that applies it: the default one is listed first.)
            if (launcher == null || UiPrefs.guideHomeDone(ctx) || launcher.pkg == moe.shiomi.hometint.app.Launchers.home(ctx)) return null
            return moe.shiomi.hometint.app.Launchers.homeSettings(ctx)?.let { Home(launcher, it) }
        }
    }
}

/** [more]: a second, lesser action beside [action] (a text button). */
private class Status(val tone: Tone, val title: Int, val body: String?, val action: StatusAction?, val more: StatusAction? = null)

/** Module status and the menu; beside a page (large screens), that page's row shows as selected. */
@Composable
fun MainScreen(nav: Nav) {
    val ctx = LocalContext.current
    val resources = LocalResources.current
    val tick = Store.tick.intValue
    val xTick = if (Edition.MODULE) Xposed.tick.intValue else 0
    val resumed = LocalResumeCount.current
    // Until the service answers: the last active state (cached), else "checking"; never a red "inactive" first.
    val cached = remember { UiPrefs.lastActive(ctx)?.let { Status(Tone.GOOD, R.string.status_active, it, null) } }
    var hintTick by remember { mutableIntStateOf(0) }
    var moving by remember { mutableStateOf(false) }
    val status by produceState(cached, tick, xTick, resumed, localeKey(), hintTick) {
        value = withContext(Dispatchers.IO) { status(ctx) } ?: value
    }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val c = Store.config
    val restartingText = stringResource(R.string.restarting)
    val restartFailedText = stringResource(R.string.restart_failed)
    val requestedText = stringResource(R.string.scope_requested)
    val loggedText = stringResource(R.string.log_exported)
    val exportFailedText = stringResource(R.string.export_failed)
    // (The logs from the card when HomeTint itself failed in the launcher: what the developer needs.)
    val exportLog = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri != null) scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching { ctx.contentResolver.openOutputStream(uri)?.use { LogExport.write(ctx, it) } ?: error("no stream") }.isSuccess
            }
            snackbar.currentSnackbarData?.dismiss()
            snackbar.showSnackbar(if (ok) loggedText else exportFailedText)
        }
    }

    fun act(a: StatusAction) {
        when (a) {
            StatusAction.REARM -> scope.launch {
                Store.rearmGuard()
                // The launcher re-arms and installs the hooks live; ask again once it has.
                kotlinx.coroutines.delay(1500)
                Xposed.changed()
            }
            StatusAction.SCOPE -> {
                // Requested: LSPosed asks the user (a notification); a failure says why and where to tick it.
                scope.launch {
                    snackbar.currentSnackbarData?.dismiss()
                    snackbar.showSnackbar(requestedText)
                }
                Xposed.requestScope { failure ->
                    Xposed.changed()
                    scope.launch {
                        snackbar.currentSnackbarData?.dismiss()
                        if (failure != null) {
                            snackbar.showSnackbar(
                                resources.getString(R.string.scope_failed, failure.ifBlank { "—" }),
                                withDismissAction = true, duration = SnackbarDuration.Long,
                            )
                        }
                    }
                }
            }
            StatusAction.ICON_STYLE -> Launchers.stylePicker(ctx)?.let { runCatching { ctx.startActivity(it) } }
            StatusAction.EXPORT_LOG -> exportLog.launch(LogExport.fileName())
            StatusAction.THEMED_ON -> scope.launch {
                val done = withContext(Dispatchers.IO) { LauncherBridge.themedOn(ctx) }
                if (!done) {
                    snackbar.showSnackbar(restartFailedText, withDismissAction = true, duration = SnackbarDuration.Long)
                    return@launch
                }
                // The launcher restarts with them on; the card follows once it is back.
                kotlinx.coroutines.delay(2500)
                Xposed.changed()
            }
            // Settings move over to the no-root edition as a backup it restores (with Undo there).
            StatusAction.MOVE -> if (!moving) scope.launch {
                // (Writing the backup takes a few seconds with many libraries: the button turns into a loading indicator
                // meanwhile, as an update's does, and isn't asked twice.)
                moving = true
                snackbar.currentSnackbarData?.dismiss()
                val intent = withContext(Dispatchers.IO) { runCatching { MoveSettings.intent(ctx) }.getOrNull() }
                moving = false
                if (intent == null || runCatching { ctx.startActivity(intent) }.isFailure) {
                    snackbar.currentSnackbarData?.dismiss()
                    snackbar.showSnackbar(resources.getString(R.string.backup_failed), withDismissAction = true, duration = SnackbarDuration.Long)
                }
            }
            StatusAction.GET -> runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, (BuildConfig.REPO_URL + "/releases").toUri())) }
            StatusAction.NOT_AGAIN -> scope.launch {
                UiPrefs.setMoveHint(ctx, false)
                hintTick++
                snackbar.currentSnackbarData?.dismiss()
                val r = snackbar.showSnackbar(resources.getString(R.string.hint_hidden), actionLabel = resources.getString(R.string.undo))
                if (r == SnackbarResult.ActionPerformed) {
                    UiPrefs.setMoveHint(ctx, true)
                    hintTick++
                }
            }
            StatusAction.RESTART -> scope.launch {
                val r = withContext(Dispatchers.IO) { LauncherControl.restart(ctx) }
                if (r == LauncherControl.Result.FAILED) {
                    snackbar.showSnackbar(restartFailedText, withDismissAction = true, duration = SnackbarDuration.Long)
                    return@launch
                }
                // The card follows the new launcher process once it has loaded the module.
                launch { snackbar.showSnackbar(restartingText) }
                repeat(3) {
                    kotlinx.coroutines.delay(1500)
                    Xposed.changed()
                }
            }
        }
    }

    val oplus = remember { moe.shiomi.hometint.app.Launchers.isOplus(ctx) }
    val stageNames = c.chain.filter { it.enabled && (oplus || it.stage != moe.shiomi.hometint.core.Rules.Stage.SYSTEM) }.map { Labels.stage(ctx, it.stage) }
    val iconsHeader = stringResource(R.string.section_icons)
    val moreHeader = stringResource(R.string.section_more)
    val rulesSummary = if (c.rules.isEmpty()) null else pluralStringResource(R.plurals.custom_count, c.rules.size, c.rules.size)
    // An installed themed-icon source (Lawnicons…) no library was made from yet, or a launcher with icons set app by app,
    // is said on the row: it can be moved over.
    val migrateFrom by produceState<String?>(null, c.libraries.size, resumed) {
        value = withContext(Dispatchers.IO) {
            val converted = c.libraries.mapNotNullTo(HashSet()) { l ->
                l.source?.takeIf { it.kind == moe.shiomi.hometint.app.data.LibSource.PACK }?.pack
            }
            runCatching { moe.shiomi.hometint.app.data.IconPacks.migratable(ctx, converted) }.getOrNull()
                ?.firstOrNull()?.let { (p, meta) -> meta.name.ifEmpty { p.label } }
                // (Then a launcher whose icons set app by app were not read yet: Lawnchair, Kvaesitso.)
                ?: (if (Edition.MODULE) runCatching { moe.shiomi.hometint.app.data.LauncherOverrides.unread(ctx) }.getOrNull()?.firstOrNull()?.label else null)
        }
    }
    val libSummary = listOfNotNull(
        if (c.libraries.isEmpty()) null else pluralStringResource(R.plurals.library_count, c.libraries.size, c.libraries.size),
        migrateFrom?.let { stringResource(R.string.migrate_hint, it) },
    ).joinToString(" · ").ifEmpty { null }
    val packTick = moe.shiomi.hometint.app.data.IconPackExport.recordsTick.intValue
    val packCount by produceState(0, packTick) {
        value = withContext(Dispatchers.IO) { moe.shiomi.hometint.app.data.IconPackExport.records(ctx).size }
    }
    val packSummary = if (packCount == 0) null else pluralStringResource(R.plurals.pack_count, packCount, packCount)
    // Settings moved here from the other edition, still installed: offered to uninstall, with what that means for the
    // packs it made (they stay its own: signed with its key, only it can update them).
    var movedTick by remember { mutableIntStateOf(0) }
    val movedFrom by produceState<Int?>(null, resumed, movedTick) {
        value = withContext(Dispatchers.IO) {
            val from = UiPrefs.movedFrom(ctx) ?: return@withContext null
            if (from != Edition.OTHER || runCatching { ctx.packageManager.getPackageInfo(from, 0) }.isFailure) {
                UiPrefs.setMovedFrom(ctx, null)
                return@withContext null
            }
            moe.shiomi.hometint.app.data.IconPackExport.unmanaged(ctx)
                .count { moe.shiomi.hometint.app.data.IconPackExport.installed(ctx, it)?.installer == from }
        }
    }
    var guideTick by remember { mutableIntStateOf(0) }
    val guide by produceState<Guide?>(null, resumed, packTick, guideTick) {
        value = withContext(Dispatchers.IO) { runCatching { Guide.of(ctx) }.getOrNull() }
    }

    // Libraries with a new version, one tap each. Converted from an icon pack updated since: made again with the
    // choices they were made with (as the create page starts an update), said here with Undo. From a community catalog
    // whose copy from the last visit lists a newer version (nothing is fetched for this): downloaded and shown in the
    // import preview first, as every download is.
    val updates by produceState<List<Triple<LibraryRef, String, Boolean>>>(emptyList(), tick, resumed) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val libs = Store.config.libraries
                val packs = LibraryMaker.packUpdates(ctx, libs)
                val community = CommunityFeature.updates(ctx, libs)
                libs.mapNotNull { l -> packs[l.id]?.let { Triple(l, it, false) } ?: community[l.id]?.let { Triple(l, it, true) } }
            }.getOrDefault(emptyList())
        }
    }
    var downloading by remember { mutableStateOf<String?>(null) }
    fun download(lib: LibraryRef) {
        if (downloading != null) return
        // (Libraries come only to signed-in users: the community page signs in.)
        if (!CommunityFeature.signedIn(ctx)) {
            scope.launch {
                snackbar.currentSnackbarData?.dismiss()
                val r = snackbar.showSnackbar(resources.getString(R.string.community_sign_in_to_download), actionLabel = resources.getString(R.string.community_sign_in_short),
                    withDismissAction = true, duration = SnackbarDuration.Long)
                if (r == androidx.compose.material3.SnackbarResult.ActionPerformed) CommunityFeature.signIn(ctx)
            }
            return
        }
        downloading = lib.id
        scope.launch {
            val intent = withContext(Dispatchers.IO) { CommunityFeature.downloadUpdate(ctx, lib.id) }
            downloading = null
            if (intent != null) runCatching { ctx.startActivity(intent) }
            else snackbar.showSnackbar(resources.getString(R.string.library_update_failed, lib.title(resources.configuration.locales[0])),
                withDismissAction = true, duration = SnackbarDuration.Long)
        }
    }
    val done = Libraries.Task.finished?.takeIf { it.owner == Libraries.Task.OWNER_START }
    LaunchedEffect(done) {
        if (done == null) return@LaunchedEffect
        val name = Store.config.libraries.firstOrNull { it.id == done.replace }?.title(resources.configuration.locales[0])
        done.result.onSuccess { ref ->
            val title = ref.title(resources.configuration.locales[0])
            val before = Libraries.Task.undo
            val text = if (ref.version.isNotEmpty()) resources.getString(R.string.library_updated_to, title, ref.version)
            else resources.getString(R.string.library_updated, title)
            snackbar.currentSnackbarData?.dismiss()
            val r = snackbar.showSnackbar(text, actionLabel = if (before != null) resources.getString(R.string.undo) else null, duration = SnackbarDuration.Long)
            if (Libraries.Task.undo === before) Libraries.Task.undo = null
            if (r == SnackbarResult.ActionPerformed && before != null) withContext(Dispatchers.IO) { Libraries.undo(before) }
        }.onFailure {
            snackbar.showSnackbar(resources.getString(R.string.library_update_failed, name.orEmpty()), withDismissAction = true, duration = SnackbarDuration.Long)
        }
        if (Libraries.Task.finished === done) Libraries.Task.finished = null
    }
    // (On the job's own thread, so leaving or rotating the page doesn't stop it.)
    fun update(lib: LibraryRef) = Libraries.Task.updateFromPack(ctx, lib, from = Libraries.Task.OWNER_START)
    val listing = LocalPane.current == Embedding.Pane.LIST
    val task = LocalTaskId.current
    fun sel(d: Dest): Boolean? = if (listing) Embedding.isOpen(task, d.key) else null

    val updateHeader = stringResource(R.string.update_available)
    val guideHeader = stringResource(R.string.guide_header)
    Page(title = stringResource(R.string.app_name), onBack = null, large = true, snackbar = snackbar) {
        // Until the first answer: a checking row in the list colours (as NavTint), so the menu doesn't jump. (The no-root
        // edition has no module to report on.)
        if (Edition.MODULE && status?.tone != Tone.HIDDEN) {
            group(null, 1) { _, shapes ->
                StatusItem(status ?: Status(Tone.CHECKING, R.string.status_checking, null, null), shapes, busy = if (moving) StatusAction.MOVE else null) { act(it) }
            }
        }
        movedFrom?.let { packs ->
            group(null, 1, id = "moved") { _, shapes ->
                MovedItem(packs, shapes, onUninstall = {
                    runCatching { ctx.startActivity(Intent(Intent.ACTION_DELETE, "package:${Edition.OTHER}".toUri()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                }) {
                    UiPrefs.setMovedFrom(ctx, null)
                    movedTick++
                }
            }
        }
        guide?.let { g ->
            group(guideHeader, 1, id = "guide") { _, shapes ->
                GuideItem(g, shapes) {
                    when (g) {
                        Guide.Launcher -> Unit
                        // (On top of the packs page: back there it shows the pack being made, and starts the system's
                        // install confirmation, which an app's page may only start while in front.)
                        Guide.Make -> {
                            nav.open(Dest.IconPacks)
                            PackEditActivity.open(ctx)
                        }
                        is Guide.Apply -> {
                            // (Done once the launcher's screen opens: choosing the pack there is the user's.)
                            if (runCatching { ctx.startActivity(g.launcher.open) }.isSuccess) {
                                UiPrefs.setGuideDone(ctx)
                                guideTick++
                            }
                        }
                        is Guide.Home -> if (runCatching { ctx.startActivity(g.open) }.isSuccess) {
                            UiPrefs.setGuideHomeDone(ctx)
                            guideTick++
                        }
                    }
                }
            }
        }
        group(updateHeader, updates.size, key = { updates[it].first.id }, id = "updates") { i, shapes ->
            val (lib, version, community) = updates[i]
            UpdateItem(lib, version, busy = downloading == lib.id || Libraries.Task.running && Libraries.Task.replacing == lib.id,
                enabled = !Libraries.Task.running && downloading == null, shapes = shapes) { if (community) download(lib) else update(lib) }
        }
        // (The community libraries, unless switched off: beside the libraries they add to.)
        val community = CommunityFeature.enabled
        group(iconsHeader, if (community) 5 else 4) { i, shapes ->
            when (if (!community && i >= 3) i + 1 else i) {
                0 -> NavItem(R.drawable.ic_apps, stringResource(R.string.apps), rulesSummary, shapes, sel(Dest.Apps)) { nav.open(Dest.Apps) }
                1 -> NavItem(R.drawable.ic_reorder, stringResource(R.string.chain), stageNames.joinToString(" › "), shapes, sel(Dest.Chain)) { nav.open(Dest.Chain) }
                2 -> NavItem(R.drawable.ic_collections, stringResource(R.string.libraries), libSummary, shapes, sel(Dest.Libraries)) { nav.open(Dest.Libraries) }
                3 -> NavItem(R.drawable.ic_cloud_download, stringResource(R.string.community), CommunityFeature.summary(ctx), shapes,
                    sel(Dest.Community)) { nav.open(Dest.Community) }
                // HomeTint's icons as an icon pack app, for launchers that use icon packs (no root needed there).
                else -> NavItem(R.drawable.ic_grid_view, stringResource(R.string.icon_packs), packSummary, shapes, sel(Dest.IconPacks)) { nav.open(Dest.IconPacks) }
            }
        }
        group(moreHeader, 2) { i, shapes ->
            if (i == 0) {
                NavItem(R.drawable.ic_settings, stringResource(R.string.settings), Labels.colorMode(ctx, UiPrefs.colorMode), shapes, sel(Dest.Settings)) { nav.open(Dest.Settings) }
            } else {
                NavItem(R.drawable.ic_info, stringResource(R.string.about), BuildConfig.VERSION_NAME, shapes, sel(Dest.About)) { nav.open(Dest.About) }
            }
        }
    }
}

/**
 * The other edition, still installed after settings moved here from it: uninstall it, or keep it (the row goes). Its
 * [packs] stay its own: they can't be updated once it is gone.
 */
@Composable
private fun MovedItem(packs: Int, shapes: ListItemShapes, onUninstall: () -> Unit, onKeep: () -> Unit) {
    val other = stringResource(if (Edition.MODULE) R.string.edition_noroot else R.string.edition_lsposed)
    SegmentedListItem(
        verticalAlignment = listItemAlignment(),
        shapes = shapes,
        colors = segmentedColors(),
        leadingContent = { IconRes(R.drawable.ic_info) },
        // (Buttons under the text, as on the status card.)
        supportingContent = {
            Column {
                Text(if (packs > 0) pluralStringResource(R.plurals.moved_other_packs, packs, packs) else stringResource(R.string.moved_other_summary))
                Spacer(Modifier.height(Spacing.Space100))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.Space100)) {
                    FilledTonalButton(shapes = ButtonDefaults.shapes(), onClick = onUninstall) { Text(stringResource(R.string.uninstall)) }
                    TextButton(shapes = ButtonDefaults.shapes(), onClick = onKeep) { Text(stringResource(R.string.keep)) }
                }
            }
        },
    ) { Text(stringResource(R.string.moved_other_installed, other)) }
}

/** The guide's step: what to do and why, and the button that does it (none for installing a launcher). */
@Composable
private fun GuideItem(g: Guide, shapes: ListItemShapes, onAction: () -> Unit) {
    val ctx = LocalContext.current
    val (title, summary, action) = when (g) {
        Guide.Launcher -> Triple(stringResource(R.string.guide_launcher), stringResource(R.string.guide_launcher_summary), null)
        Guide.Make -> Triple(stringResource(R.string.guide_make), stringResource(R.string.guide_make_summary), stringResource(R.string.create))
        is Guide.Apply -> Triple(stringResource(R.string.guide_apply, g.launcher.label), stringResource(R.string.guide_apply_summary, g.pack),
            stringResource(R.string.open))
        is Guide.Home -> Triple(stringResource(R.string.guide_home, g.launcher.label), stringResource(R.string.guide_home_summary),
            stringResource(R.string.open))
    }
    val launcher = (g as? Guide.Apply)?.launcher ?: (g as? Guide.Home)?.launcher
    SegmentedListItem(
        verticalAlignment = listItemAlignment(),
        shapes = shapes,
        colors = segmentedColors(),
        leadingContent = {
            if (launcher != null) {
                val px = with(LocalDensity.current) { Spacing.Space700.roundToPx() }
                PreviewImage("guide:${launcher.pkg}", Spacing.Space700) {
                    runCatching { ctx.packageManager.getApplicationIcon(launcher.pkg).toBitmap(px, px) }.getOrNull()
                }
            } else IconRes(if (g == Guide.Make) R.drawable.ic_grid_view else R.drawable.ic_info)
        },
        supportingContent = { Text(summary) },
        trailingContent = action?.let { label -> { FilledTonalButton(shapes = ButtonDefaults.shapes(), onClick = onAction) { Text(label) } } },
    ) { Text(title) }
}

/**
 * A library with a new version: its pack's icon, its name, the version it goes from and to, and the button that makes
 * it (a loading indicator while it is made).
 */
@Composable
private fun UpdateItem(lib: LibraryRef, version: String, busy: Boolean, enabled: Boolean, shapes: ListItemShapes, onUpdate: () -> Unit) {
    val ctx = LocalContext.current
    val pack = lib.source?.pack
    SegmentedListItem(
        verticalAlignment = listItemAlignment(),
        shapes = shapes,
        colors = segmentedColors(),
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        // Its pack's icon, or for a library from a catalog its cover (as on the libraries page).
        leadingContent = {
            val px = with(LocalDensity.current) { Spacing.Space700.roundToPx() }
            PreviewImage("update:${lib.id}:$pack:$version:${lib.cover}", Spacing.Space700) {
                if (pack != null) runCatching { ctx.packageManager.getApplicationIcon(pack).toBitmap(px, px) }.getOrNull()
                else Covers.forLibrary(ctx, lib, px)
            }
        },
        // (A pack may raise only its version code: then its version name says it once.)
        supportingContent = { Text(if (lib.version.isEmpty() || lib.version == version) version else lib.version + " → " + version) },
        trailingContent = {
            if (busy) LoadingIndicator(Modifier.size(Spacing.Space600))
            else FilledTonalButton(shapes = ButtonDefaults.shapes(), enabled = enabled, onClick = onUpdate) { Text(stringResource(R.string.update)) }
        },
    ) { Text(lib.title(LocalResources.current.configuration.locales[0])) }
}

@Composable
private fun StatusItem(s: Status, shapes: ListItemShapes, busy: StatusAction? = null, onAction: (StatusAction) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val (bg, fg) = when (s.tone) {
        Tone.CHECKING -> scheme.surfaceBright to scheme.onSurface
        Tone.GOOD -> scheme.primaryContainer to scheme.onPrimaryContainer
        Tone.WARN -> scheme.tertiaryContainer to scheme.onTertiaryContainer
        Tone.BAD -> scheme.errorContainer to scheme.onErrorContainer
        Tone.HIDDEN -> return
    }
    SegmentedListItem(
        verticalAlignment = listItemAlignment(),
        shapes = shapes,
        colors = ListItemDefaults.segmentedColors(
            containerColor = bg,
            contentColor = fg,
            leadingContentColor = fg,
            trailingContentColor = fg,
            supportingContentColor = fg,
        ),
        // Status changes (re-armed, restarted, scope granted) are announced.
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        // (Waiting for the framework: M3E's loading indicator, as at every short wait; the title says what for.)
        leadingContent = {
            if (s.tone == Tone.CHECKING) LoadingIndicator(Modifier.size(Spacing.Space300))
            else IconRes(if (s.tone == Tone.GOOD) R.drawable.ic_check_circle else R.drawable.ic_error)
        },
        // The button under the text, as ChoiceRow puts its choices (space100 above): as trailing content its label took
        // the row's width from the text, which broke into a word or two per line at larger font sizes.
        supportingContent = if (s.body == null && s.action == null) null else ({
            Column {
                s.body?.let { Text(it) }
                if (s.action != null || s.more != null) {
                    if (s.body != null) Spacer(Modifier.height(Spacing.Space100))
                    // (Side by side while they fit, else one under the other: labels stay whole at large font sizes.)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.Space100)) {
                        s.action?.let { a ->
                            if (a == busy) {
                                val label = stringResource(R.string.backing_up)
                                LoadingIndicator(Modifier.size(Spacing.Space600).semantics { contentDescription = label })
                            } else FilledTonalButton(shapes = ButtonDefaults.shapes(), onClick = { onAction(a) }) { Text(stringResource(a.label)) }
                        }
                        s.more?.let { a ->
                            TextButton(shapes = ButtonDefaults.shapes(), onClick = { onAction(a) }) { Text(stringResource(a.label)) }
                        }
                    }
                }
            }
        }),
    ) { Text(stringResource(s.title)) }
}

/**
 * The card says what is wrong and what to do (the button does it); the framework and launcher details only show
 * once everything works.
 */
private fun status(ctx: Context): Status? {
    if (!Edition.MODULE) return null
    // (Null while the service may still bind: the page keeps what it shows.)
    val s = Xposed.status() ?: return if (Xposed.waiting()) null else {
        UiPrefs.setLastActive(ctx, null)
        // Not loaded: how to turn it on, or (no LSPosed here) the no-root edition, which the user can say no to for good.
        if (!UiPrefs.moveHint(ctx)) Status(Tone.HIDDEN, 0, null, null)
        else Status(
            Tone.WARN, R.string.status_inactive,
            ctx.getString(R.string.status_inactive_body) + "\n" + ctx.getString(R.string.status_inactive_noroot),
            when {
                Edition.otherInstalled(ctx) -> StatusAction.MOVE
                BuildConfig.REPO_URL.isNotEmpty() -> StatusAction.GET
                else -> null
            },
            StatusAction.NOT_AGAIN,
        )
    }
    return liveStatus(ctx, s).also { UiPrefs.setLastActive(ctx, if (it.tone == Tone.GOOD) it.body else null) }
}

private fun liveStatus(ctx: Context, s: Xposed.Status): Status {
    // Live answer from the module inside the launcher (null if it isn't loaded there, or predates the bridge).
    val live = LauncherBridge.query(ctx, ctx.resources.getDimensionPixelSize(R.dimen.list_icon))
    val target = s.target
    return when {
        !s.scoped -> Status(Tone.WARN, R.string.status_no_scope, ctx.getString(R.string.status_no_scope_body), StatusAction.SCOPE)
        live?.guardDisabled == true -> Status(Tone.BAD, R.string.status_guard, ctx.getString(R.string.status_guard_body), StatusAction.REARM)
        // The launcher lacks something the hooks need (Hooks.require: "launcher has no …"): this launcher version.
        live?.error != null && live.error.startsWith("launcher has no ") -> Status(Tone.BAD, R.string.status_incompatible,
            ctx.getString(R.string.status_incompatible_body, live.launcherVersion ?: "?", live.error), null)
        // Anything else is HomeTint's own failure there: said so, with the logs the developer needs.
        live?.error != null -> Status(Tone.BAD, R.string.status_broken, ctx.getString(R.string.status_broken_body, live.error), StatusAction.EXPORT_LOG)
        target?.state == HookedTarget.State.FAILED ->
            Status(Tone.BAD, R.string.status_failed, ctx.getString(R.string.status_failed_body), StatusAction.RESTART)
        target?.state == HookedTarget.State.STALE || (live != null && live.version < BuildConfig.VERSION_CODE) ->
            Status(Tone.WARN, R.string.status_restart, ctx.getString(R.string.status_stale_body), StatusAction.RESTART)
        // (A launcher whose settings provider the app may not call, such as Launcher3's: LSPosed's word that the
        // current build is loaded there is enough.)
        live == null && target?.state != HookedTarget.State.UP_TO_DATE ->
            Status(Tone.WARN, R.string.status_restart, ctx.getString(R.string.status_waiting_body), StatusAction.RESTART)
        // Launcher3-based launchers show the Monet icons only with their own themed icons on (the native path); the
        // module there tells (their provider needs a permission apps can't hold).
        live?.themed == false -> Status(Tone.WARN, R.string.status_themed_off,
            ctx.getString(if (Launchers.stylePicker(ctx) == null) R.string.status_themed_off_body_older
                else if (android.os.Build.VERSION.SDK_INT >= 37) R.string.status_themed_off_body else R.string.status_themed_off_body_older),
            // The system's own picker where there is one; otherwise (some AOSP-based systems have none) HomeTint
            // turns the launcher's setting on itself.
            if (Launchers.stylePicker(ctx) != null) StatusAction.ICON_STYLE else StatusAction.THEMED_ON)
        else -> Status(Tone.GOOD, R.string.status_active,
            ctx.getString(R.string.status_framework, s.framework) + " · API ${s.api}" +
                (live?.launcherVersion?.let { " · " + ctx.getString(R.string.launcher_version, it) } ?: ""), null)
    }
}
