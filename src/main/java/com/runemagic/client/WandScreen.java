package com.runemagic.client;

import com.runemagic.GrimoireItem;
import com.runemagic.ItemIds;
import com.runemagic.ModContent;
import com.runemagic.Net;
import com.runemagic.RuneData;
import com.runemagic.WandGrid;
import com.runemagic.WandItem;
import com.runemagic.client.ui.SpellView;
import com.runemagic.client.ui.Ui;
import com.runemagic.client.ui.UiButton;
import com.runemagic.client.ui.UiScreen;
import com.runemagic.engine.Cell;
import com.runemagic.engine.CompileResult;
import com.runemagic.engine.Direction;
import com.runemagic.engine.Grid;
import com.runemagic.engine.GridDiff;
import com.runemagic.engine.GridMove;
import com.runemagic.engine.PieceDef;
import com.runemagic.engine.RuneRegistry;
import com.runemagic.engine.SpellCompiler;
import com.runemagic.engine.Synergies;
import com.runemagic.engine.SpellError;
import com.runemagic.engine.WandSpec;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Grid editor with live preview, drawn as the wand itself (concept C, spine and branches): the wand's slots stand
 * along a spine under the core, light runs along the links between meshed cogs, and every cog turns at its own speed.
 * Walls of the wand's slot mask are not drawn and take nothing. Click or drag a rune from the rack to a slot; click a
 * placed rune to lift it, right click to take it out; Ctrl+Z undoes. A box drawn over the wand, Shift + click or Ctrl+A
 * selects several runes, which then move together: dragged, or with the arrow keys. The preview is the same engine the server runs,
 * on the server's data; the server re-checks everything.
 */
public class WandScreen extends UiScreen {

    /** A slot and the step to the next one, before the wand's own scale. */
    private static final int SLOT = 18;
    /** The rack: runes a row, their size and spacing. */
    private static final int COLS = 7, PITCH = 18;
    private static final int HEAD = 28, FOOT = 28, GAP = 3, GEM = 16, HANDLE = 16;
    private static final int RACK_W = COLS * PITCH + 14;

    /** One family on the rack: its heading, its runes and where they stand. */
    private record Shelf(String title, int color, List<String> pieces, int x, int y) {
    }

    private final InteractionHand hand;
    private RuneRegistry registry;
    private WandSpec spec;
    private Grid original;
    private Grid grid;
    private CompileResult result;
    /** The name of the known spell on the grid, or null. */
    private String known;
    private boolean massive;
    /** {@link GridDiff#key} of the rune in hand, or null. */
    private String selected;
    /** The rack shows polished runes. */
    private boolean polished;
    private final List<Shelf> shelves = new ArrayList<>();
    private final Deque<Grid> history = new ArrayDeque<>();
    /** Slots just filled, with the moment, for their flash. */
    private final Map<Cell, Double> placed = new HashMap<>();
    private boolean dragging;
    /** The slot the dragged rune was lifted from, null when it comes from the rack. */
    private Cell liftedFrom;
    /** The press was on the rune already in hand: letting go on the rack puts it away, on a slot places it. */
    private boolean pressedAgain;
    /** Placed runes selected to move together, and the one the mouse drags them by (null: not dragged). */
    private final Set<Cell> group = new HashSet<>();
    private Cell grabbed;
    /** The corner a selection box was started from, or null. */
    private double[] box;
    private double scroll, scrollShown, needle;
    private int treeHeight;
    /** The synergies and reactions at work in the spell on the bench. */
    private List<Synergies.Link> links = List.of();
    private boolean overcharged;
    /** With a rune in hand: the empty slots where it would start something new, and what. */
    private Map<Cell, List<Synergies.Link>> gains = Map.of();
    private Grid gainsGrid;
    private String gainsRune;
    /** The rune the mouse asks about (in hand, or pointed at) and what works with it. */
    private Map<String, String> partners = Map.of();
    private String partnersOf;

    private int left, wandW, rackX, infoX, infoW, bottom;
    private int gridX, gridY;
    /** From one slot to the next: they stand closer on a big wand. */
    private int cellPx = SLOT;

    public WandScreen(InteractionHand hand) {
        super(Component.translatable("screen.runemagic.wand.title"));
        this.hand = hand;
    }

    @Override
    protected void layout() {
        registry = RuneData.client();
        ItemStack wand = minecraft.player.getItemInHand(hand);
        if (registry != null && wand.getItem() instanceof WandItem wi) spec = registry.wand(wi.specId());
        if (spec == null) return;
        if (original == null) {
            original = WandItem.grid(wand, spec);
            grid = original;
            history.clear();
        }
        // The wand's plate on the left over the full height, then the rack of runes, then the readout.
        bottom = height - FOOT;
        int room = width - 8 - 2 * GAP - RACK_W;
        cellPx = Math.max(SLOT, Math.min(22, Math.min((bottom - 17 - GEM - HANDLE) / spec.height(), (room - 130 - 14) / spec.width())));
        wandW = Math.max(96, spec.width() * cellPx + 14);
        infoW = Math.min(196, room - wandW);
        left = (width - wandW - RACK_W - infoW - 2 * GAP) / 2;
        rackX = left + wandW + GAP;
        infoX = rackX + RACK_W + GAP;
        gridX = left + (wandW - spec.width() * cellPx + cellPx - SLOT) / 2;
        gridY = 5 + (bottom - 5 - spec.height() * cellPx - GEM - HANDLE) / 2 + GEM;
        shelves();

        int by = height - 24;
        // Starter templates for this wand (data/<ns>/template), in a list; a pick is unsaved until Save, Revert undoes.
        List<RuneData.Template> templates = RuneData.clientExtras().templates().stream()
                .filter(t -> RuneData.offers(registry, spec, t)).toList();
        if (!templates.isEmpty()) {
            addRenderableWidget(new UiButton(left, by, Math.max(96, wandW), 20, Component.translatable("screen.runemagic.wand.templates"), "book", x ->
                    minecraft.setScreen(new TemplateScreen(this, registry, spec, templates, original, this::held,
                            minecraft.player.getAbilities().instabuild, this::change))));
        }
        addRenderableWidget(new UiButton(rackX, by, 69, 20, Component.translatable("screen.runemagic.wand.clear"), "cross",
                b -> change(Grid.empty(spec.width(), spec.height())))
                .usable(() -> grid.cells().stream().anyMatch(c -> c != null && !c.equals(Grid.CORE_ID))));
        addRenderableWidget(new UiButton(rackX + RACK_W - 69, by, 69, 20, Component.translatable("screen.runemagic.wand.revert"), "undo",
                b -> change(original)).usable(this::unsaved));
        addRenderableWidget(new UiButton(infoX, by, infoW, 20, Component.translatable("screen.runemagic.wand.save"), "check",
                b -> save()).lit(this::unsaved));
        if (wand.getItem() instanceof GrimoireItem) {
            int open = GrimoireItem.pages(wand).current();
            this.page = open;
            String[] roman = {"I", "II", "III", "IV"};
            for (int i = 0; i < roman.length; i++) {
                int page = i;
                addRenderableWidget(new UiButton(infoX + infoW - (roman.length - i) * 22 + 2, 4, 20, 20, Component.literal(roman[i]), null, b -> turn(page))
                        .usable(() -> page != open).lit(() -> page == open));
            }
        }
        recompile();
    }

