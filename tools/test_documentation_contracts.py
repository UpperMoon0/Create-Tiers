import pathlib
import re
import unittest


ROOT = pathlib.Path(__file__).resolve().parents[1]
README = (ROOT / "README.md").read_text(encoding="utf-8")
TESTING = (ROOT / "TESTING.md").read_text(encoding="utf-8")
DOCS = ROOT / "docs"
START = (DOCS / "getting-started.md").read_text(encoding="utf-8")
UPGRADES = (DOCS / "upgrades.md").read_text(encoding="utf-8")
TIERS = (DOCS / "tiers.md").read_text(encoding="utf-8")
RECOVERY = (DOCS / "recovery.md").read_text(encoding="utf-8")
EVIDENCE = (DOCS / "testing/evidence.md").read_text(encoding="utf-8")
WORLDS = (DOCS / "testing/worlds.md").read_text(encoding="utf-8")
NEOFORGE = (DOCS / "testing/neoforge.md").read_text(encoding="utf-8")
RECOVERY_COMMANDS = (ROOT / "common/src/main/java/com/createtiers/foundation/utility/TierSchematicRecoveryCommands.java").read_text(encoding="utf-8")
CURSEFORGE = (ROOT / "CURSEFORGE.md").read_text(encoding="utf-8")
STARTUP_EXAMPLE = (ROOT / "examples/kubejs/startup_scripts/example.js").read_text(encoding="utf-8")
SERVER_EXAMPLE = (ROOT / "examples/kubejs/server_scripts/example_recipes.js").read_text(encoding="utf-8")
BINDING = (ROOT / "common/src/main/java/com/createtiers/integration/kubejs/CreateTiersBinding.java").read_text(encoding="utf-8")


class GuideNavigationTests(unittest.TestCase):
    def test_guide_navigation_and_examples(self):
        guides = set(DOCS.rglob("*.md"))
        linked = set()
        for page in [ROOT / "README.md", ROOT / "TESTING.md", *guides]:
            for link in re.findall(r"\]\(([^)]+)\)", page.read_text(encoding="utf-8")):
                if link.startswith(("https://", "http://", "#")):
                    continue
                target = (page.parent / link.split("#")[0]).resolve()
                self.assertTrue(target.exists(), f"{page.name} links to missing {link}")
                if page.name in ("README.md", "TESTING.md"):
                    linked.add(target)
        self.assertEqual(guides - linked, set(), "Add every guide to a documentation index")

class PackAuthorDocumentationContracts(unittest.TestCase):
    def test_supported_versions_and_dependencies_are_prominent(self):
        self.assertIn("Create 6.0.8", README)
        self.assertIn("Create 6.0.10", README)
        self.assertIn("KubeJS is the supported script configuration route", README)
        self.assertIn("Jade is optional", README)

    def test_public_description_tracks_pack_author_contract(self):
        for target, loader_key in (("forge-1.20.1", "forge_version"), ("neoforge-1.21.1", "neo_version")):
            properties = dict(line.split("=", 1) for line in
                              (ROOT / target / "gradle.properties").read_text(encoding="utf-8").splitlines()
                              if line and not line.startswith("#") and "=" in line)
            for doc in (README, CURSEFORGE):
                self.assertIn("Create " + properties["create_version"].rsplit("-", 1)[0], doc)
                self.assertIn(properties[loader_key], doc)
        for phrase in ("kubejs/startup_scripts", "kubejs/server_scripts", "`/reload`",
                       "registerTierUpgrade('create:large_water_wheel', 'refined', false)",
                       "CreateTiers.tieredItem", "fresh output stack", "KineticBlockEntity",
                       "Speedometers, stressometers", "Steam Engine blocks are not direct upgrade targets",
                       "MIT License", "Schematicannon", "configured dependency targets"):
            self.assertIn(phrase, CURSEFORGE)

    def test_startup_registration_order_is_explicit_and_example_matches(self):
        self.assertIn("must run before", START)
        self.assertLess(
            STARTUP_EXAMPLE.index("CreateTiers.registerTiers("),
            STARTUP_EXAMPLE.index("CreateTiers.registerTierUpgrades("),
        )

    def test_deployment_and_restart_contract_is_documented(self):
        self.assertIn("kubejs/startup_scripts", START)
        self.assertIn("full game/server restart", START)
        self.assertIn("modpack client and dedicated server", START)
        self.assertIn("kubejs/server_scripts", START)

    def test_direct_targets_are_distinguished_from_compatibility_states(self):
        self.assertIn("Direct upgrade targets vs compatibility states", UPGRADES)
        self.assertIn("belt segments do not have a normal block item", UPGRADES)
        self.assertIn("Steam Engine itself is **not** a valid upgrade target", UPGRADES)
        self.assertIn("that block entity is a Create `KineticBlockEntity`", UPGRADES)

    def test_recipe_progression_and_data_semantics_are_explicit(self):
        self.assertIn("does **not** enforce a Basic -> Advanced -> Elite chain", UPGRADES)
        self.assertIn("defaultRecipe: false", UPGRADES)
        self.assertIn("built-in Create Tiers fallback recipe", UPGRADES)
        self.assertIn("starts from a **new `ItemStack`", UPGRADES)
        self.assertIn("does **not** automatically copy arbitrary NBT/components", UPGRADES)
        self.assertIn("fresh output stack", SERVER_EXAMPLE)

    def test_documented_api_tracks_actual_public_binding_methods(self):
        actual = re.findall(r"public static [^{;]+?\s+(\w+)\s*\(", BINDING, flags=re.DOTALL)
        expected_counts = {
            "registerTiers": 1,
            "registerTransformer": 1,
            "configureTransformers": 1,
            "registerTier": 6,
            "getTierByLevel": 1,
            "registerTierStyled": 2,
            "registerCustomTier": 3,
            "registerCustomTierStyled": 2,
            "registerTierUpgrade": 2,
            "registerTierUpgrades": 1,
            "tieredItem": 1,
            "getTier": 1,
            "getAllTiers": 1,
            "tierExists": 1,
        }
        self.assertEqual(set(expected_counts), set(actual))
        for method, count in expected_counts.items():
            with self.subTest(method=method):
                self.assertEqual(count, actual.count(method))
                self.assertIn(method + "(", TIERS)
    def test_kubejs_api_reference_covers_public_binding_surface(self):
        signatures = [
            "registerTier(name, level, maxRPM, maxSU)",
            "registerTier(name, level, maxRPM, maxSU, color)",
            "registerTier(name, level, maxRPM, maxSU, color, displayName)",
            "registerTier(name, level, maxRPM, maxSU, shaftColor, cogwheelColor)",
            "registerTier(name, level, maxRPM, maxSU, shaftColor, cogwheelColor, displayName)",
            "registerCustomTier(namespace, name, level, maxRPM, maxSU, color)",
            "registerCustomTier(namespace, name, level, maxRPM, maxSU, shaftColor, cogwheelColor)",
            "getTierByLevel(level)",
            "registerTier(name, maxRPM, maxSU)",
            "registerTierStyled(name, maxRPM, maxSU, color, displayName)",
            "registerTierStyled(name, maxRPM, maxSU, shaftColor, cogwheelColor, displayName)",
            "registerCustomTier(namespace, name, maxRPM, maxSU)",
            "registerCustomTierStyled(namespace, name, maxRPM, maxSU, color, displayName)",
            "registerCustomTierStyled(namespace, name, maxRPM, maxSU, shaftColor, cogwheelColor, displayName)",
            "registerTiers([{ name, maxRPM, maxSU, shaftColor?, cogwheelColor?, displayName?, specialized?, components?, visuals? }, ...])",
            "registerTierUpgrade(item, tier)",
            "registerTierUpgrade(item, tier, defaultRecipe)",
            "registerTierUpgrades([{ item, tier, defaultRecipe? }, ...])",
            "tieredItem(item, tier)",
            "getTier(name)",
            "getAllTiers()",
            "tierExists(name)",
        ]
        for signature in signatures:
            with self.subTest(signature=signature):
                self.assertIn(signature, TIERS)

        self.assertIn("positive whole 32-bit integers", TIERS)
        self.assertIn("0x000000", TIERS)
        self.assertIn("0xFFFFFF", TIERS)
        self.assertIn("valid lowercase Minecraft resource paths", TIERS)


