package com.createtiers.client;

import com.createtiers.Compat;
import com.createtiers.CreateTiers;
import com.createtiers.api.PartStyle;
import com.createtiers.api.Tier;
import com.createtiers.api.VisualPartRegistry;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.engine_room.flywheel.lib.model.baked.PartialModel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;

import java.io.IOException;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Bake once per tier and source partial, outside the render loop. */
final class PartModels {
    private static final java.util.Set<ResourceLocation> BODIES = ConcurrentHashMap.newKeySet();
    private static final java.util.Set<Owner> CUSTOM = ConcurrentHashMap.newKeySet();
    private record Owner(String tier, ResourceLocation block) {}
    private static final Map<Key, PartialModel> BAKED = new ConcurrentHashMap<>();
    private static final Map<String, ResourceLocation> SHARED = VisualPartRegistry.shared();
    private static final ResourceLocation BODY = id("createtiers:block/static_body");
    private static final ResourceLocation ITEM = id("createtiers:item/part_preview");
    private record Key(String tier, ResourceLocation owner, ResourceLocation source) {}

    private PartModels() {}

    static void reset() {
        BODIES.clear();
        CUSTOM.clear();
        BAKED.clear();
        PartTextures.clear();
    }

    static ResourceLocation id(String value) { return ResourceLocation.tryParse(value); }

    static PartialModel find(Tier tier, ResourceLocation owner, ResourceLocation source) {
        if (tier == null || !tier.getVisuals().hasParts()) return null;
        var result = BAKED.get(new Key(tier.getName(), owner, source));
        return result != null ? result : BAKED.get(new Key(tier.getName(), null, source));
    }

    static java.util.Set<ResourceLocation> bodies() { return java.util.Set.copyOf(BODIES); }

    static boolean custom(Tier tier, ResourceLocation block) {
        return CUSTOM.contains(new Owner(tier.getName(), block));
    }

    static void selected(Tier tier, ResourceLocation block) {
        CUSTOM.add(new Owner(tier.getName(), block));
    }

    static boolean active() { return !BAKED.isEmpty(); }

    static PartialModel body(Tier tier, ResourceLocation owner) { return find(tier, owner, BODY); }

    static PartialModel item(Tier tier, ResourceLocation owner) { return find(tier, owner, ITEM); }

    // This optional discovery pass lists assets, not a claim that every renderer uses a partial.
    static void describeSources(JsonObject catalog, ResourceManager resources) {
        var moving = new JsonObject();
        moving.add("parts", describe(SHARED, resources));
        VisualPartRegistry.components().forEach((block, slots) ->
                moving.add(block.toString(), describe(slots, resources)));
        // Keep the old per-tier layout for existing readers, including the JVM flag.
        catalog.entrySet().forEach(entry -> entry.getValue().getAsJsonObject().add("movingParts", moving));
        catalog.add("$movingParts", moving);
        var paths = new java.util.TreeMap<String, ResourceLocation>();
        for (var field : com.simibubi.create.AllPartialModels.class.getFields()) {
            if (field.getType() != PartialModel.class || !java.lang.reflect.Modifier.isStatic(field.getModifiers())) continue;
            try {
                var partial = (PartialModel) field.get(null);
                if (partial != null) paths.put(partial.modelLocation().toString(), partial.modelLocation());
            } catch (IllegalAccessException ignored) {
                CreateTiers.LOGGER.debug("Skipped unavailable Create partial {}", field.getName());
            }
        }
        catalog.add("$createPartials", describe(paths, resources));
        var blocks = new JsonObject();
        for (var upgrade : com.createtiers.api.TierUpgradeRegistry.getAll()) {
            var block = upgrade.itemId();
            if (blocks.has(block.toString())) continue;
            var sources = new java.util.TreeMap<>(VisualPartRegistry.components().getOrDefault(block, Map.of()));
            sources.put("body", staticSource(block, false));
            sources.put("inventory", staticSource(block, true));
            blocks.add(block.toString(), describe(sources, resources));
        }
        catalog.add("$components", blocks);
    }

