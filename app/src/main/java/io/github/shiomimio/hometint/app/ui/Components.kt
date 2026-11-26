// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint, licensed under the GNU GPL v3 (see LICENSE).
@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package io.github.shiomimio.hometint.app.ui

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
import androidx.compose.material3.SelectableDropdownMenuItem
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.ButtonGroup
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
import androidx.compose.material3.ToggleButton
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
abstract class ComposeActivity : ComponentActivity() {
    /** Bumped on every resume, so screens can re-read state that changed elsewhere. */
    val resumes = androidx.compose.runtime.mutableIntStateOf(0)

    override fun onResume() {
        super.onResume()
        resumes.intValue++
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val dark = isDark()
            DisposableEffect(dark) {
                val style = SystemBarStyle.auto(AColor.TRANSPARENT, AColor.TRANSPARENT) { dark }
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
                onDispose {}
            }
            HomeTintTheme(dark) {
                CompositionLocalProvider(LocalResumeCount provides resumes.intValue) { Content() }
            }
        }
    }

    @Composable
    abstract fun Content()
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
    val generation = UiPrefs.seedGeneration
    val scheme = remember(dark, mode, style, generation) { Theming.scheme(ctx, dark, mode, style) }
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
 * Page background: the default Surface. List items are Surface container (the official SegmentedListItems sample) and
 * the app bar uses its stock colours, filling with a contrasting colour on scroll (m3 App bars › Scrolling).
 */
@Composable
fun pageColor(): Color = MaterialTheme.colorScheme.surface

/**
 * Back: the app bar's leading navigation button, a standard icon button (m3 App bars: filled or tonal is for the one
 * primary action; the bar fills on scroll, so no container is needed). Tooltip below the button, as for every element
 * in an app bar (m3 Tooltips › Placement).
 */
@Composable
fun BackButton(onBack: () -> Unit) {
    val label = stringResource(R.string.navigate_up)
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Below),
        tooltip = { PlainTooltip { Text(label) } },
        state = rememberTooltipState(),
    ) {
        IconButton(onClick = onBack, shapes = IconButtonDefaults.shapes()) {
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
    content: LazyListScope.() -> Unit,
) {
    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val page = pageColor()
    val barInsets = paneInsets(TopAppBarDefaults.windowInsets)
    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        containerColor = page,
        contentWindowInsets = paneInsets(ScaffoldDefaults.contentWindowInsets),
        topBar = {
            val titleText = @Composable { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            val nav = @Composable { if (onBack != null) BackButton(onBack) }
            if (large) {
                LargeFlexibleTopAppBar(title = titleText, navigationIcon = nav, windowInsets = barInsets, scrollBehavior = scroll)
            } else {
                MediumFlexibleTopAppBar(title = titleText, navigationIcon = nav, windowInsets = barInsets, scrollBehavior = scroll)
            }
        },
        floatingActionButton = fab,
        snackbarHost = { snackbar?.let { SnackbarHost(it) } },
    ) { padding ->
        LazyColumn(state = listState, contentPadding = listPadding(padding), modifier = Modifier.scrollbar(listState), content = content)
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

/** Segmented item colours: the component defaults (list token: segmented container = Surface). */
@Composable
fun segmentedColors(): ListItemColors = ListItemDefaults.segmentedColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)

/** Search app bar colours: the stock ones on the default Surface page (the bar fills on scroll like the others). */
@Composable
fun searchBarColors(state: SearchBarState): Pair<AppBarWithSearchColors, SearchBarColors> =
    SearchBarDefaults.appBarWithSearchColors() to SearchBarDefaults.containedColors(state = state)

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
fun SwipeAction(label: String, onClick: () -> Unit) {
    Box(Modifier.fillMaxSize().padding(horizontal = Spacing.Space200), contentAlignment = Alignment.CenterEnd) {
        Button(onClick = onClick, shapes = ButtonDefaults.shapes()) { Text(label) }
    }
}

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
 * Single choice as a connected button group (ToggleButtons with connected shapes, as in the official sample), held
 * in a list item: unselected toggle buttons use Surface container, the page colour, so they sit on a Surface item.
 */
@Composable
fun <T> ConnectedChoice(options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit) {
    SegmentedListItem(
        verticalAlignment = listItemAlignment(),
        shapes = ListItemDefaults.segmentedShapes(index = 0, count = 1),
        colors = segmentedColors(),
    ) {
        ConnectedButtons(options, selected, onSelect)
    }
}

/**
 * m3 button groups "move through layouts together in a single line" and don't wrap: options that don't fit (narrow
 * window, large font) go into the group's overflow menu (official ButtonGroup overflow), the chosen one checked.
 */
@Composable
private fun <T> ConnectedButtons(options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit) {
    ButtonGroup(
        overflowIndicator = { ButtonGroupDefaults.OverflowIndicator(it) },
        // No fillMaxWidth: with a minimum width, ButtonGroup's overflow measurement (Compose M3 1.5.0-rc01) asks for
        // maxWidth < minWidth and throws once options overflow.
        modifier = Modifier.selectableGroup(),
        // Connected groups change shape on selection, not width on press.
        expandedRatio = 0f,
        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
    ) {
        options.forEachIndexed { index, (value, label) ->
            customItem(
                buttonGroupContent = {
                    ToggleButton(
                        checked = value == selected,
                        onCheckedChange = { onSelect(value) },
                        shapes = when (index) {
                            0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                            options.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                            else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                        },
                        modifier = Modifier.semantics { role = Role.RadioButton },
                    ) { Text(label, maxLines = 1, softWrap = false) }
                },
                menuContent = { menu ->
                    SelectableDropdownMenuItem(
                        selected = value == selected,
                        onClick = {
                            onSelect(value)
                            menu.dismiss()
                        },
                        text = { Text(label) },
                        shapes = MenuDefaults.itemShapes(),
                        selectedLeadingIcon = {
                            Icon(painterResource(R.drawable.ic_check), contentDescription = null, modifier = Modifier.size(MenuDefaults.LeadingIconSize))
                        },
                    )
                },
            )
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
