"""Multi-view QA. See README.md for the reference and review workflow."""

import argparse
import json
import shutil
import tempfile
from pathlib import Path

import cv2 as cv
import numpy as np
from compare import (
    FIT,
    TEST,
    contacts,
    digest,
    evaluate,
    frame,
    load,
    render,
    save,
    sheet,
    write,
)
from scenes import export, looks

REPO = Path(__file__).resolve().parents[2]
VIEWS = {**FIT, **TEST}


def snapshot(repo, model, dst, images):
    if model == "views":
        if images is None:
            raise ValueError("Supply --images with six RGBA PNGs")
        for name in VIEWS:
            filename = name.replace(" ", "_") + ".png"
            shutil.copyfile(images / filename, dst / filename)
        return None
    if images is not None:
        raise ValueError("--images requires the views adapter")
    scene, atlas = export(repo, model)
    save(dst / "scene.json", scene)
    write(dst / "atlas.png", atlas)
    return scene


def hashes(directory):
    return {p.name: digest(p) for p in directory.iterdir() if p.is_file()}


def read_view(folder, name):
    image = cv.imread(str(folder / (name.replace(" ", "_") + ".png")), cv.IMREAD_UNCHANGED)
    if image is None or image.ndim != 3 or image.shape[2] != 4 or image.dtype != np.uint8:
        raise ValueError("Expected 8-bit RGBA views")
    alpha = image[:, :, 3]
    rgb = ((image[:, :, :3].astype(np.uint16) * alpha[:, :, None]) // 255).astype(np.uint8)
    return rgb, np.where(alpha >= 128, 0.0, np.inf), np.zeros(alpha.shape, np.int32)


def compare(ref, cur, out, lock, final, note):
    model = lock["model"]
    geometry = model != "views"
    changed = {}
    candidate = []
    if geometry:
        before, candidate = [load(p / "scene.json") for p in (ref, cur)]
        atlases = [cv.imread(str(p / "atlas.png"), cv.IMREAD_UNCHANGED) for p in (ref, cur)]
        a, b = contacts(before), contacts(candidate)
        changed = {"new_contacts": sorted(b - a), "lost_contacts": sorted(a - b)}
    report = dict(model=model, note=note, files=hashes(cur), views={}, **changed)
    rows = []
    for name, v in (TEST if final else FIT).items():
        if geometry:
            left, right = [
                render(scene, atlas, v, lock["camera"]) for scene, atlas in zip((before, candidate), atlases)
            ]
        else:
            left, right = read_view(ref, name), read_view(cur, name)
            if left[0].shape != right[0].shape:
                raise ValueError("Resolution changed in " + name)
        metrics, images = evaluate(out / name.replace(" ", "_"), left, right, candidate, geometry)
        report["views"][name] = metrics
        rows.append((name, metrics, images))
    report["match"] = not any(changed.values()) and all(
        m["changed_px"] == 0 and m["iou"] == 1 for m in report["views"].values()
    )
    sheet(out / "diagnostic.png", rows, model[-50:] + "  /  " + ("HELD OUT" if final else "PRIMARY"))
    save(out / "metrics.json", report)
    return report


def execute(a):
    repo = a.repo.resolve()
    if a.mode == "list":
        for key, look in looks(repo).items():
            for i, f in enumerate(look["forms"]):
                print(f"face:{key}:{i}", f["tex"])
        return True
    root = a.run.resolve()
    ref = root / "reference"
    settings = json.loads(json.dumps(VIEWS))
    if a.mode == "baseline":
        root.mkdir(parents=True)
        ref.mkdir()
        scene = snapshot(repo, a.model, ref, a.images)
        save(
            root / "lock.json",
            {
                "model": a.model,
                "limit": a.limit,
                "views": settings,
                "files": hashes(ref),
                "camera": frame(scene) if scene else None,
            },
        )
        print("Locked", a.model, "at", root)
        return True
    lock = load(root / "lock.json")
    if lock["files"] != hashes(ref) or lock["views"] != settings:
        raise ValueError("Reference or view settings changed. Start a fresh run.")
    if lock["model"] != "views" and lock["camera"] != frame(load(ref / "scene.json")):
        raise ValueError("Camera changed. Start a fresh run.")
    if (root / "holdout").exists():
        raise ValueError("Held-out views already reviewed. Start a new run.")
    rounds = sorted(root.glob("round-??"))
    final = a.mode == "final"
    if final:
        if not rounds:
            raise ValueError("Check at least one candidate first")
        prev = load(rounds[-1] / "metrics.json")
        if not prev["match"] and not (a.accept_change or "").strip():
            raise ValueError(
                "Inspect differences. Fix regressions or document intentional edits with --accept-change."
            )
        src = rounds[-1] / "candidate"
        if hashes(src) != prev["files"]:
            raise ValueError("Candidate changed after review")
        label = "holdout"
        note = a.accept_change or "Primary views matched"
    else:
        if len(rounds) >= lock["limit"]:
            raise ValueError("Iteration limit reached")
        label = f"round-{len(rounds) + 1:02d}"
        note = a.note
    with tempfile.TemporaryDirectory(dir=root) as tmp:
        out = Path(tmp) / label
        out.mkdir()
        if not final:
            src = out / "candidate"
            src.mkdir()
            snapshot(repo, lock["model"], src, a.images)
        report = compare(ref, src, out, lock, final, note)
        if rounds and not final:
            previous = load(rounds[-1] / "metrics.json")
            report["worse_views"] = [
                name
                for name, m in report["views"].items()
                if m["iou"] < previous["views"][name]["iou"]
                or m["contour_max_px"] > previous["views"][name]["contour_max_px"]
                or m["changed_px"] > previous["views"][name]["changed_px"]
            ]
            save(out / "metrics.json", report)
        out.rename(root / label)
    print(root / label / "diagnostic.png")
    print(
        "Match" if report["match"] else "Review differences",
        {name: m["iou"] for name, m in report["views"].items()},
    )
    return report["match"]


def main():
    p = argparse.ArgumentParser(description=__doc__)
    cmds = p.add_subparsers(dest="mode", required=True)
    for name in ("list", "baseline", "check", "final"):
        c = cmds.add_parser(name)
        c.add_argument("--repo", type=Path, default=REPO)
        if name != "list":
            c.add_argument("run", type=Path)
        if name == "baseline":
            c.add_argument("model")
            c.add_argument("--limit", type=int, choices=range(1, 11), default=3)
        if name in ("baseline", "check"):
            c.add_argument("--images", type=Path)
        if name == "check":
            c.add_argument("--note", required=True)
        if name == "final":
            c.add_argument("--accept-change")
    try:
        return 0 if execute(p.parse_args()) else 1
    except (ValueError, IndexError, KeyError, OSError, cv.error) as e:
        p.error(str(e))


if __name__ == "__main__":
    raise SystemExit(main())
