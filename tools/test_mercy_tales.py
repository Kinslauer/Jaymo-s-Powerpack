"""Walk every authored branch of the six recruitment tales, including failures."""
import json
import unittest
from pathlib import Path

TALES = Path(__file__).resolve().parents[1] / "kingdoms/src/main/resources/data/jaymoskingdoms/tales"
# Key route milestones that a shortcut from the surrender dialogue would skip.
MILESTONES = {
    "the_watch_at_low_water": {"road", "road_7", "road_9"},
    "the_extra_chair": {"papers", "papers_6", "papers_8"},
    "an_axe_on_the_step": {"keys", "keys_3", "keys_4", "keys_7"},
    "the_bent_medal": {"proof_4", "ink_2", "walk", "walk_3"},
    "the_tax_on_names": {"trial", "debt", "release", "release_3"},
    "his_own_spade": {"walk", "walk_4", "walk_10", "walk_11"},
}


def paths(tale, key, history=()):
    if key.startswith("end:"):
        yield key[4:], history
        return
    if any(node == key for node, _ in history):
        raise AssertionError(f"Loop at {key} via {history}")
    step = tale["steps"][key]
    for edge in ("then", "slain", "spared", "failed", "late"):
        if edge in step:
            yield from paths(tale, step[edge], history + ((key, edge),))
    for reply in step.get("replies", []):
        yield from paths(tale, reply["then"], history + ((key, "reply"),))


class Recruitment(unittest.TestCase):
    def test_routes(self):
        names = set()
        for story, required in MILESTONES.items():
            with self.subTest(story=story):
                tale = json.loads((TALES / (story + ".json")).read_bytes())
                names.add(tale["cast"]["stranger"]["name"])
                routes = set()
                for ending, path in paths(tale, tale["first"]):
                    joins = tale["endings"][ending].get("joins")
                    if ending not in ("joined", "free"):
                        self.assertIsNone(joins)
                        continue
                    self.assertEqual(joins, "stranger" if ending == "joined" else None)
                    self.assertEqual(path[-1], ("offer", "reply"))
                    self.assertTrue(required.issubset(dict(path)), path)
                    spared = False
                    for key, edge in path:
                        step = tale["steps"][key]
                        self.assertNotIn(edge, ("failed", "late"))
                        if step.get("who") == "stranger":
                            self.assertNotEqual(edge, "slain")
                            if edge == "spared":
                                self.assertTrue(step.get("stay"))
                                spared = True
                    routes.add((ending, spared))
                self.assertEqual(routes, {(e, s) for e in ("joined", "free") for s in (True, False)})
        self.assertEqual(len(names), len(MILESTONES))


if __name__ == "__main__":
    unittest.main()
