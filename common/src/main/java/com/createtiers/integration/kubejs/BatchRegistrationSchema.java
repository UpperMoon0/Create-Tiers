package com.createtiers.integration.kubejs;

import java.util.Map;
import java.util.Set;

/** Shared strict key contract for both loader-specific KubeJS bindings. */
final class BatchRegistrationSchema {
    private static final Set<String> TIER_KEYS = Set.of(
            "name", "maxRPM", "maxSU", "shaftColor", "cogwheelColor", "displayName", "specialized");
    private static final Set<String> UPGRADE_KEYS = Set.of("item", "tier", "defaultRecipe");

    private BatchRegistrationSchema() {}

    static void validateTier(Map<?, ?> entry, int index) {
        validate(entry, index, "tier", TIER_KEYS);
    }

    static void validateUpgrade(Map<?, ?> entry, int index) {
        validate(entry, index, "tier upgrade", UPGRADE_KEYS);
    }

    private static void validate(Map<?, ?> entry, int index, String kind, Set<String> allowed) {
        for (Object key : entry.keySet()) {
            if (!(key instanceof String field) || !allowed.contains(field)) {
                throw new IllegalArgumentException("Create Tiers " + kind + " entry #" + index
                        + " has unknown field '" + key + "'; supported fields: "
                        + allowed.stream().sorted().toList());
            }
        }
    }
}
