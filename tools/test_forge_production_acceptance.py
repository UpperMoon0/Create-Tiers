"""Regression tests for production Forge evidence classification and tamper rejection."""
import json
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch
import zipfile

import forge_production_acceptance as acceptance

HEAD = "a" * 40
MIXIN_FAILURE = (
    "TierUpgradeBlockDropsMixin -> net.minecraft.world.level.block.Block: "
    "org.spongepowered.asm.mixin.injection.throwables.InvalidInjectionException: "
    "createtiers$preserveTierSimple could not find any targets matching "
    "'getDrops(Lnet/minecraft/world/level/block/state/BlockState;' No refMap loaded."
)
POWERED_FAILURE = (
    "Mixin apply failed createtiers.mixins.json:PoweredShaftBlockMixin -> "
    "com.simibubi.create.content.kinetics.steamEngine.PoweredShaftBlock: "
    "org.spongepowered.asm.mixin.injection.throwables.InvalidInjectionException "
    "Critical injection failure: @Inject annotation on "
    "createtiers$captureAttachedTierBeforePoweredShaftRevert could not find any targets "
    "matching 'tick' in com.simibubi.create.content.kinetics.steamEngine.PoweredShaftBlock. "
    "Using refmap createtiers-refmap.json"
)
HEALTHY_LOG = "CT_FORGE_PRODUCTION_TIER_SEEDED\nCT_FORGE_PRODUCTION_SURVIVAL_PASS\n"


def observation():
    return {
        "head": HEAD, "passed": True, "assertions": list(acceptance.ASSERTIONS),
        "game_mode": "survival", "drop_item": "create:shaft", "drop_count": 1,
        "tier": "createtiers:production_acceptance", "player_joined": acceptance.USER_ID,
    }


