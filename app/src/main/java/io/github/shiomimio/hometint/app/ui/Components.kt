// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package io.github.shiomimio.hometint.app.ui

import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.material3.ButtonDefaults
import android.graphics.Bitmap
import android.graphics.Color as AColor
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Image
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import android.app.Activity
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.nonInteractiveScrollbar
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.DragAndDropTarget
import androidx.compose.ui.draganddrop.mimeTypes
import androidx.compose.ui.draganddrop.toAndroidDragEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.AppBarWithSearchColors
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.flow.MutableSharedFlow
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.ui.semantics.onClick
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.height
import androidx.compose.material3.ButtonGroupMenuState
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.ToggleButtonSize
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.material3.SelectableDropdownMenuItem
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.SearchBarColors
import androidx.compose.material3.SearchBarDefaults
import androidx.compose.material3.SearchBarState
import androidx.compose.material3.SearchBarValue
import androidx.compose.material3.SegmentedListItem
import androidx.compose.ui.graphics.Color
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.ListItemColors
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MediumFlexibleTopAppBar
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.ExpandedDockedSearchBarWithGap
import androidx.compose.material3.ExpandedFullScreenContainedSearchBar
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Button
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import io.github.shiomimio.hometint.R
import io.github.shiomimio.hometint.app.NightMode
import io.github.shiomimio.hometint.app.Theming
import io.github.shiomimio.hometint.app.UiPrefs
import io.github.shiomimio.hometint.app.data.Previews
import io.github.shiomimio.hometint.core.Keys

/** Every screen: edge-to-edge, Material 3 Expressive theme. */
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
        val page = dest
        io.github.shiomimio.hometint.app.data.Previews.sync(this)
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

/** Number of times the activity has resumed: pages read it to refresh state that may have changed elsewhere. */
val LocalResumeCount = compositionLocalOf { 0 }

@Composable
fun isDark(): Boolean = when (UiPrefs.night) {
    NightMode.SYSTEM -> isSystemInDarkTheme()
    NightMode.LIGHT -> false
    NightMode.DARK -> true
}

@Composable
fun HomeTintTheme(dark: Boolean, content: @Composable () -> Unit) {
    val ctx = LocalContext.current
    val mode = UiPrefs.colorMode
    val style = UiPrefs.style
    val scheme = remember(dark, mode, style) { Theming.scheme(ctx, dark, mode, style) }
    MaterialExpressiveTheme(colorScheme = scheme, motionScheme = MotionScheme.expressive(), content = content)
}

/**
 * Material 3 spacing system tokens (m3.material.io/styles/spacing/tokens; space100 = 8 dp). Material says to use them
 * for custom layouts instead of hard-coded values; Compose Material 3 has no public API for them yet.
 */
object Spacing {
    val Space25 = 2.dp
    val Space50 = 4.dp
    val Space100 = 8.dp
    val Space150 = 12.dp
    val Space200 = 16.dp
    val Space250 = 20.dp
    val Space300 = 24.dp
    val Space600 = 48.dp
    val Space700 = 56.dp
}

/**
 * The app's language: a key for results built with strings outside composition, so they follow a per-app language
 * change (the activities handle it themselves, configChanges="locale|layoutDirection", instead of being recreated).
 */
@Composable
fun localeKey(): Any = LocalConfiguration.current.locales

/** Window margins (m3 breakpoints): 16 dp compact, 24 dp from medium (600 dp) up. */
@Composable
fun windowMargin(): Dp = if (LocalConfiguration.current.screenWidthDp >= 600) Spacing.Space300 else Spacing.Space200

/**
 * Page background: Surface container, with lighter list items (Surface bright) on it, and the app bar keeping this
 * colour on scroll (the app bar guideline's transparent configuration). The owner's choice over the stock filling bar
 * on a Surface page, which "looks like plain M3, not Expressive".
 */
@Composable
fun pageColor(): Color = MaterialTheme.colorScheme.surfaceContainer

