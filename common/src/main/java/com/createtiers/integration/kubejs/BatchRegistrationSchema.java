package com.createtiers.integration.kubejs;

import com.createtiers.api.TierComponentFamily;
import java.util.Collection;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

/** Shared strict key contract for both loader-specific KubeJS bindings. */
final class BatchRegistrationSchema {
    private static final Set<String> TIER_KEYS = Set.of(
            "name", "maxRPM", "maxSU", "shaftColor", "cogwheelColor", "displayName", "specialized", "components");
    private static final Set<String> UPGRADE_KEYS = Set.of("item", "tier", "defaultRecipe");

    private BatchRegistrationSchema() {}

    static void validateTier(Map<?, ?> entry, int index) {
        validate(entry, index, "tier", TIER_KEYS);
    }

    static void validateUpgrade(Map<?, ?> entry, int index) {
        validate(entry, index, "tier upgrade", UPGRADE_KEYS);
    }

    static Set<TierComponentFamily> components(Map<?, ?> entry, int index) {
        if (!entry.containsKey("components")) return EnumSet.allOf(TierComponentFamily.class);
        if (!(entry.get("components") instanceof Collection<?> values))
            throw new IllegalArgumentException("Create Tiers tier entry #" + index + " field 'components' must be a list");
        var families = EnumSet.noneOf(TierComponentFamily.class);
        for (Object value : values) {
            try {
                if (!(value instanceof String name))
                    throw new IllegalArgumentException("component family must be a string");
                if (!families.add(TierComponentFamily.parse(name)))
                    throw new IllegalArgumentException("duplicate component family '" + name + "'");
            } catch (IllegalArgumentException error) {
                throw new IllegalArgumentException("Create Tiers tier entry #" + index
                        + " field 'components': " + error.getMessage(), error);
            }
        }
        return families;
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
