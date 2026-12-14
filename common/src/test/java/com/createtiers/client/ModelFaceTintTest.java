package com.createtiers.client;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Map;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

class ModelFaceTintTest {
    private static JsonObject json(String value) {
        return JsonParser.parseString(value).getAsJsonObject();
    }

    @Test
    void unnamedMixedMaterialGeometryUsesTextureRolesAndPreservesCasing() {
        JsonObject textures = json("{\"axis\":\"createtiers:block/grayscale/cogwheel_axis\",\"gear\":\"createtiers:block/grayscale/cogwheel\",\"case\":\"create:block/andesite_casing\"}");
        JsonObject element = json("{\"from\":[0,0,0],\"to\":[16,16,16],\"faces\":{\"up\":{\"texture\":\"#axis\",\"uv\":[0,0,16,16]},\"down\":{\"texture\":\"#gear\",\"rotation\":90},\"north\":{\"texture\":\"#case\"},\"south\":{\"texture\":\"#case\",\"tintindex\":7}}}");
        JsonObject before = element.deepCopy();
        JsonObject result = ModelFaceTint.apply(element, textures, 1);
        JsonObject faces = result.getAsJsonObject("faces");
        assertEquals(0, faces.getAsJsonObject("up").get("tintindex").getAsInt());
        assertEquals(1, faces.getAsJsonObject("down").get("tintindex").getAsInt());
        assertFalse(faces.getAsJsonObject("north").has("tintindex"));
        assertEquals(7, faces.getAsJsonObject("south").get("tintindex").getAsInt());
        assertEquals(before, element);
        assertEquals(before.get("from"), result.get("from"));
        assertEquals(before.getAsJsonObject("faces").getAsJsonObject("up").get("uv"), faces.getAsJsonObject("up").get("uv"));
        assertEquals(90, faces.getAsJsonObject("down").get("rotation").getAsInt());
    }

    @Test
    void inheritedUnnamedFacesFollowChildTextureAliasesWithoutMutatingParent() {
        JsonObject parent = json("{\"textures\":{\"axis\":\"#shaft\",\"shaft\":\"create:block/axis\"},\"elements\":[{\"faces\":{\"up\":{\"texture\":\"#axis\"}}}]}");
        JsonObject child = json("{\"parent\":\"pack:geometry\",\"textures\":{\"shaft\":\"#replacement\",\"replacement\":\"createtiers:block/grayscale/axis_top\"}}");
        JsonObject parentBefore = parent.deepCopy();
        JsonObject childBefore = child.deepCopy();
        JsonObject model = ModelInheritance.resolve(child, Map.of("pack:geometry", parent)::get);
        JsonObject result = ModelFaceTint.apply(model.getAsJsonArray("elements").get(0).getAsJsonObject(),
                model.getAsJsonObject("textures"), 1);
        assertEquals(0, result.getAsJsonObject("faces").getAsJsonObject("up").get("tintindex").getAsInt());
        assertEquals(parentBefore, parent);
        assertEquals(childBefore, child);
    }

    @Test
    void directGeneratedTexturesOverrideOldTintAndBothGearSizesUseGearColor() {
        for (String path : new String[]{"cogwheel", "large_cogwheel"}) {
            JsonObject element = json("{\"faces\":{\"up\":{\"texture\":\"createtiers:block/grayscale/" + path + "\",\"tintindex\":0}}}");
            assertEquals(1, ModelFaceTint.apply(element, new JsonObject(), 0)
                    .getAsJsonObject("faces").getAsJsonObject("up").get("tintindex").getAsInt());
            assertEquals(0, element.getAsJsonObject("faces").getAsJsonObject("up").get("tintindex").getAsInt());
        }
    }

    @Test
    void missingOrCyclicAliasesUseTheExistingFallbackWithoutLooping() {
        JsonObject textures = json("{\"first\":\"#second\",\"second\":\"#first\"}");
        JsonObject element = json("{\"faces\":{\"up\":{\"texture\":\"#first\"},\"down\":{\"texture\":\"#missing\"}}}");
        JsonObject result = ModelFaceTint.apply(element, textures, 0);
        assertEquals(0, result.getAsJsonObject("faces").getAsJsonObject("up").get("tintindex").getAsInt());
        assertEquals(0, result.getAsJsonObject("faces").getAsJsonObject("down").get("tintindex").getAsInt());
        assertFalse(element.getAsJsonObject("faces").getAsJsonObject("up").has("tintindex"));
    }
}