    private void shelves() {
        shelves.clear();
        Map<PieceDef.Family, List<String>> by = new HashMap<>();
        List<String> gears = new ArrayList<>();
        for (String piece : ItemIds.RUNES.values()) {
            PieceDef d = registry.piece(piece);
            if (d == null || d.kind() != PieceDef.Kind.RUNE) gears.add(piece);
            else by.computeIfAbsent(d.family(), f -> new ArrayList<>()).add(piece);
        }
        int x = rackX + 7, y = HEAD + 25;
        Object[][] rows = {{"shapes", PieceDef.Family.SHAPE, 0xFFFFDF8C}, {"elements", PieceDef.Family.ELEMENT, 0xFFFFA878},
                {"modifiers", PieceDef.Family.MODIFIER, 0xFFFFBBD6}, {"triggers", PieceDef.Family.TRIGGER, 0xFFFF8A78}};
        // five shelves, the modifiers' two runes deep; in the smallest window they close up by a pixel each
        int spare = bottom - y - 8 - 6 * PITCH - 5 * 10;
        int air = Math.max(-1, Math.min(8, Math.floorDiv(spare, 5)));
        for (Object[] row : rows) {
            List<String> pieces = by.getOrDefault((PieceDef.Family) row[1], List.of());
            shelves.add(new Shelf("screen.runemagic.ui." + row[0], (int) row[2], pieces, x, y));
            y += 10 + (pieces.size() + COLS - 1) / COLS * PITCH + air;
        }
        shelves.add(new Shelf("screen.runemagic.ui.gears", 0xFFE9D9B0, gears, x, y));
    }

    private boolean unsaved() {
        return !grid.equals(original);
    }

    /** Puts another grid on the bench; Ctrl+Z brings the last one back. */
    private void change(Grid to) {
        if (to.equals(grid)) return;
        history.push(grid);
        if (history.size() > 64) history.removeLast();
        grid = to;
        ungroup();
        recompile();
    }

    private void ungroup() {
        group.clear();
        grabbed = null;
        box = null;
    }

    /** Moves the selected runes together; false if one of them has no free slot there. */
    private boolean shift(int rows, int cols) {
        if (rows == 0 && cols == 0) return false;
        Grid to = GridMove.move(grid, spec, group, rows, cols);
        if (to == null) {
            Ui.sound(SoundEvents.COPPER_GRATE_HIT, 0.6f, 0.6f);
            return false;
        }
        List<Cell> moved = group.stream().map(c -> c.offset(rows, cols)).toList();
        change(to);
        group.addAll(moved);
        moved.forEach(c -> placed.put(c, Ui.time()));
        Ui.sound(SoundEvents.COPPER_PLACE, 1.1f, 0.8f);
        return true;
    }

    private void takeOutGroup() {
        change(GridMove.without(grid, spec, group));
        Ui.sound(SoundEvents.COPPER_BREAK, 1.2f, 0.6f);
    }

    /** The Grimoire page this screen shows (0 for a wand without pages): a save is for that page only. */
    private int page;
    /** The page waited for after a click on its tab, or -1. */
    private int turning = -1;

    /** Saves this page and turns the Grimoire to another; the screen follows once the server has. */
    void turn(int page) {
        if (unsaved()) {
            PacketDistributor.sendToServer(new Net.SetGrid(hand == InteractionHand.OFF_HAND, this.page, WandGrid.of(grid)));
            original = grid;
        }
        PacketDistributor.sendToServer(new Net.SelectPage(hand == InteractionHand.OFF_HAND, page));
        turning = page;
    }

    @Override
    public void tick() {
        ItemStack wand = minecraft.player.getItemInHand(hand);
        if (turning < 0 || !(wand.getItem() instanceof GrimoireItem) || GrimoireItem.pages(wand).current() != turning) return;
        turning = -1;
        original = null;
        ungroup();
        rebuildWidgets();
    }

    // ---- hooks for the scripted smoke test (client/SmokeTest), in window pixels; they go through the click handlers ----

    int[] cellCenter(Cell c) {
        return new int[]{Math.round((gridX + c.col() * cellPx + 9) * ui), Math.round((gridY + c.row() * cellPx + 9) * ui)};
    }

    int[] paletteCenter(String pieceId) {
        for (Shelf s : shelves) {
            int i = s.pieces().indexOf(pieceId);
            if (i >= 0) return new int[]{Math.round((s.x() + i % COLS * PITCH + 9) * ui), Math.round((s.y() + 10 + i / COLS * PITCH + 9) * ui)};
        }
        throw new IllegalArgumentException(pieceId);
    }

    String selected() {
        return selected;
    }

    CompileResult result() {
        return result;
    }

    /** The piece key in a slot, for the scripted checks. */
    String pieceIn(Cell cell) {
        return grid.get(cell);
    }

    /** How many runes are selected to move together, for the scripted checks. */
    int grouped() {
        return group.size();
    }

    /** The rune in the hand, for the scripted checks. */
    String inHand() {
        return selected;
    }

    void pressSave() {
        save();
    }

