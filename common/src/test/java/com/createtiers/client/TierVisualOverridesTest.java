package com.createtiers.client;

import com.createtiers.Compat;
import com.createtiers.api.Tier;
import com.createtiers.api.TierVisuals;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class TierVisualOverridesTest {
    private static ResourceLocation id(String id) { return ResourceLocation.tryParse(id); }

    @BeforeAll
    static void init() { Compat.init((namespace, path) -> id(namespace + ":" + path)); }

    @Test
    void semanticTextureReplacementIsTierAndModelScopedWithoutMutatingOriginal() {
        var visuals = new TierVisuals(Map.of("shaft_side", id("pack:block/steel")), Map.of(),
                Map.of("block/shaft_half", Map.of("shaft_side", id("pack:block/polished_steel"))), false, true);
        var custom = Tier.builder().name("steel").color(0x123456).visuals(visuals).build();
        var untouched = Tier.builder().name("iron").color(0x123456).build();
        var original = JsonParser.parseString("""
                {"textures":{"0":"createtiers:block/grayscale/axis","particle":"createtiers:block/grayscale/axis",
                "1":"createtiers:block/grayscale/axis_top","casing":"create:block/andesite_casing"},
                "elements":[{"faces":{"north":{"texture":"#0","tintindex":0}}}]}
                """).getAsJsonObject();
        var full = TierVisualOverrides.replaceTextures(custom, "block/shaft", original, ignored -> true, new HashSet<>());
        var half = TierVisualOverrides.replaceTextures(custom, "block/shaft_half", original, ignored -> true, new HashSet<>());
        var other = TierVisualOverrides.replaceTextures(untouched, "block/shaft", original, ignored -> true, new HashSet<>());
        assertEquals("pack:block/steel", full.getAsJsonObject("textures").get("0").getAsString());
        assertEquals("pack:block/polished_steel", half.getAsJsonObject("textures").get("0").getAsString());
        assertEquals("pack:block/steel", full.getAsJsonObject("textures").get("particle").getAsString());
        assertEquals("createtiers:block/grayscale/axis_top", full.getAsJsonObject("textures").get("1").getAsString());
        assertEquals("create:block/andesite_casing", full.getAsJsonObject("textures").get("casing").getAsString());
        assertEquals(original.get("elements"), full.get("elements"));
        assertEquals(original, other);
        assertEquals("createtiers:block/grayscale/axis", original.getAsJsonObject("textures").get("0").getAsString());
        assertEquals(0xffffff, custom.getRenderedShaftColor());
        assertEquals(0x123456, custom.getRenderedCogwheelColor());
        assertEquals(0x123456, custom.getShaftColor());
        assertEquals(0x123456, untouched.getRenderedShaftColor());
    }

    @Test
    void missingTextureFallsBackAndReloadCanFindItLater() {
        var tier = Tier.builder().name("steel").visuals(new TierVisuals(
                Map.of("shaft_side", id("pack:block/steel")), Map.of(), Map.of(), true, true)).build();
        var original = JsonParser.parseString("{\"textures\":{\"0\":\"createtiers:block/grayscale/axis\"}}").getAsJsonObject();
        assertEquals(original, TierVisualOverrides.replaceTextures(tier, "block/shaft", original,
                ignored -> false, new HashSet<>()));
        assertEquals("pack:block/steel", TierVisualOverrides.replaceTextures(tier, "block/shaft", original,
                ignored -> true, new HashSet<>()).getAsJsonObject("textures").get("0").getAsString());
    }

    @Test
    void catalogDescribesDirectMaterialsAndInheritedModelsWithoutMutatingThem() {
        var block = JsonParser.parseString("""
                {"textures":{"particle":"createtiers:block/grayscale/axis",
                "0":"createtiers:block/grayscale/axis","1":"create:block/brass_casing"}}
                """);
        var item = JsonParser.parseString("""
                {"parent":"createtiers:block/alloy/steel/shaft"}
                """);
        var roles = TierVisualOverrides.describe("alloy/steel", Map.of(
                id("createtiers:models/block/alloy/steel/shaft"), block,
                id("createtiers:models/item/shaft_alloy/steel"), item,
                id("other:models/item/shaft_alloy/steel"), item));
        assertEquals(Set.of("block/shaft", "item/shaft"), roles.keySet());
        var shaft = roles.getAsJsonObject("block/shaft");
        assertEquals("createtiers:models/block/alloy/steel/shaft.json", shaft.get("resource").getAsString());
        assertEquals(JsonParser.parseString("[\"shaft_side\"]"), shaft.get("materials"));
        assertEquals(item.getAsJsonObject().get("parent"), roles.getAsJsonObject("item/shaft").get("parent"));
        assertEquals(3, block.getAsJsonObject().getAsJsonObject("textures").size());
    }

    @Test
    void modelRolesAreIndependentOfUpstreamTextureSlotsAndNestedTierNames() {
        assertEquals("block/shaft_half", TierVisualOverrides.modelRole("alloy/steel",
                id("createtiers:models/block/alloy/steel/shaft_half")));
        assertEquals("item/vertical_gearbox", TierVisualOverrides.modelRole("alloy/steel",
                id("createtiers:models/item/vertical_gearbox_alloy/steel")));
        assertNull(TierVisualOverrides.modelRole("iron", id("createtiers:models/block/steel/shaft")));
        assertNull(TierVisualOverrides.modelRole("steel", id("create:models/block/steel/shaft")));
        assertThrows(IllegalArgumentException.class, () -> new TierVisuals(
                Map.of("0", id("pack:block/steel")), Map.of(), Map.of(), true, true));
        assertThrows(IllegalArgumentException.class, () -> new TierVisuals(
                Map.of("shaft_side", id("pack:textures/block/steel.png")), Map.of(), Map.of(), true, true));
    }
}
