// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
package moe.shiomi.hometint.app.ui

import android.content.Intent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndSelectAll
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.ui.platform.LocalResources
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.core.net.toUri
import moe.shiomi.hometint.R
import moe.shiomi.hometint.app.data.Community
import moe.shiomi.hometint.format.Safe
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** What went wrong, in words for the user (codes as in docs/COMMUNITY.md §4). */
fun communityError(res: android.content.res.Resources, e: Throwable): String = res.getString(
    when {
        e is Community.MismatchException -> R.string.community_mismatch
        e is Community.ApiException -> when (e.code) {
            "signed_out" -> R.string.err_signed_out
            "no_license" -> R.string.err_no_license
            "no_info", "no_name" -> R.string.err_incomplete
            "no_icons" -> R.string.import_no_icons
            "unsafe_paths" -> R.string.unsafe_zip
            "not_a_zip" -> R.string.import_failed
            "too_large" -> R.string.err_too_large
            "quota" -> R.string.err_quota
            "rate_limited" -> R.string.err_rate_limited
            "duplicate" -> R.string.err_duplicate
            "not_owner" -> R.string.err_not_owner
            "not_found" -> R.string.err_not_found
            "bad_link" -> R.string.homepage_invalid
            "bad_image" -> R.string.support_image_failed
            "bad_address" -> R.string.support_address_invalid
            "login_denied", "login_github", "login_mismatch", "update_required", "expired" -> R.string.community_sign_in_failed
            "elsewhere" -> R.string.community_sign_in_elsewhere
            else -> R.string.err_server
        }
        else -> R.string.community_unavailable
    },
)

/**
 * Signing out at a source, with Undo: the page shows the user signed out at once ([pending]) and the session ends when
 * the snackbar goes without Undo, or at once if the page closes first. [done] runs after either.
 */
class SignOut(val pending: Boolean, val start: () -> Unit)

@Composable
fun rememberSignOut(source: String?, snackbar: SnackbarHostState, done: () -> Unit): SignOut {
    val app = LocalContext.current.applicationContext
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    var pending by remember { mutableStateOf<String?>(null) }
    val leaving by rememberUpdatedState(pending)
    val onDone by rememberUpdatedState(done)
    DisposableEffect(Unit) {
        onDispose { leaving?.let { s -> Thread({ Community.logout(app, s) }, "HomeTintSignOut").start() } }
    }
    return SignOut(pending != null) {
        val s = source
        if (s == null || pending != null) return@SignOut
        pending = s
        scope.launch {
            snackbar.currentSnackbarData?.dismiss()
            val r = snackbar.showSnackbar(resources.getString(R.string.community_signed_out),
                actionLabel = resources.getString(R.string.undo), duration = SnackbarDuration.Long)
            if (r != SnackbarResult.ActionPerformed) withContext(NonCancellable + Dispatchers.IO) { Community.logout(app, s) }
            pending = null
            onDone()
        }
    }
}

/**
 * Signing in at a source: [start] opens the server's sign-in page in the browser (GitHub confirms there); the browser
 * then comes back to this app ([SignInReturnActivity]), which finishes it and posts the result here. Meanwhile the
 * request is polled only to notice a refusal or the deadline. [signedIn] gets the GitHub user name. The request
 * survives rotation and the trip to the browser.
 */
class SignIn(val waiting: Boolean, val start: () -> Unit)

@Composable
fun rememberSignIn(source: String?, onError: (Throwable) -> Unit, signedIn: (String) -> Unit): SignIn {
    val ctx = LocalContext.current
    var request by rememberSaveable { mutableStateOf<String?>(null) }
    var interval by rememberSaveable { mutableLongStateOf(2000L) }
    var until by rememberSaveable { mutableLongStateOf(0L) }
    var starting by remember { mutableStateOf(false) }
    val req = request
    // The result the return link posted (also when it arrived while this page was gone).
    LaunchedEffect(source) {
        Community.loginResults.collect { r ->
            if (r == null || source == null || r.source != source) return@collect
            Community.loginResults.value = null
            request = null
            if (r.login != null) signedIn(r.login) else if (r.error != null) onError(r.error)
        }
    }
    LaunchedEffect(req, source) {
        if (req == null || source == null) return@LaunchedEffect
        while (System.currentTimeMillis() < until) {
            delay(interval)
            val r = withContext(Dispatchers.IO) { runCatching { Community.pollLogin(source, req) } }
            r.onFailure {
                // (Gone after the code was traded: the result comes through loginResults.)
                if ((it as? Community.ApiException)?.code == "expired" && Community.login(ctx, source) != null) return@LaunchedEffect
                request = null
                onError(it)
                return@LaunchedEffect
            }
        }
        request = null
        onError(Community.ApiException("expired", 410))
    }
    return SignIn(waiting = req != null || starting) {
        if (source == null || starting || request != null) return@SignIn
        starting = true
        // (Started from a click: the coroutine of the page that asked runs it.)
        Thread {
            val r = runCatching { Community.startLogin(ctx.applicationContext, source) }
            android.os.Handler(android.os.Looper.getMainLooper()).post {
                starting = false
                r.onSuccess { s ->
                    interval = s.interval
                    until = s.expiresAt
                    request = s.request
                    runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, s.url.toUri())) }
                }.onFailure(onError)
            }
        }.start()
    }
}

