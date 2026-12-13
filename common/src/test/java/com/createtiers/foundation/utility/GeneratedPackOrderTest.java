package com.createtiers.foundation.utility;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.function.Function;
import org.junit.jupiter.api.Test;

class GeneratedPackOrderTest {
    @Test
    void oldTopSelectionsMoveBelowAuthoredOverridesWithoutReorderingAuthors() {
        List<String> saved = List.of("vanilla", "file/pack-a", "file/pack-b", "createtiers:dynamic");
        assertEquals(List.of("createtiers:dynamic", "vanilla", "file/pack-a", "file/pack-b"),
                GeneratedPackOrder.normalize(saved, Function.identity()));
        assertEquals("vanilla", saved.get(0));
    }

    @Test
    void serverDefaultsAndAlreadyCorrectSelectionsRemainStable() {
        List<String> correct = List.of("createtiers:dynamic_server", "vanilla", "file/recipes");
        assertEquals(correct, GeneratedPackOrder.normalize(correct, Function.identity()));
        List<String> unrelated = List.of("other:dynamic", "file/pack-a", "file/pack-b");
        assertEquals(unrelated, GeneratedPackOrder.normalize(unrelated, Function.identity()));
    }
}