/**
 * Back: in an app bar that doesn't fill on scroll, icon buttons get a container fill (app bar guidelines); tonal, round
 * (IconButtonDefaults.shapes()). Tooltip below the button, as for every element in an app bar (m3 Tooltips › Placement).
 */
@Composable
fun BackButton(onBack: () -> Unit) {
    val label = stringResource(R.string.navigate_up)
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Below),
        tooltip = { PlainTooltip { Text(label) } },
        state = rememberTooltipState(),
    ) {
        FilledTonalIconButton(onClick = onBack, shapes = IconButtonDefaults.shapes()) {
            Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = label)
        }
    }
}

/**
 * Expressive icon button (shape morph on press, IconButtonDefaults.shapes()) with the tooltip the official samples
 * pair with every icon button.
 */
@Composable
fun TooltipIconButton(icon: Int, label: String, onClick: () -> Unit) {
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
        tooltip = { PlainTooltip { Text(label) } },
        state = rememberTooltipState(),
    ) {
        IconButton(onClick = onClick, shapes = IconButtonDefaults.shapes()) {
            Icon(painterResource(icon), contentDescription = label)
        }
    }
}

/** Switch with the check / close handle icons the switch guidelines recommend to show on and off. */
@Composable
fun SettingSwitch(checked: Boolean, label: String? = null, onCheckedChange: ((Boolean) -> Unit)? = null) {
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        // A switch that is its own control (not the whole row) says what it switches.
        modifier = if (label != null) Modifier.semantics { contentDescription = label } else Modifier,
        thumbContent = {
            Icon(
                painterResource(if (checked) R.drawable.ic_check else R.drawable.ic_close),
                contentDescription = null,
                modifier = Modifier.size(SwitchDefaults.IconSize),
            )
        },
    )
}

/**
 * A screen with a flexible top app bar (large on the first screen, medium elsewhere) over a lazy column with the
 * window margins.
 */
@Composable
fun Page(
    title: String,
    onBack: (() -> Unit)?,
    large: Boolean = false,
    snackbar: SnackbarHostState? = null,
    listState: LazyListState = rememberLazyListState(),
    fab: @Composable () -> Unit = {},
    /** Space under the list for a floating button, so the last row can scroll clear of it. */
    fabSpace: Boolean = false,
    content: LazyListScope.() -> Unit,
) {
    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val page = pageColor()
    val barColors = TopAppBarDefaults.topAppBarColors(containerColor = page, scrolledContainerColor = page)
    val barInsets = TopAppBarDefaults.windowInsets
    snackbar?.let { UndoShortcutEffect(it) }
    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        containerColor = page,
        contentWindowInsets = ScaffoldDefaults.contentWindowInsets,
        topBar = {
            val titleText = @Composable { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            val back = showsBack()
            val nav = @Composable { if (onBack != null && back) BackButton(onBack) }
            if (large) {
                LargeFlexibleTopAppBar(title = titleText, navigationIcon = nav, windowInsets = barInsets, colors = barColors, scrollBehavior = scroll)
            } else {
                MediumFlexibleTopAppBar(title = titleText, navigationIcon = nav, windowInsets = barInsets, colors = barColors, scrollBehavior = scroll)
            }
        },
        floatingActionButton = fab,
        snackbarHost = { snackbar?.let { SnackbarHost(it) } },
    ) { padding ->
        // (A small FAB is 56 dp with a 16 dp margin.)
        val pad = listPadding(padding).let { p ->
            if (!fabSpace) p else {
                val dir = LocalLayoutDirection.current
                PaddingValues(p.calculateStartPadding(dir), p.calculateTopPadding(), p.calculateEndPadding(dir),
                    p.calculateBottomPadding() + Spacing.Space700 + Spacing.Space200)
            }
        }
        LazyColumn(state = listState, contentPadding = pad, modifier = Modifier.scrollbar(listState), content = content)
    }
}

