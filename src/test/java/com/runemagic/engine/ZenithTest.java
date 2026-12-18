package com.runemagic.engine;

import org.junit.jupiter.api.Test;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.*;

/** The Zenith modifier gives the shape its sky point, capped however many are stacked. */
class ZenithTest {

    private static Spell.Effect compile(RuneRegistry reg, String grid) {
        CompileResult r = new SpellCompiler(reg).compile(Grid.parse(grid, "runemagic"), reg.wand("runemagic:andesite"));
        assertTrue(r.ok(), r.errors().toString());
        return r.spell().effects().get(0);
    }

    @Test
    void twelveBlocksUpAndSixteenAtMost() throws IOException {
        RuneRegistry reg = RegistryJson.loadDataDirectory(M2EngineTest.DATA);
        Spell.Effect one = compile(reg, ". core .\n. line zenith\n. fire .\n. . .\n. . .\n. . .");
        assertEquals(12, one.stat("zenith_height", 0), 1e-9);
        assertEquals(8, one.stat("zenith_delay_ticks", 0), 1e-9);
        Spell.Effect two = compile(reg, ". core .\nzenith line zenith\n. fire .\n. . .\n. . .\n. . .");
        assertEquals(16, two.stat("zenith_height", 0), 1e-9);
    }
}
