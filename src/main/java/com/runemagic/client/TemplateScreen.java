package com.runemagic.client;

import com.runemagic.RuneData;
import com.runemagic.client.ui.SpellView;
import com.runemagic.client.ui.Ui;
import com.runemagic.client.ui.UiButton;
import com.runemagic.client.ui.UiScreen;
import com.runemagic.engine.CompileResult;
import com.runemagic.engine.Grid;
import com.runemagic.engine.GridDiff;
import com.runemagic.engine.PieceDef;
import com.runemagic.engine.RuneRegistry;
import com.runemagic.engine.Spell;
import com.runemagic.engine.SpellCompiler;
import com.runemagic.engine.WandSpec;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.sounds.SoundEvents;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.ToIntFunction;

/**
 * One wand's starter templates: a list on the left, the pointed one's grid and story on the right. Picking a row only
 * loads its grid into the editor; the runes are taken when the player saves, by the server's usual check. Rows the
 * player lacks runes for are greyed out.
 */
final class TemplateScreen extends UiScreen {

    private record Row(RuneData.Template template, Grid grid, int stress, int capacity, Map<String, Integer> missing,
                       PieceDef sign, String haystack) {
    }

    private record Chip(String role, Component label, int x, int w) {
    }

    private final Screen parent;
    private final Consumer<Grid> pick;
    private final RuneRegistry registry;
    /** The wand whose slots the picture shows (walls left out). */
    private final WandSpec spec;
    private final List<Row> all = new ArrayList<>();
    private final List<Chip> chips = new ArrayList<>();
    private List<Row> shown = List.of();
    /** The row the right side tells about: the last one pointed at. */
    private Row open;
    private String role = "", query = "";
    private double scroll, scrollShown, words, wordsShown;
    /** How far the open template's words can scroll. */
    private int wordsOver;
    private int left, top, listW, listH, rowH = 24, cardX, cardW, searchW;

    TemplateScreen(Screen parent, RuneRegistry registry, WandSpec spec, List<RuneData.Template> templates, Grid saved,
                   ToIntFunction<String> held, boolean free, Consumer<Grid> pick) {
        super(Component.translatable("screen.runemagic.wand.templates"));
        this.parent = parent;
        this.pick = pick;
        this.registry = registry;
        this.spec = spec;
        for (RuneData.Template t : templates) {
            Grid g = Grid.parse(String.join("\n", t.grid()), "runemagic");
            CompileResult r = new SpellCompiler(registry).compile(g, spec);
            PieceDef sign = null;
            if (r.ok() && !r.spell().effects().isEmpty()) {
                Spell.Effect first = r.spell().effects().get(0);
                sign = registry.piece(first.elements().isEmpty() ? first.shapeId() : first.elements().get(0).elementId());
            }
            all.add(new Row(t, g, r.stress(), r.capacity(), free ? Map.of() : GridDiff.missing(saved, g, held), sign,
                    (t.name() + '\n' + t.text() + '\n' + t.lore()).toLowerCase(Locale.ROOT)));
        }
    }

    @Override
    protected void layout() {
        int total = Math.min(470, width - 8);
        left = (width - total) / 2 + 8;
        cardW = Math.max(170, total * 43 / 100);
        cardX = (width + total) / 2 - cardW;
        listW = cardX - 3 - left - 8;
        top = 58;
        listH = height - 37 - top;
        chips.clear();
        List<String> roles = new ArrayList<>(List.of(""));
        all.stream().map(r -> r.template.role()).filter(r -> !r.isEmpty()).distinct().sorted().forEach(roles::add);
        int need = 0;
        for (String r : roles) need += Ui.width(Ui.body(roleName(r))) + 13;
        searchW = Math.max(78, Math.min(130, total - need - 8));
        int pad = Math.max(2, Math.min(10, (total - searchW - 8 - need) / roles.size() + 10)), x = (width + total) / 2;
        for (int i = roles.size() - 1; i >= 0; i--) {
            Component label = Ui.body(roleName(roles.get(i)));
            int w = Ui.width(label) + pad;
            x -= w;
            chips.add(new Chip(roles.get(i), label, x, w));
            x -= 3;
        }
        EditBox search = new EditBox(font, left + 5, 36, searchW - 16, 10, Component.translatable("screen.runemagic.templates.search"));
        search.setBordered(false);
        search.setFormatter((s, i) -> Ui.body(s).getVisualOrderText());
        search.setHint(Ui.tr("screen.runemagic.templates.search").withColor(Ui.DIM & 0xFFFFFF));
        search.setTextColor(Ui.CREAM & 0xFFFFFF);
        search.setValue(query);
        search.setResponder(s -> {
            query = s;
            scroll = 0;
            filter();
        });
        addRenderableWidget(search);
        addRenderableWidget(new UiButton(width / 2 - 50, height - 24, 100, 20, CommonComponents.GUI_BACK, "back", b -> onClose()));
        setInitialFocus(search);
        filter();
    }

    private static Component roleName(String role) {
        return Component.translatable("template.runemagic.role." + (role.isEmpty() ? "all" : role));
    }

