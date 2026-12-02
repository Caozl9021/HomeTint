// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package moe.shiomi.hometint.app.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import moe.shiomi.hometint.R
import moe.shiomi.hometint.app.CommunityFeature
import moe.shiomi.hometint.app.data.Community
import moe.shiomi.hometint.format.Safe

/**
 * What the signed-in user says about themselves on their author page: a few lines about them, and how people can reach
 * them about their libraries (email addresses, pages). Every change is saved at the server at once; removing a
 * contact can be undone.
 */
class CommunityProfileActivity : ComposeActivity() {
    @Composable
    override fun Content() = CommunityFeature.Page(this) { CommunityProfileScreen(ActivityNav(this)) }
}

@Composable
fun CommunityProfileScreen(nav: Nav) {
    val ctx = LocalContext.current
    val resources = LocalResources.current
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val source = remember { Community.current(ctx) }
    if (source == null || Community.login(ctx, source) == null) {
        LaunchedEffect(Unit) { nav.back?.invoke() }
        return
    }
    var reload by remember { mutableIntStateOf(0) }
    // Null while loading; the server's answer once there.
    var bio by remember { mutableStateOf<String?>(null) }
    var contacts by remember { mutableStateOf<List<Community.Contact>?>(null) }
    var failed by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    // The dialog open: "bio", "email" or "link"; the contact it edits (-1: a new one).
    var dialog by rememberSaveable { mutableStateOf<String?>(null) }
    var editingAt by rememberSaveable { mutableIntStateOf(-1) }
    LaunchedEffect(reload) {
        failed = false
        withContext(Dispatchers.IO) { runCatching { Community.me(ctx, source) } }
            .onSuccess {
                bio = it.bio
                contacts = it.contacts
            }
            .onFailure { if (it is Community.ApiException && it.code == "signed_out") nav.back?.invoke() else failed = true }
    }
    fun message(text: String) = scope.launch {
        snackbar.currentSnackbarData?.dismiss()
        snackbar.showSnackbar(text, withDismissAction = true, duration = SnackbarDuration.Long)
    }

    /** Saves [newBio] and [newContacts] (shown at once; put back as they were if the server refuses). [removed]: offer Undo for it. */
    fun save(newBio: String, newContacts: List<Community.Contact>, removed: Community.Contact? = null) {
        val beforeBio = bio ?: return
        val before = contacts ?: return
        bio = newBio
        contacts = newContacts
        saving = true
        scope.launch {
            val r = withContext(Dispatchers.IO) { runCatching { Community.setProfile(ctx, source, newBio, newContacts) } }
            saving = false
            r.onSuccess { (b, c) ->
                bio = b
                contacts = c
                if (removed != null) {
                    snackbar.currentSnackbarData?.dismiss()
                    val a = snackbar.showSnackbar(resources.getString(R.string.support_removed, removed.value),
                        actionLabel = resources.getString(R.string.undo), duration = SnackbarDuration.Long)
                    if (a == SnackbarResult.ActionPerformed) save(b, before)
                }
            }.onFailure {
                bio = beforeBio
                contacts = before
                if (it is Community.ApiException && it.code == "signed_out") nav.back?.invoke() else message(communityError(resources, it))
            }
        }
    }

    val contactsHeader = stringResource(R.string.community_contacts)
    Page(title = stringResource(R.string.community_profile), onBack = nav.back, snackbar = snackbar) {
        val b = bio
        val list = contacts
        when {
            b != null && list != null -> {
                group(null, 1, id = "bio") { _, shapes ->
                    NavItem(R.drawable.ic_edit, stringResource(R.string.community_bio), b.ifEmpty { stringResource(R.string.not_set) }, shapes) { dialog = "bio" }
                }
                // Each contact (tapped: changed; its button: removed, with Undo), then adding one while there is room.
                val adds = if (list.size < Community.CONTACTS_MAX) listOf("add_email", "add_link") else emptyList()
                group(contactsHeader, list.size + adds.size, key = { if (it < list.size) "c:$it:" + list[it].value else adds[it - list.size] }, id = "contacts") { i, shapes ->
                    if (i < list.size) {
                        val c = list[i]
                        val email = c.kind == "email"
                        SegmentedListItem(
                            verticalAlignment = listItemAlignment(),
                            onClick = {
                                editingAt = i
                                dialog = c.kind
                            },
                            enabled = !saving,
                            shapes = shapes,
                            colors = segmentedColors(),
                            leadingContent = { IconRes(if (email) R.drawable.ic_mail else R.drawable.ic_link) },
                            supportingContent = { Text(if (email) c.value else c.value.removePrefix("https://").removeSuffix("/")) },
                            trailingContent = {
                                IconButton(shapes = IconButtonDefaults.shapes(), enabled = !saving, onClick = { save(b, list.filterIndexed { j, _ -> j != i }, removed = c) }) {
                                    Icon(painterResource(R.drawable.ic_delete), contentDescription = stringResource(R.string.delete))
                                }
                            },
                        ) { Text(c.label.ifEmpty { stringResource(if (email) R.string.community_contact_email else R.string.community_contact_link) }) }
                    } else if (adds[i - list.size] == "add_email") {
                        NavItem(R.drawable.ic_mail, stringResource(R.string.community_contact_add_email), null, shapes) {
                            editingAt = -1
                            dialog = "email"
                        }
                    } else {
                        NavItem(R.drawable.ic_link, stringResource(R.string.community_contact_add_link), null, shapes) {
                            editingAt = -1
                            dialog = "link"
                        }
                    }
                }
                item(contentType = "footer") {
                    Text(stringResource(R.string.community_contacts_public), style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = Spacing.Space300).padding(horizontal = Spacing.Space200))
                }
            }
            failed -> item(contentType = "empty") {
                EmptyState(stringResource(R.string.community_unavailable), R.drawable.ic_error, error = true) {
                    FilledTonalButton(shapes = ButtonDefaults.shapes(), onClick = { reload++ }) { Text(stringResource(R.string.retry)) }
                }
            }
            else -> item(contentType = "loading") {
                val loading = stringResource(R.string.loading)
                Box(Modifier.fillMaxWidth().padding(top = Spacing.Space700), contentAlignment = Alignment.Center) {
                    LoadingIndicator(Modifier.semantics { contentDescription = loading })
                }
            }
        }
    }

    val b = bio.orEmpty()
    val list = contacts.orEmpty()
    when (dialog) {
        "bio" -> TextInputDialog(
            title = stringResource(R.string.community_bio), initial = b, confirm = stringResource(R.string.save), multiline = true,
            // (Emptied: no bio.)
            check = { Safe.text(it, Community.BIO_MAX, multiline = true).trim() }, onDismiss = { dialog = null },
        ) { text ->
            dialog = null
            save(text, list)
        }
        "email", "link" -> {
            val email = dialog == "email"
            val old = list.getOrNull(editingAt)?.takeIf { it.kind == dialog }
            TextInputDialog(
                title = stringResource(if (email) R.string.community_contact_email else R.string.community_contact_link),
                initial = old?.value ?: if (email) "" else "https://", confirm = stringResource(R.string.save), url = !email,
                invalid = stringResource(if (email) R.string.err_bad_email else R.string.homepage_invalid),
                check = { if (email) Community.email(it) else Safe.https(it.trim())?.takeIf { u -> u.length <= 300 } },
                onDismiss = { dialog = null },
            ) { value ->
                dialog = null
                val c = Community.Contact(if (email) "email" else "link", old?.label.orEmpty(), value)
                save(b, if (old != null) list.mapIndexed { j, x -> if (j == editingAt) c else x } else list + c)
            }
        }
    }
}
