// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package moe.shiomi.hometint.app.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.os.Build
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import moe.shiomi.hometint.R

/** The author as About shows them: name and GitHub profile (the avatar is res/drawable-nodpi/author_avatar.png). */
const val AUTHOR_NAME = "汐見未央"
const val AUTHOR_URL = "https://github.com/ShiomiMio"

/**
 * The author: their avatar (a list item's leading avatar, 40 dp round: m3 Lists, ListTokens.ItemLeadingAvatarSize),
 * name, and GitHub profile, which a tap opens. The same row as NavTint's.
 */
@Composable
fun AuthorItem(shapes: ListItemShapes) {
    val ctx = LocalContext.current
    SegmentedListItem(
        onClick = { runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, AUTHOR_URL.toUri())) } },
        verticalAlignment = listItemAlignment(),
        shapes = shapes,
        colors = segmentedColors(),
        // (Decorative: the name follows.)
        leadingContent = {
            Image(painterResource(R.drawable.author_avatar), contentDescription = null, modifier = Modifier.size(40.dp).clip(CircleShape))
        },
        supportingContent = { Text(AUTHOR_URL.removePrefix("https://")) },
    ) { Text(AUTHOR_NAME) }
}

/** A way to support the author, listed under About (none until the author gives them). */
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

/** The ways to support the author; About shows its "Support development" group only while there are any. */
val SUPPORT: List<Support> = emptyList()

/**
 * One way to support the author: a page opens, a code opens large in a dialog, an address is copied (Android 13 and
 * later confirm a copy themselves, so [copied] only runs before that: m3 says not to confirm twice).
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
