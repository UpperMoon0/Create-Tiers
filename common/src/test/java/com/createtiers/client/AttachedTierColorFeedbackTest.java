package com.createtiers.client;

import net.createmod.catnip.theme.Color;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

class AttachedTierColorFeedbackTest {
    private static final int BASE = 0x204080;

    @Test
    void fullStressAndRecoveryEffectsRemainVisible() {
        assertEquals(Color.RED.getRGB(), AttachedTierVisuals.withStress(BASE, 1).getRGB());
        assertEquals(Color.SPRING_GREEN.getRGB(), AttachedTierVisuals.withStress(BASE, -1).getRGB());
        assertNotEquals(BASE, AttachedTierVisuals.withStress(BASE, 0.5f).getRGB());
        assertNotEquals(BASE, AttachedTierVisuals.withStress(BASE, -0.5f).getRGB());
    }

    @Test
    void transitionReturnsToTheSameTierMaterial() {
        int before = AttachedTierVisuals.withStress(BASE, 0).getRGB();
        AttachedTierVisuals.withStress(BASE, 1);
        AttachedTierVisuals.withStress(BASE, -1);
        assertEquals(new Color(BASE).getRGB(), before);
        assertEquals(before, AttachedTierVisuals.withStress(BASE, 0).getRGB());
    }
}