/** The official non-interactive scrollbar: shown while scrolling (mouse wheel and trackpad included), then fades. */
@Composable
fun Modifier.scrollbar(state: ScrollableState): Modifier =
    state.scrollIndicatorState?.let { this.nonInteractiveScrollbar(it, Orientation.Vertical) } ?: this

/** Secondary click (mouse right button, trackpad two-finger tap) on this element. */
@Composable
fun Modifier.secondaryClick(onClick: () -> Unit): Modifier {
    val action by rememberUpdatedState(onClick)
    return pointerInput(Unit) {
        awaitPointerEventScope {
            while (true) {
                val e = awaitPointerEvent(PointerEventPass.Initial)
                if (e.type == PointerEventType.Press && e.buttons.isSecondaryPressed) {
                    e.changes.forEach { it.consume() }
                    action()
                }
            }
        }
    }
}

/**
 * Drag and drop: content (files) dragged from another app or window onto [content]; the first item whose MIME
 * type passes [accept] is handed to [onDrop], with read access granted for it.
 */
@Composable
fun DropTarget(accept: (String) -> Boolean, onDrop: (Uri) -> Unit, content: @Composable () -> Unit) {
    val activity = LocalContext.current as Activity
    val drop by rememberUpdatedState(onDrop)
    val target = remember(activity) {
        object : DragAndDropTarget {
            override fun onDrop(event: DragAndDropEvent): Boolean {
                val e = event.toAndroidDragEvent()
                val clip = e.clipData ?: return false
                val uri = (0 until clip.itemCount).firstNotNullOfOrNull { clip.getItemAt(it).uri } ?: return false
                activity.requestDragAndDropPermissions(e)
                drop(uri)
                return true
            }
        }
    }
    Box(Modifier.fillMaxSize().dragAndDropTarget(shouldStartDragAndDrop = { ev -> ev.mimeTypes().any(accept) }, target = target)) {
        content()
    }
}

/** Content padding of a page's list: the scaffold padding plus the window or pane margins. */
@Composable
fun listPadding(padding: PaddingValues): PaddingValues {
    val dir = LocalLayoutDirection.current
    val (start, end) = contentMargins()
    return PaddingValues(
        start = padding.calculateStartPadding(dir) + start,
        end = padding.calculateEndPadding(dir) + end,
        top = padding.calculateTopPadding(),
        bottom = padding.calculateBottomPadding() + windowMargin(),
    )
}

/**
 * The expanded search view: full screen on compact windows, docked under the bar (with a gap) from medium up, as
 * the search bar docs recommend.
 */
@Composable
fun ExpandedSearch(state: SearchBarState, inputField: @Composable () -> Unit, colors: SearchBarColors, content: @Composable () -> Unit) {
    if (LocalConfiguration.current.screenWidthDp >= 600) {
        ExpandedDockedSearchBarWithGap(state = state, inputField = inputField, colors = colors) { content() }
    } else {
        ExpandedFullScreenContainedSearchBar(state = state, inputField = inputField, colors = colors) { content() }
    }
}

/**
 * Status bar protection (edge-to-edge guidance) for pages whose app bar scrolls away entirely: the page colour behind
 * the status bar, so content doesn't scroll under the status icons. Place it after the page's Scaffold in a Box.
 */
@Composable
fun StatusBarProtection() {
    Box(Modifier.fillMaxWidth().windowInsetsTopHeight(WindowInsets.statusBars).background(pageColor()))
}

/**
 * Vertical alignment of a list item's leading and trailing content, per the m3 lists spec: centred, and top-aligned
 * once the item is as tall as a three-line item (88 dp, padding included). The component's default switches halfway
 * between two and three lines (80 dp), so a two-line item with larger text could already jump to the top.
 */
