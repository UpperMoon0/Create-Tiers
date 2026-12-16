package com.createtiers.api;

import net.minecraft.resources.ResourceLocation;

import java.util.LinkedHashMap;
import java.util.Map;

/** Null properties inherit. An explicit false tint keeps the source RGB. */
public record PartStyle(ResourceLocation model, ResourceLocation texture, Integer color, Boolean tint,
                        Map<String, PartStyle> materials) {
    public PartStyle {
        if (model != null) TierVisuals.checkResource(model);
        if (texture != null) TierVisuals.checkResource(texture);
        if (color != null && (color < 0 || color > 0xffffff))
            throw new IllegalArgumentException("color must be a 24-bit RGB number");
        materials = Map.copyOf(materials);
        for (var key : materials.keySet())
            if (key.isBlank()) throw new IllegalArgumentException("Blank material or element name");
        for (var value : materials.values())
            if (!value.materials.isEmpty())
                throw new IllegalArgumentException("Nested material declarations are not supported");
    }

    static Map<String, PartStyle> copy(Map<String, PartStyle> values) {
        for (String key : values.keySet())
            if (!key.matches("[a-z0-9_]+") && !(key.contains(":") && ResourceLocation.tryParse(key) != null
                    && key.contains(":block/") && !key.contains("..") && !key.endsWith(".json")))
                throw new IllegalArgumentException("Expected a part name or namespaced block model ID '" + key + "'");
        return Map.copyOf(values);
    }

    public PartStyle over(PartStyle base) {
        if (base == null) return this;
        var slots = new LinkedHashMap<>(base.materials);
        materials.forEach((key, value) -> slots.put(key, value.over(slots.get(key))));
        return new PartStyle(model != null ? model : base.model, texture != null ? texture : base.texture,
                color != null ? color : base.color, tint != null ? tint : color != null ? Boolean.TRUE : base.tint, slots);
    }

    public PartStyle withoutMaterials() {
        return new PartStyle(null, texture, color, tint, Map.of());
    }

    public Integer effectiveColor(int tierColor) {
        if (Boolean.FALSE.equals(tint)) return null;
        if (color != null) return color;
        return Boolean.TRUE.equals(tint) ? Integer.valueOf(tierColor) : null;
    }
}
