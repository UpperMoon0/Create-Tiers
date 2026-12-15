package com.createtiers.integration.kubejs;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.createtiers.api.Tier;
import com.createtiers.api.TierComponentFamily;
import java.util.Set;
import com.createtiers.api.TierRegistry;
import com.createtiers.api.TierUpgradeRegistry;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class CreateTiersBindingTest {

    @BeforeEach
    void setUp() {
        TierUpgradeRegistry.clear();
        TierRegistry.clear();
    }

    @AfterEach
    void tearDown() {
        TierUpgradeRegistry.clear();
        TierRegistry.clear();
    }

    @Test
    void partOverridesMergeByPropertyWithoutChangingOtherMachines() {
        var gear = Map.of("texture", "example:block/steel", "color", 0x445566,
                "materials", Map.of("rim", Map.of("color", 0xff0000)));
        CreateTiersBinding.registerTiers(List.of(Map.of("name", "steel", "maxRPM", 64, "maxSU", 2048,
                "level", 7, "visuals", Map.of("parts", Map.of("cogwheel", gear),
                "components", Map.of("create:mechanical_mixer", Map.of(
                        "cogwheel", Map.of("materials", Map.of("rim", Map.of("tint", false))),
                        "blade", Map.of("model", "pack:block/whisk", "materials", Map.of(
                                "Mixer wire 1", Map.of("color", 0xabcdef))),
                        "example:block/agitator", Map.of("texture", "pack:block/steel")))))));
        var visuals = CreateTiersBinding.getTierByLevel(7).getVisuals();
        var mixer = ResourceLocation.tryParse("create:mechanical_mixer");
        var other = ResourceLocation.tryParse("create:millstone");
        var local = visuals.part(mixer, "cogwheel");
        assertEquals("example:block/steel", local.texture().toString());
        assertEquals(0x445566, local.effectiveColor(0));
        assertEquals(null, local.materials().get("rim").effectiveColor(0));
        assertEquals(0xff0000, visuals.part(other, "cogwheel").materials().get("rim").effectiveColor(0));
        assertEquals(null, visuals.part(other, "blade"));
        assertEquals("pack:block/whisk", visuals.part(mixer, "blade").model().toString());
        assertThrows(UnsupportedOperationException.class, () -> visuals.components().get(mixer).clear());
    }

    @Test
    void rhinoIndexPropertiesAreAcceptedOnlyAsMaterialNames() {
        var slot = Map.of(2, Map.of("color", 0x44ccff));
        var coil = "create:block/hose_pulley/hose_coil";
        var hose = "create:hose_pulley";
        CreateTiersBinding.registerTiers(List.of(Map.of("name", "teal", "maxRPM", 64, "maxSU", 2048,
                "visuals", Map.of("components", Map.of(hose, Map.of(coil, Map.of("materials", slot)))))));
        var style = CreateTiersBinding.getTier("teal").getVisuals().part(ResourceLocation.tryParse(hose), coil);
        assertEquals(0x44ccff, style.materials().get("2").color());
        assertThrows(IllegalArgumentException.class, () -> CreateTiersBinding.registerTiers(List.of(
                Map.of("name", "bad", "maxRPM", 64, "maxSU", 2048, "visuals", Map.of("parts", slot)))));
    }

    @Test
    void invalidStylesRejectTheWholeBatch() {
        for (var invalid : List.of(Map.of("colour", 1), Map.of("color", -1), Map.of("color", 0x1000000),
                Map.of("color", 1.5), Map.of("tint", "false"), Map.of("model", "pack:block/../bad"),
                Map.of("texture", "pack:textures/x.png"), Map.of("materials", Map.of("rim", Map.of("unknown", 0))))) {
            assertThrows(IllegalArgumentException.class, () -> CreateTiersBinding.registerTiers(List.of(
                    Map.of("name", "old", "level", 1, "maxRPM", 64, "maxSU", 512),
                    Map.of("name", "bad", "maxRPM", 128, "maxSU", 1024,
                            "visuals", Map.of("parts", Map.of("shaft", invalid))))));
            assertEquals(0, TierRegistry.size());
            assertEquals(null, CreateTiersBinding.getTierByLevel(1));
        }
    }

    @Test
    void mixedLegacyAndCurrentEntriesPreserveIdsAndLimits() {
        CreateTiersBinding.registerTiers(List.of(
                Map.of("name", "basic", "level", 1.0, "maxRPM", 64, "maxSU", 2048),
                Map.of("name", "advanced", "maxRPM", 128, "maxSU", 4096)));
        assertEquals(2, TierRegistry.size());
        Tier basic = TierRegistry.get(ResourceLocation.tryParse("createtiers:basic"));
        assertEquals(64, basic.getMaxRPM());
        assertEquals(2048, basic.getMaxSU());
        Tier advanced = TierRegistry.get(ResourceLocation.tryParse("createtiers:advanced"));
        assertEquals(128, advanced.getMaxRPM());
        assertEquals(4096, advanced.getMaxSU());
        assertTrue(advanced.dominatesOrEquals(basic));
    }

    @Test
    void legacyFieldDoesNotWeakenValidationOrCommitPartialBatches() {
        CreateTiersBinding.registerTier("existing", 32, 1024);
        for (Object level : new Object[]{"1", true, null, 1.5, Double.NaN, Double.POSITIVE_INFINITY, 2147483648L}) {
            Map<String, Object> invalid = new HashMap<>(Map.of("name", "bad", "maxRPM", 128, "maxSU", 4096));
            invalid.put("level", level);
            var failure = assertThrows(IllegalArgumentException.class, () -> CreateTiersBinding.registerTiers(List.of(
                    Map.of("name", "basic", "maxRPM", 64, "maxSU", 2048), invalid)));
            assertTrue(failure.getMessage().contains("level"));
            assertEquals(1, TierRegistry.size());
        }
        for (var invalid : List.<Map<String, Object>>of(
                Map.of("name", "bad", "level", 2, "maxRPM", 128, "maxSU", 4096, "levle", 2),
                Map.of("name", "bad", "level", 2, "maxRPM", 0, "maxSU", 4096),
                Map.of("name", "bad", "maxRPM", 128, "maxSU", -1))) {
            assertThrows(IllegalArgumentException.class, () -> CreateTiersBinding.registerTiers(List.of(
                    Map.of("name", "basic", "level", 1, "maxRPM", 64, "maxSU", 2048), invalid)));
            assertEquals(1, TierRegistry.size());
            assertEquals(32, CreateTiersBinding.getTier("existing").getMaxRPM());
        }
    }

    @Test
    void malformedLaterBatchEntryDoesNotPartiallyRegisterEarlierEntries() {
        List<Map<String, Object>> tiers = List.of(
                Map.of("name", "basic", "maxRPM", 256, "maxSU", 1024),
                Map.of("name", "advanced", "maxRPM", 512, "maxSU", "bad"));

        assertThrows(IllegalArgumentException.class, () -> CreateTiersBinding.registerTiers(tiers));
        assertEquals(0, TierRegistry.size());
    }

    @Test
    void unknownTierKeysRejectWholeBatchWithEntryAndField() {
        var failure = assertThrows(IllegalArgumentException.class, () -> CreateTiersBinding.registerTiers(List.of(
                Map.of("name", "basic", "maxRPM", 256, "maxSU", 1024),
                Map.of("name", "advanced", "maxRPM", 512, "maxSU", 4096, "shaftColour", 0x123456))));
        assertTrue(failure.getMessage().contains("entry #1"));
        assertTrue(failure.getMessage().contains("shaftColour"));
        assertEquals(0, TierRegistry.size());
    }

    @Test
    void unknownUpgradeKeysRejectWholeBatchRatherThanEnableFallbackRecipe() {
        CreateTiersBinding.registerTier("basic", 256, 1024);
        var failure = assertThrows(IllegalArgumentException.class, () -> CreateTiersBinding.registerTierUpgrades(List.of(
                Map.of("item", "create:shaft", "tier", "basic"),
                Map.of("item", "create:large_water_wheel", "tier", "basic", "defaultRecipie", false))));
        assertTrue(failure.getMessage().contains("entry #1"));
        assertTrue(failure.getMessage().contains("defaultRecipie"));
        assertEquals(0, TierUpgradeRegistry.size());
    }

    @Test
    void duplicateNamesInsideBatchAreRejectedAtomically() {
        List<Map<String, Object>> tiers = List.of(
                Map.of("name", "basic", "maxRPM", 256, "maxSU", 1024),
                Map.of("name", "basic", "maxRPM", 512, "maxSU", 2048));

        assertThrows(IllegalArgumentException.class, () -> CreateTiersBinding.registerTiers(tiers));
        assertEquals(0, TierRegistry.size());
    }

    @Test
    void optInSpecializationAllowsIndependentCapabilities() {
        CreateTiersBinding.registerTiers(List.of(
                Map.of("name", "torque", "maxRPM", 256, "maxSU", 8192, "specialized", true),
                Map.of("name", "speed", "maxRPM", 1024, "maxSU", 1024, "specialized", true)));
        assertTrue(CreateTiersBinding.getTier("torque").isSpecialized());
        assertFalse(CreateTiersBinding.getTier("torque").dominatesOrEquals(CreateTiersBinding.getTier("speed")));
        var failure = assertThrows(IllegalArgumentException.class, () -> CreateTiersBinding.registerTiers(List.of(
                Map.of("name", "invalid", "maxRPM", 256, "maxSU", 1024, "specialized", "yes"))));
        assertTrue(failure.getMessage().contains("specialized"));
        assertEquals(2, TierRegistry.size());
    }

    @Test
    void componentFamiliesAreExplicitImmutableAndDefaultToAll() {
        CreateTiersBinding.registerTiers(List.of(
                Map.of("name", "legacy", "maxRPM", 128, "maxSU", 512),
                Map.of("name", "only_shaft", "maxRPM", 256, "maxSU", 1024, "components", List.of("shafts")),
                Map.of("name", "attached_only", "maxRPM", 512, "maxSU", 2048, "components", List.of())));
        assertEquals(Set.of(TierComponentFamily.values()), CreateTiersBinding.getTier("legacy").getComponents());
        assertEquals(Set.of(TierComponentFamily.SHAFTS), CreateTiersBinding.getTier("only_shaft").getComponents());
        assertTrue(CreateTiersBinding.getTier("attached_only").getComponents().isEmpty());
        assertThrows(UnsupportedOperationException.class, () -> CreateTiersBinding.getTier("only_shaft")
                .getComponents().add(TierComponentFamily.CONTROLS));
        for (Object bad : List.of(List.of("shaft"), List.of("shafts", "shafts"), List.of(1), "shafts")) {
            var failure = assertThrows(IllegalArgumentException.class, () -> CreateTiersBinding.registerTiers(List.of(
                    Map.of("name", "invalid", "maxRPM", 512, "maxSU", 2048, "components", bad))));
            assertTrue(failure.getMessage().contains("components"));
            assertEquals(3, TierRegistry.size());
        }
    }

    @Test
    void visualConfigurationIsImmutableValidatedAndAtomic() {
        CreateTiersBinding.registerTiers(List.of(Map.of("name", "steel", "maxRPM", 256, "maxSU", 1024,
                "shaftColor", 0x112233, "visuals", Map.of("textures", Map.of("shaft_side", "pack:block/steel"),
                    "models", Map.of("block/shaft_half", "pack:block/steel_half"),
                    "tintShaft", false))));
        var tier = CreateTiersBinding.getTier("steel");
        assertEquals("pack:block/steel", tier.getVisuals().textures().get("shaft_side").toString());
        assertEquals("pack:block/steel_half", tier.getVisuals().models().get("block/shaft_half").toString());
        assertEquals(0xffffff, tier.getRenderedShaftColor());
        assertEquals(0x112233, tier.getShaftColor());
        assertThrows(UnsupportedOperationException.class, () -> tier.getVisuals().textures().clear());
        for (Object invalid : List.of(Map.of("textures", Map.of("wrong", "pack:block/steel")),
                Map.of("tintShaft", "false"), Map.of("models", Map.of("0", "pack:block/model")),
                Map.of("textures", Map.of("shaft_side", "not_namespaced")))) {
            var error = assertThrows(IllegalArgumentException.class, () -> CreateTiersBinding.registerTiers(List.of(
                    Map.of("name", "valid", "maxRPM", 512, "maxSU", 2048),
                    Map.of("name", "invalid", "maxRPM", 512, "maxSU", 2048, "visuals", invalid))));
            assertTrue(error.getMessage().contains("visuals"));
            assertEquals(1, TierRegistry.size());
        }
    }

    @Test
    void crossedCapabilitiesInsideBatchAreRejectedAtomically() {
        List<Map<String, Object>> tiers = List.of(
                Map.of("name", "torque", "maxRPM", 256, "maxSU", 8192),
                Map.of("name", "speed", "maxRPM", 512, "maxSU", 4096));

        assertThrows(IllegalArgumentException.class, () -> CreateTiersBinding.registerTiers(tiers));
        assertEquals(0, TierRegistry.size());
    }

    @Test
    void fractionalNumericFieldsAreRejectedInsteadOfTruncated() {
        List<Map<String, Object>> tiers = List.of(
                Map.of("name", "basic", "maxRPM", 256.5d, "maxSU", 1024));

        assertThrows(IllegalArgumentException.class, () -> CreateTiersBinding.registerTiers(tiers));
        assertEquals(0, TierRegistry.size());
    }

    @Test
    void overflowingNumericFieldsAreRejectedInsteadOfWrapped() {
        List<Map<String, Object>> tiers = List.of(
                Map.of("name", "basic", "maxRPM", 2147483648L, "maxSU", 1024));

        assertThrows(IllegalArgumentException.class, () -> CreateTiersBinding.registerTiers(tiers));
        assertEquals(0, TierRegistry.size());
    }

    @Test
    void nullAndWrongTypedBatchFieldsFailWithoutMutation() {
        assertThrows(IllegalArgumentException.class, () -> CreateTiersBinding.registerTiers(null));

        Map<String, Object> wrongType = new HashMap<>();
        wrongType.put("name", "basic");
        wrongType.put("maxRPM", "256");
        wrongType.put("maxSU", 1024);
        assertThrows(IllegalArgumentException.class, () -> CreateTiersBinding.registerTiers(List.of(wrongType)));
        assertEquals(0, TierRegistry.size());
    }

    @Test
    void batchDefaultsColorsAndDisplayNameWithoutChangingExplicitValues() {
        CreateTiersBinding.registerTiers(List.of(
                Map.of("name", "basic", "maxRPM", 256, "maxSU", 1024, "shaftColor", 0x123456),
                Map.of("name", "advanced", "maxRPM", 512, "maxSU", 4096,
                        "shaftColor", 0xABCDEF, "cogwheelColor", 0x654321, "displayName", "Advanced Tier")));

        Tier basic = CreateTiersBinding.getTier("basic");
        Tier advanced = CreateTiersBinding.getTier("advanced");
        assertEquals(0x123456, basic.getShaftColor());
        assertEquals(0x123456, basic.getCogwheelColor());
        assertEquals("basic", basic.getDisplayName());
        assertEquals(0xABCDEF, advanced.getShaftColor());
        assertEquals(0x654321, advanced.getCogwheelColor());
        assertEquals("Advanced Tier", advanced.getDisplayName());
        assertEquals(2, TierRegistry.size());
    }

    @Test
    void directRegistrationOverloadsApplyDocumentedDefaults() {
        CreateTiersBinding.registerTier("basic", 256, 1024);
        CreateTiersBinding.registerTierStyled("advanced", 512, 4096, 0x334455, "advanced");

        Tier basic = CreateTiersBinding.getTier("basic");
        Tier advanced = CreateTiersBinding.getTier("advanced");
        assertEquals(0xFFFFFF, basic.getShaftColor());
        assertEquals(0xFFFFFF, basic.getCogwheelColor());
        assertEquals(0x334455, advanced.getShaftColor());
        assertEquals(0x334455, advanced.getCogwheelColor());
    }

    @Test
    void legacyPositionalCallsPreserveLimitsColorsAndLookup() {
        CreateTiersBinding.registerTier("basic", 3, 64, 2048);
        CreateTiersBinding.registerCustomTier("pack", "steel", 5, 128, 4096, 0x123456);
        CreateTiersBinding.registerTier("advanced", 9, 256, 8192, 0xabcdef, 0x123456, "Advanced");
        assertEquals(64, CreateTiersBinding.getTierByLevel(3).getMaxRPM());
        assertEquals(4096, CreateTiersBinding.getTierByLevel(5).getMaxSU());
        assertEquals(0x123456, CreateTiersBinding.getTierByLevel(9).getCogwheelColor());
        assertEquals("Advanced", CreateTiersBinding.getTierByLevel(9).getDisplayName());
    }

    @Test
    void tierUpgradeRegistrationIsIndependentFromRecipeChoice() {
        CreateTiersBinding.registerTier("advanced", 512, 4096);
        CreateTiersBinding.registerTierUpgrade("create:large_water_wheel", "advanced", false);

        ResourceLocation item = ResourceLocation.tryParse("create:large_water_wheel");
        ResourceLocation tier = ResourceLocation.tryParse("createtiers:advanced");
        assertTrue(TierUpgradeRegistry.isRegistered(item, tier));
        assertFalse(TierUpgradeRegistry.get(item, tier).defaultRecipe());
    }

    @Test
    void tierUpgradeBatchDefaultsRecipeAndIsAtomic() {
        CreateTiersBinding.registerTier("basic", 256, 1024);
        CreateTiersBinding.registerTier("advanced", 512, 4096);

        assertThrows(IllegalArgumentException.class, () -> CreateTiersBinding.registerTierUpgrades(List.of(
                Map.of("item", "create:shaft", "tier", "basic"),
                Map.of("item", "create:shaft", "tier", "missing", "defaultRecipe", false))));
        assertEquals(0, TierUpgradeRegistry.size());

        CreateTiersBinding.registerTierUpgrades(List.of(
                Map.of("item", "create:shaft", "tier", "basic"),
                Map.of("item", "create:large_water_wheel", "tier", "advanced", "defaultRecipe", false)));

        assertTrue(TierUpgradeRegistry.get(
                ResourceLocation.tryParse("create:shaft"),
                ResourceLocation.tryParse("createtiers:basic")).defaultRecipe());
        assertFalse(TierUpgradeRegistry.get(
                ResourceLocation.tryParse("create:large_water_wheel"),
                ResourceLocation.tryParse("createtiers:advanced")).defaultRecipe());
    }
}
