package com.runemagic.client.vfx.setpiece;

import com.runemagic.ItemIds;
import com.runemagic.RuneData;
import com.runemagic.client.post.ScreenFx;
import com.runemagic.engine.Grid;
import com.runemagic.vfx.FxBarrage;
import net.minecraft.world.phys.Vec3;
import com.runemagic.vfx.CastFx;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The massive set pieces (docs/VFX-PASS2.md section 7), picked on the client with no wire change: the grid held, and
 * the cells the cast packet carries, are compared with the synced massive templates. A grid of the player's own gets the
 * family piece of its main element.
 */
public final class SetPieces {

    private static final Map<String, Piece> PIECES = new HashMap<>();

    private SetPieces() {
    }

    public static void register() {
        if (!PIECES.isEmpty()) return;
        HeatPieces.add(PIECES);
        ColdPieces.add(PIECES);
        SpiritPieces.add(PIECES);
    }

    /** The massive template this wand's grid is, or null. */
    public static String match(String wandId, Grid grid) {
        for (RuneData.Template t : RuneData.clientExtras().templates()) {
            if (!t.massive() || !t.wand().equals(wandId)) continue;
            Grid g = parse(t);
            if (g != null && g.width() == grid.width() && g.height() == grid.height() && g.cells().equals(grid.cells())) return t.id();
        }
        return null;
    }

    /** The massive template a released cast is, by its runes and where they sit, or null. */
    public static String match(List<CastFx.Cell> cells) {
        Set<String> have = new HashSet<>();
        for (CastFx.Cell c : cells) {
            if (!c.piece().equals(Grid.CORE_ID)) have.add(c.row() + "," + c.col() + "," + c.piece());
        }
        for (RuneData.Template t : RuneData.clientExtras().templates()) {
            if (!t.massive()) continue;
            Grid g = parse(t);
            if (g == null) continue;
            Set<String> want = new HashSet<>();
            for (int i = 0; i < g.cells().size(); i++) {
                String id = g.cells().get(i);
                if (id != null && !id.isEmpty() && !id.equals(Grid.CORE_ID)) want.add(i / g.width() + "," + i % g.width() + "," + id);
            }
            if (want.equals(have)) return t.id();
        }
        return null;
    }

    private static Grid parse(RuneData.Template t) {
        try {
            return Grid.parse(String.join("\n", t.grid()), ItemIds.MOD);
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** The template's id without its namespace. */
    public static String name(String id) {
        return id == null ? "" : id.substring(id.indexOf(':') + 1);
    }

    private static Piece piece(Show s) {
        Piece p = PIECES.get(name(s.id));
        return p != null ? p : Family.of(s.element);
    }

    /** The element of a named set piece, or {@code fallback} for a family one. */
    public static String element(String id, String fallback) {
        Piece p = PIECES.get(name(id));
        return p != null ? p.element : fallback;
    }

    // ---- the set piece's own parts, called by the spine ----

    public static void cast(Show s) {
        piece(s).cast.accept(s);
    }

    public static void barrage(Show s, FxBarrage b) {
        piece(s).barrage.accept(s, b);
    }

    /** The first hit: the piece's own picture and its signature screen filter. */
    public static void impact(Show s, Vec3 at) {
        Piece p = piece(s);
        for (ScreenFx.Filter f : p.signature) ScreenFx.play(f, 1, 30, s.tone.rgb(), at, s.source());
        p.impact.accept(s, at);
    }

    /** The second beat; a piece with none of its own repeats its element at massive size. */
    public static void echo(Show s, Vec3 at) {
        Piece p = piece(s);
        if (p.echo != null) p.echo.accept(s, at);
        else Family.of(s.element).impact.accept(s, at);
    }
}
