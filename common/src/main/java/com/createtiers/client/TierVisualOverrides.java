package com.createtiers.client;

import com.createtiers.Compat;
import com.createtiers.CreateTiers;
import com.createtiers.api.Tier;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Predicate;

/** Post-process only this tier's generated models. Authored casing/other material slots remain untouched. */
public final class TierVisualOverrides {
    private static final String GRAYSCALE = "createtiers:block/grayscale/";
    private TierVisualOverrides() {}

    public static String modelRole(String tier, ResourceLocation generated) {
        if (!CreateTiers.MOD_ID.equals(generated.getNamespace())) return null;
        String path = generated.getPath(), prefix = "models/block/" + tier + "/";
        if (path.startsWith(prefix)) return "block/" + path.substring(prefix.length());
        String suffix = "_" + tier;
        if (path.startsWith("models/item/") && path.endsWith(suffix))
            return "item/" + path.substring("models/item/".length(), path.length() - suffix.length());
        return null;
    }

    private static String material(String texture) {
        if (!texture.startsWith(GRAYSCALE)) return null;
        return switch (texture.substring(GRAYSCALE.length())) {
            case "axis" -> "shaft_side";
            case "axis_top" -> "shaft_end";
            case "cogwheel_axis" -> "cogwheel_shaft";
            case "cogwheel" -> "small_gear";
            case "large_cogwheel" -> "large_gear";
            default -> null;
        };
    }

    // Read the original model before replacing materials or delegating to a pack parent.
    // Names supplied by packs are JSON keys only, never output paths.
    static JsonObject describe(String tier, Map<ResourceLocation, JsonElement> models) {
        JsonObject result = new JsonObject();
        for (var id : new TreeSet<>(models.keySet())) {
            String role = modelRole(tier, id);
            var value = models.get(id);
            if (role == null || !value.isJsonObject()) continue;
            var model = value.getAsJsonObject();
            var row = new JsonObject();
            row.addProperty("resource", id + ".json");
            if (model.has("parent")) row.add("parent", model.get("parent").deepCopy());
            var materials = new TreeSet<String>();
            if (model.has("textures") && model.get("textures").isJsonObject()) {
                for (var entry : model.getAsJsonObject("textures").entrySet()) {
                    var texture = entry.getValue();
                    if (!texture.isJsonPrimitive() || !texture.getAsJsonPrimitive().isString()) continue;
                    String name = material(texture.getAsString());
                    if (name != null) materials.add(name);
                }
            }
            var names = new com.google.gson.JsonArray();
            materials.forEach(names::add);
            row.add("materials", names);
            result.add(role, row);
        }
        return result;
    }

    static void dump(JsonObject tiers) {
        Path directory = Path.of("createtiers_dump");
        try {
            Files.createDirectories(directory);
            Path temp = Files.createTempFile(directory, "visual-roles-", ".tmp");
            try {
                Files.writeString(temp, new com.google.gson.GsonBuilder().setPrettyPrinting().create().toJson(tiers));
                Files.move(temp, directory.resolve("visual-roles.json"), StandardCopyOption.REPLACE_EXISTING);
            } finally {
                Files.deleteIfExists(temp);
            }
        } catch (IOException failure) {
            CreateTiers.LOGGER.warn("Cannot write optional Create Tiers visual role catalog", failure);
        }
    }

    public static void apply(Tier tier, Map<ResourceLocation, JsonElement> generated, ResourceManager resources) {
        var visuals = tier.getVisuals();
        if (!visuals.hasOverrides()) return;
        Set<String> roles = new TreeSet<>(), missing = new HashSet<>();
        generated.replaceAll((id, value) -> {
            String role = modelRole(tier.getName(), id);
            if (role == null || !value.isJsonObject()) return value;
            roles.add(role);
            var model = visuals.models().get(role);
            if (model != null) {
                var target = Compat.rl(model.getNamespace(), "models/" + model.getPath());
                if (!id.equals(target) && resources.getResource(Compat.withSuffix(target, ".json")).isPresent()) {
                    JsonObject parent = new JsonObject();
                    parent.addProperty("parent", model.toString());
                    return parent; // Full model owns its own texture and tint-index definitions.
                }
                if (missing.add(model.toString())) CreateTiers.LOGGER.warn(
                        "Tier {} model override {} is missing or self-referential; keeping generated role {}",
                        tier.getName(), model, role);
            }
            return replaceTextures(tier, role, value.getAsJsonObject(), texture ->
                    resources.getResource(Compat.rl(texture.getNamespace(), "textures/" + texture.getPath() + ".png")).isPresent(),
                    missing);
        });
        var unknown = new TreeSet<>(visuals.models().keySet());
        unknown.addAll(visuals.modelTextures().keySet());
        unknown.removeAll(roles);
        if (!unknown.isEmpty()) CreateTiers.LOGGER.warn("Tier {} unsupported model roles: {}. Available: {}",
                tier.getName(), unknown, roles);
        else CreateTiers.LOGGER.debug("Tier {} supported model roles: {}", tier.getName(), roles);
    }

    static JsonObject replaceTextures(Tier tier, String role, JsonObject original,
                                      Predicate<ResourceLocation> exists, Set<String> missing) {
        if (!original.has("textures")) return original;
        JsonObject result = original.deepCopy();
        JsonObject textures = result.getAsJsonObject("textures");
        for (var entry : textures.entrySet()) {
            if (!entry.getValue().isJsonPrimitive() || !entry.getValue().getAsJsonPrimitive().isString()) continue;
            String material = material(entry.getValue().getAsString());
            if (material == null) continue;
            ResourceLocation replacement = tier.getVisuals().texture(role, material);
            if (replacement == null) continue;
            if (exists.test(replacement)) entry.setValue(new com.google.gson.JsonPrimitive(replacement.toString()));
            else if (missing.add(replacement.toString())) CreateTiers.LOGGER.warn(
                    "Tier {} missing texture {}; keeping generated material {}", tier.getName(), replacement, material);
        }
        return result;
    }
}
