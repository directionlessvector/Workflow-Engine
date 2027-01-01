"""Argument checks of plant.py: a typo must stop the run, never plant a bug and run a different shape."""
import os
import sys
import unittest

sys.path.insert(0, os.path.dirname(__file__))
import plant  # noqa: E402


class ParseOpts(unittest.TestCase):
    def test_good_arguments(self):
        o = plant.parse_opts("--seeds 1-10 --workflows 100 --servers 2 --shards 3 --faults all".split())
        self.assertEqual((o["servers"], o["shards"], o["faults"]), ("2", "3", "all"))

    def test_two_values_after_a_flag(self):
        with self.assertRaises(SystemExit) as e:
            plant.parse_opts("--servers 2 3".split())
        self.assertIn("--servers", str(e.exception))

    def test_two_values_then_another_flag(self):
        with self.assertRaises(SystemExit):
            plant.parse_opts("--servers 2 3 --shards 4".split())

    def test_unknown_flag(self):
        with self.assertRaises(SystemExit) as e:
            plant.parse_opts("--server 2".split())
        self.assertIn("unknown", str(e.exception))

    def test_flag_without_value(self):
        with self.assertRaises(SystemExit):
            plant.parse_opts("--seeds 1-3 --workflows".split())

    def test_not_a_number(self):
        with self.assertRaises(SystemExit):
            plant.parse_opts("--workflows ten".split())

    def test_servers_and_shards_below_one(self):
        for bad in ("--servers 0", "--shards 0", "--servers -1"):
            with self.assertRaises(SystemExit):
                plant.parse_opts(bad.split())


if __name__ == "__main__":
    unittest.main()
