package com.createtiers.client;

import java.util.HashSet;
import java.util.Set;

import com.google.gson.JsonObject;

/** Applies tier colors to generated mechanical textures without recoloring authored materials. */
final class ModelFaceTint {
    private static final String GRAYSCALE = "createtiers:block/grayscale/";

    private ModelFaceTint() {}

    static JsonObject apply(JsonObject element, JsonObject textures, int fallbackTint) {
        JsonObject result = element.deepCopy();
        if (!result.has("faces")) return result;
        for (var faceEntry : result.getAsJsonObject("faces").entrySet()) {
            JsonObject face = faceEntry.getValue().getAsJsonObject();
            String texture = face.has("texture") ? resolve(face.get("texture").getAsString(), textures) : null;
            if (texture != null && !texture.startsWith(GRAYSCALE)) {
                // Casing and other authored materials retain their original coloring contract.
                continue;
            }
            int tint = texture == null ? fallbackTint : switch (texture.substring(GRAYSCALE.length())) {
                case "axis", "axis_top", "cogwheel_axis" -> 0;
                case "cogwheel", "large_cogwheel" -> 1;
                default -> fallbackTint;
            };
            face.addProperty("tintindex", tint);
        }
        return result;
    }

    private static String resolve(String reference, JsonObject textures) {
        Set<String> seen = new HashSet<>();
        while (reference.startsWith("#")) {
            String key = reference.substring(1);
            if (!seen.add(key) || !textures.has(key) || !textures.get(key).isJsonPrimitive()) return null;
            reference = textures.get(key).getAsString();
        }
        return reference;
    }
}