    private void recompile() {
        result = new SpellCompiler(registry).compile(grid, spec);
        known = result.ok() ? RuneData.templateName(RuneData.clientExtras(), grid) : null;
        massive = result.ok() && (RuneData.isMassiveTemplate(RuneData.clientExtras(), spec.id(), grid)
                || spec.brassClass() && registry.rules().isMassive(result.stress(), result.capacity()));
        links = links(result);
        overcharged = result.ok() && registry.rules().isOvercharged(result.stress(), result.capacity());
        treeHeight = result.ok() ? SpellView.stage(null, registry, result.spell(), 0, SpellView.links(null, registry, links, overcharged, 0, 0, infoW - 22), infoW - 22) : 0;
        scroll = Math.max(0, Math.min(scroll, treeHeight));
    }

    private List<Synergies.Link> links(CompileResult r) {
        return r.ok() ? Synergies.links(r.spell(), RuneData.clientExtras().reactions(), spec.traits().friendlyFire()) : List.of();
    }

    /** Works out once per change which runes go with the one in question, and where the one in hand would pay off. */
    private void ponder(int mx, int my) {
        String key = selected != null ? selected : pieceAt(mx, my);
        if (key == null) {
            Cell c = cellAt(mx, my);
            if (c != null && grid.get(c) != null && !c.equals(spec.core())) key = grid.get(c);
        }
        String rune = key == null ? null : GridDiff.pieceId(key);
        if (!java.util.Objects.equals(rune, partnersOf)) {
            partnersOf = rune;
            partners = rune == null ? Map.of() : Synergies.partners(rune, registry, RuneData.clientExtras().reactions());
        }
        if (java.util.Objects.equals(selected, gainsRune) && gainsGrid == grid) return;
        gainsRune = selected;
        gainsGrid = grid;
        gains = new HashMap<>();
        if (selected == null || partners.isEmpty()) return;
        SpellCompiler compiler = new SpellCompiler(registry);
        for (int r = 0; r < spec.height(); r++) {
            for (int c = 0; c < spec.width(); c++) {
                Cell cell = new Cell(r, c);
                if (!spec.isSlot(cell) || grid.get(cell) != null || cell.equals(spec.core())) continue;
                CompileResult then = compiler.compile(grid.with(cell, rune, GridDiff.isPolished(selected)), spec);
                List<Synergies.Link> more = Synergies.gained(links, links(then));
                if (!more.isEmpty()) gains.put(cell, more);
            }
        }
    }

    /** The synergy whose plate in the readout is pointed at, or null. */
    private Synergies.Link linkAt(double mx, double my) {
        if (!inTree(mx, my) || !result.ok()) return null;
        int i = (int) Math.floor((my - treeTop() + Math.round(scrollShown)) / SpellView.LINK_H) - (overcharged ? 2 : 0);
        return i >= 0 && i < links.size() ? links.get(i) : null;
    }

    private void save() {
        if (unsaved()) {
            PacketDistributor.sendToServer(new Net.SetGrid(hand == InteractionHand.OFF_HAND, page, WandGrid.of(grid)));
            original = grid;
        }
        onClose();
    }