@Composable
fun listItemAlignment(): Alignment.Vertical {
    val density = LocalDensity.current
    val padding = ListItemDefaults.ContentPadding
    return remember(density, padding) {
        val threshold = with(density) { (THREE_LINE_ITEM - padding.calculateTopPadding() - padding.calculateBottomPadding()).roundToPx() }
        Alignment.Vertical { size, space -> if (space < threshold) (space - size) / 2 else 0 }
    }
}

/** m3 lists: three-line item height (ListTokens.ItemThreeLineContainerHeight), padding included. */
private val THREE_LINE_ITEM = 88.dp

/** Segmented item colours: Surface bright on the Surface container page (lighter than the page in light and dark). */
@Composable
fun segmentedColors(): ListItemColors = ListItemDefaults.segmentedColors(containerColor = MaterialTheme.colorScheme.surfaceBright)

/**
 * Search app bar colours on the Surface container page: the collapsed search bar uses Surface bright like the list
 * items, and the bar keeps the page colour on scroll like the other app bars.
 */
@Composable
fun searchBarColors(state: SearchBarState): Pair<AppBarWithSearchColors, SearchBarColors> {
    val page = pageColor()
    val contained = SearchBarDefaults.containedColors(state = state)
    val collapsed = SearchBarDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceBright)
    val bar = SearchBarDefaults.appBarWithSearchColors(
        searchBarColors = if (state.currentValue == SearchBarValue.Expanded) contained else collapsed,
        appBarContainerColor = page,
        scrolledAppBarContainerColor = page,
    )
    return bar to contained
}

/**
 * A list group: optional header, then [count] segmented items separated by the segmented gap. [item] receives the
 * item's index and its position-based shapes. Item keys are "[id]:key": groups without a header on the same page
 * need their own [id] (LazyColumn throws on a repeated key).
 */
fun LazyListScope.group(
    header: String?,
    count: Int,
    key: (Int) -> Any = { it },
    id: String = header ?: "",
    row: @Composable (index: Int, shapes: ListItemShapes) -> Unit,
) {
    if (count == 0) return
    if (header != null) item(contentType = "header") { GroupHeader(header) } else item(contentType = "gap") { Spacer(Modifier.size(GROUP_GAP)) }
    items(count, key = { "g:$id:${key(it)}" }) { i ->
        Box(Modifier.padding(bottom = if (i < count - 1) ListItemDefaults.SegmentedGap else 0.dp)) {
            row(i, ListItemDefaults.segmentedShapes(index = i, count = count))
        }
    }
}

/** Between list groups: space200 (the segmented gap separates items inside a group). */
private val GROUP_GAP = Spacing.Space200

@Composable
fun GroupHeader(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        // Aligned with the item text (list item leading padding, space200); space300 above, space100 below (as NavTint).
        modifier = Modifier.padding(start = Spacing.Space200, end = Spacing.Space200, top = Spacing.Space300, bottom = Spacing.Space100)
            .semantics { heading() },
    )
}

/** A list item that opens another page; [selected] marks the page shown in the other pane (two-pane layout). */
@Composable
fun NavItem(icon: Int?, title: String, summary: String?, shapes: ListItemShapes, selected: Boolean? = null, onClick: () -> Unit) {
    val leading: (@Composable () -> Unit)? = icon?.let { { IconRes(it) } }
    val supporting: (@Composable () -> Unit)? = summary?.takeIf { it.isNotEmpty() }?.let { { Text(it) } }
    if (selected != null) {
        SegmentedListItem(
            verticalAlignment = listItemAlignment(),
            selected = selected,
            onClick = onClick,
            shapes = shapes,
            colors = segmentedColors(),
            leadingContent = leading,
            supportingContent = supporting,
        ) { Text(title) }
    } else {
        SegmentedListItem(
            verticalAlignment = listItemAlignment(),
            onClick = onClick,
            shapes = shapes,
            colors = segmentedColors(),
            leadingContent = leading,
            supportingContent = supporting,
        ) { Text(title) }
    }
}

