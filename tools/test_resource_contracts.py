import json
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
PLUGIN_SOURCE = ROOT / "common/src/main/java/com/createtiers/integration/jade/CreateTiersJadePlugin.java"
COMMON_LANG = ROOT / "common/src/main/resources/assets/createtiers/lang/en_us.json"
NEO_LOCAL_LANG = ROOT / "neoforge-1.21.1/src/main/resources/assets/createtiers/lang/en_us.json"
NEO_BUILD = ROOT / "neoforge-1.21.1/build.gradle"
JADE_CONFIG_KEY = "config.jade.plugin_createtiers.tier_info"
FORGE_MODEL_GENERATOR = ROOT / "forge-1.20.1/src/main/java/com/createtiers/client/TieredModelGenerator.java"
NEO_MODEL_GENERATOR = ROOT / "neoforge-1.21.1/src/main/java/com/createtiers/client/TieredModelGenerator.java"
ENCASING_DISCOVERY = ROOT / "common/src/main/java/com/createtiers/registry/CreateEncasingVariants.java"
FORGE_SERVER_PACK = ROOT / "common/src/main/java/com/createtiers/data/DynamicServerPack.java"
NEO_SERVER_PACK = ROOT / "neoforge-1.21.1/src/main/java/com/createtiers/data/DynamicServerPack.java"
CREATIVE_TAB = ROOT / "common/src/main/java/com/createtiers/registry/CommonCreativeTab.java"
TIER_ACCENT_MIXIN = ROOT / "common/src/main/java/com/createtiers/mixin/SafeBlockEntityRendererTierAccentMixin.java"
FORGE_CLIENT_COLORS = ROOT / "forge-1.20.1/src/main/java/com/createtiers/client/ClientEventHandler.java"
NEO_CLIENT_COLORS = ROOT / "neoforge-1.21.1/src/main/java/com/createtiers/client/ClientEventHandler.java"
FORGE_BUILD = ROOT / "forge-1.20.1/build.gradle"
NEO_BUILD_SCRIPT = ROOT / "neoforge-1.21.1/build.gradle"
SPEED_INPUT_SCREEN = ROOT / "common/src/main/java/com/createtiers/client/TieredSpeedControllerInputScreen.java"
FORGE_VALUE_CLIENT_MIXIN = ROOT / "forge-1.20.1/src/main/java/com/createtiers/mixin/ValueSettingsClientTierInputMixin.java"
NEO_VALUE_CLIENT_MIXIN = ROOT / "neoforge-1.21.1/src/main/java/com/createtiers/mixin/ValueSettingsClientTierInputMixin.java"
COG_PLACEMENT_MIXIN = ROOT / "common/src/main/java/com/createtiers/mixin/CogWheelBlockSpeedControllerMixin.java"
TIER_UPGRADE_TINT_POLICY = ROOT / "common/src/main/java/com/createtiers/client/TierUpgradeItemTintPolicy.java"
FORGE_TIER_UPGRADE_MODEL = ROOT / "forge-1.20.1/src/main/java/com/createtiers/client/TierUpgradeTintedItemModel.java"
NEO_TIER_UPGRADE_MODEL = ROOT / "neoforge-1.21.1/src/main/java/com/createtiers/client/TierUpgradeTintedItemModel.java"


