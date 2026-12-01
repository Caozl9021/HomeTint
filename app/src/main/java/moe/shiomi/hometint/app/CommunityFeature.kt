// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
package moe.shiomi.hometint.app

import android.app.Activity
import android.content.Context
import android.content.Intent
import androidx.annotation.WorkerThread
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import moe.shiomi.hometint.app.data.Community
import moe.shiomi.hometint.app.data.LibraryRef
import moe.shiomi.hometint.app.data.Store
import moe.shiomi.hometint.app.ui.ImportPreviewActivity
import moe.shiomi.hometint.app.ui.CommunityActivity
import moe.shiomi.hometint.app.ui.UploadActivity

/**
 * The community libraries, as the rest of the app reaches them. Settings can switch them off: no community entries then,
 * and nothing here connects (libraries installed from a community keep working).
 */
object CommunityFeature {
    /** On unless switched off in Settings (Compose state: pages follow the switch). */
    val enabled: Boolean get() = UiPrefs.community

    /**
     * A community page: closes as soon as the switch is off (a page left open beside Settings in two panes, or brought
     * back from Recents), so it never connects then.
     */
    @Composable
    fun Page(activity: Activity, content: @Composable () -> Unit) {
        if (enabled) content() else LaunchedEffect(Unit) { activity.finish() }
    }

    fun browse(ctx: Context) = ctx.startActivity(Intent(ctx, CommunityActivity::class.java))

    /** The community page, signing in at once (asked first the first time: its privacy policy). */
    fun signIn(ctx: Context) = ctx.startActivity(Intent(ctx, CommunityActivity::class.java).putExtra(CommunityActivity.EXTRA_SIGN_IN, true))

    /** Signed in at the current source (libraries are downloaded only then). */
    fun signedIn(ctx: Context): Boolean = enabled && runCatching { Community.current(ctx)?.let { Community.login(ctx, it) } != null }.getOrDefault(false)

    /** The library here this phone uploaded as community entry [community] (at the current source), if any. */
    fun uploadedFrom(ctx: Context, community: String?): String? = if (!enabled || community == null) null else runCatching {
        val s = Community.current(ctx) ?: return null
        Store.config.libraries.firstOrNull { Community.uploaded(ctx, it.id, s) == community }?.id
    }.getOrNull()

    /** One uploader's page ([owner]: their GitHub user name): their libraries, how to support them. */
    fun author(ctx: Context, owner: String) =
        ctx.startActivity(Intent(ctx, CommunityActivity::class.java).putExtra(CommunityActivity.EXTRA_OWNER, owner))

    /** The start page's line for it: the source, and who is signed in there. */
    fun summary(ctx: Context): String? = if (!enabled) null else runCatching {
        val s = Community.current(ctx) ?: return null
        listOfNotNull(s.removePrefix("https://").removeSuffix("/"), Community.login(ctx, s)?.let { "@$it" }).joinToString(" · ")
    }.getOrNull()

    fun upload(ctx: Context, libraryId: String) =
        ctx.startActivity(Intent(ctx, UploadActivity::class.java).putExtra(UploadActivity.EXTRA_LIBRARY, libraryId))

    /** Libraries from a community catalog with a newer version there, from the catalogs' last copies: id -> version. */
    @WorkerThread
    fun updates(ctx: Context, libraries: List<LibraryRef>): Map<String, String> = if (!enabled) emptyMap() else
        runCatching { Community.cachedUpdates(ctx, libraries).mapValues { it.value.second.version } }.getOrDefault(emptyMap())

    /**
     * The newer version of library [libraryId] downloaded (size and SHA-256 checked) and ready for the import preview,
     * which shows it before anything is installed: the intent that opens it, or null if it couldn't be downloaded.
     */
    /**
     * The browser's way back from a sign-in ([moe.shiomi.hometint.app.ui.SignInReturnActivity]): traded for a session
     * by [Community.finishLogin]. Null with the community switched off: the link is then ignored.
     */
    @WorkerThread
    fun finishSignIn(ctx: Context, request: String, code: String): Community.LoginResult? = if (!enabled) null else
        Community.finishLogin(ctx, request, code)

    @WorkerThread
    fun downloadUpdate(ctx: Context, libraryId: String): Intent? = if (!enabled) null else runCatching {
        val (source, e) = Community.cachedUpdates(ctx, Store.config.libraries)[libraryId] ?: return null
        val f = Community.download(ctx, source, e) { }
        ImportPreviewActivity.intent(ctx, Community.uriOf(ctx, f), e.name, e.id)
    }.getOrNull()
}