/**
 * Behind a row being swiped away: its action as a stock filled button at the end (m3 Lists › Swipe: "list items can
 * reveal buttons on swipe … The primary action must be the final end-aligned option. A full swipe triggers this
 * action"). Draw it only while swiping: pressed segmented items take a rounder shape and would show it at the corners.
 */
@Composable
fun SwipeAction(icon: Int, label: String, onClick: () -> Unit) {
    Box(Modifier.fillMaxSize().padding(horizontal = Spacing.Space200), contentAlignment = Alignment.CenterEnd) {
        Button(onClick = onClick, shapes = ButtonDefaults.shapes(), contentPadding = ButtonDefaults.ButtonWithIconContentPadding) {
            Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
            Spacer(Modifier.size(ButtonDefaults.IconSpacing))
            Text(label)
        }
    }
}

/**
 * An icon button inside the search field (Back, Clear): named on hover and long press like every icon-only button,
 * the tooltip below it as at the top of the window (m3 Tooltips › Placement).
 */
@Composable
fun SearchFieldButton(icon: Int, label: String, onClick: () -> Unit) {
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Below),
        tooltip = { PlainTooltip { Text(label) } },
        state = rememberTooltipState(),
    ) {
        IconButton(onClick = onClick, shapes = IconButtonDefaults.shapes()) { Icon(painterResource(icon), contentDescription = label) }
    }
}

/** The search field's leading element: the search symbol, Back while the search view is open (m3 Search view). */
@Composable
fun SearchLeading(state: SearchBarState) {
    if (state.currentValue == SearchBarValue.Expanded) {
        val scope = rememberCoroutineScope()
        SearchFieldButton(R.drawable.ic_arrow_back, stringResource(R.string.back)) { scope.launch { state.animateToCollapsed() } }
    } else {
        IconRes(R.drawable.ic_search)
    }
}

/** The search field's trailing Clear button, while there is text. */
@Composable
fun searchTrailing(text: TextFieldState): (@Composable () -> Unit)? =
    if (text.text.isEmpty()) null else ({ SearchFieldButton(R.drawable.ic_close, stringResource(R.string.clear)) { text.clearText() } })

/** A search that found nothing: the search-off symbol (48 dp, space600) and one line saying so, as NavTint does. */
@Composable
fun NoResults(text: String) {
    Column(
        Modifier.fillMaxWidth().padding(top = Spacing.Space700, start = Spacing.Space200, end = Spacing.Space200),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            painterResource(R.drawable.ic_search_off), contentDescription = null,
            modifier = Modifier.size(Spacing.Space600), tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = Spacing.Space200).semantics { liveRegion = LiveRegionMode.Polite },
        )
    }
}

/** Filter chip content per m3 Chips: a selected filter chip gets a leading check mark. */
@Composable
fun FilterCheck(selected: Boolean): (@Composable () -> Unit)? = if (selected) {
    { Icon(painterResource(R.drawable.ic_check), contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize)) }
} else null

@Composable
fun IconRes(id: Int, modifier: Modifier = Modifier) = Icon(painterResource(id), contentDescription = null, modifier = modifier)

/**
 * A row whose trailing switch mirrors a setting: the row is the single tap target, announced as a switch. (The
 * checked/selectable list item overloads are for selection lists; they'd highlight every enabled row.)
 */
fun Modifier.switchRow(on: Boolean): Modifier = semantics(mergeDescendants = true) {
    role = Role.Switch
    toggleableState = androidx.compose.ui.state.ToggleableState(on)
}

/**
 * Glyph size: the value as the item's headline with the slider under it (the value-above-slider layout of the
 * official slider sample, in a list item), a reset button once it differs from 100 %. [onChange] gets the new
 * scale when a drag or tap ends.
 */
