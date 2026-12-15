package com.createtiers.client;

import com.createtiers.Compat;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.resources.IoSupplier;
import net.minecraft.server.packs.resources.ResourceManager;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Bake independent material colors before atlas stitching. No per-frame texture edits. */
final class PartTextures {
    private static final Map<ResourceLocation, IoSupplier<InputStream>> FILES = new ConcurrentHashMap<>();

    private PartTextures() {}

    static void clear() { FILES.clear(); }

    static IoSupplier<InputStream> get(ResourceLocation file) { return FILES.get(file); }

    static void list(String path, PackResources.ResourceOutput output) {
        FILES.forEach((key, value) -> {
            if (key.getPath().startsWith(path)) output.accept(key, value);
        });
    }

    static ResourceLocation sprite(ResourceManager resources, ResourceLocation source, Integer rgb) throws IOException {
        var png = Compat.rl(source.getNamespace(), "textures/" + source.getPath() + ".png");
        var input = resources.getResource(png).orElseThrow(() -> new IOException("Missing texture " + source));
        if (rgb == null) return source;
        String path = "block/parts/" + Integer.toHexString(rgb) + "/" + source.getNamespace() + "/" + source.getPath();
        var output = Compat.rl("createtiers", "textures/" + path + ".png");
        if (!FILES.containsKey(output)) {
            try (var stream = input.open(); var image = NativeImage.read(stream)) {
                TierTintMask.apply(image);
                for (int y = 0; y < image.getHeight(); y++) {
                    for (int x = 0; x < image.getWidth(); x++) {
                        int pixel = image.getPixelRGBA(x, y);
                        int gray = pixel & 255;
                        int red = ((rgb >> 16 & 255) * gray + 127) / 255;
                        int green = ((rgb >> 8 & 255) * gray + 127) / 255;
                        int blue = ((rgb & 255) * gray + 127) / 255;
                        image.setPixelRGBA(x, y, (pixel & 0xff000000) | blue << 16 | green << 8 | red);
                    }
                }
                byte[] bytes = image.asByteArray();
                FILES.put(output, () -> new ByteArrayInputStream(bytes));
                var metadata = GeneratedTextureSource.metadata(resources, new GeneratedTextureSource.Source(png, input));
                if (metadata != null) FILES.put(Compat.withSuffix(output, ".mcmeta"), metadata);
            }
        }
        return Compat.rl("createtiers", path);
    }
}
