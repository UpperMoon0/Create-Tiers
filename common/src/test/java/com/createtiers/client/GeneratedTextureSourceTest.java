package com.createtiers.client;

import static org.junit.jupiter.api.Assertions.*;

import java.io.ByteArrayInputStream;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.createtiers.Compat;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class GeneratedTextureSourceTest {
    private static final ResourceLocation GENERATED = ResourceLocation.tryParse("createtiers:textures/block/grayscale/shaft.png");
    private static final ResourceLocation SOURCE = ResourceLocation.tryParse("create:textures/block/shaft.png");
    private static final ResourceLocation METADATA = ResourceLocation.tryParse("create:textures/block/shaft.png.mcmeta");

    @BeforeAll
    static void initResourceIds() {
        Compat.init((namespace, path) -> ResourceLocation.tryParse(namespace + ":" + path));
    }

    @Test
    void imageMetadataRetainsAnimationTimingInterpolationAndUnrelatedSections() throws Exception {
        PackResources pack = pack("source");
        String json = "{\"animation\":{\"frametime\":7,\"interpolate\":true,\"frames\":[1,0]},\"texture\":{\"blur\":true}}";
        ResourceManager manager = manager(List.of(pack), Map.of(SOURCE, resource(pack, "png"), METADATA, resource(pack, json)));
        var supplier = GeneratedTextureSource.metadata(manager, GENERATED);
        assertNotNull(supplier);
        try (var stream = supplier.get()) {
            assertEquals(json, new String(stream.readAllBytes(), StandardCharsets.UTF_8));
        }
    }

    @Test
    void higherPriorityMetadataOverridesButReplacementPngDoesNotInheritLowerMetadata() throws Exception {
        PackResources lower = pack("lower");
        PackResources higher = pack("higher");
        ResourceManager override = manager(List.of(lower, higher), Map.of(SOURCE, resource(lower, "png"),
                METADATA, resource(higher, "new animation")));
        try (var stream = GeneratedTextureSource.metadata(override, GENERATED).get()) {
            assertEquals("new animation", new String(stream.readAllBytes(), StandardCharsets.UTF_8));
        }
        ResourceManager replacedImage = manager(List.of(lower, higher), Map.of(SOURCE, resource(higher, "new png"),
                METADATA, resource(lower, "obsolete animation")));
        assertNull(GeneratedTextureSource.metadata(replacedImage, GENERATED));
    }

    @Test
    void distinctPacksWithTheSameDisplayIdStillHaveDistinctPriority() {
        PackResources lower = pack("same-id");
        PackResources higher = pack("same-id");
        ResourceManager manager = manager(List.of(lower, higher), Map.of(SOURCE, resource(higher, "new png"),
                METADATA, resource(lower, "obsolete animation")));
        assertNull(GeneratedTextureSource.metadata(manager, GENERATED));
    }

    @Test
    void metadataFollowsTheActualFallbackTextureAndRefreshesAfterReload() throws Exception {
        ResourceLocation fallback = Compat.rl("create", "textures/block/kinetic/shaft.png");
        ResourceLocation fallbackMetadata = Compat.withSuffix(fallback, ".mcmeta");
        PackResources first = pack("old pack");
        ResourceManager before = manager(List.of(first), Map.of(fallback, resource(first, "old png"),
                fallbackMetadata, resource(first, "old timing"), METADATA, resource(first, "wrong path")));
        assertEquals(fallback, GeneratedTextureSource.find(before, GENERATED).location());
        try (var stream = GeneratedTextureSource.metadata(before, GENERATED).get()) {
            assertEquals("old timing", new String(stream.readAllBytes(), StandardCharsets.UTF_8));
        }
        PackResources next = pack("replacement pack");
        ResourceManager after = manager(List.of(next), Map.of(fallback, resource(next, "new png"),
                fallbackMetadata, resource(next, "new timing")));
        try (var stream = GeneratedTextureSource.metadata(after, GENERATED).get()) {
            assertEquals("new timing", new String(stream.readAllBytes(), StandardCharsets.UTF_8));
        }
    }

    @Test
    void missingImagesOrMetadataDoNotInventAnimation() {
        PackResources pack = pack("source");
        assertNull(GeneratedTextureSource.metadata(manager(List.of(pack), Map.of(SOURCE, resource(pack, "png"))), GENERATED));
        assertNull(GeneratedTextureSource.metadata(manager(List.of(pack), Map.of(METADATA, resource(pack, "metadata only"))), GENERATED));
    }

    private static Resource resource(PackResources pack, String contents) {
        byte[] bytes = contents.getBytes(StandardCharsets.UTF_8);
        return new Resource(pack, () -> new ByteArrayInputStream(bytes));
    }

    private static PackResources pack(String id) {
        return (PackResources) Proxy.newProxyInstance(PackResources.class.getClassLoader(),
                new Class<?>[]{PackResources.class}, (proxy, method, args) -> switch (method.getName()) {
                    case "packId", "toString" -> id;
                    case "equals" -> proxy == args[0];
                    case "hashCode" -> System.identityHashCode(proxy);
                    case "isBuiltin" -> false;
                    case "close" -> null;
                    default -> throw new AssertionError("Unexpected pack operation: " + method);
                });
    }

    private static ResourceManager manager(List<PackResources> packs, Map<ResourceLocation, Resource> resources) {
        return (ResourceManager) Proxy.newProxyInstance(ResourceManager.class.getClassLoader(),
                new Class<?>[]{ResourceManager.class}, (proxy, method, args) -> switch (method.getName()) {
                    case "getResource" -> Optional.ofNullable(resources.get(args[0]));
                    case "listPacks" -> packs.stream();
                    default -> throw new AssertionError("Unexpected resource lookup: " + method);
                });
    }
}
