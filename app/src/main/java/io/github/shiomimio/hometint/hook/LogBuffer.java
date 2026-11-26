// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
package io.github.shiomimio.hometint.hook;

import android.util.Log;
import java.util.ArrayDeque;
import java.util.Locale;

/** The module's recent log lines inside the launcher, for the settings app's log export (no root needed). */
final class LogBuffer {
    private LogBuffer() {}

    private static final int MAX_LINES = 300;
    private static final int MAX_TRACE = 4000;
    private static final ArrayDeque<String> lines = new ArrayDeque<>(MAX_LINES);

    static void add(int priority, String msg, Throwable t) {
        String level;
        switch (priority) {
            case Log.DEBUG: level = "D"; break;
            case Log.WARN: level = "W"; break;
            case Log.ERROR: level = "E"; break;
            default: level = "I"; break;
        }
        StringBuilder b = new StringBuilder(msg.length() + 32)
                .append(String.format(Locale.ROOT, "%1$tm-%1$td %1$tT.%1$tL ", System.currentTimeMillis()))
                .append(level).append(' ').append(msg);
        if (t != null) {
            String trace = Log.getStackTraceString(t);
            b.append('\n').append(trace.length() > MAX_TRACE ? trace.substring(0, MAX_TRACE) + "…" : trace);
        }
        synchronized (lines) {
            if (lines.size() == MAX_LINES) lines.removeFirst();
            lines.addLast(b.toString());
        }
    }

    static String dump() {
        StringBuilder b = new StringBuilder();
        synchronized (lines) {
            for (String l : lines) b.append(l).append('\n');
        }
        return b.toString();
    }
}
