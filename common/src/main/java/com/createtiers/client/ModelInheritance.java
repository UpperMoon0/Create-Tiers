package com.createtiers.client;

import java.util.HashSet;
import java.util.Set;
import java.util.function.Function;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

/** Materializes inherited geometry and texture aliases before applying tier tinting. */
final class ModelInheritance {
    private ModelInheritance() {}

    static JsonObject resolve(JsonObject model, Function<String, JsonObject> readParent) {
        return resolve(model, readParent, new HashSet<>());
    }

    private static JsonObject resolve(JsonObject model, Function<String, JsonObject> readParent,
            Set<String> parents) {
        JsonObject result = model.deepCopy();
        if (!model.has("parent")) return result;
        String parentId = model.get("parent").getAsString();
        if (parentId.startsWith("builtin/") || parentId.startsWith("minecraft:builtin/")) return result;
        if (!parents.add(parentId)) throw new IllegalArgumentException("Cyclic model parent: " + parentId);
        JsonObject parent = readParent.apply(parentId);
        if (parent == null) return result;
        parent = resolve(parent, readParent, parents);

        JsonObject textures = parent.has("textures")
                ? parent.getAsJsonObject("textures").deepCopy() : new JsonObject();
        if (result.has("textures")) {
            for (var entry : result.getAsJsonObject("textures").entrySet()) {
                textures.add(entry.getKey(), entry.getValue().deepCopy());
            }
        }
        if (textures.size() != 0) result.add("textures", textures);
        JsonElement elements = result.get("elements");
        if ((elements == null || elements.getAsJsonArray().size() == 0) && parent.has("elements")) {
            result.add("elements", parent.getAsJsonArray("elements").deepCopy());
        }
        // Keep the parent reference: display transforms and other loader/model
        // properties still inherit normally; only the data we transform is copied.
        return result;
    }
}
