package com.runemagic.client.vfx.setpiece;

import com.runemagic.client.cinematic.CameraStyle;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SetPiecesTest {

    @Test
    void sevenIceArchesHaveTwoFeetAndStayBelowEightHundredQuads() {
        float[] ribs = Sculpts.ribs();
        int stride = 10;
        assertTrue(7 * ribs.length / (4 * stride) < 800);
        boolean left = false, right = false, hooked = false;
        for (int i = 0; i < ribs.length; i += stride) {
            for (int j = 0; j < stride; j++) assertTrue(Float.isFinite(ribs[i + j]));
            left |= ribs[i] < -0.9f && ribs[i + 1] <= 0;
            right |= ribs[i] > 0.9f && ribs[i + 1] <= 0;
            hooked |= ribs[i + 1] > 1.2f && ribs[i + 2] < -0.3f;
        }
        assertTrue(left && right && hooked);
    }

    @Test
    void everyMassiveTemplateHasItsSetPieceAndCameraStyles() throws IOException {
        // the pieces need Minecraft, which unit tests do not have: read their registrations from the source
        StringBuilder source = new StringBuilder();
        for (String file : List.of("HeatPieces", "ColdPieces", "SpiritPieces")) {
            source.append(Files.readString(Path.of("src/main/java/com/runemagic/client/vfx/setpiece/" + file + ".java")));
        }
        List<String> massive = new ArrayList<>();
        try (var files = Files.list(Path.of("src/main/resources/data/runemagic/template"))) {
            for (Path f : files.toList()) {
                if (Files.readString(f).contains("\"massive\": true")) massive.add(f.getFileName().toString().replace(".json", ""));
            }
        }
        assertEquals(29, massive.size());
        assertEquals(List.of(), massive.stream().filter(id -> !source.toString().contains("pieces.put(\"" + id + "\"")).toList(), "no set piece");
        assertEquals(List.of(), massive.stream().filter(id -> !CameraStyle.SUITS.containsKey(id)).toList(), "no camera styles");
    }
}