    private static Item item(String pieceId) {
        String path = ItemIds.runeItemFor(pieceId);
        return path == null ? null : BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath(ItemIds.MOD, path));
    }

    private boolean free() {
        return minecraft.player.getAbilities().instabuild;
    }

    /** Runes of a kind the player can still place: inventory plus those taken out, minus those put in. */
    private int available(String key) {
        if (item(GridDiff.pieceId(key)) == null) return 0;
        if (free()) return 64;
        return held(key) - GridDiff.delta(original, grid).getOrDefault(key, 0);
    }

    /** Runes of a kind in the player's inventory. */
    private int held(String key) {
        Item it = item(GridDiff.pieceId(key));
        if (it == null) return 0;
        int held = 0;
        Inventory inv = minecraft.player.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            if (s.is(it) && s.has(ModContent.POLISHED.get()) == GridDiff.isPolished(key)) held += s.getCount();
        }
        return held;
    }

    // ---- the mouse and keys ----

    private Cell cellAt(double mx, double my) {
        double lx = (mx - gridX), ly = (my - gridY);
        int c = (int) Math.floor(lx / cellPx), r = (int) Math.floor(ly / cellPx);
        if (lx - c * cellPx >= SLOT || ly - r * cellPx >= SLOT) return null;
        Cell cell = new Cell(r, c);
        return grid.contains(cell) && spec.isSlot(cell) ? cell : null;
    }

    /** Rows and columns from the grabbed rune to the slot place under the mouse, on the wand or beyond it. */
    private int[] carried(double mx, double my) {
        return new int[]{(int) Math.floor((my - gridY) / cellPx) - grabbed.row(), (int) Math.floor((mx - gridX) / cellPx) - grabbed.col()};
    }

    private boolean onRack(double mx, double my) {
        return mx >= rackX && mx < rackX + RACK_W && my >= HEAD && my < bottom;
    }

    /** The runes whose slots the selection box touches. */
    private Set<Cell> boxed(double mx, double my) {
        double x0 = Math.min(mx, box[0]), x1 = Math.max(mx, box[0]), y0 = Math.min(my, box[1]), y1 = Math.max(my, box[1]);
        List<Cell> in = new ArrayList<>();
        for (int row = 0; row < spec.height(); row++) {
            for (int col = 0; col < spec.width(); col++) {
                int x = gridX + col * cellPx, y = gridY + row * cellPx;
                if (x < x1 && x + SLOT > x0 && y < y1 && y + SLOT > y0) in.add(new Cell(row, col));
            }
        }
        return GridMove.runes(grid, spec, in);
    }

    private String pieceAt(double mx, double my) {
        for (Shelf s : shelves) {
            double dx = mx - s.x(), dy = my - s.y() - 10;
            if (dx < 0 || dy < 0 || dx >= COLS * PITCH) continue;
            int i = (int) (dy / PITCH) * COLS + (int) (dx / PITCH);
            if (i < s.pieces().size()) return GridDiff.key(s.pieces().get(i), polished);
        }
        return null;
    }

    private boolean inTree(double mx, double my) {
        return mx >= infoX && mx < infoX + infoW && my >= treeTop() && my < bottom;
    }

    /** The two halves of the rack's plain / polished switch: 0, 1, or -1 elsewhere. */
    private int finishAt(double mx, double my) {
        if (my < HEAD + 8 || my >= HEAD + 22 || mx < rackX + 8 || mx >= rackX + RACK_W - 8) return -1;
        return mx < rackX + RACK_W / 2.0 ? 0 : 1;
    }

    private boolean place(Cell cell) {
        String piece = GridDiff.pieceId(selected);
        boolean pol = GridDiff.isPolished(selected);
        if (piece.equals(grid.get(cell)) && grid.isPolished(cell) == pol) return false;
        if (available(selected) <= 0) {
            Ui.sound(SoundEvents.COPPER_GRATE_HIT, 0.6f, 0.6f);
            return false;
        }
        change(grid.with(cell, piece, pol));
        placed.put(cell, Ui.time());
        boolean turns = result.rotations().containsKey(cell);
        Ui.sound(SoundEvents.COPPER_PLACE, turns ? 1.3f : 0.9f, 0.8f);
        if (turns) Ui.sound(SoundEvents.AMETHYST_BLOCK_CHIME, 0.8f + 0.1f * (cell.row() % 8), 0.7f);
        return true;
    }

    @Override
    protected boolean click(double mx, double my, int button) {
        if (spec == null) return false;
        Cell cell = cellAt(mx, my);
        if (button == 0 && selected == null && mx >= left && mx < left + wandW && my >= 5 && my < bottom) {
            boolean rune = cell != null && grid.get(cell) != null && !cell.equals(spec.core());
            if (rune && hasShiftDown()) {
                if (!group.remove(cell)) group.add(cell);
                Ui.sound(SoundEvents.COPPER_HIT, 1.5f, 0.5f);
                return true;
            }
            if (rune && group.contains(cell)) {
                grabbed = cell;
                return true;
            }
            if (!hasShiftDown()) group.clear();
            if (!rune) {
                box = new double[]{mx, my};
                return true;
            }
        }
        if (cell != null && !cell.equals(spec.core())) {
            String there = grid.get(cell);
            if (button == 0 && selected != null) {
                place(cell);
            } else if (there != null && (button == 0 || button == 1)) {
                // a left click lifts the rune into the hand, a right click puts it away
                if (button == 0) {
                    selected = GridDiff.key(there, grid.isPolished(cell));
                    polished = grid.isPolished(cell);
                    dragging = true;
                    liftedFrom = cell;
                    pressedAgain = false;
                }
                change(grid.with(cell, null));
                Ui.sound(SoundEvents.COPPER_BREAK, 1.4f, 0.5f);
            }
            return true;
        }
        int finish = button == 0 ? finishAt(mx, my) : -1;
        if (finish >= 0) {
            polished = finish == 1;
            if (selected != null) selected = GridDiff.key(GridDiff.pieceId(selected), polished);
            Ui.sound(SoundEvents.COPPER_HIT, 1.7f, 0.5f);
            return true;
        }
        String piece = button == 0 ? pieceAt(mx, my) : null;
        if (piece != null) {
            ungroup();
            pressedAgain = piece.equals(selected);
            selected = piece;
            dragging = true;
            liftedFrom = null;
            if (!pressedAgain) Ui.sound(SoundEvents.COPPER_HIT, 1.5f, 0.6f);
            return true;
        }
        if (button == 1 && (selected != null || !group.isEmpty())) {
            selected = null;
            ungroup();
            return true;
        }
        return false;
    }

    @Override
    protected boolean release(double mx, double my, int button) {
        if (spec == null || button != 0) return false;
        if (box != null) {
            int before = group.size();
            group.addAll(boxed(mx, my));
            box = null;
            if (group.size() > before) Ui.sound(SoundEvents.COPPER_HIT, 1.5f, 0.6f);
            return true;
        }
        if (grabbed != null) {
            int[] by = carried(mx, my);
            grabbed = null;
            // let go over the rack, they all go back into it
            if (onRack(mx, my)) takeOutGroup();
            else shift(by[0], by[1]);
            return true;
        }
        if (!dragging) return false;
        dragging = false;
        if (selected == null) return false;
        if (pressedAgain && selected.equals(pieceAt(mx, my))) {
            selected = null;
            Ui.sound(SoundEvents.COPPER_HIT, 1.1f, 0.6f);
            return true;
        }
        Cell cell = cellAt(mx, my);
        if (cell == null || cell.equals(spec.core()) || pieceAt(mx, my) != null) return false;
        // lifted and let go on the same slot: it stays in the hand
        if (cell.equals(liftedFrom)) return false;
        // a moved rune leaves the hand; one from the rack stays, to place more of it
        if (place(cell) && liftedFrom != null) selected = null;
        return true;
    }

    @Override
    protected boolean scroll(double mx, double my, double by) {
        if (spec == null || !inTree(mx, my)) return false;
        scroll = Math.max(0, Math.min(scroll - by * 22, Math.max(0, treeHeight - treeRoom())));
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (key == GLFW.GLFW_KEY_Z && hasControlDown() && !history.isEmpty()) {
            grid = history.pop();
            ungroup();
            recompile();
            Ui.sound(SoundEvents.COPPER_HIT, 1.2f, 0.6f);
            return true;
        }
        if (key == GLFW.GLFW_KEY_ESCAPE && selected != null) {
            selected = null;
            return true;
        }
        if (spec != null && key == GLFW.GLFW_KEY_A && hasControlDown()) {
            selected = null;
            List<Cell> all = new ArrayList<>();
            for (int r = 0; r < spec.height(); r++) for (int c = 0; c < spec.width(); c++) all.add(new Cell(r, c));
            group.addAll(GridMove.runes(grid, spec, all));
            return true;
        }
        if (!group.isEmpty()) {
            switch (key) {
                case GLFW.GLFW_KEY_ESCAPE -> ungroup();
                case GLFW.GLFW_KEY_DELETE, GLFW.GLFW_KEY_BACKSPACE -> takeOutGroup();
                case GLFW.GLFW_KEY_UP -> shift(-1, 0);
                case GLFW.GLFW_KEY_DOWN -> shift(1, 0);
                case GLFW.GLFW_KEY_LEFT -> shift(0, -1);
                case GLFW.GLFW_KEY_RIGHT -> shift(0, 1);
                default -> {
                    return super.keyPressed(key, scan, mods);
                }
            }
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    // ---- drawing ----

    @Override
    protected void paint(GuiGraphics g, int mx, int my, float partial) {
        if (spec == null) {
            Ui.centered(g, Ui.tr("screen.runemagic.wand.no_data"), width / 2f, height / 2f, Ui.RED);
            return;
        }
        ponder(mx, my);
        Ui.panel(g, left, 5, wandW, bottom - 5, false);
        Ui.panel(g, rackX, HEAD, RACK_W, bottom - HEAD, false);
        Ui.panel(g, infoX, HEAD, infoW, bottom - HEAD, true);
        boolean pages = minecraft.player.getItemInHand(hand).getItem() instanceof GrimoireItem;
        int span = RACK_W + GAP + infoW - (pages ? 92 : 0);
        int pw = Math.min(span, Math.max(150, font.width(spec.name()) + 70)), px = rackX + (span - pw) / 2;
        Ui.plaque(g, px, 4, pw);
        Ui.engraved(g, Component.literal(spec.name()), px + pw / 2f, 10, 0xFF3A2208);
        drawWand(g, mx, my);
        drawRack(g, mx, my);
        drawReadout(g, partial);
    }

    private void drawWand(GuiGraphics g, int mx, int my) {
        double t = Ui.time();
        Set<Cell> bad = new HashSet<>();
        for (SpellError e : result.errors()) if (e.cell() != null) bad.add(e.cell());
        if (result.breakingCell() != null) bad.add(result.breakingCell());
        Cell hover = cellAt(mx, my);
        int top = spec.height(), low = -1, mid = spec.width() / 2;
        for (int r = 0; r < spec.height(); r++) {
            if (spec.isSlot(new Cell(r, mid))) {
                top = Math.min(top, r);
                low = Math.max(low, r);
            }
        }
        int cx = gridX + mid * cellPx + SLOT / 2;
        // the shaft the slots are fixed on, the handle under it, and the gem, lit while the spell holds together
        if (low >= 0) {
            int from = gridY + top * cellPx, to = gridY + low * cellPx + SLOT;
            g.fill(cx - 3, from, cx + 3, to, 0xFF1A110C);
            g.fill(cx - 2, from, cx + 2, to, 0xFF6E4A2E);
            g.fill(cx - 2, from, cx - 1, to, 0xFF8E6440);
            Ui.image(g, "handle", cx - 5, to - 1, 11, 16, -1);
            int tint = result.ok() ? gemColor() : 0xFF5EC8F0;
            if (result.ok()) Ui.glow(g, cx, from - 9, t % 2 < 1 ? 28 : 24, Ui.alpha(tint, 0.6));
            Ui.image(g, "gem", cx - 7, from - 15, 14, 16, result.ok() ? -1 : 0xFF8A8A8A);
        }
        for (int r = 0; r < spec.height(); r++) {
            for (int c = 0; c < spec.width(); c++) {
                Cell cell = new Cell(r, c);
                if (spec.isSlot(cell)) slot(g, cell, cell.equals(hover), bad.contains(cell), t);
            }
        }
        // clamps between neighbouring slots; they blink in turn from the driving cog to the driven one
        for (int r = 0; r < spec.height(); r++) {
            for (int c = 0; c < spec.width(); c++) {
                Cell a = new Cell(r, c);
                if (!spec.isSlot(a)) continue;
                for (Cell b : new Cell[]{a.offset(0, 1), a.offset(1, 0)}) if (spec.isSlot(b)) rod(g, a, b, t);
            }
        }
        Synergies.Link shown = linkAt(mx, my);
        for (Synergies.Link l : links) {
            if (shown == null || shown == l) sparks(g, l, t, shown == l);
        }
        for (Map.Entry<Cell, List<Synergies.Link>> e : gains.entrySet()) {
            int x = gridX + e.getKey().col() * cellPx, y = gridY + e.getKey().row() * cellPx;
            if (e.getKey().equals(hover)) continue;
            Ui.partner(g, x, y, true);
            Ui.icon(g, "link", x + 9, y + 9, t % 0.8 < 0.4 ? Ui.SYNERGY : 0xFF3FA896);
        }
        drawGroup(g, mx, my);
    }

    /** The selection: gold rims, the box being drawn, and while the runes are carried, where they would stand. */
    private void drawGroup(GuiGraphics g, int mx, int my) {
        Set<Cell> shown = new HashSet<>(group);
        if (box != null) shown.addAll(boxed(mx, my));
        for (Cell c : shown) rim(g, c, 0xFFFFD35A);
        if (box != null) {
            int x = (int) Math.min(mx, box[0]), y = (int) Math.min(my, box[1]), w = (int) Math.abs(mx - box[0]) + 1, h = (int) Math.abs(my - box[1]) + 1;
            g.fill(x, y, x + w, y + h, 0x30FFD35A);
            if (w > 2 && h > 2) Ui.outline(g, x, y, w, h, 0xFFFFD35A);
        }
        if (grabbed == null || onRack(mx, my)) return;
        int[] by = carried(mx, my);
        if (by[0] == 0 && by[1] == 0) return;
        boolean fits = GridMove.move(grid, spec, group, by[0], by[1]) != null;
        for (Cell c : group) {
            Cell to = c.offset(by[0], by[1]);
            g.pose().pushPose();
            g.pose().translate(0, 0, 20);
            Ui.rune(g, registry.piece(grid.get(c)), gridX + to.col() * cellPx + SLOT / 2, gridY + to.row() * cellPx + SLOT / 2, 0, grid.isPolished(c), fits ? 0.8f : 0.45f);
            rim(g, to, fits ? 0xFF8CE06A : 0xFFFF5A46);
            g.pose().popPose();
        }
    }

    private void rim(GuiGraphics g, Cell c, int argb) {
        Ui.image(g, "socket_rim", gridX + c.col() * cellPx, gridY + c.row() * cellPx, SLOT, SLOT, argb);
    }

    /** Square sparks running between two runes that work together. */
    private void sparks(GuiGraphics g, Synergies.Link l, double t, boolean shown) {
        Cell a = l.a().get(0), b = l.b().get(0);
        for (Cell p : l.a()) for (Cell q : l.b()) if (far(p, q) < far(a, b)) {
            a = p;
            b = q;
        }
        if (shown) {
            for (Cell c : l.a()) Ui.partner(g, gridX + c.col() * cellPx, gridY + c.row() * cellPx, true);
            for (Cell c : l.b()) Ui.partner(g, gridX + c.col() * cellPx, gridY + c.row() * cellPx, true);
        }
        // along the rows first, then the columns, over the edge of the runes rather than their signs
        int ax = gridX + a.col() * cellPx + 4, ay = gridY + a.row() * cellPx + 15, bx = gridX + b.col() * cellPx + 4, by = gridY + b.row() * cellPx + 15;
        int across = Math.abs(bx - ax), down = Math.abs(by - ay), way = across + down;
        for (int i = 0; i < 3; i++) {
            int at = (int) ((t * 26 + i * way / 3.0) % Math.max(1, way));
            int x = ax + Integer.signum(bx - ax) * Math.min(at, across), y = ay + Integer.signum(by - ay) * Math.max(0, at - across);
            g.fill(x - 1, y - 1, x + 2, y + 2, 0xFF10201E);
            g.fill(x, y, x + 2, y + 2, Ui.SYNERGY);
        }
    }

    private static int far(Cell a, Cell b) {
        return Math.abs(a.row() - b.row()) + Math.abs(a.col() - b.col());
    }

    /** The colour of the spell's first element. */
    private int gemColor() {
        for (var e : result.spell().effects()) if (!e.elements().isEmpty()) return Ui.color(registry.piece(e.elements().get(0).elementId()));
        return 0xFF5EC8F0;
    }

    private void rod(GuiGraphics g, Cell a, Cell b, double t) {
        CompileResult.Rotation ra = result.rotations().get(a), rb = result.rotations().get(b);
        boolean down = ra != null && rb != null && a.equals(rb.parent()), up = ra != null && rb != null && b.equals(ra.parent());
        boolean flat = a.row() == b.row();
        int gap = cellPx - SLOT, x = gridX + a.col() * cellPx + (flat ? SLOT - 1 : 6), y = gridY + a.row() * cellPx + (flat ? 6 : SLOT - 1);
        int w = flat ? gap + 2 : 6, h = flat ? 6 : gap + 2;
        boolean drives = down || up;
        boolean lit = drives && Math.floorMod((int) Math.floor(t * (down ? rb : ra).rpm() / 10) - (down ? 1 : -1) * (a.row() + a.col()), 4) == 0;
        g.fill(x, y, x + w, y + h, 0xFF1A110C);
        if (flat) g.fill(x, y + 1, x + w, y + h - 1, lit ? 0xFFFFF0B8 : drives ? 0xFFD9A447 : 0xFF4A3524);
        else g.fill(x + 1, y, x + w - 1, y + h, lit ? 0xFFFFF0B8 : drives ? 0xFFD9A447 : 0xFF4A3524);
    }

    private void slot(GuiGraphics g, Cell cell, boolean hover, boolean jam, double t) {
        int x = gridX + cell.col() * cellPx, y = gridY + cell.row() * cellPx, cx = x + SLOT / 2, cy = y + SLOT / 2;
        Ui.image(g, "socket", x, y, SLOT, SLOT, -1);
        CompileResult.Rotation rot = result.rotations().get(cell);
        boolean core = cell.equals(spec.core()), cw = rot != null && rot.direction() == Direction.CW;
        // neighbouring cogs stand half a tooth apart, so their teeth interlock
        double teeth = ((cell.row() + cell.col()) & 1) * 0.5;
        if (rot != null) teeth += (cw ? 1 : -1) * t * rot.rpm() / 15;
        String id = grid.get(cell);
        if (core) {
            Ui.core(g, cx, cy, teeth);
        } else if (id != null) {
            Ui.rune(g, registry.piece(id), cx, cy, teeth, grid.isPolished(cell), rot == null ? 0.5f : 1);
        } else if (hover && selected != null) {
            Ui.rune(g, registry.piece(GridDiff.pieceId(selected)), cx, cy, 0, GridDiff.isPolished(selected), available(selected) > 0 ? 0.5f : 0.2f);
        }
        if (id != null && partners.containsKey(id)) Ui.partner(g, x, y, true);
        if (jam) Ui.image(g, "socket_rim", x, y, SLOT, SLOT, t % 0.6 < 0.3 ? 0xFFFF5A46 : 0xFF9A2A20);
        else if (hover && !core) Ui.image(g, "socket_rim", x, y, SLOT, SLOT, 0xFFFFFFFF);
        Double at = placed.get(cell);
        if (at != null) {
            double age = (t - at) / 0.35;
            int s = 18 + 2 * (int) (age * 6);
            if (age >= 1 || id == null) placed.remove(cell);
            else Ui.outline(g, cx - s / 2, cy - s / 2, s, s, Ui.color(registry.piece(id)));
        }
        if (rot != null && !core) {
            String arrow = cw ? "icon/mini_cw" : "icon/mini_ccw";
            for (int[] o : new int[][]{{-1, 0}, {1, 0}, {0, 1}, {0, -1}}) Ui.image(g, arrow, x + 12 + o[0], y + 1 + o[1], 5, 5, 0xFF1A110C);
            Ui.image(g, arrow, x + 12, y + 1, 5, 5, cw ? Ui.CW : Ui.CCW);
        }
    }

    private void drawRack(GuiGraphics g, int mx, int my) {
        int x = rackX + 8, half = (RACK_W - 16) / 2, y = HEAD + 8;
        for (int i = 0; i < 2; i++) {
            boolean on = polished == (i == 1), hot = finishAt(mx, my) == i;
            Component label = Ui.tr(i == 0 ? "screen.runemagic.ui.plain" : "screen.runemagic.ui.polished");
            Ui.plate(g, on ? "button_lit" : hot ? "button_hover" : "button", 24, 20, 4, 5, x + i * half, y, half, 14, -1);
            int tx = x + i * half + (half - Ui.width(label)) / 2;
            if (on) g.drawString(font, label, tx, y + 3, 0xFF3A2208, false);
            else Ui.text(g, label, tx, y + 3, hot ? 0xFFFFF0C4 : Ui.CREAM);
        }
        String hover = pieceAt(mx, my);
        for (Shelf s : shelves) {
            Ui.heading(g, Component.translatable(s.title()), s.x() + 1, s.y(), COLS * PITCH - 2, s.color());
            for (int i = 0; i < s.pieces().size(); i++) {
                String key = GridDiff.key(s.pieces().get(i), polished);
                PieceDef d = registry.piece(s.pieces().get(i));
                int cx = s.x() + i % COLS * PITCH + 9, cy = s.y() + 10 + i / COLS * PITCH + 9, n = available(key);
                boolean on = key.equals(selected), hot = key.equals(hover);
                Ui.image(g, "shelf", cx - 9, cy - 9, 18, 18, -1);
                if (on) g.fill(cx - 8, cy - 8, cx + 8, cy + 8, Ui.alpha(Ui.color(d), 0.45));
                Ui.rune(g, d, cx, cy, on || hot ? Ui.time() * 4 : 0, polished, n > 0 ? 1 : 0.3f);
                if (partners.containsKey(d.id())) Ui.partner(g, cx - 9, cy - 9, n > 0);
                if (on || hot) Ui.image(g, "socket_rim", cx - 9, cy - 9, 18, 18, on ? 0xFFFFE39A : 0xFFFFFFFF);
                if (!free() && n > 0) {
                    g.pose().pushPose();
                    g.pose().translate(0, 0, 10);
                    Ui.right(g, Component.literal(n > 99 ? "99" : String.valueOf(n)), cx + 9, cy + 1, 0xFFFFFFFF);
                    g.pose().popPose();
                }
            }
        }
    }

    private int treeTop() {
        return HEAD + 71;
    }

    private int treeRoom() {
        return bottom - 9 - treeTop();
    }

    /** The gauges, the spell's name, and the spell as a tree of cards. */
    private void drawReadout(GuiGraphics g, float partial) {
        int x = infoX + 8, w = infoW - 16, y = HEAD + 8;
        var rules = registry.rules();
        // stress: a dial, its needle easing to the new load
        double load = result.capacity() <= 0 ? 0 : result.stress() / (double) result.capacity();
        needle += (Math.min(1.06, load) - needle) * 0.12;
        boolean over = result.stress() > result.capacity();
        int dx = x + 21, dy = y + 21;
        Ui.image(g, "dial", x, y, 42, 42, over && Ui.time() % 0.6 < 0.3 ? 0xFFFF9A8A : -1);
        double a = Math.toRadians(135 + 270 * needle + (over ? 4 * Math.sin(Ui.time() * 30) : 0));
        for (int i = 13; i >= -2; i--) {
            int nx = (int) Math.round(dx - 0.5 + i * Math.cos(a)), ny = (int) Math.round(dy - 0.5 + i * Math.sin(a));
            g.fill(nx, ny, nx + (i < 8 ? 2 : 1), ny + (i < 8 ? 2 : 1), 0xFF9A2A20);
        }
        g.fill(dx - 2, dy - 2, dx + 2, dy + 2, 0xFF3A2208);
        g.fill(dx - 1, dy - 1, dx + 1, dy + 1, 0xFFD9A447);
        Component load3 = Component.literal(String.valueOf(result.stress()));
        g.drawString(font, load3, dx - font.width(load3) / 2, dy + 5, over ? 0xFFB02A1C : 0xFF3A2208, false);
        // honey and time
        int hx = x + 45, hw = w - 45, mana = WandItem.mana(minecraft.player.getItemInHand(hand));
        boolean dry = result.manaCost() > mana;
        Ui.text(g, Ui.tr("screen.runemagic.ui.stress", result.capacity()), hx, y, over ? Ui.RED : Ui.SAND);
        Ui.icon(g, "drop", hx + 3, y + 15, Ui.HONEY);
        Component cost = Component.literal(result.manaCost() + " " + rules.manaUnit());
        Ui.text(g, cost, hx + 9, y + 11, dry ? Ui.RED : Ui.CREAM);
        if (result.ok()) {
            boolean flagged = RuneData.isMassiveTemplate(RuneData.clientExtras(), spec.id(), grid);
            Component time = Ui.body(SpellView.num(Math.round(result.castTicks(rules, spec, flagged) / 2.0) / 10.0) + " s");
            Ui.right(g, time, hx + hw, y + 11, Ui.CREAM);
            if (Ui.width(cost) + Ui.width(time) + 23 <= hw) Ui.icon(g, "clock", hx + hw - Ui.width(time) - 6, y + 15, 0xFF9FD8FF);
        }
        Ui.tube(g, hx, y + 22, hw, 8, mana / (double) Math.max(1, spec.manaCapacity()), result.manaCost() / (double) Math.max(1, spec.manaCapacity()), Ui.HONEY);
        Ui.text(g, Ui.tr("screen.runemagic.ui.honey_left", mana, spec.manaCapacity(), rules.manaUnit()), hx, y + 33, Ui.SAND);

        // the state of the spell
        int sy = HEAD + 53;
        boolean empty = grid.cells().stream().noneMatch(c -> c != null && !c.equals(Grid.CORE_ID));
        int tone = empty ? Ui.SAND : result.ok() ? Ui.GREEN : Ui.RED;
        g.fill(x, sy, x + w, sy + 15, 0xFF1A1418);
        Ui.wash(g, x, sy, w, 15, Ui.alpha(tone, 0.34));
        g.fill(x, sy, x + 2, sy + 15, tone);
        Ui.icon(g, empty ? "core" : result.ok() ? "check" : "cross", x + 9, sy + 8, tone);
        Component state = empty ? Component.translatable("screen.runemagic.ui.empty") : !result.ok() ? Component.translatable("screen.runemagic.ui.broken")
                : known != null ? Component.literal(known) : Component.translatable("screen.runemagic.ui.own");
        Ui.fitted(g, state.getString(), x + 17, sy + 4, w - 18 - (massive ? 11 : 0), 0xFFFFFFFF);
        if (massive) Ui.icon(g, "star", x + w - 6, sy + 8, Ui.time() % 1.2 < 0.6 ? 0xFFFFF0B8 : Ui.GOLD);

        int top = treeTop();
        if (empty) {
            Ui.wrapped(g, Ui.tr("screen.runemagic.ui.hint"), x, top + 2, w, Ui.SAND);
            return;
        }
        if (!result.ok()) {
            int ey = top + 1;
            for (SpellError e : result.errors()) {
                int h = Ui.wrapped(null, Ui.body(e.message()), 0, 0, w - 14, 0);
                if (ey + h + 6 > bottom - 6) break;
                Ui.round(g, x, ey, w, h + 5, 0xFF4A1E1A);
                Ui.outline(g, x, ey, w, h + 5, 0xFF8A3A2E);
                Ui.icon(g, "cross", x + 7, ey + 7, Ui.RED);
                Ui.wrapped(g, Ui.body(e.message()), x + 13, ey + 3, w - 14, 0xFFFFD0C8);
                ey += h + 8;
            }
            return;
        }
        scroll = Math.max(0, Math.min(scroll, Math.max(0, treeHeight - treeRoom())));
        scrollShown += (scroll - scrollShown) * 0.3;
        clip(g, infoX, top, infoX + infoW, bottom - 8);
        int ty = SpellView.links(g, registry, links, overcharged, x, top - (int) Math.round(scrollShown), infoW - 22);
        SpellView.stage(g, registry, result.spell(), x, ty, infoW - 22);
        g.disableScissor();
        scrollBar(g, infoX + infoW - 12, top, treeRoom(), scrollShown, treeHeight);
        if (treeHeight - scrollShown > treeRoom() + 4) Ui.sink(g, x, bottom - 20, infoW - 22, 12);
    }

    @Override
    protected void over(GuiGraphics g, int mx, int my, float partial) {
        if (spec == null || box != null || grabbed != null) return;
        Cell one = cellAt(mx, my);
        if (one != null && group.contains(one)) {
            Ui.tooltip(g, Component.translatable("screen.runemagic.ui.group", group.size()), 0xFFFFD35A,
                    List.of(Ui.tr("screen.runemagic.ui.group.move"), Ui.tr("screen.runemagic.ui.group.remove")), mx, my, width, height);
            return;
        }
        if (selected != null) {
            Cell over = cellAt(mx, my);
            boolean onSlot = over != null;
            if (!onSlot && (dragging || pieceAt(mx, my) == null)) {
                g.pose().pushPose();
                g.pose().translate(0, 0, 300);
                Ui.rune(g, registry.piece(GridDiff.pieceId(selected)), mx, my, Ui.time() * 4, GridDiff.isPolished(selected), 0.9f);
                g.pose().popPose();
            }
            if (over != null && gains.containsKey(over)) {
                List<Component> lines = new ArrayList<>();
                for (Synergies.Link l : gains.get(over)) {
                    if (gains.get(over).size() > 1) lines.add(Component.literal(l.name()).withColor(Ui.SYNERGY & 0xFFFFFF));
                    lines.add(Component.literal(l.description()));
                }
                Component name = gains.get(over).size() > 1 ? Component.translatable("screen.runemagic.ui.synergies") : Component.translatable("screen.runemagic.ui.synergy", gains.get(over).get(0).name());
                Ui.tooltip(g, name, Ui.SYNERGY, lines, mx, my, width, height);
                return;
            }
            if (dragging) return;
        }
        Synergies.Link link = linkAt(mx, my);
        if (link != null) {
            Ui.tooltip(g, Component.literal(link.name()), Ui.SYNERGY, List.of(Component.literal(link.description())), mx, my, width, height);
            return;
        }
        String key = pieceAt(mx, my);
        if (key != null) {
            note(g, key, null, mx, my);
            return;
        }
        Cell cell = cellAt(mx, my);
        if (cell != null && selected == null && grid.get(cell) != null && !cell.equals(spec.core())) {
            note(g, GridDiff.key(grid.get(cell), grid.isPolished(cell)), cell, mx, my);
        }
    }

    /** What a rune does; for a placed one, the side it turns to and its speed. */
    private void note(GuiGraphics g, String key, Cell cell, int mx, int my) {
        PieceDef d = registry.piece(GridDiff.pieceId(key));
        if (d == null) return;
        boolean pol = GridDiff.isPolished(key);
        List<Component> lines = new ArrayList<>();
        String kind = (d.kind() == PieceDef.Kind.RUNE ? d.family().name() : d.kind().name()).toLowerCase(java.util.Locale.ROOT);
        lines.add(Ui.tr("tooltip.runemagic.role", Component.translatable("tooltip.runemagic.kind." + kind),
                SpellView.num(d.stress() * (pol ? registry.rules().polishedStressMult() : 1))).withColor(0xB9A88E));
        String text = "tooltip.runemagic." + Ui.path(d.id());
        CompileResult.Rotation rot = cell == null ? null : result.rotations().get(cell);
        if (d.is(PieceDef.Family.TRIGGER) && d.readsDirection()) lines.add(Ui.tr(text + ".desc").withColor(Ui.CREAM & 0xFFFFFF));
        if (d.readsDirection()) {
            if (rot == null || rot.direction() == Direction.CW) lines.add(Ui.tr(text + ".cw").withColor(Ui.CW & 0xFFFFFF));
            if (rot == null || rot.direction() == Direction.CCW) lines.add(Ui.tr(text + ".ccw").withColor(Ui.CCW & 0xFFFFFF));
        } else {
            lines.add(Ui.tr(text + ".desc"));
        }
        if (rot != null) lines.add(Ui.tr("screen.runemagic.ui.rpm", SpellView.num(rot.rpm())).withColor(0xF0C56A));
        else if (cell != null) lines.add(Ui.tr("screen.runemagic.ui.still").withColor(0xFF7461));
        if (cell == null && !free() && available(key) <= 0) lines.add(Ui.tr("screen.runemagic.ui.none_left").withColor(0xFF7461));
        Component name = Component.literal(SpellView.spaced(d.name()));
        Ui.tooltip(g, pol ? Component.translatable("screen.runemagic.ui.polished_name", name) : name, Ui.color(d), lines,
                Synergies.partners(d.id(), registry, RuneData.clientExtras().reactions()).keySet().stream().map(registry::piece).filter(java.util.Objects::nonNull).toList(), mx, my, width, height);
    }
}
