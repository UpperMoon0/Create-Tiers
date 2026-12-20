package com.createtiers.api;

import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class CreateTiersAPITest {
    private static ResourceLocation id(String path) {
        return ResourceLocation.tryParse("fixture:" + path);
    }

    @BeforeEach
    @AfterEach
    void reset() {
        CreateTiersAPI.clearForTests();
        TierUpgradeRegistry.clear();
        TierRegistry.clear();
    }

    private static void finish() {
        AddonRegistration.registerBlocks((key, block) -> fail("Unexpected block " + key));
    }

    @Test
    void resolvesLatePackTiersInCapabilityOrderAndPreservesExplicitRecipes() {
        var calls = new ArrayList<String>();
        CreateTiersAPI.registerComponent(id("relay"));
        CreateTiersAPI.registerComponent(id("press"), entry -> entry.tier().getMaxRPM() >= 512, true);
        CreateTiersAPI.onTiersReady(id("z"), entries -> calls.add("z"));
        CreateTiersAPI.onTiersReady(id("a"), entries -> {
            assertTrue(TierRegistry.isFrozen());
            assertFalse(TierUpgradeRegistry.isFrozen());
            assertThrows(UnsupportedOperationException.class, entries::clear);
            entries.forEach(entry -> calls.add(entry.id().getPath()));
        });
        TierRegistry.register(id("fast"), new Tier("fast", 512, 4096));
        TierRegistry.register(id("slow"), new Tier("slow", 256, 1024));
        TierUpgradeRegistry.register(id("relay"), id("slow"), true);
        finish();
        assertEquals(List.of("slow", "fast", "z"), calls);
        assertTrue(TierUpgradeRegistry.isFrozen());
        assertEquals(3, TierUpgradeRegistry.size());
        assertTrue(TierUpgradeRegistry.get(id("relay"), id("slow")).defaultRecipe());
        assertFalse(TierUpgradeRegistry.get(id("relay"), id("fast")).defaultRecipe());
        assertTrue(TierUpgradeRegistry.get(id("press"), id("fast")).defaultRecipe());
        assertThrows(IllegalStateException.class, () -> CreateTiersAPI.registerComponent(id("late")));
        assertThrows(IllegalStateException.class, CreateTiersAPITest::finish);
    }

    @Test
    void emptyCatalogStillNotifiesOnceAndSkipsFactories() {
        var calls = new ArrayList<Integer>();
        CreateTiersAPI.onTiersReady(id("empty"), entries -> calls.add(entries.size()));
        CreateTiersAPI.registerFamily(id("machine"), entry -> true, entry -> fail());
        CreateTiersAPI.registerComponent(id("relay"));
        finish();
        assertEquals(List.of(0), calls);
        assertEquals(0, TierUpgradeRegistry.size());
    }

    @Test
    void rejectsDuplicatesReservedIdsAndReentrantDeclarations() {
        CreateTiersAPI.registerComponent(id("relay"));
        assertThrows(IllegalArgumentException.class, () -> CreateTiersAPI.registerComponent(id("relay")));
        assertThrows(IllegalArgumentException.class, () ->
                CreateTiersAPI.registerComponent(ResourceLocation.tryParse("create:shaft")));
        CreateTiersAPI.onTiersReady(id("nested"), entries -> assertThrows(IllegalStateException.class,
                () -> CreateTiersAPI.registerComponent(id("other"))));
        finish();
    }

    @Test
    void invalidFallbackDoesNotCommitAnyAutomaticUpgrade() {
        TierRegistry.register(id("controls"), Tier.builder().name("controls").maxRPM(256).maxSU(1024)
                .components(Set.of(TierComponentFamily.CONTROLS)).build());
        CreateTiersAPI.registerComponent(id("a"));
        CreateTiersAPI.registerComponent(id("b"), entry -> true, true);
        assertThrows(IllegalArgumentException.class, CreateTiersAPITest::finish);
        assertEquals(0, TierUpgradeRegistry.size());
    }

    @Test
    void familyCollisionFailsBeforeAnyFactoryRuns() {
        TierRegistry.register(id("steel"), new Tier("steel", 256, 1024));
        TierRegistry.register(id("red_steel"), new Tier("red_steel", 512, 4096));
        CreateTiersAPI.registerFamily(id("relay"), entry -> true, entry -> fail());
        CreateTiersAPI.registerFamily(id("relay_red"), entry -> true, entry -> fail());
        var failure = assertThrows(IllegalArgumentException.class, CreateTiersAPITest::finish);
        assertTrue(failure.getMessage().contains("fixture:relay_red_steel"));
    }
}
