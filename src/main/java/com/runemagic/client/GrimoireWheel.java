package com.runemagic.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.runemagic.GrimoireItem;
import com.runemagic.GrimoirePages;
import com.runemagic.Net;
import com.runemagic.RuneData;
import com.runemagic.WandGrid;
import com.runemagic.client.ui.Ui;
import com.runemagic.engine.CompileResult;
import com.runemagic.engine.Grid;
import com.runemagic.engine.PieceDef;
import com.runemagic.engine.RuneRegistry;
import com.runemagic.engine.Spell;
import com.runemagic.engine.SpellCompiler;
import com.runemagic.engine.WandSpec;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

/**
 * The Grimoire's page wheel: hold its key, move the mouse toward a page (or scroll, or press 1 to 4), let go. The game
 * goes on behind it. The server turns the page.
 */
public final class GrimoireWheel extends Screen {

    public static final KeyMapping KEY = new KeyMapping("key.runemagic.grimoire", KeyConflictContext.IN_GAME,
            InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_R, "key.categories.runemagic");

    private static final float INNER = 34, OUTER = 92;

    /** What a page shows: its spell's name, its line of numbers, its colour and main rune. */
    private record Entry(Component name, Component detail, boolean ok, int rgb, PieceDef sign) {
    }

    private final InteractionHand hand;
    private final int open;
    private final List<Entry> entries = new ArrayList<>();
    private int chosen;

    private GrimoireWheel(InteractionHand hand, ItemStack stack) {
        super(Component.translatable("screen.runemagic.grimoire"));
        this.hand = hand;
        this.open = GrimoireItem.pages(stack).current();
        this.chosen = open;
        for (int i = 0; i < GrimoirePages.COUNT; i++) entries.add(describe(stack, i));
    }

