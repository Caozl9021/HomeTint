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
    /** Of those, payment codes kept as pictures ([Kind.CODE]; those kept as text, [Kind.QR], count among the entries only). */
    const val MAX_CODES = 4
    const val LABEL_MAX = 40
    const val ADDRESS_MAX = 200
    /** Longest payment code text (payment codes are short links; a QR Code at level L, as they are drawn, holds 2953 bytes at most). */
    const val QR_MAX = 1024

    enum class Kind(val id: String) {
        /** A payment code to scan (a picture). */
        CODE("code"),
        /** An address on a chain (the entry's label names the chain and coin). */
        ADDRESS("address"),
        /** A sponsor or donation page (https). */
        PAGE("page"),
        /**
         * A payment code read from its picture on the phone: the entry's value is the code's text, drawn again as a QR
         * Code ([QrCode]) wherever it is shown, so no picture anyone sent is passed on.
         */
        QR("qr");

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

    /**
     * [s] as a payment code's text: one line (spaces allowed, as in a merchant's name inside an EMVCo code; no other blank
     * or control character), at most [QR_MAX], that a QR Code at level L
     * holds (in UTF-8: no lone surrogate, which would not come back as itself); null if it isn't one.
     */
    fun qr(s: String?): String? = s?.trim()?.takeIf { q ->
        q.isNotEmpty() && q.length <= QR_MAX && q.none { (it.isWhitespace() && it != ' ') || it.isISOControl() || Character.getType(it) == Character.FORMAT.toInt() } &&
            String(q.toByteArray(Charsets.UTF_8), Charsets.UTF_8) == q && QrCode.fits(q)
    }
}