class ForgeProductionEvidenceTests(unittest.TestCase):
    def test_specific_reported_failure_required(self):
        self.assertTrue(acceptance.reported_mixin_failure(MIXIN_FAILURE))
        for part in ("TierUpgradeBlockDropsMixin", "getDrops", "No refMap loaded", "InvalidInjectionException"):
            self.assertFalse(acceptance.reported_mixin_failure(MIXIN_FAILURE.replace(part, "unrelated")))
        self.assertFalse(acceptance.reported_mixin_failure("Missing Create dependency"))

    def test_exact_observed_powered_shaft_failure_is_not_generic(self):
        self.assertTrue(acceptance.powered_shaft_remap_failure(POWERED_FAILURE))
        for part in ("PoweredShaftBlockMixin", "InvalidInjectionException", "'tick'",
                     "createtiers$captureAttachedTierBeforePoweredShaftRevert", "createtiers-refmap.json"):
            self.assertFalse(acceptance.powered_shaft_remap_failure(POWERED_FAILURE.replace(part, "unrelated")))
        self.assertNotIn(acceptance.classify("candidate", POWERED_FAILURE + HEALTHY_LOG,
                         observation(), HEAD, True, False, False), acceptance.expected_statuses("candidate"))

    def test_observed_control_requires_exact_raw_missing_refmap_archive(self):
        with tempfile.TemporaryDirectory() as temporary:
            candidate, evidence, summary = self.fixture(Path(temporary))
            directory = evidence / "published-0.3.0"
            row = summary["cases"][0]
            row["status"] = acceptance.HISTORICAL_FAILURES[1]
            (directory / "process.log").write_text(POWERED_FAILURE)
            (directory / "result.json").write_text(json.dumps(row))
            (evidence / "summary.json").write_text(json.dumps(summary))
            with self.assertRaisesRegex(ValueError, "control archive differs"):
                acceptance.validate_evidence(evidence, HEAD, candidate)
            archive = directory / "mods" / acceptance.PUBLISHED_FILE
            archive.parent.mkdir()
            with zipfile.ZipFile(archive, "w") as z:
                z.writestr("createtiers.mixins.json", json.dumps({
                    "refmap": "createtiers-refmap.json",
                    "mixins": ["TierUpgradeBlockDropsMixin", "PoweredShaftBlockMixin"]}))
            with self.assertRaisesRegex(ValueError, "control archive differs"):
                acceptance.validate_evidence(evidence, HEAD, candidate)
            old_spec = acceptance.DOWNLOADS["published-0.3.0"]
            new_spec = (old_spec[0], old_spec[1], acceptance.digest(archive))
            next(item for item in row["jars"] if item["role"] == "candidate")["sha256"] = new_spec[2]
            (directory / "result.json").write_text(json.dumps(row))
            (evidence / "summary.json").write_text(json.dumps(summary))
            with patch.dict(acceptance.DOWNLOADS, {"published-0.3.0": new_spec}):
                acceptance.validate_evidence(evidence, HEAD, candidate)
                row["timed_out"] = True
                (directory / "result.json").write_text(json.dumps(row))
                (evidence / "summary.json").write_text(json.dumps(summary))
                with self.assertRaisesRegex(ValueError, "did not fail naturally"):
                    acceptance.validate_evidence(evidence, HEAD, candidate)
    def test_candidate_requires_survival_world_drop_and_frame_evidence(self):
        args = ("candidate", HEALTHY_LOG, observation(), HEAD, True, False, False)
        self.assertEqual(acceptance.classify(*args), "survival-drop-pass")
        for field, replacement in (
                ("head", "b" * 40), ("game_mode", "creative"), ("drop_item", "minecraft:stick"),
                ("drop_count", 2), ("drop_count", True), ("tier", "createtiers:wrong"),
                ("assertions", acceptance.ASSERTIONS[:-1]), ("player_joined", "")):
            bad = observation()
            bad[field] = replacement
            self.assertNotEqual(acceptance.classify("candidate", HEALTHY_LOG, bad, HEAD, True, False, False),
                                "survival-drop-pass")
        self.assertNotEqual(acceptance.classify("candidate", HEALTHY_LOG, observation(), HEAD, False, False, False),
                            "survival-drop-pass")
        self.assertNotEqual(acceptance.classify("candidate", HEALTHY_LOG, observation(), HEAD, True, False, True),
                            "survival-drop-pass")

    def test_setup_failure_and_mixin_crash_cannot_be_healthy(self):
        self.assertEqual(acceptance.classify("candidate", HEALTHY_LOG, observation(), HEAD, True, True, False),
                         "setup-failure")
        self.assertEqual(acceptance.classify("candidate", MIXIN_FAILURE + HEALTHY_LOG, observation(),
                                            HEAD, True, False, False), "reported-mixin-failure")

    def test_published_control_cannot_pass_from_healthy_candidate_marker(self):
        self.assertEqual(acceptance.classify("published-0.3.0", MIXIN_FAILURE, {}, HEAD, False, False, False),
                         "reported-mixin-failure")
        self.assertNotEqual(acceptance.classify("published-0.3.0", HEALTHY_LOG, observation(),
                                               HEAD, True, False, False), "reported-mixin-failure")

    def fixture(self, root):
        candidate = root / "candidate.jar"
        candidate.write_bytes(b"candidate fixture bytes")
        evidence = root / "evidence"
        evidence.mkdir()
        rows = []
        for case in acceptance.CASES:
            directory = evidence / case
            obs = directory / "observations"
            obs.mkdir(parents=True)
            candidate_case = case == "candidate"
            data = observation() if candidate_case else {}
            if candidate_case:
                (obs / "survival-drop.json").write_text(json.dumps(data))
                (directory / "screen.png").write_bytes(b"frame fixture bytes")
            (directory / "process.log").write_text(HEALTHY_LOG if candidate_case else MIXIN_FAILURE)
            row = {
                "case": case, "head": HEAD, "passed": True, "minecraft": acceptance.MC,
                "forge": acceptance.FORGE, "create": acceptance.CREATE_VERSION,
                "status": "survival-drop-pass" if candidate_case else "reported-mixin-failure",
                "exit_code": 0 if candidate_case else 1, "observation": data,
                "jars": [
                    {"role": "create", "file": "create.jar", "sha256": acceptance.CREATE_SHA256},
                    {"role": "candidate", "file": candidate.name,
                     "sha256": acceptance.digest(candidate) if candidate_case else acceptance.DOWNLOADS[case][2]},
                ],
                "screenshot": {"width": 1280, "height": 720, "colors": 100,
                               "sha256": acceptance.digest(directory / "screen.png")} if candidate_case else None,
            }
            (directory / "result.json").write_text(json.dumps(row))
            rows.append(row)
        summary = {"head": HEAD, "passed": True, "cases": rows}
        (evidence / "summary.json").write_text(json.dumps(summary))
        return candidate, evidence, summary

    def test_archived_evidence_rechecks_raw_observation_log_and_candidate(self):
        with tempfile.TemporaryDirectory() as temporary:
            candidate, evidence, _ = self.fixture(Path(temporary))
            acceptance.validate_evidence(evidence, HEAD, candidate)
            (evidence / "candidate/observations/survival-drop.json").write_text("{}")
            with self.assertRaisesRegex(ValueError, "observation"):
                acceptance.validate_evidence(evidence, HEAD, candidate)
        with tempfile.TemporaryDirectory() as temporary:
            candidate, evidence, _ = self.fixture(Path(temporary))
            candidate.write_bytes(b"different artifact")
            with self.assertRaisesRegex(ValueError, "candidate differs"):
                acceptance.validate_evidence(evidence, HEAD, candidate)
        with tempfile.TemporaryDirectory() as temporary:
            candidate, evidence, _ = self.fixture(Path(temporary))
            (evidence / "published-0.3.0/process.log").write_text("unrelated startup failure")
            with self.assertRaisesRegex(ValueError, "raw log"):
                acceptance.validate_evidence(evidence, HEAD, candidate)

    def test_archived_control_and_create_identity_are_pinned(self):
        for case, role in (("published-0.3.0", "candidate"), ("candidate", "create")):
            with self.subTest(case=case, role=role), tempfile.TemporaryDirectory() as temporary:
                candidate, evidence, summary = self.fixture(Path(temporary))
                row = next(row for row in summary["cases"] if row["case"] == case)
                next(item for item in row["jars"] if item["role"] == role)["sha256"] = "0" * 64
                (evidence / case / "result.json").write_text(json.dumps(row))
                (evidence / "summary.json").write_text(json.dumps(summary))
                with self.assertRaisesRegex(ValueError, "binary differs|Create binary differs"):
                    acceptance.validate_evidence(evidence, HEAD, candidate)

    def test_candidate_nonzero_exit_rejected_during_readback(self):
        with tempfile.TemporaryDirectory() as temporary:
            candidate, evidence, summary = self.fixture(Path(temporary))
            row = summary["cases"][1]
            row["exit_code"] = -15
            (evidence / "candidate/result.json").write_text(json.dumps(row))
            (evidence / "summary.json").write_text(json.dumps(summary))
            with self.assertRaisesRegex(ValueError, "cleanly"):
                acceptance.validate_evidence(evidence, HEAD, candidate)


if __name__ == "__main__":
    unittest.main()
