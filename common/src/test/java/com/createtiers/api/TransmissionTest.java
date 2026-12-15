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
