package com.createtiers.client;

import com.createtiers.api.Tier;
import com.createtiers.api.Transmission;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

class TransmissionTranslationTest {
    @Test void clutchUsesMinecraftDescriptionKeyForNestedTierPaths() {
        assertEquals("block.createtiers.transmission_input_alloy.steel",
                TransmissionModels.translationKey("transmission_input_alloy/steel"));
    }

    @Test void reverseMountCannotOverwriteExplicitCartridgeInstructions() {
        var a = new Tier("a", 64, 1024);
        var b = new Tier("b", 128, 2048);
        var c = new Tier("c", 256, 4096);
        var pair = new Transmission("auto_a__b", a, b, 2, 1024, 1, true, false, true, true, true, true);
        var explicit = new Transmission("auto_a__b_reverse_mount", a, c, 4, 1024, 1, false, true, false, true, true);
        assertEquals(explicit.cartridgeId(), TransmissionPonder.sceneId(explicit));
        assertNotEquals(TransmissionPonder.sceneId(pair), TransmissionPonder.sceneId(pair.opposite()));
        assertNotEquals(TransmissionPonder.sceneId(explicit), TransmissionPonder.sceneId(pair.opposite()));
    }
}
