// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint, licensed under the GNU GPL v3 (see LICENSE).
@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package io.github.shiomimio.hometint.app.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import io.github.shiomimio.hometint.R
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.material3.VerticalDragHandle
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
    data class License(val id: String) : Dest { override val key = "license:$id" }

    fun intent(ctx: Context): Intent = when (this) {
        Apps -> Intent(ctx, AppsActivity::class.java)
        Chain -> Intent(ctx, ChainActivity::class.java)
        Libraries -> Intent(ctx, LibraryActivity::class.java)
        Settings -> Intent(ctx, SettingsActivity::class.java)
        About -> Intent(ctx, AboutActivity::class.java)
        is AppDetail -> Intent(ctx, AppDetailActivity::class.java).putExtra(AppsActivity.EXTRA_COMPONENT, component)
        is License -> Intent(ctx, LicenseActivity::class.java).putExtra(LicenseActivity.EXTRA_ID, id)
    }

    companion object {
        fun of(key: String): Dest? = when {
            key.startsWith("app:") -> AppDetail(key.removePrefix("app:"))
            key.startsWith("license:") -> License(key.removePrefix("license:"))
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
    is Dest.License -> LicenseScreen(LicenseText.of(d.id), nav)
}

/** Where a page sits: alone, or as the first or second of two panes. */
enum class PanePosition { SINGLE, FIRST, SECOND }

val LocalPanePosition = staticCompositionLocalOf { PanePosition.SINGLE }

/**
 * Two panes from the medium breakpoint (600 dp) up: m3 allows two panes on medium for low-density content with clear
 * actions, such as a settings list, and recommends them from expanded. Phones in landscape are medium.
 */
@Composable
fun isTwoPane(): Boolean {
    // m3 List-detail: medium (600-839) 1 pane recommended, expanded (840+) 2 panes; a landscape phone counts as expanded.
    val c = LocalConfiguration.current
    return c.screenWidthDp >= 840 || (c.screenWidthDp >= 600 && c.screenHeightDp < 480)
}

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
    val spacer = Spacing.Space300
    // The fixed pane can be collapsed with the drag handle (m3 layout: drag handles "fully collapse and expand
    // fixed panes to quickly switch between a single and two-pane layout"). While dragging: its live width.
    var collapsed by rememberSaveable { mutableStateOf(false) }
    var dragging by remember { mutableStateOf<Float?>(null) }
    val h = hinge
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val (fixedWidth, gap) = if (h != null) {
        with(density) {
            val left = if (rtl) width.dp - h.bounds.right.toDp() else h.bounds.left.toDp()
            val gapWidth = maxOf(h.bounds.width().toDp(), spacer)
            (left - (gapWidth - h.bounds.width().toDp()) / 2) to gapWidth
        }
    } else {
        (if (width >= 1200) 412.dp else 360.dp) to spacer
    }
    // A separating hinge decides the split; otherwise the handle collapses and expands the fixed pane.
    val handle = h == null
    val target = when {
        !handle -> fixedWidth
        dragging != null -> dragging!!.dp
        collapsed -> 0.dp
        else -> fixedWidth
    }
    val animated by animateDpAsState(target, MaterialTheme.motionScheme.defaultSpatialSpec(), label = "pane")
    val shownFirst = if (dragging != null) target else animated
    val collapseLabel = stringResource(R.string.pane_collapse)
    val expandLabel = stringResource(R.string.pane_expand)
    Row(
        Modifier.fillMaxSize().background(pageColor())
            // Collapsed, the handle sits at the window edge: keep it clear of a cutout or side system bar.
            .then(if (shownFirst == 0.dp) Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Start)) else Modifier),
    ) {
        if (shownFirst > 0.dp) {
            CompositionLocalProvider(LocalPanePosition provides PanePosition.FIRST) {
                Box(Modifier.width(shownFirst).fillMaxHeight()) { first() }
            }
        }
        if (handle) {
            val interaction = remember { MutableInteractionSource() }
            val drag = rememberDraggableState { delta ->
                val now = dragging ?: shownFirst.value
                dragging = (now + (if (rtl) -delta else delta) / density.density).coerceIn(0f, fixedWidth.value)
            }
            Box(
                Modifier.width(gap).fillMaxHeight()
                    .draggable(
                        drag, Orientation.Horizontal, interactionSource = interaction,
                        onDragStarted = { dragging = shownFirst.value },
                        onDragStopped = {
                            collapsed = (dragging ?: fixedWidth.value) < fixedWidth.value / 2
                            dragging = null
                        },
                    )
                    // Tap, keyboard and TalkBack: toggle.
                    .clickable(
                        interactionSource = interaction, indication = null, role = Role.Button,
                        onClickLabel = if (collapsed) expandLabel else collapseLabel,
                    ) { collapsed = !collapsed },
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
