import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.*;
import java.util.*;
import javax.imageio.ImageIO;

/**
 * Draws the interface art as pixel art, one texel per interface pixel. The runes are the item sprites themselves, with
 * their teeth redrawn in four steps of a turn. java GenUi.java <assets/runemagic/textures>
 */
public class GenUi {
    static Path out, items;
    // dark outline, shade, base, light, shine
    static final int[] BRASS = {0x23160C, 0x6B4420, 0xA8742F, 0xD9A447, 0xFFE39A};
    static final int[] WOOD = {0x1A110C, 0x4A2F1E, 0x6E4A2E, 0x8E6440, 0xB58A5C};
    static final int[] GREY = {0x2A2A2A, 0x6A6A6A, 0x9A9A9A, 0xC8C8C8, 0xFFFFFF};
    static final int FACE = 0x2B2622;

    public static void main(String[] a) throws Exception {
        out = Path.of(a[0], "gui", "ui");
        items = Path.of(a[0], "item");
        if (Files.exists(out)) try (var s = Files.walk(out)) {
            for (Path p : s.filter(Files::isRegularFile).toList()) Files.delete(p);
        }
        Files.createDirectories(out.resolve("icon"));
        Files.createDirectories(out.resolve("rune"));
        repaintSigns(); panels(); buttons(); sockets(); runes(); wand(); dial(); wheel(); icons();
        save(cog(96, 12, 9, 26, 6, GREY, false), "bigcog");
    }

