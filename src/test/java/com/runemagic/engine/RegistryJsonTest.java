package com.runemagic.engine;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.StringReader;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class RegistryJsonTest {

    @Test
    void shippedDataLoads() throws IOException {
        RuneRegistry r = RegistryJson.loadDataDirectory(Path.of("src/main/resources/data"));
        for (String id : new String[]{"fire", "frost", "storm", "life", "point", "cone", "sphere", "on_hit", "power",
                "shaft", "large_cog_half", "large_cog_double"}) {
            assertNotNull(r.piece("runemagic:" + id), id);
        }
        assertEquals(PieceDef.Family.TRIGGER, r.piece("runemagic:on_hit").family());
        assertEquals(0.5, r.piece("runemagic:large_cog_half").ratio());
        assertFalse(r.piece("runemagic:shaft").isGear());
        WandSpec andesite = r.wand("runemagic:andesite");
        assertEquals(256, andesite.capacity());
        assertEquals(512, r.wand("runemagic:brass").capacity());
        assertEquals(4, r.rules().stressPerMana());
    }

    @Test
    void curveShorthandAndDefaults() {
        PieceDef d = RegistryJson.parsePiece("x:test_shape", new StringReader(
                "{\"family\":\"shape\",\"stats\":{\"radius\":2,\"range\":{\"base\":8,\"exp\":0.5}}}"));
        assertEquals("Test Shape", d.name());
        assertEquals(2, d.stats().get("radius").at(64, 32));
        assertEquals(8 * Math.sqrt(2), d.stats().get("range").at(64, 32), 1e-9);
    }

    @Test
    void malformedFilesFailWithTheirId() {
        assertThrows(IllegalArgumentException.class, () -> RegistryJson.parsePiece("x:a", new StringReader("{\"stress\":3}")));
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> RegistryJson.parsePiece("x:el", new StringReader("{\"family\":\"element\",\"cw\":{\"damage\":1}}")));
        assertTrue(e.getMessage().startsWith("rune x:el"), e.getMessage());
        assertThrows(IllegalArgumentException.class,
                () -> RegistryJson.parsePiece("x:t", new StringReader("{\"family\":\"trigger\"}")));
        assertThrows(IllegalArgumentException.class,
                () -> RegistryJson.parsePiece("x:c", new StringReader("{\"kind\":\"large_cog\",\"ratio\":1}")));
        assertThrows(IllegalArgumentException.class,
                () -> RegistryJson.parsePiece("x:s", new StringReader("{\"kind\":\"shaft\",\"ratio\":2}")));
        assertThrows(IllegalArgumentException.class, () -> RegistryJson.parseWand("x:w", new StringReader(
                "{\"width\":3,\"height\":3,\"core\":{\"row\":5,\"col\":0},\"rpm\":32,\"capacity\":256,\"mana_capacity\":10}")));
    }

    @Test
    void gridTextRoundTrip() {
        Grid g = Grid.parse("core fire\n. x:other", "runemagic");
        assertEquals(Grid.CORE_ID, g.get(new Cell(0, 0)));
        assertEquals("runemagic:fire", g.get(new Cell(0, 1)));
        assertNull(g.get(new Cell(1, 0)));
        assertEquals("x:other", g.get(new Cell(1, 1)));
        assertThrows(IllegalArgumentException.class, () -> Grid.parse("core fire\n.", "runemagic"));
    }
}
