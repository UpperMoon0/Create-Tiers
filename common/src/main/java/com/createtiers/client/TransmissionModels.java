package com.createtiers.client;

import com.createtiers.CreateTiers;
import com.createtiers.api.PartStyle;
import com.createtiers.api.Tier;
import com.createtiers.api.Transmission;
import com.createtiers.api.VisualPartRegistry;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.engine_room.flywheel.lib.model.baked.PartialModel;
import net.minecraft.Util;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

final class TransmissionModels {
    static final ResourceLocation OWNER = CreateTiers.asResource("mechanical_transmission");
    static volatile Map<String, Map<String, PartialModel>> parts = Map.of();

    static void generate(Map<ResourceLocation, JsonElement> models, Map<ResourceLocation, JsonObject> states,
                         ResourceManager resources) {
        for (var tier : com.createtiers.api.TierRegistry.getAllTiers()) TierLesson.translate(tier);
        var baked = new HashMap<String, Map<String, PartialModel>>();
        for (var p : Transmission.installations()) {
            TransmissionPonder.translate(p);
            if (!baked.containsKey(p.clutchId()))
                baked.put(p.clutchId(), build(p.clutchId(), p.input(), p.input().getDisplayName() + " Transmission Clutch",
                        models, states, resources, "input_housing", "input_shaft", "input_gear", "jaw"));
            String label = p.generated() ? p.input().getDisplayName() + " ↔ " + p.output().getDisplayName() + " Cartridge"
                    : p.output().getDisplayName() + " Cartridge (" + p.name().replace('_', ' ') + ")";
            baked.put(p.modelKey(), build(p.modelKey(), p.output(), label, models, states, resources,
                    "output_housing", "output_shaft", "output_gear", "direction", "ready", "flag"));
        }
        parts = Map.copyOf(baked);
    }

    private static Map<String, PartialModel> build(String id, Tier tier, String label,
            Map<ResourceLocation, JsonElement> models, Map<ResourceLocation, JsonObject> states,
            ResourceManager resources, String housing, String... moving) {
        String root = "block/transmission_generated/" + id + "/";
        var base = load(resources, tier, housing);
        models.put(CreateTiers.asResource("models/" + root + housing), base);
        boolean swapped = id.startsWith("transmission_cartridge_") && id.endsWith("/flipped");
        String blockId = swapped ? id.substring(0, id.length() - "/flipped".length()) : id;
        var state = states.computeIfAbsent(CreateTiers.asResource("blockstates/" + blockId), key -> new JsonObject());
        if (!state.has("variants")) state.add("variants", new JsonObject());
        var variants = state.getAsJsonObject("variants");
        int angle = 0;
        for (String facing : new String[]{"east", "south", "west", "north"}) {
            var variant = new JsonObject();
            variant.addProperty("model", "createtiers:" + root + housing);
            variant.addProperty("y", angle);
            variants.add("facing=" + facing + ",swapped=" + swapped, variant);
            if (!swapped) variants.add("facing=" + facing + ",swapped=true", variant);
            angle += 90;
        }
        var item = base.deepCopy();
        item.addProperty("parent", "minecraft:block/block");
        var baked = new HashMap<String, PartialModel>();
        for (String name : moving) {
            var model = load(resources, tier, name);
            models.put(CreateTiers.asResource("models/" + root + name), model);
            baked.put(name, PartialModel.of(CreateTiers.asResource(root + name)));
            if (!name.equals("flag") && model.has("elements") && item.has("elements"))
                PartModel.append(item, model, name + "_", 0);
        }
        if (swapped) return Map.copyOf(baked);
        models.put(CreateTiers.asResource("models/item/" + id), item);
        DynamicResourcePack.addTranslation("en_us", translationKey(id), label);
        return Map.copyOf(baked);
    }

    static String translationKey(String id) {
        return Util.makeDescriptionId("block", CreateTiers.asResource(id));
    }

    private static JsonObject load(ResourceManager resources, Tier tier, String name) {
        var source = VisualPartRegistry.components().get(OWNER).get(name);
        var style = tier.getVisuals().part(OWNER, name);
        if (style == null && name.endsWith("_housing")) style = tier.getVisuals().part(OWNER, "housing");
        if (style == null && (name.equals("input_shaft") || name.equals("output_gear"))) {
            var tint = new PartStyle(null, null, null, true, Map.of());
            style = new PartStyle(null, null, null, null,
                    Map.of(name.equals("input_shaft") ? "input_hub" : "rear_hub", tint));
        }
        try {
            if (style != null) {
                try {
                    return PartModel.style(resources, source, style, tier.getShaftColor());
                } catch (IOException | RuntimeException error) {
                    CreateTiers.LOGGER.warn("Using original {} for {}", name, tier.getName(), error);
                }
            }
            return PartModel.read(resources, source);
        } catch (IOException error) {
            throw new IllegalStateException("Missing transmission model " + source, error);
        }
    }
}
