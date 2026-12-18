package com.runemagic;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.runemagic.engine.Grid;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** The grid as stored on a wand (data component) and sent by the client: piece ids, "" for an empty cell. */
public record WandGrid(int width, int height, List<String> cells, List<Integer> polished) {

    public static final int MAX_SIDE = 8;

    public static final Codec<WandGrid> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.intRange(1, MAX_SIDE).fieldOf("width").forGetter(WandGrid::width),
            Codec.intRange(1, MAX_SIDE).fieldOf("height").forGetter(WandGrid::height),
            Codec.STRING.listOf().fieldOf("cells").forGetter(WandGrid::cells),
            Codec.INT.listOf().optionalFieldOf("polished", List.of()).forGetter(WandGrid::polished)
    ).apply(i, WandGrid::new));

    public static final StreamCodec<ByteBuf, WandGrid> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, WandGrid::width,
            ByteBufCodecs.VAR_INT, WandGrid::height,
            ByteBufCodecs.stringUtf8(128).apply(ByteBufCodecs.list(MAX_SIDE * MAX_SIDE)), WandGrid::cells,
            ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list(MAX_SIDE * MAX_SIDE)), WandGrid::polished,
            WandGrid::new);

    public WandGrid {
        cells = List.copyOf(cells);
        polished = List.copyOf(polished);
    }

    /** A grid with no polished runes. */
    public WandGrid(int width, int height, List<String> cells) {
        this(width, height, cells, List.of());
    }

    /** Well-formed: sane size and one entry per cell. Anything else from a client is rejected. */
    public boolean valid() {
        if (width < 1 || height < 1 || width > MAX_SIDE || height > MAX_SIDE || cells.size() != width * height) return false;
        // Only a cell holding a rune can be flagged as polished.
        for (int i : polished) {
            if (i < 0 || i >= cells.size() || cells.get(i).isEmpty() || cells.get(i).equals(Grid.CORE_ID)) return false;
        }
        return true;
    }

    public Grid toGrid() {
        List<String> c = new ArrayList<>(cells.size());
        for (String s : cells) c.add(s == null || s.isEmpty() ? null : s);
        return new Grid(width, height, c, Set.copyOf(new java.util.HashSet<>(polished)));
    }

    public static WandGrid of(Grid g) {
        List<String> c = new ArrayList<>(g.cells().size());
        for (String s : g.cells()) c.add(s == null ? "" : s);
        return new WandGrid(g.width(), g.height(), c, List.copyOf(g.polished()));
    }
}
