@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package io.github.shiomimio.hometint.app.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.material3.VerticalDragHandle
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowInfoTracker
import kotlinx.coroutines.flow.map

/** Pages the settings app can show, as activities (one pane) or in the detail pane (two panes). */
sealed interface Dest {
    val key: String

    data object Apps : Dest { override val key = "apps" }
    data object Chain : Dest { override val key = "chain" }
    data object Libraries : Dest { override val key = "libraries" }
    data object Settings : Dest { override val key = "settings" }
    data object About : Dest { override val key = "about" }
    data class AppDetail(val component: String) : Dest { override val key = "app:$component" }

    fun intent(ctx: Context): Intent = when (this) {
        Apps -> Intent(ctx, AppsActivity::class.java)
        Chain -> Intent(ctx, ChainActivity::class.java)
        Libraries -> Intent(ctx, LibraryActivity::class.java)
        Settings -> Intent(ctx, SettingsActivity::class.java)
        About -> Intent(ctx, AboutActivity::class.java)
        is AppDetail -> Intent(ctx, AppDetailActivity::class.java).putExtra(AppsActivity.EXTRA_COMPONENT, component)
    }

    companion object {
        fun of(key: String): Dest? = when {
            key.startsWith("app:") -> AppDetail(key.removePrefix("app:"))
            else -> listOf(Apps, Chain, Libraries, Settings, About).firstOrNull { it.key == key }
        }
    }
}

/** How a page navigates: [back] is null when the page has nothing to go back to in its pane. */
interface Nav {
    val back: (() -> Unit)?
    fun open(d: Dest)
}

/** A page that is its own activity. */
class ActivityNav(private val activity: Activity) : Nav {
    override val back: () -> Unit = { activity.finish() }
    override fun open(d: Dest) = activity.startActivity(d.intent(activity))
}

@Composable
fun DestScreen(d: Dest, nav: Nav) = when (d) {
    Dest.Apps -> AppsScreen(nav)
    Dest.Chain -> ChainScreen(nav)
    Dest.Libraries -> LibraryScreen(nav)
    Dest.Settings -> SettingsScreen(nav)
    Dest.About -> AboutScreen(nav)
    is Dest.AppDetail -> AppDetailScreen(d.component, nav)
}

/** Where a page sits: alone, or as the first or second of two panes. */
enum class PanePosition { SINGLE, FIRST, SECOND }

val LocalPanePosition = staticCompositionLocalOf { PanePosition.SINGLE }

/**
 * Two panes from the medium breakpoint (600 dp) up: m3 allows two panes on medium for low-density content with clear
 * actions, such as a settings list, and recommends them from expanded. Phones in landscape are medium.
 */
@Composable
fun isTwoPane(): Boolean = LocalConfiguration.current.screenWidthDp >= 600

/** Horizontal content margins of a page: the window margin, except on the side facing the other pane. */
@Composable
fun contentMargins(): Pair<Dp, Dp> {
    val m = windowMargin()
    return when (LocalPanePosition.current) {
        PanePosition.SINGLE -> m to m
        PanePosition.FIRST -> m to 0.dp
        PanePosition.SECOND -> 0.dp to m
    }
}

/** Window insets for a page's bars and content: a pane only takes the insets on its own outer side. */
@Composable
fun paneInsets(base: WindowInsets): WindowInsets = when (LocalPanePosition.current) {
    PanePosition.SINGLE -> base
    PanePosition.FIRST -> base.only(WindowInsetsSides.Vertical + WindowInsetsSides.Start)
    PanePosition.SECOND -> base.only(WindowInsetsSides.Vertical + WindowInsetsSides.End)
}

/**
 * Fixed + flexible panes (m3 breakpoints): the fixed pane is 360 dp (the expanded value, also used on medium) and
 * 412 dp from large (1200 dp) up, with a 24 dp spacer. A separating vertical hinge (book posture, or a physical gap)
 * moves the split onto it.
 */
@Composable
fun TwoPane(first: @Composable () -> Unit, second: @Composable () -> Unit) {
    val ctx = LocalContext.current
    val density = LocalDensity.current
    val width = LocalConfiguration.current.screenWidthDp
    val hinge by remember(ctx) {
        val activity = ctx as Activity
        WindowInfoTracker.getOrCreate(activity).windowLayoutInfo(activity).map { info ->
            info.displayFeatures.filterIsInstance<FoldingFeature>().firstOrNull {
                it.orientation == FoldingFeature.Orientation.VERTICAL &&
                    (it.isSeparating || it.occlusionType == FoldingFeature.OcclusionType.FULL)
            }
        }
    }.collectAsState(null)
    val spacer = 24.dp
    val margin = windowMargin()
    // Dragged width of the first pane (dp); -1 = the spec's fixed width.
    var dragged by rememberSaveable { mutableFloatStateOf(-1f) }
    val h = hinge
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val (firstWidth, gap) = if (h != null) {
        with(density) {
            val left = if (rtl) width.dp - h.bounds.right.toDp() else h.bounds.left.toDp()
            val gapWidth = maxOf(h.bounds.width().toDp(), spacer)
            (left - (gapWidth - h.bounds.width().toDp()) / 2) to gapWidth
        }
    } else {
        (if (width >= 1200) 412.dp else 360.dp) to spacer
    }
    // Resizable without a hinge: neither pane gets narrower than the 360 dp fixed-pane width.
    val minFirst = 360.dp
    val maxFirst = width.dp - margin * 2 - gap - 360.dp
    val resizable = h == null && maxFirst > minFirst
    val shownFirst = if (resizable && dragged > 0) dragged.dp.coerceIn(minFirst, maxFirst) else firstWidth
    Row(Modifier.fillMaxSize().background(pageColor())) {
        CompositionLocalProvider(LocalPanePosition provides PanePosition.FIRST) {
            Box(Modifier.width(shownFirst).fillMaxHeight()) { first() }
        }
        if (resizable) {
            // m3 layout: a drag handle in the spacer changes how the window is split between the panes.
            val interaction = remember { MutableInteractionSource() }
            val drag = rememberDraggableState { delta ->
                val now = if (dragged > 0) dragged else shownFirst.value
                dragged = (now + delta / density.density).coerceIn(minFirst.value, maxFirst.value)
            }
            Box(
                Modifier.width(gap).fillMaxHeight()
                    .draggable(drag, Orientation.Horizontal, interactionSource = interaction),
                contentAlignment = Alignment.Center,
            ) { VerticalDragHandle(interactionSource = interaction) }
        } else {
            Spacer(Modifier.width(gap))
        }
        CompositionLocalProvider(LocalPanePosition provides PanePosition.SECOND) {
            Box(Modifier.weight(1f).fillMaxHeight()) { second() }
        }
    }
}
