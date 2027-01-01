"""Regression fixtures use copies. Run with python -B -m unittest discover -s tools/model_qa."""

import contextlib
import io
import shutil
import tempfile
import unittest
from pathlib import Path
from types import SimpleNamespace

import numpy as np
from compare import FIT, TEST, frame, load, render, save, write
from qa import REPO, VIEWS, execute
from scenes import HERITAGE, export, looks


def shifted_horn(repo):
    """Make a private export with a disconnected tip on Dragonblood's first horn."""
    data = looks(REPO)
    form = data["k:dragonblood"]["forms"][0]
    horn = min(form["boxes"], key=lambda b: b[2])
    horn[1] += -3 if horn[1] < 0 else 3
    directory = repo / HERITAGE
    (directory / "heritage_faces").mkdir(parents=True)
    save(directory / "heritage_faces/looks.json", {"looks": data})
    texture = Path("textures/entity/heritage/faces") / (form["tex"] + ".png")
    (directory / texture).parent.mkdir(parents=True)
    shutil.copyfile(REPO / HERITAGE / texture, directory / texture)


class TestQA(unittest.TestCase):
    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.root = Path(tmp.name)
        self.run_dir = self.root / "review"

    def command(self, mode, **options):
        args = {
            "run": self.run_dir,
            "model": "face:k:dragonblood:0",
            "limit": 2,
            "repo": REPO,
            "note": "test",
            "images": None,
            "accept_change": None,
        }
        args.update(options)
        with contextlib.redirect_stdout(io.StringIO()):
            return execute(SimpleNamespace(mode=mode, **args))

    def test_horn(self):
        shifted_horn(self.root)
        self.command("baseline")
        self.assertFalse(self.command("check", repo=self.root))
        metrics = load(self.run_dir / "round-01/metrics.json")
        self.assertTrue(metrics["lost_contacts"])
        self.assertLess(metrics["views"]["front"]["iou"], 1)
        self.assertTrue((self.run_dir / "round-01/front/crop_0.png").exists())
        with self.assertRaisesRegex(ValueError, "Inspect differences"):
            self.command("final")
        self.assertTrue(self.command("check"))
        self.assertFalse(load(self.run_dir / "round-02/metrics.json")["worse_views"])
        with self.assertRaisesRegex(ValueError, "limit"):
            self.command("check")
        self.assertTrue(self.command("final"))
        self.assertEqual(set(load(self.run_dir / "holdout/metrics.json")["views"]), set(TEST))
        with self.assertRaisesRegex(ValueError, "already reviewed"):
            self.command("final")

    def test_texture_and_lock(self):
        image = np.zeros((80, 120, 4), np.uint8)
        image[12:65, 40:80] = [255, 122, 90, 255]
        for name in VIEWS:
            write(self.root / (name.replace(" ", "_") + ".png"), image)
        self.command("baseline", model="views", images=self.root)
        image[16:22, 48:51, :3] = 0
        write(self.root / "front.png", image)
        self.assertFalse(self.command("check", images=self.root))
        metrics = load(self.run_dir / "round-01/metrics.json")["views"]["front"]
        self.assertEqual(metrics["iou"], 1)
        self.assertEqual(metrics["changed_px"], 18)
        with self.assertRaisesRegex(ValueError, "Candidate changed"):
            (self.run_dir / "round-01/candidate/front.png").write_bytes(b"changed")
            self.command("final", accept_change="Intentional paint edit")
        (self.run_dir / "reference/side.png").write_bytes(b"changed")
        with self.assertRaisesRegex(ValueError, "Reference"):
            self.command("check", images=self.root)

    def test_exporters(self):
        for model in ["bio:seamed:1", "bio:brassbound:0", "bio:opaline:2", "art/android_mech.bbmodel",
                      "item:kingdoms/src/main/resources/assets/jaymoskingdoms/models/item/kanabo/iron_kanabo.json"]:
            with self.subTest(model=model):
                scene, atlas = export(REPO, model)
                camera = frame(scene)
                for view in FIT.values():
                    rgb, z, _ids = render(scene, atlas, view, camera)
                    self.assertTrue(np.isfinite(z).any())
                    self.assertTrue(rgb.any())

    def test_depth(self):
        scene, atlas = export(REPO, "face:k:dragonblood:0")
        camera = frame(scene)
        from compare import evaluate

        left = render(scene, atlas, FIT["front"], camera)
        right = tuple(x.copy() for x in left)
        right[1][np.isfinite(right[1])] += 1
        m, _ = evaluate(self.root / "depth", left, right, scene)
        self.assertEqual(m["iou"], 1)
        self.assertGreater(m["changed_px"], 0)
        self.assertAlmostEqual(m["depth_max_units"], 1, places=4)


if __name__ == "__main__":
    unittest.main()
