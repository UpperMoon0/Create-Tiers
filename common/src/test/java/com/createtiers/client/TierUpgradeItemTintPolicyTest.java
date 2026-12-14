package com.createtiers.client;

import net.minecraft.resources.ResourceLocation;
import com.createtiers.api.Tier;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TierUpgradeItemTintPolicyTest {

    private static ResourceLocation id(String value) {
        return ResourceLocation.tryParse(value);
    }

    @Test
    void fullTintUsesMechanicalChannelForAnySprite() {
        assertEquals(TierUpgradeItemTintPolicy.SHAFT_TINT, TierUpgradeItemTintPolicy.tintIndex(
                TierUpgradeItemTintPolicy.Mode.FULL,
                id("minecraft:block/spruce_planks")));
        assertEquals(TierUpgradeItemTintPolicy.SHAFT_TINT, TierUpgradeItemTintPolicy.tintIndex(
                TierUpgradeItemTintPolicy.Mode.FULL,
                id("create:block/brass_casing")));
    }

    @Test
    void shaftOnlyTintsAxisButPreservesCasing() {
        assertEquals(TierUpgradeItemTintPolicy.SHAFT_TINT, TierUpgradeItemTintPolicy.tintIndex(
                TierUpgradeItemTintPolicy.Mode.SHAFT_ONLY,
                id("create:block/axis")));
        assertEquals(TierUpgradeItemTintPolicy.SHAFT_TINT, TierUpgradeItemTintPolicy.tintIndex(
                TierUpgradeItemTintPolicy.Mode.SHAFT_ONLY,
                id("create:block/axis_top")));
        assertEquals(-1, TierUpgradeItemTintPolicy.tintIndex(
                TierUpgradeItemTintPolicy.Mode.SHAFT_ONLY,
                id("create:block/encased_chain_drive")));
    }

    @Test
    void cogwheelSeparatesShaftAndWheelChannels() {
        assertEquals(TierUpgradeItemTintPolicy.SHAFT_TINT, TierUpgradeItemTintPolicy.tintIndex(
                TierUpgradeItemTintPolicy.Mode.COGWHEEL,
                id("create:block/cogwheel_axis")));
        assertEquals(TierUpgradeItemTintPolicy.COGWHEEL_TINT, TierUpgradeItemTintPolicy.tintIndex(
                TierUpgradeItemTintPolicy.Mode.COGWHEEL,
                id("create:block/cogwheel")));
        assertEquals(TierUpgradeItemTintPolicy.COGWHEEL_TINT, TierUpgradeItemTintPolicy.tintIndex(
                TierUpgradeItemTintPolicy.Mode.COGWHEEL,
                id("create:block/large_cogwheel")));
        assertEquals(-1, TierUpgradeItemTintPolicy.tintIndex(
                TierUpgradeItemTintPolicy.Mode.COGWHEEL,
                id("create:block/andesite_encased_cogwheel_side")));
    }
    @Test
    void addonChannelsAreNeverClaimedByTheTierLookup() {
        for (int channel : new int[] {-1, 0, 1, 2, 7, 255}) {
            assertFalse(TierUpgradeItemTintPolicy.isTierTint(channel));
        }
        assertTrue(TierUpgradeItemTintPolicy.isTierTint(TierUpgradeItemTintPolicy.SHAFT_TINT));
        assertTrue(TierUpgradeItemTintPolicy.isTierTint(TierUpgradeItemTintPolicy.COGWHEEL_TINT));
    }

    @Test
    void onlyReservedChannelsReceiveTierColorsAndUntieredStacksRemainUntinted() {
        Tier tier = new Tier("test", 256, 1024, 0x123456, 0xabcdef, null);
        assertEquals(0x123456, TierUpgradeItemTintPolicy.color(tier, TierUpgradeItemTintPolicy.SHAFT_TINT));
        assertEquals(0xabcdef, TierUpgradeItemTintPolicy.color(tier, TierUpgradeItemTintPolicy.COGWHEEL_TINT));
        assertEquals(-1, TierUpgradeItemTintPolicy.color(null, TierUpgradeItemTintPolicy.SHAFT_TINT));
        assertEquals(-1, TierUpgradeItemTintPolicy.color(null, TierUpgradeItemTintPolicy.COGWHEEL_TINT));
        assertEquals(-1, TierUpgradeItemTintPolicy.color(tier, 0));
        assertEquals(-1, TierUpgradeItemTintPolicy.color(tier, 1));
        assertEquals(-1, TierUpgradeItemTintPolicy.color(tier, 2));
    }
}
