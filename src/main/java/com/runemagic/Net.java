package com.runemagic;

import com.runemagic.engine.Cell;
import com.runemagic.engine.GridDiff;
import com.runemagic.engine.Grid;
import com.runemagic.engine.RuneRegistry;
import com.runemagic.engine.WandSpec;
import com.runemagic.vfx.FxBundle;
import com.runemagic.vfx.TrapFx;
import io.netty.buffer.ByteBuf;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Unit;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.OnDatapackSyncEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Network: the server sends rune data; the client sends only a grid layout, which the server checks. */
public final class Net {

    private Net() {
    }

    private static final StreamCodec<ByteBuf, Map<String, String>> STRING_MAP =
            ByteBufCodecs.map(HashMap::new, ByteBufCodecs.STRING_UTF8, ByteBufCodecs.stringUtf8(65536));

    /** S2C: the server's datapack JSON for runes, wands and rules. */
    public record SyncRunes(Map<String, String> pieces, Map<String, String> wands, String rules,
                            Map<String, String> refills, Map<String, String> extra) implements CustomPacketPayload {
        public static final Type<SyncRunes> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(ItemIds.MOD, "sync_runes"));
        public static final StreamCodec<ByteBuf, SyncRunes> CODEC = StreamCodec.composite(
                STRING_MAP, SyncRunes::pieces,
                STRING_MAP, SyncRunes::wands,
                ByteBufCodecs.stringUtf8(65536), SyncRunes::rules,
                STRING_MAP, SyncRunes::refills,
                STRING_MAP, SyncRunes::extra,
                SyncRunes::new);

