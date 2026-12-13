package com.createtiers.api;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class TierCapacityTest {
    @Test
    void legacyCapacityKeepsOrdinaryValuesAndSaturatesAtTheIntegerBoundary() {
        assertEquals(2048, new Tier("ordinary", 256, 1024).getMaxCapacity());
        assertEquals(2147483646, new Tier("boundary", 256, 1073741823).getMaxCapacity());
        assertEquals(Integer.MAX_VALUE, new Tier("overflow", 256, 1073741824).getMaxCapacity());
        assertEquals(Integer.MAX_VALUE, new Tier("maximum", 256, Integer.MAX_VALUE).getMaxCapacity());
        assertEquals(Integer.MAX_VALUE, new Tier("maximum", 256, Integer.MAX_VALUE).getMaxSU());
    }
}
