package com.runemagic;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * The pages of a Grimoire that are not open, and which one is ({@code current}). The open page's grid is the wand's own
 * grid component, so everything that reads a wand's grid reads the open page; its entry here is empty.
 */
public record GrimoirePages(int current, List<Page> pages) {

    public static final int COUNT = 4;

    /** One closed page: its grid, and whether a creative player put runes in it for free (they are never given back). */
    public record Page(Optional<WandGrid> grid, boolean creative) {
        public static final Page EMPTY = new Page(Optional.empty(), false);
        static final Codec<Page> CODEC = RecordCodecBuilder.create(i -> i.group(
                WandGrid.CODEC.optionalFieldOf("grid").forGetter(Page::grid),
                Codec.BOOL.optionalFieldOf("creative", false).forGetter(Page::creative)).apply(i, Page::new));
        static final StreamCodec<ByteBuf, Page> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.optional(WandGrid.STREAM_CODEC), Page::grid, ByteBufCodecs.BOOL, Page::creative, Page::new);
    }

    public static final GrimoirePages NEW = new GrimoirePages(0, List.of());

    public static final Codec<GrimoirePages> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.intRange(0, COUNT - 1).fieldOf("current").forGetter(GrimoirePages::current),
            Page.CODEC.listOf().fieldOf("pages").forGetter(GrimoirePages::pages)).apply(i, GrimoirePages::new));
    public static final StreamCodec<ByteBuf, GrimoirePages> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, GrimoirePages::current,
            Page.STREAM_CODEC.apply(ByteBufCodecs.list(COUNT)), GrimoirePages::pages, GrimoirePages::new);

    /** Always {@link #COUNT} pages. */
    public GrimoirePages {
        List<Page> p = new ArrayList<>(pages.subList(0, Math.min(COUNT, pages.size())));
        while (p.size() < COUNT) p.add(Page.EMPTY);
        pages = List.copyOf(p);
        current = Math.max(0, Math.min(COUNT - 1, current));
    }

    /** Closes the open page as {@code open} and opens page {@code to}. */
    GrimoirePages turn(int to, Page open) {
        List<Page> p = new ArrayList<>(pages);
        p.set(current, open);
        p.set(to, Page.EMPTY);
        return new GrimoirePages(to, p);
    }
}
