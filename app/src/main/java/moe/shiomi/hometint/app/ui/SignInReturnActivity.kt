// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
package moe.shiomi.hometint.app.ui

import android.app.Activity
import android.app.ActivityManager
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import moe.shiomi.hometint.R
import moe.shiomi.hometint.app.CommunityFeature
import moe.shiomi.hometint.app.data.Community

/**
 * The browser's way back after GitHub confirmed a community sign-in: `<this app's package>:/community-login?request=…&code=…`
 * (the server's callback page links here). The code is traded, with the secret this app kept when it started, for a
 * session ([CommunityFeature.finishSignIn]); then HomeTint's own window comes back to the front, where the page that started
 * the sign-in is waiting. A link for a sign-in this app didn't start is refused and said so: someone may have sent it.
 */
class SignInReturnActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val uri = intent?.data?.takeIf { it.scheme == packageName && it.path == "/community-login" }
        val request = runCatching { uri?.getQueryParameter("request") }.getOrNull().orEmpty()
        val code = runCatching { uri?.getQueryParameter("code") }.getOrNull().orEmpty()
        val app = applicationContext
        Thread({
            // (With the community switched off the link does nothing.)
            val r = CommunityFeature.finishSignIn(app, request, code)
            runOnUiThread {
                if (r == null) {
                    finish()
                    return@runOnUiThread
                }
                if ((r.error as? Community.ApiException)?.code == "elsewhere") {
                    Toast.makeText(app, R.string.community_sign_in_elsewhere, Toast.LENGTH_LONG).show()
                } else {
                    bringBack()
                }
                finish()
            }
        }, "HomeTintSignIn").start()
    }

    /** HomeTint's task (the page waiting for the sign-in) to the front; the community page when there is none. */
    private fun bringBack() {
        val task = getSystemService(ActivityManager::class.java)?.appTasks?.firstOrNull {
            runCatching { val info = it.taskInfo; info != null && info.taskId != taskId && info.baseActivity?.packageName == packageName }.getOrDefault(false)
        }
        if (task != null) {
            runCatching { task.moveToFront() }
        } else {
            startActivity(Intent(this, CommunityActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }
}
