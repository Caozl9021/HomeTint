// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package io.github.shiomimio.hometint.app.ui

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import io.github.libxposed.service.HookedTarget
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import io.github.shiomimio.hometint.BuildConfig
import io.github.shiomimio.hometint.R
import io.github.shiomimio.hometint.app.LauncherBridge
import io.github.shiomimio.hometint.app.LauncherControl
import io.github.shiomimio.hometint.app.UiPrefs
import io.github.shiomimio.hometint.app.Xposed
import io.github.shiomimio.hometint.app.data.Store

/** Start page. From the expanded breakpoint up: the menu in the fixed pane, the chosen page beside it. */
class MainActivity : ComposeActivity() {
    @Composable
    override fun Content() {
        if (!isTwoPane()) {
            MainScreen(ActivityNav(this), selected = null)
            return
        }
        val stack = rememberSaveable(saver = stackSaver) { mutableStateListOf<Dest>(Dest.Apps) }
        BackHandler(enabled = stack.size > 1) { stack.removeAt(stack.lastIndex) }
        val menuNav = remember(stack) {
            object : Nav {
                override val back: (() -> Unit)? = null
                override fun open(d: Dest) {
                    stack.clear()
                    stack.add(d)
                }
            }
        }
        val detailNav = object : Nav {
            override val back: (() -> Unit)? = if (stack.size > 1) ({ stack.removeAt(stack.lastIndex) }) else null
            override fun open(d: Dest) {
                stack.add(d)
            }
        }
        TwoPane(
            first = { MainScreen(menuNav, selected = stack.first()) },
            second = { key(stack.last().key) { DestScreen(stack.last(), detailNav) } },
        )
    }

    private val stackSaver = listSaver<SnapshotStateList<Dest>, String>(
        save = { list -> list.map { it.key } },
        restore = { keys -> mutableStateListOf<Dest>().apply { addAll(keys.mapNotNull(Dest::of).ifEmpty { listOf(Dest.Apps) }) } },
    )
}

private enum class Tone { CHECKING, GOOD, WARN, BAD }
private enum class StatusAction(val label: Int) { REARM(R.string.rearm), SCOPE(R.string.status_scope_action), RESTART(R.string.restart_launcher) }
private class Status(val tone: Tone, val title: Int, val body: String?, val action: StatusAction?)

