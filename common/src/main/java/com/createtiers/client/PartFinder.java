package com.createtiers.client;

import com.createtiers.CreateTiers;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.resources.ResourceManager;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/** On-demand, local export. Never use a resource pack as the HTML template. */
final class PartFinder {
    private static volatile JsonObject roles = new JsonObject();

    private PartFinder() {}

    static void recordRoles(JsonObject generated, ResourceManager resources) {
        roles = generated;
        if (Boolean.getBoolean("createtiers.dumpVisualRoles"))
            TierVisualOverrides.dump(catalog(resources));
    }

    private static JsonObject catalog(ResourceManager resources) {
        var catalog = roles.deepCopy();
        PartModels.describeSources(catalog, resources);
        return catalog;
    }

    static int run(boolean open) {
        var client = Minecraft.getInstance();
        var chat = client.gui.getChat();
        try {
            var file = export(client.gameDirectory.toPath().resolve("createtiers"),
                    catalog(client.getResourceManager()));
            chat.addMessage(Component.literal("Create Tiers: exported visual-roles.json and " + file));
            if (open) Util.getPlatform().openFile(file.toFile());
            return 1;
        } catch (IOException | RuntimeException failure) {
            CreateTiers.LOGGER.error("Part Finder command failed", failure);
            chat.addMessage(Component.literal("Create Tiers: could not " + (open ? "open" : "export")
                    + " Part Finder. See latest.log for details."));
            return 0;
        }
    }

    static Path export(Path directory, JsonObject catalog) throws IOException {
        String template;
        try (var input = PartFinder.class.getResourceAsStream("/createtiers/part-finder.html")) {
            if (input == null) throw new IOException("Missing bundled Part Finder");
            template = new String(input.readAllBytes(), StandardCharsets.UTF_8);
        }
        // Keep Gson's HTML escaping enabled for pack-authored slot and element names.
        String json = new GsonBuilder().setPrettyPrinting().create().toJson(catalog);
        Files.createDirectories(directory);
        write(directory.resolve("visual-roles.json"), json);
        var page = directory.resolve("part-finder.html");
        write(page, template.replace("__CT_CATALOG__", json));
        return page;
    }

    private static void write(Path file, String content) throws IOException {
        var temp = Files.createTempFile(file.getParent(), "part-finder-", ".tmp");
        try {
            Files.writeString(temp, content);
            Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temp);
        }
    }
}
