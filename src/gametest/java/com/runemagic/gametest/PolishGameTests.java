package com.runemagic.gametest;

import com.runemagic.ModContent;
import com.runemagic.Net;
import com.runemagic.WandGrid;
import com.runemagic.WandItem;
import com.runemagic.engine.Grid;
import com.mojang.authlib.GameProfile;
import com.mojang.serialization.JsonOps;
import com.google.gson.JsonParser;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Unit;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

/** Polished runes through the server's own grid edit and cast paths. */
@GameTestHolder("runemagic")
@PrefixGameTestTemplate(false)
public final class PolishGameTests {

    /** The andesite wand (3 wide, 6 tall): core on top of the spine, Point and Fire under it. */
    private static final int W = 3, H = 6;
    private static final List<String> CELLS = cells(1, Grid.CORE_ID, 4, "runemagic:point", 7, "runemagic:fire");
    private static final WandGrid PLAIN = new WandGrid(W, H, CELLS);
    private static final WandGrid POLISHED = new WandGrid(W, H, CELLS, List.of(4, 7));
    private static final WandGrid EMPTY = new WandGrid(W, H, cells());

    private static List<String> cells(Object... at) {
        List<String> out = new java.util.ArrayList<>(java.util.Collections.nCopies(W * H, ""));
        for (int i = 0; i < at.length; i += 2) out.set((Integer) at[i], (String) at[i + 1]);
        return out;
    }

    @GameTest(template = "empty", batch = "polish_cast")
    public static void serverChargesLessForPolishedRunes(GameTestHelper h) {
        with(h, p -> {
            give(p, true);
            edit(p, POLISHED);
            h.assertTrue(POLISHED.equals(wand(p).get(ModContent.GRID.get())), "polished grid not stored");
            h.assertTrue(cast(h, p) == 7, "polished point + fire must cost 7 mB");
        });
        with(h, p -> {
            give(p, false);
            edit(p, PLAIN);
            h.assertTrue(cast(h, p) == 9, "plain point + fire must cost 9 mB");
        });
        h.succeed();
    }

    @GameTest(template = "empty", batch = "polish_refund")
    public static void removingGivesThePolishedRunesBack(GameTestHelper h) {
        with(h, p -> {
            give(p, true);
            edit(p, POLISHED);
            h.assertTrue(count(p, "fire_rune", true) == 0 && count(p, "point_rune", true) == 0, "socketing must take the polished runes");
            edit(p, EMPTY);
            h.assertTrue(count(p, "fire_rune", true) == 1 && count(p, "point_rune", true) == 1, "polished runes not given back polished");
            h.assertTrue(count(p, "fire_rune", false) == 0 && count(p, "point_rune", false) == 0, "plain runes appeared");
        });
        h.succeed();
    }

    @GameTest(template = "empty", batch = "polish_claims")
    public static void aClientCannotClaimPolish(GameTestHelper h) {
        with(h, p -> {
            give(p, false);
            edit(p, POLISHED);
            h.assertTrue(wand(p).get(ModContent.GRID.get()) == null, "polish claimed with plain runes was accepted");
            h.assertTrue(count(p, "fire_rune", false) == 1, "a refused edit took runes");
            edit(p, new WandGrid(W, H, CELLS, List.of(5)));
            h.assertTrue(wand(p).get(ModContent.GRID.get()) == null, "a flag on an empty cell was accepted");
        });
        with(h, p -> {
            give(p, false);
            // row 3, col 1 is a wall of the andesite wand: the whole edit is refused and nothing is taken
            edit(p, new WandGrid(W, H, cells(1, Grid.CORE_ID, 4, "runemagic:point", 6, "runemagic:fire")));
            h.assertTrue(wand(p).get(ModContent.GRID.get()) == null, "a rune on a wall was accepted");
            h.assertTrue(count(p, "fire_rune", false) == 1 && count(p, "point_rune", false) == 1, "a refused wall edit took runes");
        });
        with(h, p -> {
            give(p, true);
            edit(p, PLAIN);
            h.assertTrue(wand(p).get(ModContent.GRID.get()) == null, "polished runes were taken for a plain edit");
        });
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void gridsSavedBeforePolishStillLoad(GameTestHelper h) {
        WandGrid old = WandGrid.CODEC.parse(JsonOps.INSTANCE,
                JsonParser.parseString("{\"width\":1,\"height\":2,\"cells\":[\"\",\"runemagic:fire\"]}")).getOrThrow();
        h.assertTrue(old.valid() && old.polished().isEmpty(), "old grid did not decode unpolished");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void polishingRecipesOutputPolishedRunes(GameTestHelper h) {
        for (String rune : com.runemagic.ItemIds.RUNES.keySet()) {
            boolean structural = !rune.endsWith("_rune");
            ResourceLocation id = id((structural ? "sandpaper_polishing/polished_" : "sequenced_assembly/polished_") + rune);
            var recipe = h.getLevel().getRecipeManager().byKey(id);
            h.assertTrue(recipe.isPresent(), id + " did not load");
            ItemStack out = recipe.get().value().getResultItem(h.getLevel().registryAccess());
            h.assertTrue(out.is(item(rune)) && out.has(ModContent.POLISHED.get()), id + " outputs " + out + " without the polished component");
        }
        h.succeed();
    }

    private static void with(GameTestHelper h, Consumer<ServerPlayer> body) {
        // A fake player: a mock login would be sent our sync payloads, which its connection refuses.
        ServerPlayer p = FakePlayerFactory.get(h.getLevel(), new GameProfile(UUID.randomUUID(), "polish"));
        try {
            p.getAbilities().instabuild = false;
            p.getInventory().clearContent();
            p.getInventory().selected = 0;
            p.getInventory().setItem(0, new ItemStack(item("andesite_wand")));
            WandItem.reset();
            body.accept(p);
        } finally {
            p.discard();
        }
    }

    private static void give(ServerPlayer p, boolean polished) {
        for (String rune : List.of("point_rune", "fire_rune")) {
            ItemStack s = new ItemStack(item(rune));
            if (polished) s.set(ModContent.POLISHED.get(), Unit.INSTANCE);
            p.getInventory().add(s);
        }
    }

    private static void edit(ServerPlayer p, WandGrid grid) {
        Net.applyGrid(p, InteractionHand.MAIN_HAND, grid);
    }

    private static ItemStack wand(ServerPlayer p) {
        return p.getMainHandItem();
    }

    private static int cast(GameTestHelper h, ServerPlayer p) {
        Vec3 up = h.absoluteVec(new Vec3(1.5, 40, 1.5));
        p.moveTo(up.x, up.y, up.z, 0, -90);
        p.setShiftKeyDown(false);
        ItemStack wand = wand(p);
        wand.set(ModContent.MANA.get(), 1000);
        ((WandItem) wand.getItem()).castNow(p, wand);
        return 1000 - WandItem.mana(wand);
    }

    private static int count(ServerPlayer p, String path, boolean polished) {
        Inventory inv = p.getInventory();
        int n = 0;
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            if (s.is(item(path)) && s.has(ModContent.POLISHED.get()) == polished) n += s.getCount();
        }
        return n;
    }

    private static net.minecraft.world.item.Item item(String path) {
        return BuiltInRegistries.ITEM.get(id(path));
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath("runemagic", path);
    }
}
