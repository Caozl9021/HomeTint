// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package moe.shiomi.hometint.app.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Matrix
import android.os.Build
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import androidx.core.net.toUri
import androidx.core.text.BidiFormatter
import androidx.core.text.TextDirectionHeuristicsCompat
import androidx.graphics.shapes.Morph
import androidx.graphics.shapes.toPath
import kotlin.math.roundToInt
import moe.shiomi.hometint.R
import moe.shiomi.hometint.app.Contributors

/** The author as About shows them: name, GitHub account and profile (the avatar: AuthorAvatar, loaded from there). */
const val AUTHOR_NAME = "汐見未央"
const val AUTHOR_ACCOUNT = "ShiomiMio"
const val AUTHOR_URL = "https://github.com/$AUTHOR_ACCOUNT"

/**
 * The top of About: the app's icon, name and version with its copyright (GPL "appropriate legal notices"), centred.
 * The same as NavTint's.
 */
@Composable
fun AboutHeader(version: String) {
    val ctx = LocalContext.current
    val colors = MaterialTheme.colorScheme
    val px = with(LocalDensity.current) { HEADER_ICON.roundToPx() }
    val icon = remember(px) { runCatching { ctx.packageManager.getApplicationIcon(ctx.packageName).toBitmap(px, px).asImageBitmap() }.getOrNull() }
    Column(Modifier.fillMaxWidth().padding(vertical = Spacing.Space300), horizontalAlignment = Alignment.CenterHorizontally) {
        icon?.let { Image(it, contentDescription = null, modifier = Modifier.size(HEADER_ICON)) }
        Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineMedium, color = colors.onSurface,
            modifier = Modifier.padding(top = Spacing.Space200))
        Text(version, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant, textAlign = TextAlign.Center)
    }
}

private val HEADER_ICON = 96.dp

/**
 * The author on a card of the list items' colour: "Author" over their name (emphasized type: m3's styles for
 * highlighted moments) and GitHub account, their avatar beside them (pressed, it morphs and opens the GitHub page), then
 * a GitHub button and, when there are ways to support them, a button that opens those ([onSupport]). [avatar]: their
 * GitHub picture once loaded, else their initial. The same as NavTint's.
 */
@Composable
fun AuthorCard(avatar: ImageBitmap?, onSupport: (() -> Unit)?) {
    val ctx = LocalContext.current
    val colors = MaterialTheme.colorScheme
    val openProfile = { runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, AUTHOR_URL.toUri())) }; Unit }
    Column(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.extraLarge).background(colors.surfaceBright).padding(Spacing.Space300)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            LayeredAvatar(avatar, AVATAR, colors.tertiaryContainer, openProfile)
            Column(Modifier.padding(start = Spacing.Space200)) {
                Text(stringResource(R.string.library_author), style = MaterialTheme.typography.labelLarge, color = colors.primary)
                Text(AUTHOR_NAME, style = MaterialTheme.typography.headlineSmallEmphasized, color = colors.onSurface)
                // (Kept left-to-right: in RTL languages the @ would otherwise move to the end.)
                Text(ltr("@$AUTHOR_ACCOUNT"), style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            }
        }
        // (Side by side while they fit, else the second one goes under the first.)
        FlowRow(
            Modifier.padding(top = Spacing.Space200),
            horizontalArrangement = Arrangement.spacedBy(Spacing.Space100),
            verticalArrangement = Arrangement.spacedBy(Spacing.Space100),
        ) {
            FilledTonalButton(shapes = ButtonDefaults.shapes(), onClick = openProfile, contentPadding = ButtonDefaults.contentPaddingFor(ButtonDefaults.MinHeight)) {
                Icon(painterResource(R.drawable.ic_code), contentDescription = null, modifier = Modifier.size(ButtonDefaults.iconSizeFor(ButtonDefaults.MinHeight)))
                Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                Text("GitHub", maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (onSupport != null) {
                Button(shapes = ButtonDefaults.shapes(), onClick = onSupport, contentPadding = ButtonDefaults.contentPaddingFor(ButtonDefaults.MinHeight)) {
                    Icon(painterResource(R.drawable.ic_volunteer_activism), contentDescription = null, modifier = Modifier.size(ButtonDefaults.iconSizeFor(ButtonDefaults.MinHeight)))
                    Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                    val support = stringResource(R.string.about_support)
                    Text(support, maxLines = 1, overflow = TextOverflow.Ellipsis, onTextLayout = TextCuts.watch(support, "button"))
                }
            }
        }
    }
}

private val AVATAR = 72.dp