    private void filter() {
        String q = query.strip().toLowerCase(Locale.ROOT);
        shown = all.stream().filter(r -> (role.isEmpty() || role.equals(r.template.role())) && r.haystack.contains(q)).toList();
        if (!shown.contains(open)) open = shown.isEmpty() ? null : shown.get(0);
        clampScroll();
    }

    private void clampScroll() {
        scroll = Math.max(0, Math.min(scroll, shown.size() * rowH - listH));
    }

    private Row rowAt(double mx, double my) {
        if (mx < left || mx >= left + listW || my < top || my >= top + listH) return null;
        int i = (int) ((my - top + scrollShown) / rowH);
        return i >= 0 && i < shown.size() ? shown.get(i) : null;
    }

    private Chip chipAt(double mx, double my) {
        if (my < 32 || my >= 47) return null;
        for (Chip c : chips) if (mx >= c.x && mx < c.x + c.w) return c;
        return null;
    }

    @Override
    protected boolean scroll(double mx, double my, double by) {
        if (mx >= cardX) {
            words = Math.max(0, Math.min(wordsOver, words - by * 18));
            return true;
        }
        scroll -= by * rowH;
        clampScroll();
        return true;
    }

    @Override
    protected boolean click(double mx, double my, int button) {
        Chip chip = button == 0 ? chipAt(mx, my) : null;
        if (chip != null) {
            role = chip.role;
            scroll = 0;
            filter();
            Ui.sound(SoundEvents.COPPER_HIT, 1.7f, 0.5f);
            return true;
        }
        Row row = rowAt(mx, my);
        if (button != 0 || row == null) return false;
        if (row.missing.isEmpty()) {
            pick.accept(row.grid);
            Ui.sound(SoundEvents.COPPER_PLACE, 1.2f, 0.8f);
            Ui.sound(SoundEvents.AMETHYST_BLOCK_CHIME, 1.1f, 0.8f);
            onClose();
        } else {
            Ui.sound(SoundEvents.COPPER_GRATE_HIT, 0.6f, 0.6f);
        }
        return true;
    }

    @Override
    protected void paint(GuiGraphics g, int mx, int my, float partial) {
        Component name = Component.literal(spec.name()).append(": ").append(title);
        int pw = Math.max(170, font.width(name) + 70);
        Ui.plaque(g, (width - pw) / 2, 4, pw);
        Ui.engraved(g, name, width / 2f, 10, 0xFF3A2208);
        // search and roles
        g.fill(left - 8, 32, left - 8 + searchW, 47, 0xFF120C0A);
        Ui.outline(g, left - 8, 32, searchW, 15, 0xFFA8742F);
        Ui.icon(g, "lens", left - 1, 40, Ui.GOLD);
        Chip hot = chipAt(mx, my);
        for (Chip c : chips) {
            boolean on = c.role.equals(role);
            Ui.plate(g, on ? "button_lit" : c == hot ? "button_hover" : "button", 24, 20, 4, 5, c.x, 32, c.w, 15, -1);
            int tx = c.x + (c.w - Ui.width(c.label) + 1) / 2;
            if (on) g.drawString(font, c.label, tx, 36, 0xFF3A2208, false);
            else Ui.text(g, c.label, tx, 36, c == hot ? 0xFFFFF0C4 : Ui.CREAM);
        }
        int bottom = top + listH + 8;
        Ui.panel(g, left - 8, top - 8, listW + 16, bottom - top + 8, false);
        Ui.panel(g, cardX, top - 8, cardW, bottom - top + 8, true);

        Row over = rowAt(mx, my);
        if (over != null && over != open) {
            open = over;
            words = wordsShown = 0;
        }
        scrollShown += (scroll - scrollShown) * 0.3;
        clip(g, left, top, left + listW, top + listH);
        for (int i = 0; i < shown.size(); i++) {
            int y = top + i * rowH - (int) Math.round(scrollShown);
            if (y + rowH > top && y < top + listH) row(g, shown.get(i), y, shown.get(i) == over, i);
        }
        g.disableScissor();
        scrollBar(g, left + listW - 4, top, listH, scrollShown, shown.size() * rowH);
        if (shown.isEmpty()) Ui.centered(g, Ui.tr("screen.runemagic.templates.none"), left + listW / 2f, top + 12, Ui.SAND);
        if (open != null) card(g, open, cardX + 9, top + 1, cardW - 22, bottom - 8);
    }

