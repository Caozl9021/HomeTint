// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
package moe.shiomi.hometint.server

import java.io.File
import java.util.Properties

/**
 * The numbers moderation works with: how much each signal weighs against an account, how much puts it before an
 * admin, what counts as a seasoned GitHub account, how much less data centres get, how long an admin's sign-in keeps
 * its powers. The Usage Policy promises these are not published: the defaults here are placeholders, and a server
 * sets its own in a file of its own, outside any repository (community.properties "moderationFile", e.g.
 * /etc/hometint/moderation.properties, readable by the service only).
 */
data class Moderation(
    val reviewAt: Int = 6,
    val weightTakedowns: Int = 3,
    val weightNames: Int = 2,
    /** Each review an admin removed. */
    val weightReviews: Int = 2,
    val weightReports: Int = 1,
    /** Reporters waiting count up to this many (a crowd is no proof). */
    val reportsCap: Int = 5,
    val weightReuploads: Int = 2,
    val weightUnsafe: Int = 1,
    val weightRate: Int = 1,
    val weightHosting: Int = 1,
    /** A GitHub account at least this old reports with weight of its own. */
    val seasonedDays: Int = 30,
    /** Data centres get 1/[hostingShare] of the signed-out downloads, and their sessions half the uploads. */
    val hostingShare: Int = 5,
    val anonymousDownloadsPerDay: Int = 100,
    val anonymousMbPerDay: Int = 1024,
    val adminFreshHours: Int = 24,
    /**
     * For this many days after a library of theirs was taken down (or one hidden was deleted by them before anyone
     * decided), and while one waits for an admin, a user's uploads start hidden.
     */
    val holdDays: Int = 30,
) {
    companion object {
        /** [file]'s values over the defaults (a missing file or key: the default). */
        fun load(file: File?): Moderation {
            val d = Moderation()
            if (file == null || !file.isFile) return d
            val p = Properties().apply { file.reader(Charsets.UTF_8).use { load(it) } }
            fun i(k: String, def: Int) = p.getProperty(k)?.trim()?.toIntOrNull()?.takeIf { it >= 0 } ?: def
            return Moderation(
                reviewAt = i("reviewAt", d.reviewAt).coerceAtLeast(1),
                weightTakedowns = i("weightTakedowns", d.weightTakedowns),
                weightNames = i("weightNames", d.weightNames),
                weightReviews = i("weightReviews", d.weightReviews),
                weightReports = i("weightReports", d.weightReports),
                reportsCap = i("reportsCap", d.reportsCap),
                weightReuploads = i("weightReuploads", d.weightReuploads),
                weightUnsafe = i("weightUnsafe", d.weightUnsafe),
                weightRate = i("weightRate", d.weightRate),
                weightHosting = i("weightHosting", d.weightHosting),
                seasonedDays = i("seasonedDays", d.seasonedDays),
                hostingShare = i("hostingShare", d.hostingShare).coerceAtLeast(1),
                anonymousDownloadsPerDay = i("anonymousDownloadsPerDay", d.anonymousDownloadsPerDay),
                anonymousMbPerDay = i("anonymousMbPerDay", d.anonymousMbPerDay),
                adminFreshHours = i("adminFreshHours", d.adminFreshHours),
                holdDays = i("holdDays", d.holdDays),
            )
        }
    }
}
