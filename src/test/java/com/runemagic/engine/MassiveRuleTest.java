package com.runemagic.engine;

import org.junit.jupiter.api.Test;

import java.io.StringReader;

import static org.junit.jupiter.api.Assertions.*;

class MassiveRuleTest {

    @Test
    void thresholdIsInclusive() {
        SpellRules r = SpellRules.DEFAULT;
        assertFalse(r.isMassive(74, 100));
        assertTrue(r.isMassive(75, 100));
        assertTrue(r.isMassive(100, 100));
    }

    @Test
    void cinematicOnlyForMassiveBrassCasts() {
        SpellRules r = SpellRules.DEFAULT;
        assertFalse(r.wantsCinematic(20, 100, true, false), "small");
        assertFalse(r.wantsCinematic(74, 100, true, false), "medium");
        assertTrue(r.wantsCinematic(75, 100, true, false), "massive on brass");
        assertFalse(r.wantsCinematic(100, 100, false, false), "massive on andesite");
    }

    @Test
    void flaggedTemplateAlwaysGetsACinematic() {
        assertTrue(SpellRules.DEFAULT.wantsCinematic(20, 100, false, true));
    }

    @Test
    void wandMaterialComesFromData() {
        String wand = "{\"width\":3,\"height\":3,\"core\":{\"row\":0,\"col\":0},\"rpm\":32,\"capacity\":256,\"mana_capacity\":1000";
        assertTrue(RegistryJson.parseWand("t:b", new StringReader(wand + ",\"material\":\"brass\"}")).brassClass());
        assertFalse(RegistryJson.parseWand("t:a", new StringReader(wand + "}")).brassClass());
    }

    @Test
    void fractionComesFromData() {
        SpellRules r = RegistryJson.parseRules(new StringReader("{\"massive_fraction\": 0.5}"));
        assertFalse(r.isMassive(49, 100));
        assertTrue(r.isMassive(50, 100));
    }
}