    private static ResourceLocation staticSource(ResourceLocation owner, boolean item) {
        String path = owner.getPath();
        if (!item && owner.getNamespace().equals("create") &&
                (path.equals("mechanical_mixer") || path.equals("water_wheel") || path.equals("hose_pulley"))) path += "/block";
        return Compat.rl(owner.getNamespace(), (item ? "item/" : "block/") + path);
    }

    static void generate(Tier tier, Map<ResourceLocation, JsonElement> output, ResourceManager resources) {
        var visuals = tier.getVisuals();
        if (!visuals.hasParts()) return;
        var registered = VisualPartRegistry.components();
        var generator = new PartModels.Builder(tier, resources, output);
        visuals.parts().forEach((name, style) -> generator.add(null, name, SHARED.get(name), style));
        visuals.components().forEach((owner, parts) -> {
            if (owner.equals(TransmissionModels.OWNER)) return;
            var local = registered.getOrDefault(owner, Map.of());
            parts.forEach((name, style) -> generator.add(owner, name, local.getOrDefault(name, SHARED.get(name)),
                    visuals.part(owner, name)));
        });
        generator.inheritShaft(null, visuals.parts());
        visuals.components().forEach(generator::inheritShaft);
        generator.styleEmbeddedParts();
        generator.inventory();
        visuals.components().forEach((owner, styles) -> {
            if (styles.containsKey("inventory")) generator.staticModel(owner, "inventory", styles.get("inventory"));
            if (styles.containsKey("body")) generator.staticModel(owner, "body", styles.get("body"));
        });
    }

    private static JsonObject describe(Map<String, ResourceLocation> slots, ResourceManager resources) {
        var result = new JsonObject();
        slots.forEach((name, source) -> {
            var entry = new JsonObject();
            entry.addProperty("model", source.toString());
            try {
                var model = PartModel.read(resources, source);
                entry.add("materials", model.get("textures"));
                var elements = new com.google.gson.JsonArray();
                if (model.has("elements")) for (var value : model.getAsJsonArray("elements")) {
                    if (value.getAsJsonObject().has("name")) elements.add(value.getAsJsonObject().get("name"));
                }
                entry.add("elements", elements);
            } catch (IOException | RuntimeException missing) {
                entry.addProperty("unavailable", true);
            }
            result.add(name, entry);
        });
        return result;
    }

    private record Builder(Tier tier, ResourceManager resources, Map<ResourceLocation, JsonElement> output) {
        private void add(ResourceLocation owner, String name, ResourceLocation source, PartStyle style) {
            if (owner != null && (name.equals("body") || name.equals("inventory"))) return;
            if (source == null && name.contains(":")) {
                source = id(name);
                name = "partial/" + source.getNamespace() + "/" + source.getPath();
            }
            if (source == null) {
                CreateTiers.LOGGER.warn("Tier {} has unsupported part {} on {}. See visual-roles.json",
                        tier.getName(), name, owner == null ? "shared parts" : owner);
                return;
            }
            try {
                int color = name.endsWith("cogwheel") ? tier.getCogwheelColor() : tier.getShaftColor();
                var json = PartModel.style(resources, source, style, color);
                put(owner, name, source, json);
            } catch (IOException | RuntimeException failure) {
                CreateTiers.LOGGER.warn("Tier {} keeping original {} on {}: {}", tier.getName(), name, owner,
                        failure.getMessage());
            }
        }

        private void inheritShaft(ResourceLocation owner, Map<String, PartStyle> styles) {
            var shaft = styles.get("shaft");
            if (shaft == null) return;
            if (owner != null) shaft = tier.getVisuals().part(owner, "shaft");
            // Half and powered shafts have distinct shapes and UVs. Share the finish only.
            if (shaft.texture() == null && shaft.color() == null && shaft.tint() == null) return;
            for (String role : new String[]{"shaft_half", "powered_shaft"}) {
                if (!styles.containsKey(role) && !tier.getVisuals().parts().containsKey(role))
                    add(owner, role, SHARED.get(role), shaft.withoutMaterials());
            }
        }

