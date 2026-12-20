package com.createtiers.foundation.utility;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/** Fail before chunk loading rather than let missing generated registry IDs turn into air. */
public final class WorldTierRegistryManifest {
    private static final String HEADER = "createtiers-world-registry-v1";
    private WorldTierRegistryManifest() {}

    public static void checkWorld(MinecraftServer server) {
        Set<String> ids = new TreeSet<>();
        BuiltInRegistries.BLOCK.keySet().stream().filter(id -> id.getNamespace().equals("createtiers"))
                .forEach(id -> ids.add("block " + id));
        BuiltInRegistries.ITEM.keySet().stream().filter(id -> id.getNamespace().equals("createtiers"))
                .forEach(id -> ids.add("item " + id));
        com.createtiers.api.AddonRegistration.generatedTiers().forEach((id, tier) -> {
            ids.add("block " + id);
            ids.add("item " + id);
            ids.add("family " + id + " " + tier);
        });
        try {
            verifyAndWrite(server.getWorldPath(LevelResource.ROOT).resolve("createtiers-registry-manifest.txt"), ids);
        } catch (IOException e) {
            throw new IllegalStateException("Could not verify Create Tiers world registry manifest", e);
        }
    }

    static void verifyAndWrite(Path manifest, Collection<String> current) throws IOException {
        Set<String> now = new TreeSet<>(current);
        if (Files.exists(manifest)) {
            List<String> previous = Files.readAllLines(manifest);
            if (previous.isEmpty() || !HEADER.equals(previous.get(0)))
                throw new IllegalStateException("Unrecognized Create Tiers registry manifest: " + manifest);
            Set<String> missing = new TreeSet<>(previous.subList(1, previous.size()));
            missing.removeAll(now);
            if (!missing.isEmpty()) {
                throw new IllegalStateException("Create Tiers registry IDs are missing: " + missing
                        + ". Restore the previous startup declarations or migrate a backed-up world explicitly"
                        + " before changing the manifest.");
            }
            if (previous.subList(1, previous.size()).equals(new ArrayList<>(now))) return;
        }
        Files.createDirectories(manifest.getParent());
        Path temporary = Files.createTempFile(manifest.getParent(), "createtiers-registry-", ".tmp");
        try {
            List<String> lines = new ArrayList<>();
            lines.add(HEADER);
            lines.addAll(now);
            Files.write(temporary, lines);
            try (FileChannel channel = FileChannel.open(temporary, StandardOpenOption.WRITE)) {
                channel.force(true);
            }
            Files.move(temporary, manifest, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temporary);
        }
    }
}