class ResourceContractTests(unittest.TestCase):
    def test_jade_provider_has_config_translation(self):
        plugin_source = PLUGIN_SOURCE.read_text(encoding="utf-8")
        self.assertIn('CreateTiers.asResource("tier_info")', plugin_source)

        data = json.loads(COMMON_LANG.read_text(encoding="utf-8"))
        self.assertEqual("Create Tiers", data["config.jade.plugin_createtiers"])
        self.assertEqual("Tier Information", data[JADE_CONFIG_KEY])
        self.assertNotIn("CreateTiersCalibrated", plugin_source)
        self.assertNotIn("createtiers.jade.source", data)

    def test_legacy_upgrade_vocabulary_is_removed_from_current_sources(self):
        roots = (
            ROOT / "common/src",
            ROOT / "forge-1.20.1/src",
            ROOT / "neoforge-1.21.1/src",
            ROOT / "tools",
        )
        offenders = []
        for base in roots:
            for path in base.rglob("*"):
                if not path.is_file() or path.suffix not in {".java", ".json", ".py", ".md"}:
                    continue
                if path.resolve() == Path(__file__).resolve():
                    continue
                text = path.read_text(encoding="utf-8")
                if ("calib" + "rat") in text.lower():
                    offenders.append(str(path.relative_to(ROOT)))
        self.assertEqual([], offenders, "Legacy upgrade vocabulary leaked into current sources")

    def test_shared_language_resource_is_packaged_by_neoforge(self):
        self.assertFalse(
            NEO_LOCAL_LANG.exists(),
            "NeoForge must not shadow the shared language file with a duplicate copy",
        )
        build_script = NEO_BUILD.read_text(encoding="utf-8")
        self.assertNotIn(
            "exclude 'assets/createtiers/lang/**'",
            build_script,
            "NeoForge must package the shared language resources",
        )

    def test_shared_language_contains_creative_tab_title(self):
        data = json.loads(COMMON_LANG.read_text(encoding="utf-8"))
        self.assertEqual("Create Tiers", data["itemGroup.createtiers"])

    def test_native_relay_assets_inherit_create_models_on_both_targets(self):
        for path in (FORGE_MODEL_GENERATOR, NEO_MODEL_GENERATOR):
            source = path.read_text(encoding="utf-8")
            self.assertIn("generateNativeRelayAssets", source)
            self.assertIn("TieredNativeKineticBlock", source)
            self.assertIn('"blockstates/" + baseId.getPath() + ".json"', source)
            self.assertIn('"models/item/" + baseId.getPath() + ".json"', source)
            self.assertIn("createTieredNativeItemModel", source)
            self.assertIn('Map.of("Axis", 0)', source)
            self.assertIn('":block/grayscale/axis"', source)

    def test_native_tier_controls_do_not_get_generic_attached_tier_accent(self):
        source = TIER_ACCENT_MIXIN.read_text(encoding="utf-8")
        self.assertIn("AttachedTierVisuals.getAttachedTier(kinetic) == null", source)

    def test_native_relay_items_register_shaft_tint_handlers_on_both_targets(self):
        for path in (FORGE_CLIENT_COLORS, NEO_CLIENT_COLORS):
            source = path.read_text(encoding="utf-8")
            self.assertIn("TieredNativeKineticBlock nativeBlock", source)
            for collection in (
                "CLUTCH_ITEMS",
                "GEARSHIFT_ITEMS",
                "CHAIN_DRIVE_ITEMS",
                "CHAIN_GEARSHIFT_ITEMS",
                "SPEED_CONTROLLER_ITEMS",
            ):
                self.assertIn(collection, source)

    def test_tiered_speed_controller_uses_compact_numeric_editor(self):
        screen = SPEED_INPUT_SCREEN.read_text(encoding="utf-8")
        self.assertIn("class TieredSpeedControllerInputScreen", screen)
        self.assertIn("EditBox", screen)
        self.assertIn("signedValue < 0 ? 0 : 1", FORGE_VALUE_CLIENT_MIXIN.read_text(encoding="utf-8"))
        self.assertIn("signedValue < 0 ? 0 : 1", NEO_VALUE_CLIENT_MIXIN.read_text(encoding="utf-8"))

    def test_tiered_rpm_editor_uses_exact_behavior_and_captured_target(self):
        for path in (FORGE_VALUE_CLIENT_MIXIN, NEO_VALUE_CLIENT_MIXIN):
            source = path.read_text(encoding="utf-8")
            self.assertIn("AdjustableKineticTierPolicy.signedRpmBehaviour", source)
            self.assertIn("BlockEntityBehaviour.get(kinetic, type) != behaviour", source)
            self.assertIn("level.getBlockEntity(pos) != kinetic", source)
            self.assertIn("pos, row, value", source)
            self.assertNotIn("interactHeldPos, row, value", source)

    def test_tiered_speed_controller_preserves_large_cog_auto_alignment(self):
        source = COG_PLACEMENT_MIXIN.read_text(encoding="utf-8")
        self.assertIn("getAxisForPlacement", source)
        self.assertIn("TieredSpeedControllerBlock", source)
        self.assertIn("SpeedControllerBlock.HORIZONTAL_AXIS", source)

    def test_registered_upgrade_items_have_general_and_selective_tint_paths(self):
        policy = TIER_UPGRADE_TINT_POLICY.read_text(encoding="utf-8")
        self.assertIn("return Mode.FULL", policy)
        self.assertIn("block instanceof ICogWheel", policy)
        self.assertIn("block instanceof ChainDriveBlock", policy)
        self.assertIn('"block/axis"', policy)
        self.assertIn('"block/cogwheel"', policy)

        for path in (FORGE_TIER_UPGRADE_MODEL, NEO_TIER_UPGRADE_MODEL):
            source = path.read_text(encoding="utf-8")
            self.assertIn("TierUpgradeItemTintPolicy.tintIndex", source)
            self.assertIn("quad.isTinted()", source)
            self.assertIn("new BakedQuad(", source)
            self.assertIn("getRenderPasses", source)

        # Attached upgrades reserve their own quad channels instead of replacing
        # an addon's item-wide provider. Existing channels retain event-order semantics.
        for path in (FORGE_CLIENT_COLORS, NEO_CLIENT_COLORS):
            source = path.read_text(encoding="utf-8")
            self.assertNotIn("upgradeItems.toArray", source)
        hook = (ROOT / "common/src/main/java/com/createtiers/mixin/ItemColorsTierMixin.java").read_text(encoding="utf-8")
        self.assertIn("TierUpgradeItemTintPolicy.isTierTint(tintIndex)", hook)
        self.assertIn("TierUpgradeItemData.getTier(stack)", hook)
        for target in ("forge-1.20.1", "neoforge-1.21.1"):
            config = json.loads((ROOT / target / "src/main/resources/createtiers.mixins.json").read_text(encoding="utf-8"))
            self.assertIn("ItemColorsTierMixin", config["client"])

    def test_gametest_kubejs_fixture_isolated_from_normal_dev_run(self):
        for path in (FORGE_BUILD, NEO_BUILD_SCRIPT):
            source = path.read_text(encoding="utf-8")
            self.assertIn("run-gametest", source)
            self.assertIn("run-gametest/kubejs/startup_scripts", source)
            self.assertNotIn("into layout.projectDirectory.dir('run/kubejs/startup_scripts')", source)

    def test_creative_tab_exposes_registered_upgrades_without_encased_variant_clutter(self):
        source = CREATIVE_TAB.read_text(encoding="utf-8")
        self.assertIn("tierUpgradeEntries().forEach(output::accept)", source)
        self.assertIn("TierUpgradeRegistry.getAll()", source)
        self.assertIn("TierUpgradeItemData.upgradedCopy", source)

        self.assertNotIn("ModBlocks.ENCASED_SHAFT_ITEMS", source)
        self.assertNotIn("ModBlocks.ENCASED_COGWHEEL_ITEMS", source)
        self.assertNotIn("ModBlocks.ENCASED_LARGE_COGWHEEL_ITEMS", source)

    def test_standard_create_encasings_are_discovered_not_hardcoded_in_registration(self):
        discovery = ENCASING_DISCOVERY.read_text(encoding="utf-8")
        self.assertIn("EncasingRegistry.getVariants(base)", discovery)
        self.assertIn("for (Block block : BuiltInRegistries.BLOCK)", discovery)
        self.assertIn('"create".equals(id.getNamespace())', discovery)
        for path in (FORGE_MODEL_GENERATOR, NEO_MODEL_GENERATOR, FORGE_SERVER_PACK, NEO_SERVER_PACK):
            source = path.read_text(encoding="utf-8")
            self.assertIn("CreateEncasingVariants.shaftVariants()", source)
            self.assertIn("CreateEncasingVariants.cogwheelVariants()", source)
            self.assertIn("CreateEncasingVariants.largeCogwheelVariants()", source)


    def test_incomplete_create_registry_cannot_mask_original_mod_construction_failure(self):
        readiness = (ROOT / "common/src/main/java/com/createtiers/registry/CreateRegistryReadiness.java").read_text(encoding="utf-8")
        self.assertIn("BuiltInRegistries.BLOCK.containsKey", readiness)
        self.assertIn("shaft", readiness)
        self.assertNotIn("AllBlocks.SHAFT.get()", readiness)

        for generator in (FORGE_MODEL_GENERATOR, NEO_MODEL_GENERATOR):
            source = generator.read_text(encoding="utf-8")
            guard = source.index("CreateRegistryReadiness::canGenerateModels")
            first_generation = source.index("Generating tiered models with grayscale textures")
            self.assertLess(guard, first_generation)
            self.assertIn("DynamicResourcePack.generateIfReady(onlyIfMissing", source)
            self.assertIn("generateModels(false,", source)
            self.assertIn("generateModels(true,", source)

        for pack in (
            ROOT / "common/src/main/java/com/createtiers/client/DynamicResourcePack.java",
            ROOT / "neoforge-1.21.1/src/main/java/com/createtiers/client/DynamicResourcePack.java",
        ):
            source = pack.read_text(encoding="utf-8")
            self.assertIn("TieredModelGenerator.ensureModelsGenerated(", source)
            self.assertLess(source.index("!ready.getAsBoolean()"), source.index("generate.run()"))

        neo_mixin = (ROOT / "neoforge-1.21.1/src/main/java/com/createtiers/mixin/ModelManagerMixin.java").read_text(encoding="utf-8")
        self.assertNotIn("DynamicResourcePack.clear()", neo_mixin)
        neo_events = (ROOT / "neoforge-1.21.1/src/main/java/com/createtiers/client/ClientEventHandler.java").read_text(encoding="utf-8")
        self.assertNotIn("DynamicResourcePack.clear()", neo_events)
        self.assertNotIn("dynamic models generated successfully", neo_events)


if __name__ == "__main__":
    unittest.main()