/** Module status and the menu; [selected] is the page shown in the other pane (two panes), else null. */
@Composable
fun MainScreen(nav: Nav, selected: Dest?) {
    val ctx = LocalContext.current
    val tick = Store.tick.intValue
    val xTick = Xposed.tick.intValue
    val resumed = LocalResumeCount.current
    val status by produceState<Status?>(null, tick, xTick, resumed, localeKey()) {
        value = withContext(Dispatchers.IO) { status(ctx) }
    }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val c = Store.config
    val restartingText = stringResource(R.string.restarting)
    val restartFailedText = stringResource(R.string.restart_failed)

    fun act(a: StatusAction) {
        when (a) {
            StatusAction.REARM -> scope.launch {
                Store.rearmGuard()
                // The launcher re-arms and installs the hooks live; ask again once it has.
                kotlinx.coroutines.delay(1500)
                Xposed.changed()
            }
            StatusAction.SCOPE -> Xposed.requestScope { Xposed.changed() }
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

    val stageNames = c.chain.filter { it.enabled }.map { Labels.stage(ctx, it.stage) }
    val iconsHeader = stringResource(R.string.section_icons)
    val moreHeader = stringResource(R.string.section_more)
    val rulesSummary = if (c.rules.isEmpty()) null else pluralStringResource(R.plurals.custom_count, c.rules.size, c.rules.size)
    val libSummary = if (c.libraries.isEmpty()) null else pluralStringResource(R.plurals.library_count, c.libraries.size, c.libraries.size)
    fun sel(d: Dest): Boolean? = selected?.let { it == d }

    Page(title = stringResource(R.string.app_name), onBack = null, large = true, snackbar = snackbar) {
        // Until the first answer: a checking row in the list colours (as NavTint), so the menu doesn't jump.
        group(null, 1) { _, shapes -> StatusItem(status ?: Status(Tone.CHECKING, R.string.status_checking, null, null), shapes) { act(it) } }
        group(iconsHeader, 3) { i, shapes ->
            when (i) {
                0 -> NavItem(R.drawable.ic_apps, stringResource(R.string.apps), rulesSummary, shapes, sel(Dest.Apps)) { nav.open(Dest.Apps) }
                1 -> NavItem(R.drawable.ic_reorder, stringResource(R.string.chain), stageNames.joinToString(" › "), shapes, sel(Dest.Chain)) { nav.open(Dest.Chain) }
                else -> NavItem(R.drawable.ic_collections, stringResource(R.string.libraries), libSummary, shapes, sel(Dest.Libraries)) { nav.open(Dest.Libraries) }
            }
        }
        group(moreHeader, 2) { i, shapes ->
            if (i == 0) {
                NavItem(R.drawable.ic_tune, stringResource(R.string.settings), Labels.colorMode(ctx, UiPrefs.colorMode), shapes, sel(Dest.Settings)) { nav.open(Dest.Settings) }
            } else {
                NavItem(R.drawable.ic_info, stringResource(R.string.about), BuildConfig.VERSION_NAME, shapes, sel(Dest.About)) { nav.open(Dest.About) }
            }
        }
    }
}

@Composable
private fun StatusItem(s: Status, shapes: ListItemShapes, onAction: (StatusAction) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val (bg, fg) = when (s.tone) {
        Tone.CHECKING -> scheme.surfaceContainer to scheme.onSurface
        Tone.GOOD -> scheme.primaryContainer to scheme.onPrimaryContainer
        Tone.WARN -> scheme.tertiaryContainer to scheme.onTertiaryContainer
        Tone.BAD -> scheme.errorContainer to scheme.onErrorContainer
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
        leadingContent = {
            IconRes(when (s.tone) {
                Tone.CHECKING -> R.drawable.ic_pending
                Tone.GOOD -> R.drawable.ic_check_circle
                else -> R.drawable.ic_error
            })
        },
        supportingContent = s.body?.let { { Text(it) } },
        trailingContent = s.action?.let { a -> { FilledTonalButton(shapes = ButtonDefaults.shapes(), onClick = { onAction(a) }) { Text(stringResource(a.label)) } } },
    ) { Text(stringResource(s.title)) }
}

/**
 * The card says what is wrong and what to do (the button does it); the framework and launcher details only show
 * once everything works.
 */
private fun status(ctx: Context): Status {
    val s = Xposed.status() ?: return Status(Tone.BAD, R.string.status_inactive, ctx.getString(R.string.status_inactive_body), null)
    // Live answer from the module inside the launcher (null if it isn't loaded there, or predates the bridge).
    val live = LauncherBridge.query(ctx, ctx.resources.getDimensionPixelSize(R.dimen.list_icon))
    val target = s.target
    return when {
        !s.scoped -> Status(Tone.WARN, R.string.status_no_scope, ctx.getString(R.string.status_no_scope_body), StatusAction.SCOPE)
        live?.guardDisabled == true -> Status(Tone.BAD, R.string.status_guard, ctx.getString(R.string.status_guard_body), StatusAction.REARM)
        live?.error != null -> Status(Tone.BAD, R.string.status_incompatible,
            ctx.getString(R.string.status_incompatible_body, live.launcherVersion ?: "?", live.error), null)
        target?.state == HookedTarget.State.FAILED ->
            Status(Tone.BAD, R.string.status_failed, ctx.getString(R.string.status_failed_body), StatusAction.RESTART)
        target?.state == HookedTarget.State.STALE || (live != null && live.version < BuildConfig.VERSION_CODE) ->
            Status(Tone.WARN, R.string.status_restart, ctx.getString(R.string.status_stale_body), StatusAction.RESTART)
        live == null -> Status(Tone.WARN, R.string.status_restart, ctx.getString(R.string.status_waiting_body), StatusAction.RESTART)
        else -> Status(Tone.GOOD, R.string.status_active,
            ctx.getString(R.string.status_framework, s.framework) + " · API ${s.api}" +
                (live.launcherVersion?.let { " · " + ctx.getString(R.string.launcher_version, it) } ?: ""), null)
    }
}
