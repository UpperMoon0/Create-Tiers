import copy
import json
from pathlib import Path
import tempfile
import unittest
import warnings
import zipfile

import verify_forge_artifact as verifier


class ForgeArtifactTest(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.path = Path(self.temp.name) / "forge.jar"
        drop_mappings = {
            verifier.DROP_SELECTOR: f"L{verifier.DROP_OWNER};m_100_{verifier.DROP_DESCRIPTOR}"
        }
        self.mappings = {
            verifier.MIXIN: drop_mappings,
            verifier.BELT_MIXIN: {
                verifier.INVENTORY_SELECTOR: f"L{verifier.INVENTORY};m_150079_{verifier.INVENTORY_DESCRIPTOR}"
            },
            verifier.MODEL_MIXIN: {
                "reload": f"L{verifier.MODEL_MANAGER};m_300_{verifier.RELOAD_DESCRIPTOR}"
            },
        }
        self.override_methods = {}
        for i, (name, selector, target, declaration, method, desc) in enumerate(verifier.OVERRIDE_SELECTORS):
            member = self.override_methods.setdefault((declaration, method, desc), f"m_{400+i}_")
            self.mappings.setdefault(verifier.MIXIN_PREFIX + name, {})[selector] = f"L{target};{member}{desc}"
        self.refmap = {"mappings": copy.deepcopy(self.mappings),
                       "data": {"searge": copy.deepcopy(self.mappings)}}

    def entries(self):
        return {
            "META-INF/MANIFEST.MF": b"Manifest-Version: 1.0\r\nMixinConfigs: createtiers.\r\n mixins.json\r\n\r\n",
            verifier.CONFIG: json.dumps({
                "refmap": verifier.REFMAP,
                "package": "com.createtiers.mixin",
                "mixins": ["TierUpgradeBlockDropsMixin", "BeltSlicerMixin"] + sorted({
                    row[0] for row in verifier.OVERRIDE_SELECTORS if row[0] != "SafeBlockEntityRendererTierAccentMixin"}),
                "client": ["ModelManagerMixin", "SafeBlockEntityRendererTierAccentMixin"],
            }),
            verifier.REFMAP: json.dumps(self.refmap),
            verifier.MIXIN + ".class": b"class",
            verifier.MODEL_MIXIN + ".class": b"class",
            verifier.BELT_MIXIN + ".class": b"class",
            **{verifier.MIXIN_PREFIX + row[0] + ".class": b"class" for row in verifier.OVERRIDE_SELECTORS},
        }

    def make(self, entries=None, duplicate=None):
        entries = self.entries() if entries is None else entries
        with zipfile.ZipFile(self.path, "w") as jar:
            for name, data in entries.items():
                jar.writestr(name, data)
            if duplicate:
                with warnings.catch_warnings():
                    warnings.simplefilter("ignore", UserWarning)
                    jar.writestr(duplicate, entries[duplicate])

    def reject(self, message):
        with self.assertRaisesRegex(ValueError, message):
            verifier.verify(self.path)

    def test_valid_archive(self):
        self.make()
        self.assertRegex(verifier.verify(self.path), r"^[0-9a-f]{64}$")

    def write_mappings(self):
        mapping = Path(self.temp.name) / "output.tsrg"
        content = "tsrg2 named srg\n"
        for owner, methods in (
            (verifier.DROP_OWNER, [(f"getDrops {verifier.DROP_DESCRIPTOR}", "m_100_")]),
            (verifier.MODEL_MANAGER, [(f"reload {verifier.RELOAD_DESCRIPTOR}", "m_300_")]),
            (verifier.INVENTORY, [(f"placeItemBackInInventory {verifier.INVENTORY_DESCRIPTOR}", "m_150079_")]),
        ):
            content += f"{owner} {owner}\n"
            for selector, member in methods:
                content += f"\t{selector} {member}\n"
        for owner in sorted({key[0] for key in self.override_methods}):
            content += f"{owner} {owner}\n"
            for (declaration, method, desc), member in self.override_methods.items():
                if declaration == owner:
                    content += f"\t{method} {desc} {member}\n"
        mapping.write_text(content, encoding="utf-8")
        return mapping

    def test_missing_inherited_override_or_vanilla_call_rejected(self):
        original = copy.deepcopy(self.refmap)
        for name, selector, *_ in verifier.OVERRIDE_SELECTORS:
            with self.subTest(name=name, selector=selector):
                self.refmap = copy.deepcopy(original)
                del self.refmap["mappings"][verifier.MIXIN_PREFIX + name][selector]
                self.make()
                self.reject("unusable SRG mapping")

    def test_inherited_override_must_match_generated_declaration(self):
        name, selector, target, _, _, desc = verifier.OVERRIDE_SELECTORS[0]
        for namespace in (self.refmap["mappings"], self.refmap["data"]["searge"]):
            namespace[verifier.MIXIN_PREFIX + name][selector] = f"L{target};m_999999_{desc}"
        self.make()
        with self.assertRaisesRegex(ValueError, "differs from generated mapping"):
            verifier.verify(self.path, self.write_mappings())

    def test_matches_exact_generated_srg_members(self):
        self.make()
        mapping = self.write_mappings()
        self.assertRegex(verifier.verify(self.path, mapping), r"^[0-9a-f]{64}$")
        key = verifier.DROP_SELECTOR
        for namespace in (self.refmap["mappings"], self.refmap["data"]["searge"]):
            namespace[verifier.MIXIN][key] = "m_999_" + verifier.DROP_DESCRIPTOR
        self.make()
        with self.assertRaisesRegex(ValueError, "differs from generated mapping"):
            verifier.verify(self.path, mapping)

    def test_stripped_candidate_rejected_without_mutation(self):
        self.make()
        original = self.path.read_bytes()
        verifier.verify_stripped_control(self.path, self.write_mappings())
        self.assertEqual(original, self.path.read_bytes())

    def test_missing_map(self):
        entries = self.entries()
        del entries[verifier.REFMAP]
        self.make(entries)
        self.reject("expected exactly one createtiers-refmap")

    def test_malformed_map(self):
        entries = self.entries()
        entries[verifier.REFMAP] = "{"
        self.make(entries)
        self.reject("Expecting")

    def test_duplicate_map(self):
        self.make(duplicate=verifier.REFMAP)
        self.reject("found 2")

    def test_state_drop_selector_missing(self):
        del self.refmap["data"]["searge"][verifier.MIXIN][verifier.DROP_SELECTOR]
        self.make()
        self.reject("unusable SRG mapping")

    def test_wrong_namespace(self):
        self.refmap["data"] = {"named": self.mappings}
        self.make()
        self.reject("missing Forge searge")

    def test_wrong_descriptor(self):
        key = verifier.DROP_SELECTOR
        self.refmap["mappings"][verifier.MIXIN][key] = "m_101_()Ljava/util/List;"
        self.make()
        self.reject("unusable SRG mapping")

    def test_legacy_static_block_owner_does_not_satisfy_state_hook(self):
        self.refmap["mappings"][verifier.MIXIN][verifier.DROP_SELECTOR] = (
            f"L{verifier.BLOCK};m_100_{verifier.DROP_DESCRIPTOR}")
        self.make()
        self.reject("unusable SRG mapping")

    def test_identity_mapping(self):
        key = verifier.DROP_SELECTOR
        self.refmap["mappings"][verifier.MIXIN][key] = key
        self.make()
        self.reject("unusable SRG mapping")

    def test_wrong_manifest(self):
        entries = self.entries()
        entries["META-INF/MANIFEST.MF"] = "Manifest-Version: 1.0\nMixinConfigs: another.mixins.json\n"
        self.make(entries)
        self.reject("manifest MixinConfigs")

    def test_missing_class(self):
        entries = self.entries()
        del entries[verifier.MIXIN + ".class"]
        self.make(entries)
        self.reject("TierUpgradeBlockDropsMixin.class")

    def test_belt_inventory_selector_is_required_in_both_namespaces(self):
        original = copy.deepcopy(self.refmap)
        for target in ("mappings", "searge"):
            self.refmap = copy.deepcopy(original)
            mappings = self.refmap["mappings"] if target == "mappings" else self.refmap["data"]["searge"]
            del mappings[verifier.BELT_MIXIN][verifier.INVENTORY_SELECTOR]
            self.make()
            self.reject("unusable SRG mapping")

    def test_belt_inventory_selector_rejects_named_or_wrong_descriptor(self):
        original = copy.deepcopy(self.refmap)
        for invalid in (verifier.INVENTORY_SELECTOR,
                        "L" + verifier.INVENTORY + ";m_150079_(Lnet/minecraft/world/item/ItemStack;Z)V"):
            self.refmap = copy.deepcopy(original)
            self.refmap["mappings"][verifier.BELT_MIXIN][verifier.INVENTORY_SELECTOR] = invalid
            self.make()
            self.reject("unusable SRG mapping")

    def test_belt_inventory_namespaces_and_generated_member_must_agree(self):
        self.refmap["data"]["searge"][verifier.BELT_MIXIN][verifier.INVENTORY_SELECTOR] = (
            "L" + verifier.INVENTORY + ";m_999_" + verifier.INVENTORY_DESCRIPTOR)
        self.make()
        self.reject("namespace disagree on Inventory")
        self.refmap["mappings"][verifier.BELT_MIXIN][verifier.INVENTORY_SELECTOR] = (
            self.refmap["data"]["searge"][verifier.BELT_MIXIN][verifier.INVENTORY_SELECTOR])
        self.make()
        with self.assertRaisesRegex(ValueError, "differs from generated mapping"):
            verifier.verify(self.path, self.write_mappings())

    def test_belt_inventory_generated_mapping_cannot_be_missing(self):
        self.make()
        mapping = self.write_mappings()
        mapping.write_text("\n".join(line for line in mapping.read_text().splitlines()
                                     if "placeItemBackInInventory" not in line))
        with self.assertRaisesRegex(ValueError, "ForgeGradle mappings lack"):
            verifier.verify(self.path, mapping)

    def test_belt_mixin_class_and_configuration_are_required(self):
        entries = self.entries()
        del entries[verifier.BELT_MIXIN + ".class"]
        self.make(entries)
        self.reject("BeltSlicerMixin.class")
        entries = self.entries()
        config = json.loads(entries[verifier.CONFIG])
        config["mixins"].remove("BeltSlicerMixin")
        entries[verifier.CONFIG] = json.dumps(config)
        self.make(entries)
        self.reject("BeltSlicerMixin missing")


if __name__ == "__main__":
    unittest.main()
