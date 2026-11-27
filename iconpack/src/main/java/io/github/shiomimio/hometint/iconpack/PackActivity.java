// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
package io.github.shiomimio.hometint.iconpack;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.view.View;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.materialswitch.MaterialSwitch;

/**
 * An exported icon pack's only screen, a Material 3 Expressive dialog: its name, how many icons it holds, a switch that
 * hides its launcher entry (the pack does that itself, by enabling or disabling its own activity alias
 * "&lt;package&gt;.Launcher"), and a way back to HomeTint. Launchers find the pack through this activity's icon-pack
 * intent filters.
 */
public final class PackActivity extends Activity {
    private static final String HOMETINT = "io.github.shiomimio.hometint";
    /** Opens HomeTint's icon pack page (an extra of HomeTint's settings activity). */
    private static final String EXTRA_OPEN = HOMETINT + ".extra.OPEN";

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        PackageManager pm = getPackageManager();
        ComponentName entry = new ComponentName(this, getPackageName() + ".Launcher");

        View content = getLayoutInflater().inflate(R.layout.pack_dialog, null);
        MaterialSwitch hide = content.findViewById(R.id.hide);
        hide.setChecked(!shown(pm, entry));
        hide.setOnCheckedChangeListener((v, on) -> pm.setComponentEnabledSetting(entry,
                on ? PackageManager.COMPONENT_ENABLED_STATE_DISABLED : PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                PackageManager.DONT_KILL_APP));

        int icons = iconCount();
        MaterialAlertDialogBuilder d = new MaterialAlertDialogBuilder(this)
                .setTitle(getApplicationInfo().loadLabel(pm))
                .setMessage(getResources().getQuantityString(R.plurals.hometint_summary, icons, icons))
                .setView(content)
                .setPositiveButton(android.R.string.ok, null)
                .setOnDismissListener(x -> finish());
        Intent open = new Intent(Intent.ACTION_MAIN).setClassName(HOMETINT, HOMETINT + ".app.ui.MainActivity")
                .putExtra(EXTRA_OPEN, "icon_packs").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        if (pm.resolveActivity(open, 0) != null) {
            d.setNeutralButton(R.string.hometint_manage, (x, w) -> {
                try {
                    startActivity(open);
                } catch (RuntimeException ignored) {
                    // HomeTint removed meanwhile
                }
            });
        }
        d.show();
    }

    /** Whether the launcher entry is on: as set at run time, else as the manifest declares it. */
    private static boolean shown(PackageManager pm, ComponentName c) {
        int s = pm.getComponentEnabledSetting(c);
        if (s != PackageManager.COMPONENT_ENABLED_STATE_DEFAULT) return s == PackageManager.COMPONENT_ENABLED_STATE_ENABLED;
        try {
            return pm.getActivityInfo(c, PackageManager.MATCH_DISABLED_COMPONENTS).enabled;
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    /** The number of icons, which HomeTint writes into each pack ("hometint_icon_count"). */
    @SuppressLint("DiscouragedApi")
    private int iconCount() {
        int id = getResources().getIdentifier("hometint_icon_count", "integer", getPackageName());
        return id == 0 ? 0 : getResources().getInteger(id);
    }
}