/** Choosing the source: one row per source (the added ones can be removed), and adding one by its address. */
@Composable
fun SourceDialog(sources: List<String>, selected: String?, builtIn: String?, onDismiss: () -> Unit, onAdd: () -> Unit, onRemove: (String) -> Unit, onSelect: (String) -> Unit) {
    var choice by rememberSaveable { mutableStateOf(selected) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.community_source)) },
        text = {
            Column(Modifier.selectableGroup().verticalScroll(rememberScrollState())) {
                sources.forEach { s ->
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = Spacing.Space700)
                            .selectable(selected = s == choice, role = Role.RadioButton, onClick = { choice = s }),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = s == choice, onClick = null)
                        Text(
                            s.removePrefix("https://").removeSuffix("/"),
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.weight(1f).padding(start = Spacing.Space200),
                        )
                        if (s != builtIn) {
                            IconButton(onClick = { onRemove(s) }) {
                                Icon(painterResource(R.drawable.ic_delete), contentDescription = stringResource(R.string.delete))
                            }
                        }
                    }
                }
                TextButton(shapes = ButtonDefaults.shapes(), onClick = onAdd) {
                    Icon(painterResource(R.drawable.ic_add), contentDescription = null, modifier = Modifier.padding(end = Spacing.Space100))
                    Text(stringResource(R.string.community_add_source))
                }
            }
        },
        confirmButton = {
            val c = choice
            TextButton(shapes = ButtonDefaults.shapes(), enabled = c != null && c != selected, onClick = { if (c != null) onSelect(c) }) {
                Text(stringResource(R.string.select))
            }
        },
        dismissButton = { TextButton(shapes = ButtonDefaults.shapes(), onClick = onDismiss) { Text(stringResource(android.R.string.cancel)) } },
    )
}

/** Reasons a library can be reported for (the server's codes) and their labels. */
val REPORT_REASONS = listOf(
    "copyright" to R.string.reason_copyright,
    "inappropriate" to R.string.reason_inappropriate,
    "broken" to R.string.reason_broken,
    "other" to R.string.reason_other,
)

/**
 * One line of text in a dialog. [check] turns the input into the value to keep (null: not acceptable, with [invalid]
 * shown once something is typed); Done confirms.
 */
@Composable
fun TextInputDialog(
    title: String,
    initial: String,
    confirm: String,
    invalid: String? = null,
    url: Boolean = false,
    multiline: Boolean = false,
    check: (String) -> String?,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    val field = rememberTextFieldState()
    var filled by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (!filled) field.setTextAndSelectAll(initial)
        filled = true
    }
    val raw = field.text.toString()
    val value = check(raw)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            val focus = remember { FocusRequester() }
            OutlinedTextField(
                state = field,
                lineLimits = if (multiline) TextFieldLineLimits.MultiLine(minHeightInLines = 2, maxHeightInLines = 6) else TextFieldLineLimits.SingleLine,
                isError = value == null && raw.isNotBlank() && invalid != null,
                supportingText = if (value == null && raw.isNotBlank() && invalid != null) ({ Text(invalid) }) else null,
                // (Several lines: Enter starts a new one; the button confirms.)
                keyboardOptions = KeyboardOptions(
                    imeAction = if (multiline) ImeAction.Default else ImeAction.Done,
                    keyboardType = if (url) KeyboardType.Uri else KeyboardType.Text,
                ),
                onKeyboardAction = { default -> if (multiline) default() else value?.let(onConfirm) },
                modifier = Modifier.focusRequester(focus),
            )
            LaunchedEffect(Unit) { focus.requestFocus() }
        },
        confirmButton = {
            TextButton(shapes = ButtonDefaults.shapes(), enabled = value != null, onClick = { value?.let(onConfirm) }) { Text(confirm) }
        },
        dismissButton = { TextButton(shapes = ButtonDefaults.shapes(), onClick = onDismiss) { Text(stringResource(android.R.string.cancel)) } },
    )
}

/** Cleaned single-line text up to [max] characters, or null when nothing is left. */
fun cleanLine(s: String, max: Int): String? = Safe.text(s, max).ifEmpty { null }
