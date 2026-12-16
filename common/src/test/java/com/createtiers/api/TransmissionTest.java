package com.createtiers.api;

import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class TransmissionTest {
    private final Map<String, Object> config = new HashMap<>(Map.of("name", "bench",
            "inputTier", "primary", "outputTier", "pack:secondary"));

    @BeforeEach
    void register() {
        TierRegistry.clear();
        TierRegistry.register(ResourceLocation.tryParse("createtiers:primary"), new Tier("primary", 256, 1024));
        TierRegistry.register(ResourceLocation.tryParse("pack:secondary"), new Tier("secondary", 64, 512));
    }

    @AfterEach void clear() { TierRegistry.clear(); }

    @Test void destinationLimitIsIndependentOfGeneratorSupply() {
        config.put("efficiency", 0.8);
        Transmission.register(config);
        var profile = Transmission.all().iterator().next();
        var offer = profile.plan(false, 128, 1024, 0, 0, 0);
        assertEquals(new Transmission.Flow(32, 0, 0, true), profile.settle(offer, 128, 0, 0));
        assertEquals(new Transmission.Flow(32, 256, 0, true), profile.settle(offer, 128, 256, 512));
        assertEquals(new Transmission.Flow(32, 512, 640, false), profile.settle(offer, 128, 512, 512));
        assertEquals(new Transmission.Flow(32, 512, 160, false), profile.settle(offer, 128, 2048, 128));
    }

    @Test void weakestDestinationLimitsBothDirectionsWithoutLatchingPreviousCapacity() {
        config.put("allowReverse", true);
        Transmission.register(config);
        var profile = Transmission.all().iterator().next();
        for (boolean reverse : new boolean[]{false, true}) {
            var raw = profile.plan(reverse, 32, 512, 0, 0, 256);
            var stalled = raw.limitedBy(128, 256);
            assertTrue(stalled.overload());
            assertEquals(128, stalled.available());
            assertEquals(0, stalled.draw());
            assertEquals(256, raw.limitedBy(512, 256).draw());
            var exact = profile.plan(reverse, 32, 512, 0, 0, 128).limitedBy(128, 128);
            assertFalse(exact.overload());
            assertEquals(128, exact.draw());
        }
    }

    @Test void fourTiersCoverEveryDirectionWithSixItems() {
        TierRegistry.register(ResourceLocation.tryParse("pack:third"), new Tier("third", 512, 2048));
        TierRegistry.register(ResourceLocation.tryParse("pack:fourth"), new Tier("fourth", 1024, 4096));
        TierRegistry.freeze();
        assertEquals(6, Transmission.all().size());
        assertEquals(6, Transmission.installations().stream().map(Transmission::cartridgeId).distinct().count());
        assertEquals(4, Transmission.installations().stream().map(Transmission::clutchId).distinct().count());
        var directions = new java.util.HashSet<String>();
        for (var p : Transmission.installations()) {
            assertTrue(p.generated() && p.allowReverse());
            assertTrue(directions.add(p.input().getName() + "/" + p.output().getName()));
            assertNotEquals(p.input(), p.output());
            assertEquals(Math.min(p.input().getMaxSU(), p.output().getMaxSU()), p.maxTransferSU());
            assertEquals(p.output().getMaxRPM(), p.plan(false, p.input().getMaxRPM(), 512, 0, 0, 0).rpm());
            assertEquals(p, p.opposite().opposite());
        }
        assertEquals(12, directions.size());
    }

    @Test void explicitOneWayPairSuppressesBothAutomaticMounts() {
        Transmission.register(config);
        TierRegistry.freeze();
        assertEquals(1, Transmission.installations().size());
        var p = Transmission.all().iterator().next();
        assertFalse(p.allowReverse());
        assertNull(p.opposite());
    }

    @Test void customOnlyAndExclusions() {
        Transmission.configure(Map.of("automatic", false));
        TierRegistry.freeze();
        assertTrue(Transmission.all().isEmpty());
        TierRegistry.unfreeze();
        Transmission.configure(Map.of("excludePairs", java.util.List.of(java.util.List.of("pack:secondary", "primary"))));
        TierRegistry.freeze();
        assertTrue(Transmission.all().isEmpty());
        assertThrows(IllegalStateException.class, () -> Transmission.configure(Map.of()));
    }

    @Test void specializedNeedsOptInAndShaftlessNeedsExplicitRecipes() {
        TierRegistry.register(ResourceLocation.tryParse("pack:third"),
                Tier.builder().name("third").maxRPM(128).maxSU(2048).specialized(true).build());
        TierRegistry.register(ResourceLocation.tryParse("pack:fourth"),
                Tier.builder().name("fourth").maxRPM(512).maxSU(4096).components(java.util.Set.of()).build());
        TierRegistry.freeze();
        assertEquals(1, Transmission.all().size());
        TierRegistry.unfreeze();
        Transmission.configure(Map.of("includeSpecialized", true));
        TierRegistry.freeze();
        assertEquals(3, Transmission.all().size());
    }

    @Test void optionalAndFrozen() {
        assertTrue(Transmission.all().isEmpty());
        Transmission.register(config);
        var p = Transmission.all().iterator().next();
        assertEquals(.25, p.ratio());
        assertEquals(512, p.maxTransferSU());
        assertFalse(p.allowReverse());
        assertTrue(p.plan(true, 8, 128, 0, 0, 0).overload());
        assertThrows(IllegalArgumentException.class, () -> Transmission.register(config));
        TierRegistry.freeze();
        assertThrows(IllegalStateException.class, () -> Transmission.register(config));
        TierRegistry.clear();
        assertTrue(Transmission.all().isEmpty());
    }

    @Test void invalidProfilesDoNotRegister() {
        Map.<String, Object>of("bad", 1, "ratio", Double.NaN, "efficiency", 1.1,
                "maxTransferSU", 513, "inputTier", "invalid", "allowReverse", "yes",
                "overloadBehavior", "ignore", "name", "Bad Name").forEach((key, value) -> {
            var invalid = new HashMap<>(config);
            invalid.put(key, value);
            assertThrows(IllegalArgumentException.class, () -> Transmission.register(invalid), key);
        });
        assertTrue(Transmission.all().isEmpty());
    }

    @Test void signedRatiosRespectEachDestination() {
        config.put("allowReverse", true);
        config.put("ratio", .5);
        Transmission.register(config);
        var p = Transmission.all().iterator().next();
        assertEquals(-64, p.plan(false, -256, 1000, 0, 0, 0).rpm());
        assertEquals(-128, p.plan(true, -64, 500, 0, 0, 0).rpm());
        assertEquals(0, p.plan(true, 65, 500, 0, 0, 0).rpm());
        assertEquals(0, p.plan(false, Float.NaN, 100, 0, 0, 0).rpm());
    }

    @Test void onlyReplaceOwnBill() {
        config.put("efficiency", .8);
        Transmission.register(config);
        var p = Transmission.all().iterator().next();
        var flow = p.plan(false, 64, 400, 350, 150, 160);
        assertEquals(160, flow.available());
        assertEquals(200, flow.draw());
        assertFalse(flow.overload());
        assertTrue(p.plan(false, 64, 400, 400, 200, 161).overload());
        assertEquals(0, p.plan(false, 64, 400, 400, 0, 160).draw());
        assertEquals(0, p.plan(false, 64, 400, 400, 200, 0).draw());
    }
}
