package com.createtiers.client;

import com.createtiers.Compat;
import com.createtiers.api.PartStyle;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;

import java.io.IOException;
import java.util.HashSet;
import java.util.Set;

/** Read effective model slots without mutating or replacing another part's source model. */
final class PartModel {
    private PartModel() {}

    static JsonObject read(ResourceManager resources, ResourceLocation id) throws IOException {
        JsonObject result = new JsonObject();
        JsonObject textures = new JsonObject();
        Set<ResourceLocation> visited = new HashSet<>();
        while (id != null && !id.getPath().startsWith("builtin/")) {
            if (!visited.add(id) || visited.size() > 64) throw new IOException("Invalid model parent chain at " + id);
            var file = Compat.rl(id.getNamespace(), "models/" + id.getPath() + ".json");
            JsonObject model;
            try (var reader = resources.openAsReader(file)) {
                model = JsonParser.parseReader(reader).getAsJsonObject();
            }
            for (var field : model.entrySet()) {
                if (field.getKey().equals("textures")) {
                    field.getValue().getAsJsonObject().entrySet().forEach(slot -> {
                        if (!textures.has(slot.getKey())) textures.add(slot.getKey(), slot.getValue());
                    });
                } else if (!result.has(field.getKey()) && !field.getKey().equals("parent")) {
                    result.add(field.getKey(), field.getValue());
                }
            }
            id = model.has("parent") ? ResourceLocation.tryParse(model.get("parent").getAsString()) : null;
        }
        result.add("textures", textures);
        return result;
    }

    static JsonObject style(ResourceManager resources, ResourceLocation original, PartStyle style, int color)
            throws IOException {
        JsonObject model = read(resources, style.model() != null ? style.model() : original);
        JsonObject textures = model.getAsJsonObject("textures");
        var source = textures.deepCopy();
        var unused = new HashSet<>(style.materials().keySet());
        for (String slot : source.keySet()) {
            if (slot.equals("particle") && !style.materials().containsKey(slot)) continue;
            String ref = source.get(slot).getAsString();
            if (ref.startsWith("#") && !style.materials().containsKey(slot)) continue;
            unused.remove(slot);
            var material = style.materials().get(slot);
            if (material != null && material.model() != null)
                throw new IOException("Model replacements require a named element, not texture slot " + slot);
            var resolved = material == null ? style : material.over(style.withoutMaterials());
            textures.addProperty(slot, sprite(resources, source, ref, resolved, color));
        }
        if (model.has("elements")) {
            int index = 0;
            var replacements = new java.util.LinkedHashMap<String, PartStyle>();
            var elements = model.getAsJsonArray("elements");
            var iterator = elements.iterator();
            while (iterator.hasNext()) {
                var element = iterator.next();
                var part = element.getAsJsonObject();
                String name = part.has("name") ? part.get("name").getAsString() : "";
                var override = style.materials().get(name);
                if (override != null) {
                    unused.remove(name);
                    if (override.model() != null) {
                        iterator.remove();
                        replacements.put(name, override.over(style.withoutMaterials()));
                        continue;
                    }
                }
                for (var face : part.getAsJsonObject("faces").entrySet()) {
                    JsonObject data = face.getValue().getAsJsonObject();
                    String ref = data.get("texture").getAsString();
                    if (override != null || !ref.startsWith("#")) {
                        String key = "ct_face_" + index++;
                        textures.addProperty(key, sprite(resources, source, ref,
                                override == null ? style : override.over(style.withoutMaterials()), color));
                        data.addProperty("texture", "#" + key);
                    }
                    data.remove("tintindex");
                }
            }
            for (PartStyle replacement : replacements.values()) {
                var submodel = style(resources, replacement.model(), replacement, color);
                if (!submodel.has("elements")) throw new IOException("Element replacement needs JSON elements");
                append(model, submodel, "ct_element_" + index++ + "_", 0);
            }
        }
        if (!unused.isEmpty()) throw new IOException("Unknown material slots " + unused + " in " + original);
        if (!textures.has("particle") && textures.size() > 0)
            textures.addProperty("particle", "#" + textures.keySet().iterator().next());
        return model;
    }

    private static String sprite(ResourceManager resources, JsonObject source, String reference,
            PartStyle style, int color) throws IOException {
        String ref = reference;
        for (int i = 0; ref.startsWith("#"); i++) {
            if (i >= source.size() || !source.has(ref.substring(1))) throw new IOException("Invalid texture " + ref);
            ref = source.get(ref.substring(1)).getAsString();
        }
        var id = style.texture() == null ? ResourceLocation.tryParse(ref) : style.texture();
        if (id == null) throw new IOException("Invalid texture " + ref);
        return PartTextures.sprite(resources, id, style.effectiveColor(color)).toString();
    }

    // Compose item geometry from moving parts. Prefix slots so two models can both use "#0".
    static void append(JsonObject target, JsonObject source, String prefix, int yOffset) {
        JsonObject slots = target.getAsJsonObject("textures");
        source.getAsJsonObject("textures").entrySet().forEach(entry -> {
            String value = entry.getValue().getAsString();
            slots.addProperty(prefix + entry.getKey(), value.startsWith("#") ? "#" + prefix + value.substring(1) : value);
        });
        for (var value : source.getAsJsonArray("elements")) {
            var element = value.getAsJsonObject().deepCopy();
            for (var entry : element.getAsJsonObject("faces").entrySet()) {
                JsonObject face = entry.getValue().getAsJsonObject();
                String ref = face.get("texture").getAsString();
                if (ref.startsWith("#")) face.addProperty("texture", "#" + prefix + ref.substring(1));
            }
            if (yOffset != 0) {
                shift(element.getAsJsonArray("from"), yOffset);
                shift(element.getAsJsonArray("to"), yOffset);
                if (element.has("rotation")) shift(element.getAsJsonObject("rotation").getAsJsonArray("origin"), yOffset);
            }
            target.getAsJsonArray("elements").add(element);
        }
    }

    private static void shift(JsonArray point, int dy) {
        point.set(1, new com.google.gson.JsonPrimitive(point.get(1).getAsDouble() + dy));
    }
}
