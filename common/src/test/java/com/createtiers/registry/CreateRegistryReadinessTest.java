package com.createtiers.registry;

import org.junit.jupiter.api.Test;
import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class CreateRegistryReadinessTest {
    private static final Set<String> EXPECTED = Set.of(
            "shaft", "cogwheel", "large_cogwheel",
            "andesite_encased_shaft", "brass_encased_shaft",
            "andesite_encased_cogwheel", "brass_encased_cogwheel",
            "andesite_encased_large_cogwheel", "brass_encased_large_cogwheel");

    @Test
    void requiresEveryReferencedCreateBlockAndAllowsRetry() {
        Set<String> registered = new HashSet<>();
        assertFalse(CreateRegistryReadiness.canGenerateModels(registered::contains));
        registered.add("unrelated");
        assertFalse(CreateRegistryReadiness.canGenerateModels(registered::contains));
        registered.addAll(EXPECTED);
        assertTrue(CreateRegistryReadiness.canGenerateModels(registered::contains));
        for (String missing : EXPECTED) {
            registered.remove(missing);
            assertFalse(CreateRegistryReadiness.canGenerateModels(registered::contains), missing);
            registered.add(missing);
            assertTrue(CreateRegistryReadiness.canGenerateModels(registered::contains), missing);
        }
    }
}