    static void register(IEventBus modBus) {
        modBus.addListener((RegisterKeyMappingsEvent e) -> e.register(KEY));
        NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post e) -> {
            Minecraft mc = Minecraft.getInstance();
            boolean pressed = false;
            while (KEY.consumeClick()) pressed = true;
            if (pressed && mc.screen == null && mc.player != null && !mc.player.isUsingItem()) open(mc);
        });
    }

    /** Opens the wheel on the Grimoire in hand, if there is one. */
    static boolean open(Minecraft mc) {
        for (InteractionHand h : InteractionHand.values()) {
            ItemStack s = mc.player.getItemInHand(h);
            if (s.getItem() instanceof GrimoireItem) {
                mc.setScreen(new GrimoireWheel(h, s));
                return true;
            }
        }
        return false;
    }

    private static Entry describe(ItemStack stack, int page) {
        Component empty = Component.translatable("screen.runemagic.grimoire.empty");
        RuneRegistry reg = RuneData.client();
        WandSpec spec = reg == null ? null : reg.wand(((GrimoireItem) stack.getItem()).specId());
        WandGrid g = GrimoireItem.page(stack, page);
        if (spec == null || g == null || !g.valid() || g.width() != spec.width() || g.height() != spec.height()) {
            return new Entry(empty, Component.empty(), false, 0x8A8076, null);
        }
        Grid grid = g.toGrid();
        if (grid.cells().stream().noneMatch(c -> c != null && !c.equals(Grid.CORE_ID))) {
            return new Entry(empty, Component.empty(), false, 0x8A8076, null);
        }
        CompileResult r = new SpellCompiler(reg).compile(grid, spec);
        if (!r.ok()) {
            return new Entry(Component.translatable("screen.runemagic.grimoire.page", page + 1),
                    Component.translatable("screen.runemagic.grimoire.broken"), false, 0xFF6A5C, null);
        }
        Spell.Effect first = r.spell().effects().get(0);
        String element = first.elements().isEmpty() ? "" : first.elements().get(0).elementId();
        String template = RuneData.templateName(RuneData.clientExtras(), grid);
        PieceDef shape = reg.piece(first.shapeId()), el = reg.piece(element);
        Component name = Component.literal(template != null ? template
                : (el == null ? "" : el.name() + " ") + (shape == null ? "" : shape.name()));
        var rules = reg.rules();
        return new Entry(name, Component.literal(r.manaCost() + " " + rules.manaUnit()), true,
                Ui.color(el == null ? shape : el) & 0xFFFFFF,
                el == null ? shape : el);
    }

    /** Page i lies at the top, right, bottom, left. */
    private static double angle(int i) {
        return -Math.PI / 2 + i * Math.PI / 2;
    }

    @Override
    public void mouseMoved(double mx, double my) {
        double dx = mx - width / 2.0, dy = my - height / 2.0;
        if (dx * dx + dy * dy < 18 * 18) return;
        chosen = Math.floorMod((int) Math.round((Math.atan2(dy, dx) + Math.PI / 2) / (Math.PI / 2)), GrimoirePages.COUNT);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double dx, double dy) {
        chosen = Math.floorMod(chosen + (dy < 0 ? 1 : -1), GrimoirePages.COUNT);
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (key >= GLFW.GLFW_KEY_1 && key < GLFW.GLFW_KEY_1 + GrimoirePages.COUNT) {
            chosen = key - GLFW.GLFW_KEY_1;
            choose();
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    @Override
    public boolean keyReleased(int key, int scan, int mods) {
        if (!KEY.matches(key, scan)) return super.keyReleased(key, scan, mods);
        choose();
        return true;
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        if (!KEY.matchesMouse(button)) return super.mouseReleased(mx, my, button);
        choose();
        return true;
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (KEY.matchesMouse(button)) return true;
        choose();
        return true;
    }

    private void choose() {
        if (chosen != open) PacketDistributor.sendToServer(new Net.SelectPage(hand == InteractionHand.OFF_HAND, chosen));
        onClose();
    }

    /** For the scripted screenshots: points at a page. */
    void point(int page) {
        chosen = page;
    }

    @Override
    public void renderBackground(GuiGraphics g, int mx, int my, float partial) {
        g.fill(0, 0, width, height, 0x50100C18);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float partial) {
        super.render(g, mx, my, partial);
        int cx = width / 2, cy = height / 2, x0 = cx - 112, y0 = cy - 112;
        double t = Ui.time();
        Entry at = entries.get(chosen);
        Ui.frame(g, "wheel", x0, y0, 224, 224, (int) Math.floor(t * 4), 4, -1);
        Ui.image(g, "wheel_face", x0, y0, 224, 224, -1);
        Ui.image(g, "wheel_page_" + chosen, x0, y0, 224, 224, 0xFF000000 | at.rgb());
        Ui.frame(g, "hub", cx - 29, cy - 29, 58, 58, (int) Math.floor(-t * 4), 4, -1);
        String[] roman = {"I", "II", "III", "IV"};
        Ui.large(g, Component.literal(roman[chosen]), cx, cy - 8, 2, Ui.GOLD);
        for (int i = 0; i < GrimoirePages.COUNT; i++) {
            Entry e = entries.get(i);
            int mid = (int) (INNER + OUTER) / 2 + 1;
            int x = cx + (int) Math.round(Math.cos(angle(i)) * mid), y = cy + (int) Math.round(Math.sin(angle(i)) * mid);
            if (e.sign() != null) {
                Ui.image(g, "socket", x - 9, y - 27, 18, 18, -1);
                Ui.rune(g, e.sign(), x, y - 18, i == chosen ? t * 4 : 0, false, 1);
            }
            int line = y - 6;
            for (var seq : font.split(e.name(), e.ok() ? 60 : 52)) {
                g.drawString(font, seq, x - font.width(seq) / 2, line, i == chosen ? 0xFFFFFFFF : e.ok() ? Ui.CREAM : Ui.SAND, true);
                line += 9;
            }
            if (!e.detail().getString().isEmpty()) {
                Ui.centered(g, e.detail(), x, line + 1, e.ok() ? Ui.HONEY : Ui.RED);
                line += 10;
            }
            if (i == open) Ui.icon(g, "star", x, line + 5, Ui.GOLD);
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
