import unittest
from handshake_acceptance import mismatch_evidence, verify_reconnect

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
