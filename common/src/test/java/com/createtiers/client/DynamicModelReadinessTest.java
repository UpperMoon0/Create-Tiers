package com.createtiers.client;

import com.google.gson.JsonObject;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.*;

class DynamicModelReadinessTest {
    private static final ResourceLocation OLD = ResourceLocation.tryParse("createtiers:models/block/old");
    private static final ResourceLocation NEW = ResourceLocation.tryParse("createtiers:models/block/new");

    @BeforeEach
    @AfterEach
    void reset() {
        DynamicResourcePack.clear();
    }

    private static void generate(ResourceLocation id) {
        DynamicResourcePack.clear();
        DynamicResourcePack.addModel(id, new JsonObject());
        DynamicResourcePack.addBlockState(id, new JsonObject());
        DynamicResourcePack.markGenerated();
    }

    @Test
    void eagerSkipPreservesExistingResourcesAndAllowsLaterReload() {
        generate(OLD);
        assertFalse(DynamicResourcePack.generateIfReady(false, () -> false, () -> generate(NEW)));
        assertTrue(DynamicResourcePack.isResourcesGenerated());
        assertTrue(DynamicResourcePack.hasModel(OLD));
        assertTrue(DynamicResourcePack.hasBlockState(OLD));
        assertFalse(DynamicResourcePack.hasModel(NEW));

        assertTrue(DynamicResourcePack.generateIfReady(false, () -> true, () -> generate(NEW)));
        assertTrue(DynamicResourcePack.isResourcesGenerated());
        assertFalse(DynamicResourcePack.hasModel(OLD));
        assertTrue(DynamicResourcePack.hasModel(NEW));
    }

    @Test
    void lazySkipDoesNotMarkGeneratedAndLaterRequestRetries() {
        AtomicBoolean ready = new AtomicBoolean(false);
        assertFalse(DynamicResourcePack.generateIfReady(true, ready::get, () -> generate(NEW)));
        assertFalse(DynamicResourcePack.isResourcesGenerated());
        assertFalse(DynamicResourcePack.hasModel(NEW));
        ready.set(true);
        assertTrue(DynamicResourcePack.generateIfReady(true, ready::get, () -> generate(NEW)));
        assertTrue(DynamicResourcePack.isResourcesGenerated());
        assertTrue(DynamicResourcePack.hasModel(NEW));
        assertFalse(DynamicResourcePack.generateIfReady(true, ready::get, () -> generate(OLD)));
        assertFalse(DynamicResourcePack.hasModel(OLD));
    }

    @Test
    void recursiveQueriesDoNotStartAnotherGenerationAndFailureDoesNotLockGate() {
        assertThrows(IllegalStateException.class, () -> DynamicResourcePack.generateIfReady(false, () -> true, () -> {
            assertFalse(DynamicResourcePack.generateIfReady(true, () -> true, () -> fail("recursive generation")));
            throw new IllegalStateException("fixture");
        }));
        assertFalse(DynamicResourcePack.isResourcesGenerated());
        assertTrue(DynamicResourcePack.generateIfReady(false, () -> true, () -> generate(NEW)));
    }
}
