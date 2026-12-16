package com.createtiers.api;

import net.minecraft.resources.ResourceLocation;

import java.util.LinkedHashMap;
import java.util.Map;

/** Register a named moving partial during addon initialization, before client models load. */
public final class VisualPartRegistry {
    private static final Map<String, ResourceLocation> SHARED = new LinkedHashMap<>();
    private static final Map<ResourceLocation, Map<String, ResourceLocation>> LOCAL = new LinkedHashMap<>();

    static {
        for (String name : new String[]{"shaft", "shaft_half", "powered_shaft", "cogwheel_shaft",
                "cogwheel", "large_cogwheel"}) {
            String suffix = name.endsWith("cogwheel") ? "_shaftless" : "";
            SHARED.put(name, ResourceLocation.tryParse("create:block/" + name + suffix));
        }
        for (String name : new String[]{"input_housing", "output_housing", "input_gear", "output_gear",
                "input_shaft", "output_shaft", "jaw", "flag", "ready", "direction"})
            register(ResourceLocation.tryParse("createtiers:mechanical_transmission"), name,
                    ResourceLocation.tryParse("createtiers:block/transmission/" + name));
        builtin("mechanical_mixer", "blade", "mechanical_mixer/head");
        builtin("mechanical_mixer", "pole", "mechanical_mixer/pole");
        builtin("water_wheel", "wheel", "water_wheel/wheel");
        builtin("large_water_wheel", "wheel", "large_water_wheel/block");
        builtin("large_water_wheel", "extension", "large_water_wheel/block_extension");
    }

    private VisualPartRegistry() {}

    private static void builtin(String block, String name, String path) {
        register(ResourceLocation.tryParse("create:" + block), name, ResourceLocation.tryParse("create:block/" + path));
    }

    public static synchronized void register(ResourceLocation block, String name, ResourceLocation partial) {
        if (block == null || name == null || !name.matches("[a-z0-9_]+")
                || name.equals("body") || name.equals("inventory") || SHARED.containsKey(name))
            throw new IllegalArgumentException("Invalid or reserved visual part " + name);
        TierVisuals.checkResource(partial);
        var entries = LOCAL.computeIfAbsent(block, ignored -> new LinkedHashMap<>());
        if (entries.containsKey(name) || entries.containsValue(partial) || SHARED.containsValue(partial))
            throw new IllegalArgumentException("Duplicate visual part " + block + "/" + name);
        entries.put(name, partial);
    }

    public static Map<String, ResourceLocation> shared() { return Map.copyOf(SHARED); }

    public static synchronized Map<ResourceLocation, Map<String, ResourceLocation>> components() {
        var copy = new LinkedHashMap<ResourceLocation, Map<String, ResourceLocation>>();
        LOCAL.forEach((key, value) -> copy.put(key, Map.copyOf(value)));
        return Map.copyOf(copy);
    }
}
