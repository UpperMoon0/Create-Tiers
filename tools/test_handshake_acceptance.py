import unittest
from handshake_acceptance import mismatch_evidence, verify_reconnect

class HandshakeAcceptanceTest(unittest.TestCase):
    def test_network_error_is_not_registry_rejection(self):
        self.assertFalse(mismatch_evidence("Connection refused"))
        self.assertFalse(mismatch_evidence("Timed out connecting to local server"))
        self.assertFalse(mismatch_evidence("Loading createtiers registry"))
        self.assertTrue(mismatch_evidence("Missing entry createtiers:shaft_acceptance_low"))
        self.assertTrue(mismatch_evidence("Failed to synchronize registry data from server"))

    def test_reconnect_requires_distinct_sessions(self):
        first = "CT_WORLD_ACCEPTANCE_JOIN:1\n"
        second = "CT_WORLD_ACCEPTANCE_JOIN:2\n"
        verify_reconnect(first + second)
        for text in (first, first + second + second,
                     first + "You logged in from another location\n" + second):
            with self.assertRaises(RuntimeError):
                verify_reconnect(text)
