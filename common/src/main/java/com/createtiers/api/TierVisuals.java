package com.createtiers.api;

import net.minecraft.resources.ResourceLocation;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Immutable, loader-neutral startup visual configuration. Names refer to
 * semantic materials and generated model roles, not upstream texture slots.
 * Resource IDs name ordinary Minecraft textures/models, without file extensions.
 */
public record TierVisuals(Map<String, ResourceLocation> textures,
                          Map<String, ResourceLocation> models,
                          Map<String, Map<String, ResourceLocation>> modelTextures,
                          boolean tintShaft, boolean tintCogwheel,
                          Map<String, PartStyle> parts,
                          Map<ResourceLocation, Map<String, PartStyle>> components) {
    // Preserve the original Java constructor as well as the startup script shape.
    public TierVisuals(Map<String, ResourceLocation> textures, Map<String, ResourceLocation> models,
            Map<String, Map<String, ResourceLocation>> modelTextures, boolean tintShaft, boolean tintCogwheel) {
        this(textures, models, modelTextures, tintShaft, tintCogwheel, Map.of(), Map.of());
    }

    public static final Set<String> MATERIAL_ROLES = Set.of(
            "shaft_side", "shaft_end", "cogwheel_shaft", "small_gear", "large_gear");
    public static final TierVisuals DEFAULT = new TierVisuals(Map.of(), Map.of(), Map.of(), true, true);

    public TierVisuals {
        parts = PartStyle.copy(parts);
        var checked = new LinkedHashMap<ResourceLocation, Map<String, PartStyle>>();
        components.forEach((id, styles) -> checked.put(id, PartStyle.copy(styles)));
        components = Map.copyOf(checked);
        textures = validatedMaterials(textures);
        var checkedModels = new LinkedHashMap<String, ResourceLocation>();
        models.forEach((role, id) -> checkedModels.put(checkModelRole(role), checkResource(id)));
        models = Map.copyOf(checkedModels);
        var checkedOverrides = new LinkedHashMap<String, Map<String, ResourceLocation>>();
        modelTextures.forEach((role, values) -> checkedOverrides.put(checkModelRole(role), validatedMaterials(values)));
        modelTextures = Map.copyOf(checkedOverrides);
    }

    public static String checkModelRole(String role) {
        if (role == null || !role.matches("(block|item)/[a-z0-9_./-]+")
                || role.contains("..") || role.endsWith("/") || role.contains("//"))
            throw new IllegalArgumentException("Invalid model role '" + role + "': use block/<generated role> or item/<component>");
        return role;
    }

    private static Map<String, ResourceLocation> validatedMaterials(Map<String, ResourceLocation> values) {
        var checked = new LinkedHashMap<String, ResourceLocation>();
        values.forEach((role, id) -> {
            if (!MATERIAL_ROLES.contains(role))
                throw new IllegalArgumentException("Unknown material role '" + role + "'; supported roles: " + MATERIAL_ROLES);
            checked.put(role, checkResource(id));
        });
        return Map.copyOf(checked);
    }

    static ResourceLocation checkResource(ResourceLocation id) {
        Objects.requireNonNull(id, "Visual resource ID");
        String path = id.getPath();
        if (path.isEmpty() || path.contains("..") || path.endsWith(".png") || path.endsWith(".json")
                || path.startsWith("textures/") || path.startsWith("models/"))
            throw new IllegalArgumentException("Use a texture/model resource ID without assets directory or extension: " + id);
        return id;
    }

    public boolean hasParts() { return !parts.isEmpty() || !components.isEmpty(); }

    public PartStyle part(ResourceLocation block, String name) {
        var shared = parts.get(name);
        var local = components.getOrDefault(block, Map.of()).get(name);
        return local == null ? shared : local.over(shared);
    }

    public boolean hasOverrides() {
        return !textures.isEmpty() || !models.isEmpty() || !modelTextures.isEmpty();
    }

    public ResourceLocation texture(String modelRole, String materialRole) {
        return modelTextures.getOrDefault(modelRole, Map.of()).getOrDefault(materialRole, textures.get(materialRole));
    }

    public int shaftColor(int configured) { return tintShaft ? configured : 0xffffff; }
    public int cogwheelColor(int configured) { return tintCogwheel ? configured : 0xffffff; }
}