        private void staticModel(ResourceLocation owner, String name, PartStyle style) {
            boolean item = name.equals("inventory");
            var source = staticSource(owner, item);
            try {
                var result = PartModel.style(resources, source, style, tier.getShaftColor());
                put(owner, name, item ? ITEM : BODY, result);
            } catch (IOException | RuntimeException failure) {
                CreateTiers.LOGGER.warn("Keeping {} {} for {}: {}", owner, name, tier.getName(), failure.getMessage());
            }
        }

        private void put(ResourceLocation owner, String name, ResourceLocation source, JsonObject json) {
            String group = owner == null ? "shared" : "component/" + owner.getNamespace() + "/" + owner.getPath();
            String path = "block/parts/" + tier.getName().length() + "/" + tier.getName() + "/" + group + "/" + name;
            output.put(Compat.rl("createtiers", "models/" + path), json);
            if (source.equals(BODY)) BODIES.add(owner);
            if (owner != null && !source.equals(ITEM)) selected(tier, owner);
            BAKED.put(new Key(tier.getName(), owner, source), PartialModel.of(Compat.rl("createtiers", path)));
        }

        private JsonObject json(PartialModel model) {
            if (model == null) return null;
            var key = Compat.rl("createtiers", "models/" + model.modelLocation().getPath());
            return output.get(key).getAsJsonObject();
        }

        private JsonObject part(ResourceLocation owner, String name) {
            return json(find(tier, owner, SHARED.get(name)));
        }

        private ResourceLocation intrinsic(String name) {
            return Compat.rl("createtiers", "models/block/" + tier.getName() + "/" + name);
        }

        // Gearbox and encased item meshes can embed the axle instead of referencing a partial.
        // Only edit direct generated material slots. Authored casings and pack overrides stay intact.
        private void styleEmbeddedParts() {
            output.forEach((key, value) -> {
                String role = TierVisualOverrides.modelRole(tier.getName(), key);
                if (role == null || !value.isJsonObject()) return;
                String block = role.substring(role.indexOf('/') + 1);
                if (block.equals("shaft") || block.equals("cogwheel") || block.equals("large_cogwheel")) return;
                var owner = Compat.rl("create", block);
                var model = value.getAsJsonObject();
                if (!model.has("textures")) return;
                var slots = model.getAsJsonObject("textures");
                var changed = new java.util.HashSet<String>();
                for (var entry : slots.entrySet()) {
                    String ref = entry.getValue().getAsString();
                    String name = switch (ref) {
                        case "createtiers:block/grayscale/axis", "createtiers:block/grayscale/axis_top" -> "shaft";
                        case "createtiers:block/grayscale/cogwheel_axis" -> "cogwheel_shaft";
                        case "createtiers:block/grayscale/cogwheel" -> "cogwheel";
                        case "createtiers:block/grayscale/large_cogwheel" -> "large_cogwheel";
                        default -> null;
                    };
                    if (name == null) continue;
                    if (name.equals("cogwheel_shaft") && part(owner, name) == null) name = "shaft";
                    var style = tier.getVisuals().part(owner, name);
                    if (style == null || part(owner, name) == null ||
                            (style.texture() == null && style.color() == null && style.tint() == null)) continue;
                    try {
                        var texture = style.texture();
                        if (texture == null) {
                            var file = Compat.rl("createtiers", "textures/" + id(ref).getPath() + ".png");
                            var source = GeneratedTextureSource.find(resources, file);
                            if (source == null) continue;
                            var path = source.location().getPath();
                            texture = Compat.rl("create", path.substring("textures/".length(), path.length() - 4));
                        }
                        int color = name.endsWith("cogwheel") ? tier.getCogwheelColor() : tier.getShaftColor();
                        var sprite = PartTextures.sprite(resources, texture, style.effectiveColor(color));
                        entry.setValue(new com.google.gson.JsonPrimitive(sprite.toString()));
                        changed.add("#" + entry.getKey());
                    } catch (IOException missing) {
                        CreateTiers.LOGGER.warn("Keeping {} on {}: {}", ref, role, missing.getMessage());
                    }
                }
                if (changed.isEmpty() || !model.has("elements")) return;
                for (var element : model.getAsJsonArray("elements")) {
                    for (var face : element.getAsJsonObject().getAsJsonObject("faces").entrySet()) {
                        var data = face.getValue().getAsJsonObject();
                        String ref = data.get("texture").getAsString();
                        for (int depth = 0; depth < slots.size() && ref.startsWith("#"); depth++) {
                            if (changed.contains(ref)) {
                                data.remove("tintindex");
                                break;
                            }
                            if (!slots.has(ref.substring(1))) break;
                            ref = slots.get(ref.substring(1)).getAsString();
                        }
                    }
                }
            });
        }

