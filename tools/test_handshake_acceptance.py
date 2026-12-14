import unittest
from handshake_acceptance import mismatch_evidence

class HandshakeAcceptanceTest(unittest.TestCase):
    def test_network_error_is_not_registry_rejection(self):
        self.assertFalse(mismatch_evidence("Connection refused"))
        self.assertFalse(mismatch_evidence("Timed out connecting to local server"))
        self.assertFalse(mismatch_evidence("Loading createtiers registry"))
        self.assertTrue(mismatch_evidence("Missing entry createtiers:shaft_acceptance_low"))
        self.assertTrue(mismatch_evidence("Failed to synchronize registry data from server"))
