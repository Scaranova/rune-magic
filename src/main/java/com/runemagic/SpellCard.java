package com.runemagic;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/**
 * A spell written on a card: the grid and the wand spec it was written from (the card casts with that wand's
 * capacity and RPM).
 */
public record SpellCard(String wand, WandGrid grid) {

    public static final Codec<SpellCard> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.fieldOf("wand").forGetter(SpellCard::wand),
            WandGrid.CODEC.fieldOf("grid").forGetter(SpellCard::grid)
    ).apply(i, SpellCard::new));

    public static final StreamCodec<ByteBuf, SpellCard> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.stringUtf8(128), SpellCard::wand,
            WandGrid.STREAM_CODEC, SpellCard::grid,
            SpellCard::new);
}