@Composable
fun ScaleItem(scale: Float, label: String, shapes: ListItemShapes, onChange: (Float) -> Unit) {
    var value by remember(scale) { mutableFloatStateOf(scale * 100f) }
    SegmentedListItem(
        verticalAlignment = listItemAlignment(),
        shapes = shapes,
        colors = segmentedColors(),
        leadingContent = { IconRes(R.drawable.ic_zoom_in) },
        trailingContent = if (scale != 1f) ({ TooltipIconButton(R.drawable.ic_reset_settings, stringResource(R.string.reset)) { onChange(1f) } }) else null,
        supportingContent = {
            Slider(
                value = value,
                onValueChange = { value = Math.round(it).toFloat() },
                onValueChangeFinished = { onChange(value / 100f) },
                valueRange = Keys.MIN_SCALE * 100f..Keys.MAX_SCALE * 100f,
                modifier = Modifier.semantics {
                    contentDescription = label
                    stateDescription = Labels.percent(value / 100f)
                },
            )
        },
    ) {
        // The slider announces the value itself.
        Text(Labels.percent(value / 100f), modifier = Modifier.clearAndSetSemantics {})
    }
}

/**
 * A setting with one choice among a few: its title (and what it means, when that needs saying) in a list item, the
 * choices under it as a connected button group. The same row as NavTint's.
 */
@Composable
fun <T> ChoiceRow(
    title: String,
    shapes: ListItemShapes,
    options: List<Pair<T, String>>,
    selected: T,
    supporting: String? = null,
    onSelect: (T) -> Unit,
) {
    SegmentedListItem(
        verticalAlignment = listItemAlignment(),
        shapes = shapes,
        colors = segmentedColors(),
        supportingContent = {
            Column {
                if (supporting != null) Text(supporting)
                Spacer(Modifier.height(Spacing.Space100))
                ChoiceGroup(title, options, selected, onSelect)
            }
        },
    ) { Text(title) }
}

/**
 * One single choice as a connected button group (toggle buttons with the connected shapes, the replacement of
 * segmented buttons), widths following the labels. Standard toggle buttons (selected = primary), unselected in Surface
 * container on the Surface bright list item. Small buttons, extra-small when the labels don't fit
 * ("consider using smaller buttons" in compact windows); when even those don't fit, the trailing options collapse into
 * an overflow menu at the trailing end (m3 Button groups > Adaptive design: groups stay on one line, never wrap).
 * Each button reads "Title: Option". Ported from NavTint's ChoiceGroup so both apps behave the same.
 */
