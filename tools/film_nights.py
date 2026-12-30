"""Scratch: the nights of a tale as tales of their own, begun at once, to be filmed."""
import json, pathlib
R = pathlib.Path(__file__).resolve().parent.parent / "kingdoms/src"
SRC = R / "main/resources/data/jaymoskingdoms/tales/the_lantern_that_went_out.json"
OUT = R / "film/resources/data/jaymoskingdoms-film/tales"
t = json.loads(SRC.read_text().replace("{giver}", "Aldith"))
for step in ("first_night", "second_night", "third_night"):
    s = dict(t["steps"][step])
    s["then"] = "kept"
    s["aim"] = "Keep a light for them, three nights"
    s.pop("give", None)
    for line in s["lines"]:
        if "lost" in line:
            line["lost"] = "lost"
    places = {k: {"at": "written", "name": v["name"]} for k, v in t["places"].items() if k != "hollow"}
    cast = {k: v for k, v in t["cast"].items() if k != "robber"}
    out = {"title": t["title"], "aim": t["aim"], "start": {"by": "written"}, "roll": t["roll"], "cast": cast, "places": places, "first": step,
           "steps": {step: s, "kept": {"do": "wait", "days": [9, 9], "goal": "Kept", "then": "end:done"}, "lost": {"do": "wait", "days": [9, 9], "goal": "Lost", "then": "end:done"}},
           "endings": {"done": {"text": "Done."}}}
    (OUT / f"{step}.json").write_text(json.dumps(out, indent=1, ensure_ascii=False))
