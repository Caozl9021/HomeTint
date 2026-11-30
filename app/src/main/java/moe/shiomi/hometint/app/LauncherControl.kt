// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
package moe.shiomi.hometint.app

import android.content.Context
import android.os.SystemClock
import android.util.Log
import androidx.annotation.WorkerThread
import androidx.core.content.edit
import io.github.libxposed.service.HookedTarget
import java.util.concurrent.TimeUnit
import moe.shiomi.hometint.core.Keys

/** Restarts the system launcher. Its icon cache is left alone (ART+ icons would all have to be rebuilt). */
object LauncherControl {
    enum class Result { VIA_MODULE, VIA_ROOT, FAILED }

    private const val MODULE_WAIT_MS = 3000L

    /**
     * Through the module in the launcher, no root needed (it exits, the system relaunches the launcher): asked
     * directly over the status bridge, which also reaches a launcher still running an older HomeTint (LSPosed holds
     * preferences back from it), else through LSPosed preferences. Root is the fallback; each route counts only once
     * the launcher process has actually gone.
     */
    @WorkerThread
    fun restart(ctx: Context): Result {
        // (The launcher is restarted through the module or root: neither is in the no-root edition.)
        if (!Edition.MODULE) return Result.FAILED
        val s = Xposed.service
        val target = Xposed.status()?.target
        if (target != null && LauncherBridge.restart(ctx) && restarted(target.pid)) return Result.VIA_MODULE
        if (s != null && target != null && target.state == HookedTarget.State.UP_TO_DATE) {
            val asked = runCatching {
                s.getRemotePreferences(Keys.GROUP).edit(commit = true) { putLong(Keys.RESTART, System.currentTimeMillis()) }
            }.isSuccess
            if (asked && restarted(target.pid)) return Result.VIA_MODULE
        }
        return try {
            val p = ProcessBuilder("su", "-c", "am force-stop ${Launchers.current(ctx)}").redirectErrorStream(true).start()
            if (p.waitFor(15, TimeUnit.SECONDS) && p.exitValue() == 0) Result.VIA_ROOT else Result.FAILED
        } catch (t: Throwable) {
            Log.w("HomeTint", "root restart failed", t)
            Result.FAILED
        }
    }

    /** Whether the launcher process [pid] went away within a few seconds. */
    @WorkerThread
    private fun restarted(pid: Int): Boolean {
        val end = SystemClock.uptimeMillis() + MODULE_WAIT_MS
        while (SystemClock.uptimeMillis() < end) {
            Thread.sleep(200)
            val now = Xposed.status()?.target
            if (now == null || now.pid != pid) return true
        }
        return false
    }
}
