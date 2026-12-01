// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
package moe.shiomi.hometint.format

/**
 * Ways to support an author (on an icon pack's page, with a community account's libraries): what each one may hold,
 * checked the same way where it is typed in, where the community server takes it, and wherever it is shown.
 */
object Support {
    /** Entries one author may give. */
    const val MAX_ENTRIES = 8
    /** Of those, payment codes (pictures). */
    const val MAX_CODES = 4
    const val LABEL_MAX = 40
    const val ADDRESS_MAX = 200

    enum class Kind(val id: String) {
        /** A payment code to scan (a picture). */
        CODE("code"),
        /** An address on a chain (the entry's label names the chain and coin). */
        ADDRESS("address"),
        /** A sponsor or donation page (https). */
        PAGE("page");

        companion object {
            fun of(id: String?) = entries.firstOrNull { it.id == id }
        }
    }

    /** [s] as an entry's name ("WeChat Pay", "USDT (TRC20)", "Ko-fi"), or "" if nothing is left once cleaned. */
    fun label(s: String?): String = Safe.text(s, LABEL_MAX)

    /** [s] as an address: one line of visible characters, no spaces; null if it isn't one. */
    fun address(s: String?): String? = s?.trim()?.takeIf { a ->
        a.isNotEmpty() && a.length <= ADDRESS_MAX && a.none { it.isWhitespace() || it.isISOControl() || Character.getType(it) == Character.FORMAT.toInt() }
    }
}
