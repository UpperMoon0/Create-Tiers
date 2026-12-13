package com.createtiers.client;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Map;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

class ModelInheritanceTest {
    private static JsonObject json(String value) {
        return JsonParser.parseString(value).getAsJsonObject();
    }

    @Test
    void parentOnlyGeometryResolvesThroughSeveralLevelsWithoutMutatingSources() {
        JsonObject geometry = json("{\"textures\":{\"axis\":\"create:block/axis\"},\"elements\":[{\"faces\":{\"up\":{\"texture\":\"#axis\"}}}]}");
        JsonObject middle = json("{\"parent\":\"pack:geometry\",\"textures\":{\"detail\":\"#axis\"}}");
        JsonObject child = json("{\"parent\":\"pack:middle\",\"textures\":{\"axis\":\"pack:block/replacement\"},\"display\":{\"gui\":{\"scale\":[2,2,2]}}}");
        JsonObject result = ModelInheritance.resolve(child, Map.of("pack:middle", middle, "pack:geometry", geometry)::get);
        assertEquals(geometry.get("elements"), result.get("elements"));
        assertEquals("pack:block/replacement", result.getAsJsonObject("textures").get("axis").getAsString());
        assertEquals("#axis", result.getAsJsonObject("textures").get("detail").getAsString());
        assertEquals(child.get("display"), result.get("display"));
        assertEquals(child.get("parent"), result.get("parent"));
        result.getAsJsonArray("elements").get(0).getAsJsonObject().addProperty("tintindex", 0);
        assertFalse(geometry.getAsJsonArray("elements").get(0).getAsJsonObject().has("tintindex"));
        assertFalse(child.has("elements"));
    }

    @Test
    void directGeometryWinsAndEmptyGeometryUsesTheParent() {
        JsonObject parent = json("{\"elements\":[{\"name\":\"parent\"}]}");
        JsonObject direct = json("{\"parent\":\"pack:parent\",\"elements\":[{\"name\":\"child\"}]}");
        assertEquals(direct.get("elements"), ModelInheritance.resolve(direct, id -> parent).get("elements"));
        JsonObject empty = json("{\"parent\":\"pack:parent\",\"elements\":[]}");
        assertEquals(parent.get("elements"), ModelInheritance.resolve(empty, id -> parent).get("elements"));
    }

    @Test
    void cyclesFailClearlyAndBuiltinModelsDoNotRequireAnExternalResource() {
        JsonObject cycle = json("{\"parent\":\"pack:loop\"}");
        assertThrows(IllegalArgumentException.class, () -> ModelInheritance.resolve(cycle, id -> cycle));
        JsonObject builtin = json("{\"parent\":\"builtin/entity\"}");
        assertEquals(builtin, ModelInheritance.resolve(builtin, id -> { throw new AssertionError(id); }));
    }
}
