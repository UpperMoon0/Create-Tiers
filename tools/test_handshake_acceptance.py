import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch
from handshake_acceptance import (ASSET_TASK, mismatch_evidence, prepare_assets,
                                  transient_asset_failure, verify_reconnect)

class HandshakeAcceptanceTest(unittest.TestCase):
    def test_network_error_is_not_registry_rejection(self):
        forge, neo = "forge-1.20.1", "neoforge-1.21.1"
        for target in (forge, neo):
            for text in ("Timed out", "OtherMod registry mismatch", "Failed to synchronize registry data",
                         "Unknown keys createtiers:shaft_acceptance_low", "createtiers:registry mismatch"):
                self.assertFalse(mismatch_evidence(text, target))
        self.assertTrue(mismatch_evidence("Channels [createtiers:registry] rejected their server side version number", forge))
        self.assertTrue(mismatch_evidence("The server send registries with unknown keys: "
                                          "ResourceKey[minecraft:block / createtiers:cogwheel_acceptance_low]", neo))

    def test_reconnect_requires_distinct_sessions(self):
        player = "00000000-0000-0000-0000-000000000001"
        first = f"CT_WORLD_ACCEPTANCE_JOIN:1:{player}\nCT_WORLD_ACCEPTANCE_LEAVE:1:{player}\n"
        second = first.replace(":1:", ":2:")
        verify_reconnect(first + second)
        for text in (first, first + second + second, first + second.replace(player, "f"*36),
                     first + "You logged in from another location" + second):
            with self.assertRaises(RuntimeError):
                verify_reconnect(text)


class ForgeAssetPreparationTest(unittest.TestCase):
    FAILURE = ("Execution failed for task ':forge-1.20.1:downloadAssets'.\n"
               "Failed to get asset: minecraft/sounds/block/roots/break5.ogg\n"
               "java.net.SocketTimeoutException: Read timed out\n")

    def test_retry_is_specific_to_transient_forge_asset_task(self):
        self.assertTrue(transient_asset_failure(self.FAILURE))
        self.assertFalse(transient_asset_failure(self.FAILURE.replace("downloadAssets", "runServer")))
        self.assertFalse(transient_asset_failure(self.FAILURE.replace("java.net.SocketTimeoutException: Read timed out",
                                                                    "SHA1 validation failure")))

    def exercise(self, outputs, target="forge-1.20.1"):
        with tempfile.TemporaryDirectory() as td:
            root = Path(td)
            evidence = root / "evidence"
            evidence.mkdir()
            gradle = ["bash", "./gradlew", "-Dorg.gradle.jvmargs=-Xmx768m"]
            outcomes = iter(outputs)

            def start(command, cwd, out):
                self.assertEqual(command, gradle + [ASSET_TASK, "--no-daemon", "--console=plain"])
                self.assertEqual(cwd, root)
                code, text = next(outcomes)
                out.write(text)
                return code

            with patch("handshake_acceptance.spawn", side_effect=start) as spawn, \
                 patch("handshake_acceptance.wait_process", side_effect=lambda proc, timeout: proc) as wait, \
                 patch("handshake_acceptance.time.sleep") as sleep:
                try:
                    receipts = prepare_assets(root, evidence, target, gradle, 1200)
                    error = None
                except RuntimeError as exc:
                    receipts = None
                    error = str(exc)
                self.assertEqual(wait.call_count, spawn.call_count)
                return receipts, error, spawn.call_count, sleep.call_count, sorted(p.name for p in evidence.iterdir())

    def test_partial_download_retries_before_server_with_same_gradle_home(self):
        receipts, error, calls, sleeps, logs = self.exercise([(1, self.FAILURE), (0, "BUILD SUCCESSFUL")])
        self.assertIsNone(error)
        self.assertEqual([r["exit_code"] for r in receipts], [1, 0])
        self.assertEqual((calls, sleeps), (2, 1))
        self.assertEqual(logs, ["asset-download-1.log", "asset-download-2.log"])

    def test_persistent_cdn_failure_is_bounded(self):
        receipts, error, calls, sleeps, logs = self.exercise([(1, self.FAILURE)] * 3)
        self.assertIsNone(receipts)
        self.assertIn("attempt 3", error)
        self.assertEqual((calls, sleeps, len(logs)), (3, 2, 3))

    def test_non_asset_failure_is_not_retried(self):
        _, error, calls, sleeps, _ = self.exercise([(1, "compileJava FAILED")])
        self.assertIn("attempt 1", error)
        self.assertEqual((calls, sleeps), (1, 0))

    def test_neoforge_does_not_assume_forgegradle_task(self):
        self.assertEqual(self.exercise([], "neoforge-1.21.1"), ([], None, 0, 0, []))