    static BufferedImage img(int w, int h) { return new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB); }
    static void save(BufferedImage i, String n) throws Exception { ImageIO.write(i, "png", out.resolve(n + ".png").toFile()); }
    static void px(BufferedImage i, int x, int y, int rgb) { if (x >= 0 && y >= 0 && x < i.getWidth() && y < i.getHeight()) i.setRGB(x, y, 0xFF000000 | rgb); }
    static void box(BufferedImage i, int x, int y, int w, int h, int rgb) { for (int b = y; b < y + h; b++) for (int a = x; a < x + w; a++) px(i, a, b, rgb); }
    static void clear(BufferedImage i, int x, int y) { i.setRGB(x, y, 0); }
    static int noise(int x, int y, int seed) { int h = x * 374761393 + y * 668265263 + seed * 1274126177; h = (h ^ h >>> 13) * 1103515245; return (h ^ h >>> 16) & 0xFF; }
    static int shade(int rgb, int by) {
        int r = Math.max(0, Math.min(255, (rgb >> 16 & 255) + by)), g = Math.max(0, Math.min(255, (rgb >> 8 & 255) + by)), b = Math.max(0, Math.min(255, (rgb & 255) + by));
        return r << 16 | g << 8 | b;
    }

    // ---- plates ----
    /** Dark planks, 8 high and 32 long, like a block's side. */
    static int plank(int x, int y) {
        x = Math.floorMod(x, 32); y = Math.floorMod(y, 32);
        int row = y / 8, in = y % 8, joint = new int[]{21, 5, 28, 12}[row];
        if (in == 7) return 0x241913;
        if (x == joint) return 0x271B14;
        int c = new int[]{0x3B2A21, 0x37271F, 0x3D2C23, 0x36261E}[row];
        if (in == 0) c = shade(c, 5);
        int n = noise(x / 5, y, 3);
        return shade(c, n < 60 ? -4 : n > 215 ? 4 : 0);
    }
    /** Dark slab, quieter, for words. */
    static int slate(int x, int y) {
        x = Math.floorMod(x, 16); y = Math.floorMod(y, 16);
        int n = noise(x / 2, y, 9);
        return shade(0x262126, n < 45 ? -4 : n > 220 ? 5 : 0);
    }

    static BufferedImage frame(boolean slate) {
        BufferedImage i = img(52, 52);
        for (int y = 0; y < 52; y++) for (int x = 0; x < 52; x++) {
            px(i, x, y, slate ? slate(x - 10, y - 10) : plank(x - 10, y - 10));
            int d = Math.min(Math.min(x, 51 - x), Math.min(y, 51 - y));
            boolean top = d == y || d == x;
            if (d == 0) px(i, x, y, BRASS[0]);
            else if (d == 1) px(i, x, y, top ? BRASS[4] : BRASS[2]);
            else if (d <= 3) px(i, x, y, shade(BRASS[3], noise(x, y, 5) < 50 ? -14 : noise(x, y, 5) > 225 ? 10 : 0));
            else if (d == 4) px(i, x, y, top ? BRASS[1] : BRASS[1]);
            else if (d == 5) px(i, x, y, BRASS[0]);
            else if (d == 6 && (y == 6 || x == 6)) px(i, x, y, shade(i.getRGB(x, y) & 0xFFFFFF, -14));
        }
        // square corner plates with a bolt
        for (int[] c : new int[][]{{0, 0}, {42, 0}, {0, 42}, {42, 42}}) {
            box(i, c[0], c[1], 10, 10, BRASS[0]);
            box(i, c[0] + 1, c[1] + 1, 8, 8, BRASS[2]);
            box(i, c[0] + 1, c[1] + 1, 8, 1, BRASS[4]);
            box(i, c[0] + 1, c[1] + 1, 1, 8, BRASS[4]);
            box(i, c[0] + 2, c[1] + 2, 6, 6, BRASS[3]);
            box(i, c[0] + 3, c[1] + 3, 4, 4, BRASS[0]);
            box(i, c[0] + 4, c[1] + 4, 2, 2, BRASS[2]);
            px(i, c[0] + 4, c[1] + 4, BRASS[4]);
        }
        return i;
    }

    static void panels() throws Exception {
        save(frame(false), "panel");
        save(frame(true), "panel_slate");
        // the name plate: solid brass, notched, a bolt at each end
        BufferedImage p = img(40, 22);
        for (int y = 0; y < 22; y++) for (int x = 0; x < 40; x++) {
            int d = Math.min(Math.min(x, 39 - x), Math.min(y, 21 - y));
            int c = d == 0 ? BRASS[0] : d == 1 ? (y == 1 || x == 1 ? BRASS[4] : BRASS[1]) : y > 17 ? BRASS[2] : shade(BRASS[3], noise(x / 4, y, 2) < 40 ? -10 : noise(x / 4, y, 2) > 220 ? 8 : 0);
            px(p, x, y, c);
        }
        for (int s = 0; s < 2; s++) {
            int x0 = s == 0 ? 5 : 31;
            box(p, x0, 9, 4, 4, BRASS[0]); box(p, x0 + 1, 10, 2, 2, BRASS[2]); px(p, x0 + 1, 10, BRASS[4]);
            for (int y : new int[]{0, 21}) for (int k = 0; k < 3; k++) clear(p, s == 0 ? k : 39 - k, y);
            for (int k = 1; k < 3; k++) { clear(p, s == 0 ? 0 : 39, k); clear(p, s == 0 ? 0 : 39, 21 - k); }
            int e = s == 0 ? 1 : 38;
            for (int y : new int[]{1, 2, 19, 20}) px(p, e, y, BRASS[0]);
            for (int y : new int[]{1, 20}) px(p, s == 0 ? 2 : 37, y, BRASS[0]);
        }
        save(p, "plaque");
        BufferedImage t = img(24, 24);
        for (int y = 0; y < 24; y++) for (int x = 0; x < 24; x++) {
            int d = Math.min(Math.min(x, 23 - x), Math.min(y, 23 - y));
            px(t, x, y, d == 0 ? BRASS[0] : d == 1 ? (x == 1 || y == 1 ? BRASS[3] : BRASS[2]) : d == 2 ? BRASS[0] : slate(x - 4, y - 4));
        }
        for (int[] c : new int[][]{{1, 1}, {20, 1}, {1, 20}, {20, 20}}) { box(t, c[0], c[1], 3, 3, BRASS[3]); px(t, c[0] + 1, c[1] + 1, BRASS[0]); px(t, c[0], c[1], BRASS[4]); }
        save(t, "tip");
    }

    static void buttons() throws Exception {
        String[] names = {"button", "button_hover", "button_lit", "button_off"};
        for (int k = 0; k < 4; k++) {
            BufferedImage i = img(24, 20);
            int[] m = k == 3 ? new int[]{0x17120F, 0x2C2420, 0x3A302A, 0x4A3E36, 0x54473D} : BRASS;
            for (int y = 0; y < 20; y++) for (int x = 0; x < 24; x++) {
                int d = Math.min(Math.min(x, 23 - x), Math.min(y, 19 - y));
                int face = k == 3 ? 0x2A221E : k == 2 ? BRASS[3] : plank(x - 4, y - 2);
                if (k == 1) face = shade(face, 26);
                if (d == 0) px(i, x, y, m[0]);
                else if (y == 18) px(i, x, y, m[1]);
                else if (d == 1) px(i, x, y, y == 1 || x == 1 ? m[k == 1 || k == 2 ? 4 : 3] : m[2]);
                else if (d == 2) px(i, x, y, k == 2 ? (y == 2 ? BRASS[3] : BRASS[2]) : y == 2 || x == 2 ? shade(face, -14) : y == 17 ? m[2] : face);
                else px(i, x, y, face);
            }
            save(i, names[k]);
        }
    }

    static void sockets() throws Exception {
        for (int k = 0; k < 2; k++) {
            BufferedImage i = img(18, 18);
            box(i, 0, 0, 18, 18, k == 0 ? 0x18110D : 0x130D0A);
            box(i, 0, 17, 18, 1, k == 0 ? 0x8A5E2A : 0x5B4030); box(i, 17, 0, 1, 18, k == 0 ? 0x8A5E2A : 0x5B4030);
            box(i, 1, 1, 16, 16, 0x211916);
            box(i, 1, 1, 16, 1, 0x1A1310); box(i, 1, 1, 1, 16, 0x1A1310);
            for (int[] b : new int[][]{{3, 3}, {14, 3}, {3, 14}, {14, 14}}) px(i, b[0], b[1], 0x30251F);
            save(i, k == 0 ? "socket" : "shelf");
        }
        // a frame the code colours: pointed at, jammed, turning
        BufferedImage f = img(18, 18);
        for (int y = 0; y < 18; y++) for (int x = 0; x < 18; x++) if (Math.min(Math.min(x, 17 - x), Math.min(y, 17 - y)) == 0) px(f, x, y, 0xFFFFFF);
        save(f, "socket_rim");
    }

    // ---- cogs ----
    /** A cog in {@code frames} steps of one tooth, stacked downward; lit from the top left. */
    static BufferedImage cog(int size, int teeth, int tall, int hole, int frames, int[] m, boolean face) {
        BufferedImage i = img(size, size * frames);
        double c = (size - 1) / 2.0, R = size / 2.0, body = R - tall, pitch = 2 * Math.PI / teeth;
        for (int k = 0; k < frames; k++) {
            boolean[][] in = new boolean[size][size];
            for (int y = 0; y < size; y++) for (int x = 0; x < size; x++) {
                double dx = x - c, dy = y - c, r = Math.hypot(dx, dy), a = Math.atan2(dy, dx) - k * pitch / frames;
                double off = Math.abs(a / pitch - Math.rint(a / pitch)) * pitch * r;
                in[y][x] = r >= hole && (r <= body || r <= R && off <= pitch * R * 0.25);
            }
            for (int y = 0; y < size; y++) for (int x = 0; x < size; x++) {
                if (!in[y][x]) continue;
                double dx = x - c, dy = y - c, r = Math.hypot(dx, dy), light = -(dx + dy) / Math.max(1, r) / 1.415;
                boolean edge = x == 0 || y == 0 || x == size - 1 || y == size - 1 || !in[y - 1][x] || !in[y + 1][x] || !in[y][x - 1] || !in[y][x + 1];
                int rgb = edge ? m[0] : light > 0.55 ? m[4] : light > -0.1 ? m[3] : light > -0.65 ? m[2] : m[1];
                if (!edge && r < body - 2 && r > hole + 3) rgb = light > 0 ? m[2] : shade(m[2], -12);
                px(i, x, y + k * size, rgb);
            }
            if (face) for (int y = 0; y < size; y++) for (int x = 0; x < size; x++) if (Math.hypot(x - c, y - c) < hole) px(i, x, y + k * size, FACE);
        }
        return i;
    }

    /** Pillar and power looked like line and uplift: their signs are drawn anew on the item sprites. */
    static void repaintSigns() throws Exception {
        sign("pillar_rune", new String[]{
                ".#####.",
                "..###..",
                "..#.#..",
                "..#.#..",
                "..#.#..",
                "..###..",
                ".#####."}, new int[]{0xFFF295, 0xFFE78E, 0xFADC87, 0xEDD080, 0xE0C579, 0xD4BA73, 0xC7AF6C});
        sign("power_rune", new String[]{
                "...#...",
                "..###..",
                ".##.##.",
                "##.#.##",
                "..###..",
                ".##.##.",
                "##...##"}, new int[]{0xFFE8F0, 0xFFDDE5, 0xFAD3DA, 0xEDC8CE, 0xE0BDC3, 0xD4B2B8, 0xC7A8AD});
    }

    static void sign(String item, String[] art, int[] rows) throws Exception {
        File f = items.resolve(item + ".png").toFile();
        BufferedImage in = ImageIO.read(f), i = img(16, 16);
        for (int y = 0; y < 16; y++) for (int x = 0; x < 16; x++) {
            i.setRGB(x, y, in.getRGB(x, y));
            if (Math.abs(x - 7) <= 4 && Math.abs(y - 7) <= 4 && Math.hypot(x - 7, y - 7) < 4.9) px(i, x, y, FACE);
        }
        for (int y = 0; y < 7; y++) for (int x = 0; x < 7; x++) if (art[y].charAt(x) == '#') px(i, x + 4, y + 4, rows[y]);
        ImageIO.write(i, "png", f);
    }

    static void runes() throws Exception {
        List<String> names = new ArrayList<>(List.of("shaft", "large_cog_double", "large_cog_half"));
        try (var s = Files.list(items)) {
            s.map(p -> p.getFileName().toString()).filter(n -> n.endsWith("_rune.png")).map(n -> n.substring(0, n.length() - 4)).sorted().forEach(names::add);
        }
        for (String n : names) save(turning(ImageIO.read(items.resolve(n + ".png").toFile())), "rune/" + n);
        // the core: a brass cog around a blue stone
        BufferedImage core = ImageIO.read(items.resolve("point_rune.png").toFile()), c = img(16, 16);
        for (int y = 0; y < 16; y++) for (int x = 0; x < 16; x++) {
            c.setRGB(x, y, core.getRGB(x, y));
            double r = Math.hypot(x - 7, y - 7);
            if (r < 4.9) px(c, x, y, FACE);
            if (Math.abs(x - 7) + Math.abs(y - 7) <= 3) px(c, x, y, x + y < 12 ? 0xE4FBFF : x + y < 14 ? 0x9BE4FF : x + y < 16 ? 0x5EC8F0 : 0x2F86BE);
        }
        save(turning(c), "rune/core");
    }

    /** The sprite, then its teeth moved on by a quarter, half and three quarters of a tooth. */
    static BufferedImage turning(BufferedImage s) {
        BufferedImage i = img(16, 64);
        for (int k = 0; k < 4; k++) for (int y = 0; y < 16; y++) for (int x = 0; x < 16; x++) {
            double dx = x - 7, dy = y - 7, r = Math.hypot(dx, dy), pitch = Math.PI / 4;
            if (k == 0 || r <= 5.05) { i.setRGB(x, y + 16 * k, s.getRGB(x, y)); continue; }
            double a = Math.atan2(dy, dx) - k * pitch / 4, off = Math.abs(a / pitch - Math.rint(a / pitch)) * pitch * r;
            if (r > 5.9 && (r > 7.6 || off > 1.75)) continue;
            // the light stays: the nearest lit pixel of the resting rim
            int best = 0; double near = 1e9;
            for (int v = 0; v < 16; v++) for (int u = 0; u < 16; u++) {
                if (s.getRGB(u, v) >>> 24 == 0 || Math.hypot(u - 7, v - 7) <= 5.05) continue;
                double d = Math.hypot(u - x, v - y);
                if (d < near) { near = d; best = s.getRGB(u, v); }
            }
            i.setRGB(x, y + 16 * k, best);
        }
        return i;
    }

    // ---- the wand's ends ----
    static void wand() throws Exception {
        String[] gem = {
                "......oo......",
                ".....oWLo.....",
                "....oWWLLo....",
                "....oWLLBo....",
                "...oWWLLBBo...",
                "...oWLLBBBo...",
                "...oWLLBBDo...",
                "o..oLLBBBDo..o",
                "ohoooLBBDoooho",
                "ohsooLBBDoosho",
                "ohssooBDoossdo",
                ".ohssooooossd.",
                "..ohhsssssdo..",
                "...oohssdoo...",
                ".....ohdo.....",
                "....ohssdo...."};
        save(art(gem), "gem");
        String[] handle = {
                "..ohhssdo..",
                "..oooooo...",
                "..ohhssdo..",
                "...owwbo...",
                "...owwbo...",
                "...ohsdo...",
                "...owwbo...",
                "...owwbo...",
                "...ohsdo...",
                "...owwbo...",
                "...owwbo...",
                "..ohhssdo..",
                ".ohhsssddo.",
                ".ohsssssdo.",
                "..odddddo..",
                "...ooooo..."};
        save(art(handle), "handle");
    }

    static BufferedImage art(String[] rows) {
        BufferedImage i = img(rows[0].length(), rows.length);
        Map<Character, Integer> m = Map.ofEntries(Map.entry('o', BRASS[0]), Map.entry('h', BRASS[4]), Map.entry('s', BRASS[3]), Map.entry('d', BRASS[1]),
                Map.entry('w', WOOD[3]), Map.entry('b', WOOD[1]), Map.entry('W', 0xF2FDFF), Map.entry('L', 0xA6E6FF), Map.entry('B', 0x5EBBEA), Map.entry('D', 0x2F79B4), Map.entry('#', 0xFFFFFF));
        for (int y = 0; y < rows.length; y++) for (int x = 0; x < rows[y].length(); x++) if (rows[y].charAt(x) != '.') px(i, x, y, m.get(rows[y].charAt(x)));
        return i;
    }

    static void dial() throws Exception {
        BufferedImage i = img(42, 42);
        for (int y = 0; y < 42; y++) for (int x = 0; x < 42; x++) {
            double dx = x - 20.5, dy = y - 20.5, r = Math.hypot(dx, dy), light = -(dx + dy) / Math.max(1, r) / 1.415;
            if (r > 20.8) continue;
            double turn = (Math.toDegrees(Math.atan2(dy, dx)) - 135 + 720) % 360 / 270;
            int c = r > 19.8 ? BRASS[0] : r > 18.8 ? (light > 0 ? BRASS[4] : BRASS[2]) : r > 16.8 ? (light > 0 ? BRASS[3] : BRASS[2]) : r > 15.8 ? BRASS[0] : 0xE9D9B6;
            if (r <= 15.8 && light > 0.2 && r > 14.8) c = 0xC9B58C;
            if (r <= 14.9 && r > 11.9 && turn <= 1) c = turn < 0.6 ? 0x5FA85A : turn < 0.85 ? 0xE0A23A : 0xC8452F;
            px(i, x, y, c);
        }
        for (int k = 0; k <= 8; k++) {
            double a = Math.toRadians(135 + 270 * k / 8.0);
            for (double r = k % 4 == 0 ? 10 : 12; r < 15; r += 0.5) px(i, (int) Math.round(20.5 + r * Math.cos(a)), (int) Math.round(20.5 + r * Math.sin(a)), 0x3A2A1C);
        }
        save(i, "dial");
    }

    // ---- the Grimoire's wheel ----
    static void wheel() throws Exception {
        int n = 224;
        BufferedImage rim = cog(n, 16, 11, 90, 4, BRASS, false);
        save(rim, "wheel");
        BufferedImage face = img(n, n);
        BufferedImage[] page = new BufferedImage[4];
        for (int k = 0; k < 4; k++) page[k] = img(n, n);
        for (int y = 0; y < n; y++) for (int x = 0; x < n; x++) {
            double dx = x - 111.5, dy = y - 111.5, r = Math.hypot(dx, dy);
            if (r > 92) continue;
            int cut = (int) Math.abs(Math.abs(dx) - Math.abs(dy));
            int c = plank(x, y);
            if (r > 91) c = BRASS[0];
            if (r < 34) c = r > 33 ? BRASS[0] : r > 31 ? (dx + dy < 0 ? BRASS[4] : BRASS[2]) : r > 29 ? (dx + dy < 0 ? BRASS[3] : BRASS[1]) : r > 28 ? BRASS[0] : slate(x, y);
            else if (cut <= 2) c = cut == 2 ? BRASS[0] : dx * dy > 0 ? BRASS[3] : BRASS[2];
            else {
                int k = Math.abs(dx) > Math.abs(dy) ? (dx > 0 ? 1 : 3) : dy < 0 ? 0 : 2;
                int a = r > 88 || r < 37 || cut <= 4 ? 255 : r > 74 ? 120 : r > 58 ? 84 : 52;
                page[k].setRGB(x, y, a << 24 | 0xFFFFFF);
            }
            px(face, x, y, c);
        }
        save(face, "wheel_face");
        for (int k = 0; k < 4; k++) save(page[k], "wheel_page_" + k);
        save(cog(58, 12, 5, 19, 4, BRASS, true), "hub");
    }

    // ---- small white signs, coloured by the code ----
    static void icons() throws Exception {
        Map<String, String> m = new LinkedHashMap<>();
        m.put("check", "......../.......#/......##/#....##./##..##../.####.../..##..../........");
        m.put("cross", "......../##...##./.##.##../..###.../.##.##../##...##./......../........");
        m.put("book", "......../###.###./#..#..#./#..#..#./#..#..#./###.###./...#..../........");
        m.put("undo", "..#...../.##...../######../.##...#./..#...#./......#./..####../........");
        m.put("back", "...#..../..##..../.######./#######./.######./..##..../...#..../........");
        m.put("star", "...#..../...#..../..###.../#######./..###.../...#..../...#..../........");
        m.put("drop", "...#..../..###.../..###.../.#####../.#####../.#####../..###.../........");
        m.put("lens", "..###.../.#...#../.#...#../.#...#../..###.../.##...../##....../........");
        m.put("clock", "..###.../.#.#.#../#..#..#./#..##.#./#.....#./.#...#../..###.../........");
        m.put("link", "......../.###..../.#.#..../.#####../...#.#../...###../......../........");
        m.put("bolt", "....##../...##.../..##..../.#####../...##.../..##..../.##...../........");
        m.put("core", "...#..../..###.../.#####../#######./.#####../..###.../...#..../........");
        m.put("turn_cw", "..###.#./.#...##./#...###./#......./#.....#./.#...#../..###.../........");
        m.put("turn_ccw", "#.###.../##...#../###...#./......#./#.....#./.#...#../..###.../........");
        for (var e : m.entrySet()) save(art(e.getValue().split("/")), "icon/" + e.getKey());
        save(art(new String[]{"###..", "..#..", "#####", ".###.", "..#.."}), "icon/mini_cw");
        save(art(new String[]{"..#..", ".###.", "#####", "..#..", "###.."}), "icon/mini_ccw");
    }
}