class RecoveryAndAcceptanceDocumentationContracts(unittest.TestCase):
    def test_operator_examples_match_actual_command_arguments_and_scope(self):
        for command in (
                "list [page]", "escrow [page]", "inspect <transaction>",
                "inspect_escrow <entry>", "acknowledge <transaction> <fingerprint>",
                "acknowledge_escrow <entry> <fingerprint>"):
            with self.subTest(command=command):
                self.assertIn("/createtiers recovery " + command, RECOVERY)
                self.assertIn('Commands.literal("' + command.split()[0] + '")', RECOVERY_COMMANDS)
        for phrase in ("permission level 2", "requires level 4", "zero-based page",
                       "current dimension", "PENDING", "QUARANTINED", "entry=", "parent=",
                       "CTJ2", "incomplete legacy frame"):
            self.assertIn(phrase, RECOVERY)
        self.assertIn("source.hasPermission(2)", RECOVERY_COMMANDS)
        self.assertIn("source.hasPermission(4)", RECOVERY_COMMANDS)
        self.assertIn('Commands.argument("fingerprint"', RECOVERY_COMMANDS)

    def test_distributed_evidence_paths_and_local_reproduction_are_documented(self):
        for path in (
                "build/client-acceptance/<case>/observations/gpu-qualification.json",
                "build/forge-production-acceptance/<case>/observations/gpu-qualification.json",
                "observations/hardware-frame.json",
                "build/world-shards/<shard>/result.json",
                "build/world-shards/<shard>/<case>/.ct-acceptance",
                "build/world-shards/<shard>/<case>/evidence/<phase>.json",
                "build/handshake/<target>/result.json",
                "build/handshake/<target>/<case>/.ct-acceptance"):
            self.assertIn(path, EVIDENCE)
        self.assertIn("--family network", WORLDS)
        self.assertIn("git rev-parse HEAD", TESTING)
        for doc in [ROOT / "README.md", ROOT / "TESTING.md", *sorted((ROOT / "docs").rglob("*.md"))]:
            text = doc.read_text(encoding="utf-8")
            self.assertNotRegex(text, r"(?i)github\.com/UpperMoon0/(?:[^/]+-CICD|MC-Modding-Src)/")
            self.assertNotRegex(text, r"on-prem-\d+|/root/|/opt/")
        self.assertIn("X11/Xvfb capture is available only for local diagnostics", NEOFORGE)
        self.assertIn("third boot per", WORLDS)
        self.assertIn("staging-all", WORLDS)
        self.assertIn("escrow-publication-all", WORLDS)
        self.assertIn("escrow command", EVIDENCE)


if __name__ == "__main__":
    unittest.main()