    private void row(GuiGraphics g, Row row, int y, boolean hover, int i) {
        boolean ok = row.missing.isEmpty();
        int tone = Ui.color(row.sign);
        int w = listW - 6, h = rowH - 1;
        g.fill(left, y, left + w, y + h, 0xFF1A110C);
        g.fill(left + 1, y + 1, left + w - 1, y + h - 1, hover ? 0xFF5A4030 : row == open ? 0xFF4A3426 : 0xFF2E211A);
        g.fill(left + 1, y + 1, left + w - 1, y + 2, hover ? 0xFF7A5A42 : 0xFF453226);
        if (row.template.massive()) Ui.wash(g, left + 1, y + 1, w - 2, h - 2, Ui.alpha(tone, 0.3));
        if (hover || row == open) Ui.outline(g, left, y, w, h, hover ? 0xFFFFE39A : 0xFFA8742F);
        Ui.image(g, "shelf", left + 3, y + 3, 18, 18, -1);
        Ui.rune(g, row.sign, left + 12, y + 12, hover ? Ui.time() * 4 : 0, false, ok ? 1 : 0.45f);
        Component stress = Ui.body(String.valueOf(row.stress));
        int right = left + w - 5;
        Ui.right(g, stress, right, y + 4, ok ? Ui.SAND : Ui.DIM);
        String name = row.template.name();
        int room = w - 34 - Ui.width(stress) - (row.template.massive() ? 13 : 0);
        Ui.fitted(g, name, left + 25, y + 4, room, ok ? 0xFFFFFFFF : 0xFFB5A898);
        if (row.template.massive()) Ui.icon(g, "star", left + 31 + Math.min(room, font.width(name)), y + 8, ok ? Ui.GOLD : Ui.DIM);
        Component role = roleName(row.template.role());
        Ui.text(g, role, left + 25, y + 13, ok ? tone : Ui.DIM);
        if (!ok) {
            int n = row.missing.values().stream().mapToInt(v -> v).sum();
            Component need = Ui.tr("screen.runemagic.templates.missing_count", n);
            if (Ui.width(need) + Ui.width(role) + 34 <= w) Ui.right(g, need, right, y + 13, Ui.RED);
        }
    }

    /** The pointed template: its grid, what it does, and the runes still missing. */
    private void card(GuiGraphics g, Row row, int x, int y, int w, int bottom) {
        RuneData.Template t = row.template;
        int tone = Ui.color(row.sign);
        Component name = Ui.title(t.name());
        Ui.fitted(g, t.name(), x, y, w - 14, tone);
        Ui.rule(g, x, y + 10, w, tone);
        if (t.massive()) Ui.icon(g, "star", x + Ui.width(name) + 8, y + 4, Ui.GOLD);
        y += 15;
        Component text = Ui.body(t.text()), lore = Ui.body(t.lore()).withStyle(s -> s.withItalic(true)), teaches = Ui.body(t.teaches());
        int tellH = Ui.wrapped(null, text, 0, 0, w, 0) + (t.lore().isEmpty() ? 0 : Ui.wrapped(null, lore, 0, 0, w, 0) + 3)
                + (t.teaches().isEmpty() ? 0 : Ui.wrapped(null, teaches, 0, 0, w, 0) + 3);
        // the picture takes what the words leave; the runes still missing stand beside it
        boolean lacks = !row.missing.isEmpty();
        int cell = w - (lacks ? 70 : 0) >= 18 * spec.width() && bottom - y - Math.min(tellH, 45) - 6 >= 18 * spec.height() ? 18 : 12;
        int pw = cell * spec.width(), px = lacks ? x : x + (w - pw) / 2, tall = cell * spec.height();
        Ui.wandPicture(g, registry, spec, row.grid, px, y, cell);
        if (!row.missing.isEmpty()) {
            int mx = px + pw + 5, right = x + w;
            for (FormattedCharSequence l : font.split(Ui.tr("screen.runemagic.ui.short"), right - mx)) {
                g.drawString(font, l, mx, y, Ui.RED, true);
                y += 9;
                tall -= 9;
            }
            int at = mx + 8, line = y + 10;
            for (Map.Entry<String, Integer> m : row.missing.entrySet()) {
                Component n = Ui.body("×" + m.getValue());
                int need = 9 + Ui.width(n);
                if (at + need > right) {
                    at = mx + 8;
                    line += 17;
                    if (line + 8 > y + tall) break;
                }
                Ui.rune(g, registry.piece(GridDiff.pieceId(m.getKey())), at, line, 0, GridDiff.isPolished(m.getKey()), 1);
                Ui.text(g, n, at + 9, line - 3, 0xFFFFB4A6);
                at += need + 10;
            }
        }
        y += tall + 5;
        int from = y, room = bottom - y;
        wordsOver = Math.max(0, tellH - room);
        wordsShown += (Math.min(words, wordsOver) - wordsShown) * 0.3;
        clip(g, x - 2, from - 1, x + w + 2, bottom + 1);
        y -= (int) Math.round(wordsShown);
        y += Ui.wrapped(g, text, x, y, w, Ui.CREAM) + 3;
        if (!t.teaches().isEmpty()) y += Ui.wrapped(g, teaches, x, y, w, Ui.GOLD) + 3;
        if (!t.lore().isEmpty()) Ui.wrapped(g, lore, x, y, w, Ui.SAND);
        if (wordsOver - wordsShown > 1) Ui.sink(g, x, bottom - 8, w, 8);
        g.disableScissor();
        scrollBar(g, x + w + 2, from, room, wordsShown, tellH);
    }

    @Override
    public void onClose() {
        minecraft.setScreen(parent);
    }
}
