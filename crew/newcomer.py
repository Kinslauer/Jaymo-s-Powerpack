"""A newcomer's first minutes: signing in, the wait for the world's first kingdom, the life story, and the first step into
the world. Every crew player goes through it, so it is timed each night. enter() leaves the player standing in the world."""
import json
import time

import crew

PASSWORD = "crewcrew1"     # the crew's own, on a server only this machine can reach


def enter(limit=1500):
    """Gets in, noting when each screen came. The times are written to films/newcomer.json."""
    start, seen, last = time.time(), [], None
    got = crew.join(600)
    if "error" in got:
        raise SystemExit("never got into the world: " + str(got))
    clear = 0
    while time.time() - start < limit:
        s = crew.call("screen", t=60)
        kind = (s.get("screen") or "none").split(".")[-1]
        texts = [p["text"] for p in s.get("parts", []) if p.get("text")]
        if kind != last:
            seen.append(dict(at=round(time.time() - start), screen=kind, title=s.get("title")))
            print(seen[-1], texts[:8], flush=True); last = kind
            if kind != "SignInScreen":
                crew.shot(f"newcomer-{len(seen)}")
        clear = clear + 1 if kind == "none" else 0
        if clear >= 5 and "pos" in crew.state():
            break
        step(kind, s, texts)
        time.sleep(2)
    json.dump(seen, open(crew.HERE + "/films/newcomer.json", "w"), indent=1)
    if clear < 5:
        raise SystemExit(f"still on {last} after {limit} s")
    print("in the world after", round(time.time() - start), "s", flush=True)


def has(texts, *words):
    return next((t for t in texts for w in words if w.lower() in t.lower()), None)


def step(kind, s, texts):
    """What a player in a hurry does on each screen."""
    if kind == "SignInScreen":
        for box in [p for p in s["parts"] if p.get("is") in ("EditBox", "PasswordBox") or p.get("edit") is not None or "password" in (p.get("text") or "").lower()][:2]:
            if "keep" in (box.get("text") or "").lower():
                continue
            crew.call("mouse", x=box["at"][0], y=box["at"][1]); crew.call("type", text=PASSWORD)
        for word in ("Keep this", "Sign in", "Log in"):
            if has(texts, word):
                crew.press(word); break
    elif kind == "StoryHoldScreen":
        t = has(texts, "Begin Journey")
        if t:
            crew.press(t)
    elif kind == "LifeStoryScreen":
        # "On second thought...", then everything left to fate
        t = has(texts, "Leave it all to fate") or has(texts, "On second thought") or has(texts, "man")
        if t:
            crew.press(t)


if __name__ == "__main__":
    enter()
