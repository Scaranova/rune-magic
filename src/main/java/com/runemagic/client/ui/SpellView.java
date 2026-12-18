package com.runemagic.client.ui;

import com.runemagic.engine.Direction;
import com.runemagic.engine.Escapement;
import com.runemagic.engine.PieceDef;
import com.runemagic.engine.RuneRegistry;
import com.runemagic.engine.Spell;
import com.runemagic.engine.SpellCompiler;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/** Draws a compiled spell as a tree of cards: each shape, its elements in their colours, then what its triggers start. */
public final class SpellView {

    private SpellView() {
    }

    public static final int LINK_H = 14;

    /** The synergies at work, one plate each, then what an overcharged wand adds; returns the y under them. */
    public static int links(GuiGraphics g, RuneRegistry reg, java.util.List<com.runemagic.engine.Synergies.Link> links, boolean overcharged, int x, int y, int w) {
        if (overcharged) {
            if (g != null) {
                int h = 2 * LINK_H - 2;
                g.fill(x, y, x + w, y + h, 0xFF3A2208);
                Ui.wash(g, x, y, w, h, Ui.alpha(Ui.GOLD, 0.5));
                Ui.outline(g, x, y, w, h, Ui.time() % 0.6 < 0.3 ? 0xFFFFF0B8 : 0xFFD9A447);
                Ui.icon(g, "bolt", x + 8, y + 6, 0xFFFFF0B8);
                var rules = reg.rules();
                Ui.text(g, Ui.tr("screen.runemagic.ui.overcharged", Math.round(rules.overcharge().getOrDefault("damage", 0.0) * 100)), x + 15, y + 2, 0xFFFFF0B8);
                Ui.text(g, Ui.tr("screen.runemagic.ui.overcharged.cost", Math.round((rules.overchargeCastTime() - 1) * 100), num(rules.overchargeCooldown())),
                        x + 4, y + 14, Ui.SAND);
            }
            y += 2 * LINK_H;
        }
        for (var l : links) {
            if (g != null) {
                g.fill(x, y, x + w, y + 12, 0xFF10201E);
                Ui.wash(g, x, y, w, 12, Ui.alpha(Ui.SYNERGY, 0.28));
                Ui.sign(g, reg.piece(l.runeA()), false, x + 6, y + 6);
                Ui.sign(g, reg.piece(l.runeB()), false, x + 17, y + 6);
                Ui.fitted(g, l.name(), x + 25, y + 2, w - 27, Ui.SYNERGY);
            }
            y += LINK_H;
        }
        return links.isEmpty() && !overcharged ? y : y + 2;
    }

    /** Draws one stage and returns the y under it; with {@code g} null it only measures. */
    public static int stage(GuiGraphics g, RuneRegistry reg, Spell.Stage stage, int x, int y, int w) {
        for (Spell.Effect e : stage.effects()) y = effect(g, reg, e, x, y, w) + 4;
        return y;
    }

    private static int effect(GuiGraphics g, RuneRegistry reg, Spell.Effect e, int x, int y, int w) {
        PieceDef shape = reg.piece(e.shapeId());
        int top = y;
        if (g != null) {
            int bottom = body(null, reg, e, x, y + 20, w);
            Ui.round(g, x, top, w, bottom - top, 0xFF1A1418);
            Ui.outline(g, x, top, w, bottom - top, 0xFF6B4420);
            Ui.rune(g, shape, x + 11, y + 10, Ui.time() * 2, false, 1);
            Component rpm = Ui.tr("screen.runemagic.ui.rpm", num(e.rpm()));
            Ui.right(g, rpm, x + w - 5, y + 6, Ui.SAND);
            Ui.fitted(g, name(shape, e.shapeId()), x + 22, y + 6, w - 30 - Ui.width(rpm), Ui.color(shape));
        }
        return body(g, reg, e, x, y + 20, w);
    }