@Composable
private fun <T> ChoiceGroup(title: String, options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit) {
    val labelledFormat = stringResource(R.string.labelled_choice)
    fun labelled(t: String, l: String) = String.format(labelledFormat, t, l)
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val measurer = rememberTextMeasurer()
        val style = MaterialTheme.typography.labelLarge
        val density = LocalDensity.current
        val dir = LocalLayoutDirection.current
        val names = options.map { it.second }
        val labels = remember(names, style, density) { names.map { measurer.measure(it, style, maxLines = 1).size.width.toFloat() } }
        val gap = with(density) { ButtonGroupDefaults.ConnectedSpaceBetween.toPx() }
        fun padding(size: ToggleButtonSize): Float {
            val p: PaddingValues = ToggleButtonDefaults.contentPaddingFor(size)
            return with(density) { (p.calculateLeftPadding(dir) + p.calculateRightPadding(dir)).toPx() }
        }

        @Composable
        fun RowScope.Choice(i: Int, size: ToggleButtonSize, pad: Float, trailing: Boolean) {
            val (value, label) = options[i]
            ToggleButton(
                checked = value == selected,
                onCheckedChange = { onSelect(value) },
                modifier = Modifier.weight(labels[i] + pad).semantics {
                    role = Role.RadioButton
                    contentDescription = labelled(title, label)
                },
                buttonSize = size,
                shapes = when {
                    i == 0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                    trailing -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                    else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                },
            ) { Text(label, maxLines = 1, softWrap = false) }
        }

        val fits = listOf(ToggleButtonSize.Small, ToggleButtonSize.ExtraSmall).firstOrNull { s ->
            labels.sum() + options.size * padding(s) + gap * (options.size - 1) <= constraints.maxWidth
        }
        if (fits != null) {
            val pad = padding(fits)
            Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)) {
                options.indices.forEach { Choice(it, fits, pad, trailing = it == options.lastIndex) }
            }
        } else {
            val xs = ToggleButtonSize.ExtraSmall
            val pad = padding(xs)
            val moreSize = IconButtonDefaults.extraSmallContainerSize()
            val more = with(density) { moreSize.width.toPx() }
            var visible = options.size - 1
            while (visible > 1 && labels.take(visible).sum() + visible * pad + gap * visible + more > constraints.maxWidth) visible--
            val hidden = options.drop(visible)
            val hiddenPick = hidden.firstOrNull { it.first == selected }
            val menu = remember { ButtonGroupMenuState() }
            // The group shares one height: buttons grow with the font size, so the indicator follows them.
            Row(
                Modifier.fillMaxWidth().height(IntrinsicSize.Min).selectableGroup(),
                horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // The overflow indicator ends the group, so no visible button takes the trailing shape.
                (0 until visible).forEach { Choice(it, xs, pad, trailing = false) }
                Box(Modifier.fillMaxHeight()) {
                    // In the checked colours while the current choice is one of the collapsed ones, so it is never out
                    // of sight.
                    val shapes = ButtonGroupDefaults.connectedTrailingButtonShapes()
                    val tc = ToggleButtonDefaults.colors()
                    val moreLabel = stringResource(R.string.more_choices)
                    ButtonGroupDefaults.OverflowIndicator(
                        menuState = menu,
                        // Replaces the indicator's own "More options" so TalkBack reads one name, not two.
                        modifier = Modifier.width(moreSize.width).fillMaxHeight().clearAndSetSemantics {
                            role = Role.Button
                            contentDescription = labelled(title, moreLabel)
                            hiddenPick?.let { stateDescription = it.second }
                            onClick {
                                menu.show()
                                true
                            }
                        },
                        shape = if (hiddenPick != null) shapes.checkedShape else shapes.shape,
                        colors = IconButtonDefaults.iconButtonColors(
                            containerColor = if (hiddenPick != null) tc.checkedContainerColor else tc.containerColor,
                            contentColor = if (hiddenPick != null) tc.checkedContentColor else tc.contentColor,
                        ),
                    )
                    DropdownMenuPopup(expanded = menu.isShowing, onDismissRequest = { menu.dismiss() }) {
                        DropdownMenuGroup(shapes = MenuDefaults.groupShape(0, 1)) {
                            hidden.forEachIndexed { i, (value, label) ->
                                SelectableDropdownMenuItem(
                                    selected = value == selected,
                                    onClick = {
                                        menu.dismiss()
                                        onSelect(value)
                                    },
                                    text = { Text(label) },
                                    shapes = MenuDefaults.itemShape(i, hidden.size),
                                    selectedLeadingIcon = {
                                        Icon(painterResource(R.drawable.ic_check), contentDescription = null, modifier = Modifier.size(MenuDefaults.LeadingIconSize))
                                    },
                                    modifier = Modifier.semantics { role = Role.RadioButton },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * A preview bitmap rendered off the main thread and cached by [key]. Decorative by default: the row it sits in
 * names it.
 */
@Composable
fun PreviewImage(key: String, size: Dp, fallback: (() -> Bitmap?)? = null, description: String? = null, task: () -> Bitmap?) {
    val image by produceState<ImageBitmap?>(Previews.cached(key)?.asImageBitmap(), key) {
        // The fallback runs outside Previews.load's error handling: an exception here would end the app.
        value = withContext(Dispatchers.IO) { (Previews.load(key, task) ?: runCatching { fallback?.invoke() }.getOrNull())?.asImageBitmap() }
    }
    val img = image
    if (img != null) Image(img, contentDescription = description, modifier = Modifier.size(size)) else Spacer(Modifier.size(size))
}