/**
 * The repository's other contributors (Contributors: GitHub's list without the author and bots), avatars only, on a
 * container like the author card's above it. Each is a circle of the list avatar size (m3 Lists: "an expressive,
 * circular avatar to represent a person") in a standard icon button, which gives it the 48 dp target, the pressed shape
 * morph and the focus ring; its tooltip and its description say the login, a tap opens the GitHub profile. Their initial
 * stands in for an avatar not loaded (Monogram).
 *
 * Laid out as a grid (ContributorGrid): the circles 16 dp from every edge of the container (m3 Cards specs: 16 dp
 * left/right padding; the same above and below), the targets at least 8 dp apart (m3 Accessibility › Target spacing),
 * as many columns as fit that way, the space left shared out between them so the first and last columns sit on the
 * padding. Every row uses the same columns; the last one fills them from the start.
 */
@Composable
fun ContributorsCard(people: List<Pair<Contributors.Person, ImageBitmap?>>) {
    val ctx = LocalContext.current
    val target = LocalMinimumInteractiveComponentSize.current
    // (The circles sit on the padding; the part of each target around its circle reaches into it.)
    val inset = CARD_PADDING - (target - LIST_AVATAR) / 2
    ContributorGrid(
        target = target,
        modifier = Modifier.fillMaxWidth().clip(MaterialTheme.shapes.extraLarge).background(MaterialTheme.colorScheme.surfaceBright).padding(inset),
    ) {
        people.forEach { (p, picture) ->
            key(p.id) {
                ContributorAvatar(p, picture) { runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, p.profile.toUri())) } }
            }
        }
    }
}

/** m3 Cards specs: left/right padding 16 dp. */
private val CARD_PADDING = Spacing.Space200

/** m3 Accessibility › Target spacing: "targets separated by 8dp of space or more". */
private val TARGET_GAP = Spacing.Space100

/**
 * [content]'s items, each centred in a [target]-sized cell, in rows of as many cells as fit with [TARGET_GAP] or more
 * between them; the width left over goes evenly between the columns, so the first cell starts and the last one ends on
 * the edges. Rows are [TARGET_GAP] apart. Mirrored in right-to-left layouts.
 */
@Composable
private fun ContributorGrid(target: Dp, modifier: Modifier, content: @Composable () -> Unit) {
    Layout(content, modifier) { measurables, constraints ->
        val cell = target.roundToPx()
        val gap = TARGET_GAP.roundToPx()
        val width = constraints.maxWidth
        val columns = gridColumns(width, cell, gap)
        val placeables = measurables.map { it.measure(Constraints(maxWidth = cell, maxHeight = cell)) }
        val rows = (placeables.size + columns - 1) / columns
        layout(width, if (rows == 0) 0 else rows * cell + (rows - 1) * gap) {
            placeables.forEachIndexed { i, p ->
                val x = gridCellStart(i % columns, columns, width, cell) + (cell - p.width) / 2
                val y = (i / columns) * (cell + gap) + (cell - p.height) / 2
                p.placeRelative(x, y)
            }
        }
    }
}

/** How many [cell]-wide cells fit in [width] with at least [gap] between each two (one at least). */
internal fun gridColumns(width: Int, cell: Int, gap: Int): Int = ((width + gap) / (cell + gap)).coerceAtLeast(1)

/** Where the cell of [column] (of [columns]) starts: the first on 0, the last ending on [width], the rest evenly between. */
internal fun gridCellStart(column: Int, columns: Int, width: Int, cell: Int): Int =
    if (columns <= 1) 0 else (column * (width - cell).toFloat() / (columns - 1)).roundToInt()

@Composable
private fun ContributorAvatar(p: Contributors.Person, picture: ImageBitmap?, onClick: () -> Unit) {
    // (Kept left-to-right in RTL languages, as the author's account.)
    val login = ltr(p.login)
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
        tooltip = { PlainTooltip { Text(login) } },
        state = rememberTooltipState(),
    ) {
        IconButton(onClick = onClick, shapes = IconButtonDefaults.shapes(), modifier = Modifier.semantics { contentDescription = p.login }) {
            if (picture != null) Image(picture, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.size(LIST_AVATAR))
            else Monogram(p.login, LIST_AVATAR)
        }
    }
}

/** [text] kept left-to-right in a right-to-left layout (a version, an account name); as it is elsewhere. */
@Composable
fun ltr(text: String): String =
    if (LocalLayoutDirection.current == LayoutDirection.Rtl) BidiFormatter.getInstance(true).unicodeWrap(text, TextDirectionHeuristicsCompat.LTR) else text

/**
 * The author's avatar in two layers (m3 Shape: abstract shapes for "personalized avatar masking"; "apply motion and
 * shape differently on each layer"): the picture ([image], else the initial on the primary container) cut to the
 * nine-sided cookie, a larger twelve-sided cookie in [back]
 * behind it turning slowly (as the empty states' shape; still with animations off). Pressed, the cookie morphs to a
 * circle and back (m3 Shape: shape morph responds to interaction) with the expressive fast spatial spring; a tap runs
 * [onClick] (decorative for screen readers: the card's GitHub button does the same).
 */