    private static int body(GuiGraphics g, RuneRegistry reg, Spell.Effect e, int x, int y, int w) {
        y = stats(g, e.stats(), x + 6, y, w - 10);
        for (Spell.ElementEffect el : e.elements()) {
            PieceDef d = reg.piece(el.elementId());
            int c = Ui.color(d), top = y + 1;
            int end = stats(null, el.stats(), x + 10, top + 12, w - 14);
            if (g != null) {
                Ui.wash(g, x + 4, top, w - 8, end - top, Ui.alpha(c, 0.24));
                g.fill(x + 4, top, x + 6, end, c);
                Ui.sign(g, d, false, x + 13, top + 6);
                MutableComponent n = Ui.body(name(d, el.elementId()) + (el.count() > 1 ? " ×" + el.count() : ""));
                Ui.text(g, n, x + 20, top + 2, c);
                boolean cw = el.polarity() == Direction.CW;
                Ui.icon(g, cw ? "turn_cw" : "turn_ccw", x + 28 + Ui.width(n), top + 6, cw ? Ui.CW : Ui.CCW);
            }
            y = stats(g, el.stats(), x + 10, top + 12, w - 14) + 1;
        }
        for (Spell.Trigger t : e.triggers()) {
            PieceDef d = reg.piece(t.triggerId());
            int c = Ui.color(d);
            y += 2;
            int from = y + 9;
            if (g != null) {
                Ui.sign(g, d, false, x + 9, y + 5);
                MutableComponent n = Ui.body(name(d, t.triggerId()));
                Ui.text(g, n, x + 17, y + 1, c);
                Ui.rule(g, x + 20 + Ui.width(n), y + 5, w - 24 - Ui.width(n), c);
            }
            if (t.type().equals(Escapement.TYPE)) {
                if (g != null) Ui.fitted(g, net.minecraft.client.resources.language.I18n.get(t.stat(Escapement.FROM_WAND, 0) > 0
                        ? "screen.runemagic.ui.beats.wand" : "screen.runemagic.ui.beats.impact"), x + 17, y + 11, w - 20, Ui.CREAM);
                y = stats(g, t.stats(), x + 17, y + 20, w - 20) - 12;
            }
            y = stage(g, reg, t.stage(), x + 12, y + 12, w - 12);
            if (g != null) g.fill(x + 8, from + 2, x + 9, y - 6, Ui.alpha(c, 0.7));
        }
        return y + 3;
    }

    /** Numbers side by side, as many to a line as fit. */
    private static int stats(GuiGraphics g, Map<String, Double> stats, int x, int y, int w) {
        if (stats.isEmpty()) return y;
        int cx = 0;
        for (Map.Entry<String, Double> s : new TreeMap<>(stats).entrySet()) {
            if (s.getKey().startsWith("fx_") || s.getKey().equals(Escapement.FROM_WAND) || s.getKey().equals(SpellCompiler.GROWTH)) continue;
            Component label = Ui.body(label(s.getKey())), value = Ui.body(value(s.getKey(), s.getValue()));
            int lw = Ui.width(label), vw = Ui.width(value), need = lw + 3 + vw;
            if (cx > 0 && cx + need > w) {
                cx = 0;
                y += 9;
            }
            if (g != null) {
                Ui.text(g, label, x + cx, y, Ui.SAND);
                Ui.text(g, value, x + cx + lw + 3, y, Ui.CREAM);
            }
            cx += need + 7;
        }
        return y + 10;
    }

    private static String name(PieceDef d, String id) {
        return d == null ? id : spaced(d.name());
    }

    /** "OnHit" as "On Hit". */
    public static String spaced(String name) {
        return name.replaceAll("(?<=[a-z])(?=[A-Z])", " ");
    }

    static String label(String key) {
        String k = key.replaceAll("_(seconds|ticks|degrees|factor)$", "").replace('_', ' ');
        return k.isEmpty() ? key : Character.toUpperCase(k.charAt(0)) + k.substring(1);
    }

    static String value(String key, double v) {
        if (key.endsWith("_seconds")) return num(v) + " s";
        if (key.endsWith("_ticks")) return String.format(Locale.ROOT, "%.2f", v / 20).replaceAll("\\.?0+$", "") + " s";
        if (key.endsWith("_degrees")) return num(v) + "°";
        if (key.endsWith("slow") || key.equals("echo_strength") || key.endsWith("_factor")) return Math.round(v * 100) + " %";
        return num(v);
    }

    public static String num(double v) {
        return Math.abs(v - Math.rint(v)) < 0.05 ? Long.toString(Math.round(v)) : String.format(Locale.ROOT, "%.1f", v);
    }
}
