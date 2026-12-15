package com.createtiers.client;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class PartFinderTest {
    @Test
    void selfContainedPageEscapesPackDataAndRefreshesBothFiles(@TempDir Path game) throws IOException {
        Path output = game.resolve("createtiers");
        var roles = new JsonObject();
        var partials = new JsonObject();
        roles.add("$createPartials", partials);
        partials.addProperty("example", "</script><script>bad()</script>");
        Path page = PartFinder.export(output, roles);
        Path json = output.resolve("visual-roles.json");
        assertEquals(output.resolve("part-finder.html"), page);
        String html = Files.readString(page);
        assertTrue(html.contains(Files.readString(json)));
        assertTrue(html.contains("Part finder"));
        assertFalse(html.contains("__CT_CATALOG__"));
        assertFalse(html.contains("<script>bad()"));
        assertEquals(roles, JsonParser.parseString(Files.readString(json)));
        partials.remove("example");
        PartFinder.export(output, roles);
        assertEquals(roles, JsonParser.parseString(Files.readString(json)));
        assertTrue(Files.readString(page).contains(Files.readString(json)));
        assertFalse(Files.readString(page).contains("bad()"));
    }
}
