// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
package io.github.shiomimio.hometint.iconpack;

import android.content.Intent;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.activity.EdgeToEdge;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.google.android.material.appbar.CollapsingToolbarLayout;
import com.google.android.material.listitem.ListItemLayout;
import com.google.android.material.materialswitch.MaterialSwitch;
import java.util.ArrayList;
import java.util.List;

/**
 * An exported icon pack's page (Material 3 Expressive, MDC components): the pack and what it holds, its settings (the
 * switch that hides its launcher entry, which the pack does itself, and a way back to HomeTint), and, as chosen when it
 * was made, who made it, how to use it, and every icon in it (on wide windows, in a pane of their own). Launchers find
 * the pack through this activity's icon-pack intent filters.
 */
public final class PackActivity extends AppCompatActivity {
    private static final int SECTION = 0;
    private static final int ROW = 1;
    private static final int ICON = 2;

    /** One line of the page: a group's header, a list item (with its place in its group), or an icon. */
    private static final class Item {
        final int type;
        CharSequence label;
        CharSequence supporting;
        Drawable image;
        Boolean toggle;
        View.OnClickListener click;
        int position;
        int count;
        Pack.Icon icon;

        Item(int type) {
            this.type = type;
        }
    }

    /** The pack, its settings, about and guide; and its icons (with their header). */
    private final List<Item> info = new ArrayList<>();
    private final List<Item> icons = new ArrayList<>();
    private final List<Adapter> adapters = new ArrayList<>();

    @Override
    protected void onCreate(Bundle state) {
        // Edge to edge, with status and navigation bar icons that suit the light or dark page.
        EdgeToEdge.enable(this);
        super.onCreate(state);
        setContentView(R.layout.pack_page);
        CharSequence name = getApplicationInfo().loadLabel(getPackageManager());
        CollapsingToolbarLayout collapsing = findViewById(R.id.collapsing);
        collapsing.setTitle(name);

        build();
        RecyclerView list = findViewById(R.id.list);
        // On wide windows (layout-w840dp) the icons have a pane of their own beside the pack's.
        RecyclerView side = findViewById(R.id.icons);
        if (side != null && !icons.isEmpty()) {
            show(list, info);
            show(side, icons);
        } else {
            if (side != null) {
                // Nothing to show beside it: the pack's pane takes the width.
                side.setVisibility(View.GONE);
                LinearLayout.LayoutParams p = (LinearLayout.LayoutParams) list.getLayoutParams();
                p.width = 0;
                p.weight = 1;
                list.setLayoutParams(p);
                list.setPaddingRelative(list.getPaddingStart(), list.getPaddingTop(),
                        getResources().getDimensionPixelSize(R.dimen.pack_margin), list.getPaddingBottom());
            }
            List<Item> all = new ArrayList<>(info);
            all.addAll(icons);
            show(list, all);
        }
    }

