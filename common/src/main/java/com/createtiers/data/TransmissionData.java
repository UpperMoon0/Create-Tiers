package com.createtiers.data;

import com.createtiers.Compat;
import com.createtiers.api.TierComponentFamily;
import com.createtiers.api.Transmission;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.minecraft.resources.ResourceLocation;

import java.util.HashSet;
import java.util.Map;
import java.util.stream.Stream;

final class TransmissionData {
    static Stream<String> blocks() {
        return Transmission.installations().stream().flatMap(p -> Stream.of(p.clutchId(), p.cartridgeId())).distinct();
    }

    static void recipes(Map<ResourceLocation, JsonObject> recipes, boolean neo) {
        var pairs = new HashSet<String>();
        for (var p : Transmission.installations()) {
            if (!p.defaultRecipe() || !p.input().generates(TierComponentFamily.SHAFTS)) continue;
            String input = "createtiers:shaft_" + p.input().getName();
            add(recipes, neo, p.clutchId(), "create:clutch", "create:brass_casing", input);
            if (p.flipped()) continue;
            if (!p.output().generates(TierComponentFamily.SHAFTS)) continue;
            String output = "createtiers:shaft_" + p.output().getName();
            // Keep shaft order significant, so the inverse recipe has a distinct pattern.
            if (pairs.add(input + "/" + output))
                add(recipes, neo, p.cartridgeId(), input, "create:rotation_speed_controller", output);
        }
    }

    private static void add(Map<ResourceLocation, JsonObject> recipes, boolean neo, String name, String... items) {
        var recipe = new JsonObject();
        recipe.addProperty("type", "minecraft:crafting_shaped");
        var pattern = new JsonArray();
        pattern.add("A");
        pattern.add("B");
        pattern.add("C");
        recipe.add("pattern", pattern);
        var key = new JsonObject();
        for (int i = 0; i < items.length; i++) {
            var ingredient = new JsonObject();
            ingredient.addProperty("item", items[i]);
            key.add(String.valueOf((char) ('A' + i)), ingredient);
        }
        recipe.add("key", key);
        var result = new JsonObject();
        result.addProperty(neo ? "id" : "item", "createtiers:" + name);
        recipe.add("result", result);
        recipes.put(Compat.rl("createtiers", (neo ? "recipe/" : "recipes/") + name), recipe);
    }
}
