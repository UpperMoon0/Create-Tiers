package com.createtiers.api;

import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class TierComponentAdaptersTest {
    private static ResourceLocation id(String value) { return ResourceLocation.tryParse(value); }

    private static TierComponentAdapters.Adapter adapter(String id) {
        return new TierComponentAdapters.Adapter(id(id), TierComponentAdapters.VisualPolicy.PRESERVE, List.of());
    }

    @BeforeEach
    @AfterEach
    void reset() { TierComponentAdapters.clearForTests(); }

    @Test
    void nativeRulesCannotBeOverriddenAndDuplicateSourcesAreRejected() {
        assertThrows(IllegalArgumentException.class, () -> adapter("create:shaft"));
        assertThrows(IllegalArgumentException.class, () -> new TierComponentAdapters.Adapter(id("addon:relay"),
                TierComponentAdapters.VisualPolicy.PRESERVE,
                List.of(new TierComponentAdapters.Replacement(id("addon:relay")))));
        var source = new TierComponentAdapters.Replacement(id("create:shaft"));
        assertThrows(IllegalArgumentException.class, () -> new TierComponentAdapters.Adapter(id("addon:relay"),
                TierComponentAdapters.VisualPolicy.PRESERVE, List.of(source, source)));
    }

    @Test
    void registrationIsAtomicAndLateRegistrationIsRejected() {
        var one = adapter("addon:first");
        var two = adapter("addon:second");
        TierComponentAdapters.register(one);
        assertThrows(IllegalArgumentException.class, () -> TierComponentAdapters.registerAll(List.of(two, one)));
        assertEquals(List.of(one), TierComponentAdapters.declarations());
        TierComponentAdapters.clearForTests();
        TierComponentAdapters.finalizeAdapters();
        assertThrows(IllegalStateException.class, () -> TierComponentAdapters.register(one));
    }
}