@Composable
private fun LayeredAvatar(image: ImageBitmap?, size: Dp, back: Color, onClick: () -> Unit) {
    val turn by rememberInfiniteTransition(label = "avatar").animateFloat(
        0f, 360f, infiniteRepeatable(tween(TURN_MS, easing = LinearEasing)), label = "avatarTurn",
    )
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val progress by animateFloatAsState(if (pressed) 1f else 0f, MaterialTheme.motionScheme.fastSpatialSpec(), label = "avatarMorph")
    val morph = remember { Morph(MaterialShapes.Cookie9Sided, MaterialShapes.Circle) }
    Box(Modifier.size(size * 1.3f), contentAlignment = Alignment.Center) {
        Box(Modifier.matchParentSize().graphicsLayer { rotationZ = turn }.background(back, MaterialShapes.Cookie12Sided.toShape()))
        val front = Modifier.size(size).clip(MorphShape(morph, progress))
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .clearAndSetSemantics {}
        if (image != null) {
            Image(image, contentDescription = null, modifier = front, contentScale = ContentScale.Crop)
        } else {
            val colors = MaterialTheme.colorScheme
            Box(front.background(colors.primaryContainer), contentAlignment = Alignment.Center) {
                Text(AUTHOR_NAME.take(1), style = MaterialTheme.typography.headlineLarge, color = colors.onPrimaryContainer)
            }
        }
    }
}

/** One turn of the shape behind the avatar (as the empty states' one). */
private const val TURN_MS = 20_000

/** [morph] at [progress] as a shape: Material shapes are in the unit square, scaled here to the size drawn. */
private class MorphShape(private val morph: Morph, private val progress: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val path = morph.toPath(progress, android.graphics.Path())
        path.transform(Matrix().apply { setScale(size.width, size.height) })
        return Outline.Generic(path.asComposePath())
    }
}

/** A way to support the author (none until the author gives them). */
sealed interface Support {
    /** What the row says: the service, the payment app, or the chain (their own names, not translated). */
    val label: String

    /** A sponsor page, opened in the browser. */
    class Page(override val label: String, val url: String) : Support

    /** A payment code (a drawable), shown large in a dialog to scan from another phone. */
    class Code(override val label: String, val image: Int) : Support

    /** A wallet address, copied with a tap. */
    class Address(override val label: String, val address: String) : Support
}

/** The ways to support the author; the author card's "Support development" button shows only while there are any. */
val SUPPORT: List<Support> = emptyList()

/** The ways to support the author in a bottom sheet (m3 Bottom sheets: supplementary content), as a list group. */
@Composable
fun SupportSheet(onDismiss: () -> Unit, copied: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(horizontal = Spacing.Space200).padding(bottom = Spacing.Space300).navigationBarsPadding()) {
            Text(
                stringResource(R.string.about_support),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(start = Spacing.Space200, bottom = Spacing.Space200),
            )
            SUPPORT.forEachIndexed { i, s ->
                Box(Modifier.padding(bottom = if (i < SUPPORT.size - 1) ListItemDefaults.SegmentedGap else 0.dp)) {
                    SupportItem(s, ListItemDefaults.segmentedShapes(index = i, count = SUPPORT.size), copied)
                }
            }
        }
    }
}

/**
 * One way to support the author: a page opens, a code opens large in a dialog, an address is copied (Android 13 and
 * later confirm a copy themselves, so [copied] only runs before that: not twice).
 */
@Composable
fun SupportItem(s: Support, shapes: ListItemShapes, copied: () -> Unit) {
    val ctx = LocalContext.current
    var showing by rememberSaveable { mutableStateOf(false) }
    when (s) {
        is Support.Page -> NavItem(R.drawable.ic_volunteer_activism, s.label, s.url.toUri().host, shapes) {
            runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, s.url.toUri())) }
        }
        is Support.Code -> NavItem(R.drawable.ic_qr_code, s.label, null, shapes) { showing = true }
        is Support.Address -> SegmentedListItem(
            onClick = {
                ctx.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText(s.label, s.address))
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) copied()
            },
            verticalAlignment = listItemAlignment(),
            shapes = shapes,
            colors = segmentedColors(),
            leadingContent = { IconRes(R.drawable.ic_content_copy) },
            // (An address is one long word: its middle gives way, both ends stay readable to compare.)
            supportingContent = { Text(s.address, maxLines = 1, overflow = TextOverflow.MiddleEllipsis) },
        ) { Text(s.label) }
    }
    if (showing && s is Support.Code) {
        AlertDialog(
            onDismissRequest = { showing = false },
            title = { Text(s.label) },
            text = { Image(painterResource(s.image), contentDescription = s.label, modifier = Modifier.fillMaxWidth().aspectRatio(1f)) },
            confirmButton = {
                TextButton(shapes = ButtonDefaults.shapes(), onClick = { showing = false }) { Text(stringResource(R.string.close)) }
            },
        )
    }
}
