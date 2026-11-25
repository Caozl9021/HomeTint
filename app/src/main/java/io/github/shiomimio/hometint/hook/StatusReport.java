// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint, licensed under the GNU GPL v3 (see LICENSE).
package io.github.shiomimio.hometint.hook;

import android.content.Context;

/**
 * The launcher's application context. (Pushing reports from here to the settings app doesn't work on ColorOS — the
 * launcher may not start the app's process — so the app pulls its status through {@link Bridge} instead.)
 */
final class StatusReport {
    private StatusReport() {}

    static Context application() {
        try {
            return (Context) Ref.callStatic(Class.forName("android.app.ActivityThread"), "currentApplication");
        } catch (Throwable t) {
            return null;
        }
    }
}