    /** One pane's list: its lines, icons as a grid, the navigation bar's inset under the last line (edge to edge). */
    private void show(RecyclerView list, List<Item> lines) {
        int bottom = list.getPaddingBottom();
        ViewCompat.setOnApplyWindowInsetsListener(list, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
            v.setPadding(v.getPaddingLeft(), v.getPaddingTop(), v.getPaddingRight(), bottom + bars.bottom);
            return insets;
        });
        GridLayoutManager grid = new GridLayoutManager(this, 4);
        grid.setSpanSizeLookup(new GridLayoutManager.SpanSizeLookup() {
            @Override
            public int getSpanSize(int position) {
                return lines.get(position).type == ICON ? 1 : grid.getSpanCount();
            }
        });
        // As many icon cells as the pane's width holds (88 dp each at least: a 56 dp icon and its label).
        float cell = 88 * getResources().getDisplayMetrics().density;
        list.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            int columns = Math.max(4, (int) ((v.getWidth() - v.getPaddingLeft() - v.getPaddingRight()) / cell));
            if (columns != grid.getSpanCount()) v.post(() -> grid.setSpanCount(columns));
        });
        list.setLayoutManager(grid);
        Adapter adapter = new Adapter(lines);
        adapters.add(adapter);
        list.setAdapter(adapter);
    }

    /** The page's lines, as chosen when the pack was made. */
    private void build() {
        int count = Pack.integer(this, "hometint_icon_count");
        String author = Pack.string(this, "hometint_author");
        String description = Pack.string(this, "hometint_description");
        String homepage = Pack.string(this, "hometint_homepage");
        boolean about = Pack.flag(this, "hometint_show_about", true);
        boolean guide = Pack.flag(this, "hometint_show_guide", true);
        boolean preview = Pack.flag(this, "hometint_show_preview", true);

        // The pack (its name is the page's title): its icon, how many icons, and what it is, when shown.
        List<Item> head = new ArrayList<>();
        Item card = row(getResources().getQuantityString(R.plurals.hometint_count, count, count),
                about && !description.isEmpty() ? description : null);
        card.image = getApplicationInfo().loadIcon(getPackageManager());
        head.add(card);
        group(null, head);

        List<Item> settings = new ArrayList<>();
        Item hide = row(getString(R.string.hometint_hide_icon), null);
        hide.toggle = !Pack.shown(this);
        hide.click = v -> {
            hide.toggle = !hide.toggle;
            Pack.setHidden(this, hide.toggle);
            notifyItem(hide);
        };
        settings.add(hide);
        Intent manage = Pack.manage(this);
        if (manage != null) {
            Item open = row(getString(R.string.hometint_manage), null);
            open.click = v -> {
                try {
                    startActivity(manage);
                } catch (RuntimeException ignored) {
                    // HomeTint removed meanwhile
                }
            };
            settings.add(open);
        }
        group(getString(R.string.hometint_settings), settings);

        if (about) {
            List<Item> info = new ArrayList<>();
            if (!author.isEmpty()) info.add(row(getString(R.string.hometint_label_author), author));
            if (homepage.startsWith("https://")) {
                Item site = row(getString(R.string.hometint_label_homepage), homepage);
                site.click = v -> {
                    try {
                        startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(homepage)));
                    } catch (RuntimeException ignored) {
                        // no browser
                    }
                };
                info.add(site);
            }
            String madeWith = Pack.string(this, "hometint_made_with");
            if (!madeWith.isEmpty()) info.add(row(getString(R.string.hometint_label_made_with), madeWith));
            String madeAt = Pack.string(this, "hometint_made_at");
            if (!madeAt.isEmpty()) info.add(row(getString(R.string.hometint_label_made_at), madeAt));
            group(getString(R.string.hometint_about), info);
        }

        if (guide) {
            // How to use it, and what the pack is (written by the template, in each language HomeTint has).
            StringBuilder text = new StringBuilder(getString(R.string.hometint_guide_apply));
            if (Pack.flag(this, "hometint_monet", false)) text.append("\n\n").append(getString(R.string.hometint_guide_monet));
            text.append("\n\n").append(getString(R.string.hometint_guide_made));
            List<Item> g = new ArrayList<>();
            g.add(row(getString(R.string.hometint_guide_title), text));
            group(getString(R.string.hometint_guide_header), g);
        }

        if (preview) {
            List<Pack.Icon> all = Pack.icons(this);
            if (!all.isEmpty()) {
                Item header = new Item(SECTION);
                header.label = getString(R.string.hometint_icons);
                icons.add(header);
                for (Pack.Icon i : all) {
                    Item cell = new Item(ICON);
                    cell.icon = i;
                    icons.add(cell);
                }
            }
        }
    }

    private static Item row(CharSequence label, CharSequence supporting) {
        Item i = new Item(ROW);
        i.label = label;
        i.supporting = supporting;
        return i;
    }

    /** A group: its header (if any), then its rows, each knowing its place for the segmented shapes. */
    private void group(CharSequence header, List<Item> rows) {
        if (rows.isEmpty()) return;
        if (header != null) {
            Item h = new Item(SECTION);
            h.label = header;
            info.add(h);
        }
        for (int i = 0; i < rows.size(); i++) {
            rows.get(i).position = i;
            rows.get(i).count = rows.size();
            info.add(rows.get(i));
        }
    }

    private void notifyItem(Item item) {
        for (Adapter a : adapters) {
            int i = a.lines.indexOf(item);
            if (i >= 0) a.notifyItemChanged(i);
        }
    }

    private final class Adapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {
        final List<Item> lines;

        Adapter(List<Item> lines) {
            this.lines = lines;
        }

        @Override
        public int getItemViewType(int position) {
            return lines.get(position).type;
        }

        @Override
        public int getItemCount() {
            return lines.size();
        }

        @NonNull
        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int type) {
            LayoutInflater inflater = LayoutInflater.from(parent.getContext());
            int layout = type == SECTION ? R.layout.pack_section : type == ICON ? R.layout.pack_icon : R.layout.pack_row;
            return new RecyclerView.ViewHolder(inflater.inflate(layout, parent, false)) {};
        }

        @Override
        public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
            Item item = lines.get(position);
            View v = holder.itemView;
            if (item.type == SECTION) {
                ((TextView) v).setText(item.label);
                return;
            }
            if (item.type == ICON) {
                ((ImageView) v.findViewById(R.id.icon)).setImageResource(item.icon.drawable);
                TextView name = v.findViewById(R.id.name);
                name.setText(item.icon.name);
                v.setContentDescription(item.icon.name);
                return;
            }
            ((ListItemLayout) v).updateAppearance(item.position, item.count);
            ImageView image = v.findViewById(R.id.image);
            image.setVisibility(item.image != null ? View.VISIBLE : View.GONE);
            if (item.image != null) image.setImageDrawable(item.image);
            ((TextView) v.findViewById(R.id.label)).setText(item.label);
            TextView supporting = v.findViewById(R.id.supporting);
            supporting.setVisibility(item.supporting != null ? View.VISIBLE : View.GONE);
            supporting.setText(item.supporting);
            MaterialSwitch toggle = v.findViewById(R.id.toggle);
            toggle.setVisibility(item.toggle != null ? View.VISIBLE : View.GONE);
            View card = v.findViewById(R.id.card);
            if (item.toggle != null) {
                // The row is the switch: its click changes it; the switch itself follows.
                toggle.setOnCheckedChangeListener(null);
                toggle.setChecked(item.toggle);
                toggle.setOnCheckedChangeListener((b, on) -> {
                    if (on != item.toggle) item.click.onClick(b);
                });
            }
            card.setOnClickListener(item.click);
            card.setClickable(item.click != null);
            card.setFocusable(item.click != null);
        }
    }
}
