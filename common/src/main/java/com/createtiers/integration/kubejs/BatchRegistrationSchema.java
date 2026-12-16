package com.createtiers.integration.kubejs;

import com.createtiers.api.TierComponentFamily;
import com.createtiers.api.TierVisuals;
import com.createtiers.api.PartStyle;
import net.minecraft.resources.ResourceLocation;
import java.util.LinkedHashMap;
import java.util.Collection;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

/** Shared strict key contract for both loader-specific KubeJS bindings. */
final class BatchRegistrationSchema {
    private static final Set<String> TIER_KEYS = Set.of(
            "name", "level", "maxRPM", "maxSU", "shaftColor", "cogwheelColor", "displayName", "specialized", "components", "visuals");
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

    static TierVisuals visuals(Map<?, ?> entry, int index) {
        if (!entry.containsKey("visuals")) return TierVisuals.DEFAULT;
        try {
            if (!(entry.get("visuals") instanceof Map<?, ?> values))
                throw new IllegalArgumentException("must be an object");
            for (Object key : values.keySet())
                if (!(key instanceof String field) || !Set.of("textures", "models", "modelTextures",
                        "tintShaft", "tintCogwheel", "parts", "components").contains(field))
                    throw new IllegalArgumentException("unknown visual field '" + key + "'");
            Map<String, Map<String, ResourceLocation>> perModel = new LinkedHashMap<>();
            if (values.containsKey("modelTextures")) {
                if (!(values.get("modelTextures") instanceof Map<?, ?> map))
                    throw new IllegalArgumentException("modelTextures must be an object");
                for (var e : map.entrySet()) {
                    if (!(e.getKey() instanceof String role))
                        throw new IllegalArgumentException("model role must be a string");
                    perModel.put(role, resourceMap(e.getValue(), role));
                }
            }
            Map<ResourceLocation, Map<String, PartStyle>> components = new LinkedHashMap<>();
            for (var component : object(values, "components").entrySet()) {
                var block = resource(component.getKey(), "component");
                components.put(block, styles(component.getValue(), block.toString(), false));
            }
            return new TierVisuals(values.containsKey("textures") ? resourceMap(values.get("textures"), "textures") : Map.of(),
                    values.containsKey("models") ? resourceMap(values.get("models"), "models") : Map.of(), perModel,
                    bool(values, "tintShaft"), bool(values, "tintCogwheel"),
                    styles(object(values, "parts"), "parts", false), components);
        } catch (IllegalArgumentException | NullPointerException error) {
            throw new IllegalArgumentException("Create Tiers tier entry #" + index + " field 'visuals': " + error.getMessage(), error);
        }
    }

    private static Map<?, ?> object(Map<?, ?> map, String key) {
        if (!map.containsKey(key)) return Map.of();
        if (map.get(key) instanceof Map<?, ?> value) return value;
        throw new IllegalArgumentException(key + " must be an object");
    }

    private static ResourceLocation resource(Object value, String key) {
        if (value instanceof String id && id.contains(":") && ResourceLocation.tryParse(id) != null)
            return ResourceLocation.tryParse(id);
        throw new IllegalArgumentException(key + " requires a namespaced resource ID");
    }

    private static Map<String, PartStyle> styles(Object raw, String path, boolean material) {
        if (!(raw instanceof Map<?, ?> entries)) throw new IllegalArgumentException(path + " must be an object");
        Map<String, PartStyle> result = new LinkedHashMap<>();
        for (var entry : entries.entrySet()) {
            // Rhino exposes canonical array-index property names as integers, even quoted "2".
            Object rawKey = entry.getKey();
            if (material && rawKey instanceof Integer slot && slot >= 0) rawKey = slot.toString();
            if (!(rawKey instanceof String key) || !(entry.getValue() instanceof Map<?, ?> values))
                throw new IllegalArgumentException(path + " requires named part objects");
            String field = path + "." + key;
            var allowed = material ? Set.of("model", "texture", "color", "tint")
                    : Set.of("model", "texture", "color", "tint", "materials");
            for (var property : values.keySet())
                if (!(property instanceof String name) || !allowed.contains(name))
                    throw new IllegalArgumentException("unknown field " + field + "." + property);
            Integer color = null;
            if (values.containsKey("color")) {
                if (!(values.get("color") instanceof Number number))
                    throw new IllegalArgumentException(field + ".color requires a number");
                try {
                    color = new java.math.BigDecimal(number.toString()).intValueExact();
                } catch (ArithmeticException | NumberFormatException error) {
                    throw new IllegalArgumentException(field + ".color requires a whole RGB value");
                }
            }
            result.put(key, new PartStyle(
                    values.containsKey("model") ? resource(values.get("model"), field + ".model") : null,
                    values.containsKey("texture") ? resource(values.get("texture"), field + ".texture") : null,
                    color, values.containsKey("tint") ? bool(values, "tint") : null,
                    material ? Map.of() : styles(object(values, "materials"), field + ".materials", true)));
        }
        return result;
    }

    private static boolean bool(Map<?, ?> values, String field) {
        if (!values.containsKey(field)) return true;
        if (values.get(field) instanceof Boolean value) return value;
        throw new IllegalArgumentException(field + " must be a boolean");
    }

    private static Map<String, ResourceLocation> resourceMap(Object value, String field) {
        if (!(value instanceof Map<?, ?> map)) throw new IllegalArgumentException(field + " must be an object");
        Map<String, ResourceLocation> result = new LinkedHashMap<>();
        for (var entry : map.entrySet()) {
            if (!(entry.getKey() instanceof String role) || !(entry.getValue() instanceof String resource)
                    || !resource.contains(":"))
                throw new IllegalArgumentException(field + " requires string roles and namespaced resource IDs");
            ResourceLocation id = ResourceLocation.tryParse(resource);
            if (id == null) throw new IllegalArgumentException("invalid visual resource ID " + resource);
            result.put(role, id);
        }
        return result;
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
