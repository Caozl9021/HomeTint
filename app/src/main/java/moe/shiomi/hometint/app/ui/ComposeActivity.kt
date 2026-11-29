// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

// The activities' common base: theme, panes, keyboard shortcuts (Ctrl+F, Ctrl+Z) and snackbar hosts.
package moe.shiomi.hometint.app.ui

import android.graphics.Color as AColor
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.SearchBarState
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import moe.shiomi.hometint.R
import moe.shiomi.hometint.app.data.Previews
import kotlinx.coroutines.flow.MutableSharedFlow

/**
 * Ctrl+F, caught by every activity: the search page on screen opens its search (keyboard and mouse use, adaptive app
 * quality). Only consumed while a search page listens.
 */
object SearchShortcut {
    val requests = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
}

/** Opens [state] on Ctrl+F. */
@Composable
fun SearchShortcutEffect(state: SearchBarState) {
    LaunchedEffect(state) { SearchShortcut.requests.collect { state.animateToExpanded() } }
}

/** Every screen: edge-to-edge, Material 3 Expressive theme. */
abstract class ComposeActivity : ComponentActivity() {
    /** Bumped on every resume, so screens can re-read state that changed elsewhere. */
    val resumes = androidx.compose.runtime.mutableIntStateOf(0)

    /** The page a list opens here (its row shows as selected beside it, see [Embedding]); null for stacked pages. */
    protected open val dest: Dest? get() = null
    private var openKey: String? = null

    override fun onResume() {
        super.onResume()
        resumes.intValue++
    }

    /**
     * The window's entrance animation is over (Activity.onEnterAnimationComplete: an activity can't draw while its window
     * animates in), so an animation started now is seen. A page recreated (rotation) is on screen already.
     */
    val entered = androidx.compose.runtime.mutableStateOf(false)

    override fun onEnterAnimationComplete() {
        super.onEnterAnimationComplete()
        entered.value = true
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        // With window animations off (developer options, accessibility's Remove animations) onEnterAnimationComplete
        // never comes; the window is on screen once it has focus.
        if (hasFocus && !entered.value && android.provider.Settings.Global.getFloat(
                contentResolver, android.provider.Settings.Global.TRANSITION_ANIMATION_SCALE, 1f) == 0f
        ) entered.value = true
    }

    /** Snackbar hosts of the pages on screen here, for Ctrl+Z. */
    private val snackbars = mutableListOf<SnackbarHostState>()

    override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean {
        if (event.action == android.view.KeyEvent.ACTION_DOWN && event.keyCode == android.view.KeyEvent.KEYCODE_F &&
            event.isCtrlPressed && SearchShortcut.requests.subscriptionCount.value > 0
        ) {
            SearchShortcut.requests.tryEmit(Unit)
            return true
        }
        // Ctrl+Z = the action of the snackbar showing (Undo), as adaptive app quality asks (Keyboard_Parity: "Ctrl-Z
        // for undo"); with no such snackbar the key goes on to the focused text field.
        if (event.action == android.view.KeyEvent.ACTION_DOWN && event.keyCode == android.view.KeyEvent.KEYCODE_Z &&
            event.isCtrlPressed && !event.isShiftPressed && !event.isAltPressed
        ) {
            // (Only an Undo: other actions, such as Share, aren't what Ctrl+Z means.)
            val undo = getString(R.string.undo)
            val data = snackbars.lastOrNull { it.currentSnackbarData?.visuals?.actionLabel == undo }?.currentSnackbarData
            if (data != null) {
                data.performAction()
                return true
            }
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState != null) entered.value = true
        // (A safety net, as NavTint has: a window that never gets onEnterAnimationComplete, such as an embedded pane,
        // still starts its entrance animations after a second instead of keeping them at their start.)
        else window.decorView.postDelayed({ entered.value = true }, ENTER_FALLBACK_MS)
        val page = dest
        moe.shiomi.hometint.app.data.Previews.sync(this)
        openKey = page?.key?.let { Embedding.openKey(taskId, it) }?.also { Embedding.open.add(it) }
        setContent {
            val dark = isDark()
            DisposableEffect(dark) {
                val style = SystemBarStyle.auto(AColor.TRANSPARENT, AColor.TRANSPARENT) { dark }
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
                onDispose {}
            }
            val paneState by rememberPane(this)
            HomeTintTheme(dark) {
                CompositionLocalProvider(
                    LocalResumeCount provides resumes.intValue,
                    LocalPane provides paneState.pane,
                    LocalPaneAtHinge provides paneState.atHinge,
                    LocalTaskId provides taskId,
                    LocalListOpened provides (page != null),
                    LocalSnackbars provides snackbars,
                    LocalEntered provides entered.value,
                ) { Content() }
            }
        }
    }

    override fun onDestroy() {
        openKey?.let { Embedding.open.remove(it) }
        super.onDestroy()
    }

    @Composable
    abstract fun Content()
}

/** The activity's snackbar hosts (see ComposeActivity.dispatchKeyEvent). */
val LocalSnackbars = staticCompositionLocalOf<MutableList<SnackbarHostState>> { mutableListOf() }

/** Registers [host] for Ctrl+Z while it is on screen. */
@Composable
fun UndoShortcutEffect(host: SnackbarHostState) {
    val hosts = LocalSnackbars.current
    DisposableEffect(host, hosts) {
        hosts += host
        onDispose { hosts -= host }
    }
}

/** How long a window may go without onEnterAnimationComplete before it counts as on screen (the same in NavTint). */
private const val ENTER_FALLBACK_MS = 1000L

/** The activity's window has finished animating in (see ComposeActivity.entered); true outside a ComposeActivity. */
val LocalEntered = compositionLocalOf { true }

/** Number of times the activity has resumed: pages read it to refresh state that may have changed elsewhere. */
val LocalResumeCount = compositionLocalOf { 0 }