        @Override
        public Type<SyncRunes> type() {
            return TYPE;
        }
    }

    /** C2S: the grid the player wants in the wand held in {@code hand}. Layout only; no numbers. */
    public record SetGrid(boolean offHand, int page, WandGrid grid) implements CustomPacketPayload {
        public static final Type<SetGrid> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(ItemIds.MOD, "set_grid"));
        public static final StreamCodec<ByteBuf, SetGrid> CODEC = StreamCodec.composite(
                ByteBufCodecs.BOOL, SetGrid::offHand,
                ByteBufCodecs.VAR_INT, SetGrid::page,
                WandGrid.STREAM_CODEC, SetGrid::grid,
                SetGrid::new);

        @Override
        public Type<SetGrid> type() {
            return TYPE;
        }
    }

    /** C2S: turn the Grimoire held in that hand to a page. */
    public record SelectPage(boolean offHand, int page) implements CustomPacketPayload {
        public static final Type<SelectPage> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(ItemIds.MOD, "select_page"));
        public static final StreamCodec<ByteBuf, SelectPage> CODEC = StreamCodec.composite(
                ByteBufCodecs.BOOL, SelectPage::offHand, ByteBufCodecs.VAR_INT, SelectPage::page, SelectPage::new);

        @Override
        public Type<SelectPage> type() {
            return TYPE;
        }
    }

    /** S2C, to the caster only: a massive cast happened. Cosmetic; the client may ignore it. */
    public record Cinematic(Vec3 aim, List<Vec3> keyMoments) implements CustomPacketPayload {
        public static final Type<Cinematic> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(ItemIds.MOD, "cinematic"));
        private static final StreamCodec<ByteBuf, Vec3> VEC3 = StreamCodec.composite(
                ByteBufCodecs.DOUBLE, v -> v.x,
                ByteBufCodecs.DOUBLE, v -> v.y,
                ByteBufCodecs.DOUBLE, v -> v.z,
                Vec3::new);
        public static final StreamCodec<ByteBuf, Cinematic> CODEC = StreamCodec.composite(
                VEC3, Cinematic::aim,
                VEC3.apply(ByteBufCodecs.list(16)), Cinematic::keyMoments,
                Cinematic::new);

        @Override
        public Type<Cinematic> type() {
            return TYPE;
        }
    }

    /** S2C, to the caster only: a hold for a cinematic cast began (counted only: the camera waits for the release). */
    public record CinematicCharge(int chargeTicks) implements CustomPacketPayload {
        public static final Type<CinematicCharge> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(ItemIds.MOD, "cinematic_charge"));
        public static final StreamCodec<ByteBuf, CinematicCharge> CODEC = ByteBufCodecs.VAR_INT.map(CinematicCharge::new, CinematicCharge::chargeTicks);

        @Override
        public Type<CinematicCharge> type() {
            return TYPE;
        }
    }

    /** S2C: the player was tagged in PvP while a cinematic of theirs ran or was coming: back to their own view at once. */
    public record CinematicStop() implements CustomPacketPayload {
        public static final CinematicStop INSTANCE = new CinematicStop();
        public static final Type<CinematicStop> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(ItemIds.MOD, "cinematic_stop"));
        public static final StreamCodec<ByteBuf, CinematicStop> CODEC = StreamCodec.unit(INSTANCE);

        @Override
        public Type<CinematicStop> type() {
            return TYPE;
        }
    }

    public static void register(RegisterPayloadHandlersEvent event) {
        var r = event.registrar("1");
        r.playToClient(SyncRunes.TYPE, SyncRunes.CODEC, (p, ctx) -> ctx.enqueueWork(() ->
                RuneData.acceptFromServer(new RuneData.Raw(p.pieces(), p.wands(), p.rules().isEmpty() ? null : p.rules(), p.refills(), p.extra()))));
        r.playToClient(Cinematic.TYPE, Cinematic.CODEC, (p, ctx) -> ctx.enqueueWork(() ->
                ClientHooks.playCinematic(p.aim(), p.keyMoments())));
        r.playToClient(CinematicCharge.TYPE, CinematicCharge.CODEC, (p, ctx) -> ctx.enqueueWork(() ->
                ClientHooks.chargeCinematic(p.chargeTicks())));
        r.playToClient(CinematicStop.TYPE, CinematicStop.CODEC, (p, ctx) -> ctx.enqueueWork(ClientHooks::stopCinematic));
        r.playToClient(com.runemagic.vfx.ChargeFx.TYPE, com.runemagic.vfx.ChargeFx.CODEC,
                (p, ctx) -> ctx.enqueueWork(() -> ClientHooks.charge(p)));
        r.playToClient(FxBundle.TYPE, FxBundle.CODEC, (p, ctx) -> ctx.enqueueWork(() -> ClientHooks.fx(p)));
        r.playToClient(TrapFx.TYPE, TrapFx.CODEC, (p, ctx) -> ctx.enqueueWork(() -> ClientHooks.trapFx(p)));
        r.playToClient(com.runemagic.vfx.FxBarrage.TYPE, com.runemagic.vfx.FxBarrage.CODEC,
                (p, ctx) -> ctx.enqueueWork(() -> ClientHooks.barrage(p)));
        r.playToClient(com.runemagic.vfx.FxPillar.TYPE, com.runemagic.vfx.FxPillar.CODEC,
                (p, ctx) -> ctx.enqueueWork(() -> ClientHooks.pillar(p)));
        r.playToClient(com.runemagic.vfx.FxZenith.TYPE, com.runemagic.vfx.FxZenith.CODEC,
                (p, ctx) -> ctx.enqueueWork(() -> ClientHooks.zenith(p)));
        r.playToClient(com.runemagic.vfx.FxWell.TYPE, com.runemagic.vfx.FxWell.CODEC,
                (p, ctx) -> ctx.enqueueWork(() -> ClientHooks.well(p)));
        r.playToClient(com.runemagic.vfx.FxBounce.TYPE, com.runemagic.vfx.FxBounce.CODEC,
                (p, ctx) -> ctx.enqueueWork(() -> ClientHooks.bounce(p)));
        r.playToServer(SelectPage.TYPE, SelectPage.CODEC, (p, ctx) -> ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer sp) GrimoireItem.request(sp, p.offHand() ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND, p.page());
        }));
        r.playToServer(SetGrid.TYPE, SetGrid.CODEC, (p, ctx) -> ctx.enqueueWork(() -> {
            if (!(ctx.player() instanceof ServerPlayer sp)) return;
            InteractionHand hand = p.offHand() ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
            ItemStack held = sp.getItemInHand(hand);
            // the page may have turned since that layout was drawn: it must not land on another spell
            if (held.getItem() instanceof GrimoireItem && GrimoireItem.pages(held).current() != p.page()) {
                refuse(sp, "The page turned: that layout was not saved");
                return;
            }
            applyGrid(sp, hand, p.grid());
        }));
    }

    public static void onDatapackSync(OnDatapackSyncEvent event) {
        RuneData.Raw raw = RuneData.serverRaw();
        if (raw == null) return;
        SyncRunes msg = new SyncRunes(raw.pieces(), raw.wands(), raw.rules() == null ? "" : raw.rules(), raw.refills(), raw.extra());
        event.getRelevantPlayers().forEach(p -> PacketDistributor.sendToPlayer(p, msg));
    }

    /**
     * Server side of a grid edit: the wand must be in that hand, the layout must fit the wand, every piece must be a
     * rune item, and the player must own the runes added. Added runes are taken, removed runes are given back.
     */
    public static void applyGrid(ServerPlayer player, InteractionHand hand, WandGrid wanted) {
        ItemStack wand = player.getItemInHand(hand);
        RuneRegistry reg = RuneData.server();
        if (!(wand.getItem() instanceof WandItem wi) || reg == null) return;
        if (player.isUsingItem()) {
            refuse(player, "Finish casting before changing the runes");
            return;
        }
        WandSpec spec = reg.wand(wi.specId());
        if (spec == null || !wanted.valid() || wanted.width() != spec.width() || wanted.height() != spec.height()) {
            refuse(player, "That grid does not fit this wand");
            return;
        }
        Grid next = wanted.toGrid();
        if (!spec.fits(next)) {
            refuse(player, "No slot at " + spec.misplaced(next).get(0) + ": that grid does not fit this wand");
            return;
        }
        String core = next.get(spec.core());
        if (core != null && !core.equals(Grid.CORE_ID)) {
            refuse(player, "The core cell must stay empty");
            return;
        }
        for (int r = 0; r < next.height(); r++) {
            for (int c = 0; c < next.width(); c++) {
                Cell cell = new Cell(r, c);
                String id = next.get(cell);
                if (id == null || cell.equals(spec.core())) continue;
                if (ItemIds.runeItemFor(id) == null || reg.piece(id) == null) {
                    refuse(player, "Unknown rune at " + cell);
                    return;
                }
            }
        }
        Inventory inv = player.getInventory();
        boolean creative = player.getAbilities().instabuild;
        // Runes a creative player placed for free are never given back.
        boolean refund = !creative && !wand.getOrDefault(ModContent.CREATIVE_RUNES.get(), false);
        WandGrid stored = wand.get(ModContent.GRID.get());
        Grid previous = WandItem.grid(wand, spec);
        if (stored != null && stored.valid() && !spec.fits(stored.toGrid())) {
            // The wand changed size or slots (datapack update): the old layout is dropped, but its runes come back.
            if (refund) giveBack(player, GridDiff.delta(stored.toGrid(), Grid.empty(stored.width(), stored.height())));
        }
        Map<String, Integer> delta = GridDiff.delta(previous, next);
        if (!creative) {
            for (Map.Entry<String, Integer> e : delta.entrySet()) {
                if (e.getValue() > 0 && count(inv, e.getKey()) < e.getValue()) {
                    refuse(player, "Missing runes: " + e.getValue() + " x " + (GridDiff.isPolished(e.getKey()) ? "polished " : "")
                            + reg.piece(GridDiff.pieceId(e.getKey())).name());
                    return;
                }
            }
            for (Map.Entry<String, Integer> e : delta.entrySet()) {
                if (e.getValue() > 0) take(inv, e.getKey(), e.getValue());
            }
            if (refund) giveBack(player, delta);
        }
        wand.set(ModContent.GRID.get(), WandGrid.of(next));
        boolean empty = GridDiff.delta(Grid.empty(next.width(), next.height()), next).isEmpty();
        if (empty) wand.remove(ModContent.CREATIVE_RUNES.get());
        else if (creative && delta.values().stream().anyMatch(n -> n > 0)) wand.set(ModContent.CREATIVE_RUNES.get(), true);
        player.containerMenu.broadcastChanges();
    }

    /** The rune item for a piece, or null if the piece has no item (unknown, renamed or removed rune). */
    private static Item runeItem(String pieceId) {
        String path = ItemIds.runeItemFor(pieceId);
        return path == null ? null : BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath(ItemIds.MOD, path));
    }

    /** Gives back every removed rune (negative counts) that still has an item; pieces without one are skipped. */
    private static void giveBack(ServerPlayer player, Map<String, Integer> delta) {
        for (Map.Entry<String, Integer> e : delta.entrySet()) {
            Item item = e.getValue() < 0 ? runeItem(GridDiff.pieceId(e.getKey())) : null;
            if (item == null) continue;
            ItemStack back = new ItemStack(item, -e.getValue());
            if (GridDiff.isPolished(e.getKey())) back.set(ModContent.POLISHED.get(), Unit.INSTANCE);
            if (!player.getInventory().add(back)) player.drop(back, false);
        }
    }

    /** A stack of exactly this rune: right item, and polished if and only if the key is. */
    private static boolean matches(ItemStack stack, String key) {
        Item item = runeItem(GridDiff.pieceId(key));
        return item != null && stack.is(item) && stack.has(ModContent.POLISHED.get()) == GridDiff.isPolished(key);
    }

    private static int count(Inventory inv, String key) {
        int n = 0;
        for (int i = 0; i < inv.getContainerSize(); i++) {
            if (matches(inv.getItem(i), key)) n += inv.getItem(i).getCount();
        }
        return n;
    }

    private static void take(Inventory inv, String key, int count) {
        for (int i = 0; i < inv.getContainerSize() && count > 0; i++) {
            ItemStack s = inv.getItem(i);
            if (matches(s, key)) {
                int n = Math.min(count, s.getCount());
                s.shrink(n);
                count -= n;
            }
        }
    }

    private static void refuse(ServerPlayer player, String why) {
        player.displayClientMessage(Component.literal(why).withStyle(ChatFormatting.RED), true);
    }
}
