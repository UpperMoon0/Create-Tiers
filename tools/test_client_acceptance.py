import unittest

import client_acceptance as acceptance


class ClientAcceptanceClassificationTest(unittest.TestCase):
    def setUp(self):
        self.control, self.historical, self.main, self.candidate, self.healthy = acceptance.CASES
        self.sentinel = acceptance.SENTINEL
        self.seeded = self.sentinel + "\n" + acceptance.SEED
        self.error_row = "CT Acceptance Fixture: IllegalStateException: " + self.sentinel
        self.secondary = self.seeded + "\nTrying to access unbound value: ResourceKey[minecraft:block / create:shaft]\n" \
            "DeferredHolder.get\nCreateEncasingVariants.shaftVariants\nTieredModelGenerator"

    def classify(self, case, log, row="", healthy="", screenshot=False, failed=False, timeout=False):
        return acceptance.classify(case, log, row, healthy, screenshot, failed, timeout)

    def test_error_screen_requires_independent_render_and_visible_screenshot(self):
        self.assertEqual("rendered-error", self.classify(self.control, self.sentinel, self.error_row, screenshot=True))
        self.assertNotEqual("rendered-error", self.classify(self.control, self.sentinel, self.error_row))
        self.assertNotEqual("rendered-error", self.classify(self.control, self.sentinel, screenshot=True))
        self.assertNotEqual("rendered-error", self.classify(self.control, self.sentinel, self.sentinel, screenshot=True))

    def test_historical_negative_control_requires_specific_regression(self):
        self.assertEqual("secondary-crash", self.classify(self.historical, self.secondary))
        self.assertNotEqual("secondary-crash", self.classify(self.historical, self.seeded + "\nGLFW error"))
        self.assertNotIn(self.classify(self.historical, self.seeded, self.error_row, screenshot=True),
                         self.historical.expected)

    def test_candidate_rejects_secondary_even_if_row_was_rendered(self):
        self.assertEqual("secondary-crash", self.classify(self.candidate, self.secondary, self.error_row, screenshot=True))
        self.assertNotIn("secondary-crash", self.candidate.expected)
        self.assertEqual("rendered-error", self.classify(self.candidate, self.seeded, self.error_row, screenshot=True))

    def test_missing_fixture_seed_is_not_valid_reproduction(self):
        self.assertEqual("setup-failure", self.classify(self.candidate, self.sentinel, self.error_row, screenshot=True))

    def test_healthy_requires_actual_world_and_completed_reload_observations(self):
        message = "world joined; two resource reloads; placed and item models/tints valid"
        self.assertEqual("healthy-world", self.classify(self.healthy, acceptance.SEED, healthy=message, screenshot=True))
        self.assertNotEqual("healthy-world", self.classify(self.healthy, acceptance.SEED, healthy="title screen", screenshot=True))
        self.assertNotEqual("healthy-world", self.classify(self.healthy, acceptance.SEED, healthy=message))
        self.assertNotEqual("healthy-world", self.classify(self.healthy, self.seeded, healthy=message, screenshot=True))
        self.assertEqual("setup-failure", self.classify(self.healthy, acceptance.SEED, healthy=message,
                                                        screenshot=True, failed=True))


if __name__ == "__main__":
    unittest.main()
