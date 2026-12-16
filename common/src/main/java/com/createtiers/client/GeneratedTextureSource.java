package com.createtiers.client;

import java.io.InputStream;
import java.util.List;

import com.createtiers.Compat;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.resources.IoSupplier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import org.jetbrains.annotations.Nullable;

/** Resolves a generated grayscale image and its effective source metadata together. */
final class GeneratedTextureSource {
    private static final String PREFIX = "textures/block/grayscale/";

    private GeneratedTextureSource() {}

    record Source(ResourceLocation location, Resource texture) {}

    static @Nullable Source find(ResourceManager manager, ResourceLocation generated) {
        String path = generated.getPath();
        if (!path.startsWith(PREFIX) || !path.endsWith(".png")) return null;
        String file = path.substring(PREFIX.length());
        for (String directory : List.of("textures/block/", "textures/block/kinetic/")) {
            ResourceLocation location = Compat.rl("create", directory + file);
            var texture = manager.getResource(location);
            if (texture.isPresent()) return new Source(location, texture.get());
        }
        return null;
    }

    static @Nullable IoSupplier<InputStream> metadata(ResourceManager manager, ResourceLocation generated) {
        Source source = find(manager, generated);
        if (source == null) return null;
        return metadata(manager, source);
    }

    static @Nullable IoSupplier<InputStream> metadata(ResourceManager manager, Source source) {
        var metadata = manager.getResource(Compat.withSuffix(source.location(), ".mcmeta"));
        if (metadata.isEmpty()) return null;
        // Minecraft permits metadata in the image's pack or a higher-priority
        // pack. A replacement PNG must not inherit an obsolete lower-pack file.
        List<PackResources> order = manager.listPacks().toList();
        int imagePriority = order.indexOf(source.texture().source());
        int metadataPriority = order.indexOf(metadata.get().source());
        if (imagePriority < 0 || metadataPriority < imagePriority) return null;
        return metadata.get()::open;
    }
}