        private void inventory() {
            var shaft = part(id("create:shaft"), "shaft");
            if (shaft != null) output.put(intrinsic("shaft"), shaft);
            for (String gear : new String[]{"cogwheel", "large_cogwheel"}) {
                var owner = id("create:" + gear);
                var rim = part(owner, gear);
                var axle = part(owner, "cogwheel_shaft");
                if (axle == null) axle = part(owner, "shaft");
                if (rim == null && axle == null) continue;
                var item = output.get(intrinsic(gear)).getAsJsonObject();
                replace(item, rim, gear, 0);
                replace(item, axle, "axis", 0);
            }
            var mixer = id("create:mechanical_mixer");
            var names = VisualPartRegistry.components().get(mixer);
            var head = json(find(tier, mixer, names.get("blade")));
            var pole = json(find(tier, mixer, names.get("pole")));
            var gear = part(mixer, "cogwheel");
            var casing = tier.getVisuals().components().getOrDefault(mixer, Map.of()).get("body");
            if (head != null || pole != null || gear != null || casing != null) {
                try {
                    var item = PartModel.read(resources, id("create:block/mechanical_mixer/item"));
                    if (casing != null) replace(item, PartModel.style(resources, id("create:block/mechanical_mixer/block"),
                            casing, tier.getShaftColor()), "body", 7);
                    replace(item, head, "blade", 0);
                    replace(item, pole, "pole", 0);
                    replace(item, gear, "cogwheel", 7);
                    put(mixer, "inventory", ITEM, item);
                } catch (IOException | RuntimeException failure) {
                    CreateTiers.LOGGER.warn("Could not compose mixer inventory for {}", tier.getName(), failure);
                }
            }
            for (String wheel : new String[]{"water_wheel", "large_water_wheel"}) {
                var owner = id("create:" + wheel);
                var style = tier.getVisuals().part(owner, "wheel");
                if (style == null) continue;
                try {
                    put(owner, "inventory", ITEM, PartModel.style(resources, id("create:block/" + wheel + "/item"),
                            style, tier.getShaftColor()));
                } catch (IOException | RuntimeException failure) {
                    CreateTiers.LOGGER.warn("Could not compose {} inventory for {}", wheel, tier.getName(), failure);
                }
            }
        }

        private static void replace(JsonObject target, JsonObject part, String role, int dy) {
            if (part == null || !part.has("elements") || !target.has("elements")) return;
            var elements = target.getAsJsonArray("elements");
            int before = elements.size();
            elements.asList().removeIf(value -> {
                var element = value.getAsJsonObject();
                String name = element.has("name") ? element.get("name").getAsString() : "";
                return switch (role) {
                    case "body" -> name.equals("Top") || name.equals("Bottom") || name.startsWith("Side");
                    case "blade" -> name.startsWith("Mixer");
                    case "pole" -> name.startsWith("Pole") || name.equals("polebase");
                    case "axis" -> name.equals("Axis");
                    default -> name.startsWith("Gear");
                };
            });
            if (elements.size() != before) PartModel.append(target, part, "ct_" + role + "_", dy);
        }
    }
}
