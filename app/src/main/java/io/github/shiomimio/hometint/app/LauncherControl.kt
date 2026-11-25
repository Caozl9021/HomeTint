// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint, licensed under the GNU GPL v3 (see LICENSE).
package io.github.shiomimio.hometint.app

import android.util.Log
import androidx.annotation.WorkerThread
import java.util.concurrent.TimeUnit
import io.github.shiomimio.hometint.core.Keys

/** Restarts the system launcher. Its icon cache is left alone (ART+ icons would all have to be rebuilt). */
object LauncherControl {
    enum class Result { VIA_MODULE, VIA_ROOT, FAILED }

    /**
     * Through the module when it is loaded in the launcher (no root needed: the hook exits, the system relaunches
     * the launcher), otherwise with root.
     */
    @WorkerThread
    fun restart(): Result {
        val s = Xposed.service
        val loaded = Xposed.status()?.target != null
        if (s != null && loaded) {
            val ok = runCatching {
                s.getRemotePreferences(Keys.GROUP).edit().putLong(Keys.RESTART, System.currentTimeMillis()).commit()
            }.isSuccess
            if (ok) return Result.VIA_MODULE
        }
        return try {
            val p = ProcessBuilder("su", "-c", "am force-stop ${Keys.LAUNCHER}").redirectErrorStream(true).start()
            if (p.waitFor(15, TimeUnit.SECONDS) && p.exitValue() == 0) Result.VIA_ROOT else Result.FAILED
        } catch (t: Throwable) {
            Log.w("HomeTint", "root restart failed", t)
            Result.FAILED
        }
    }
}
