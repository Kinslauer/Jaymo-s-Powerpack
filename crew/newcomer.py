"""A newcomer's first minutes: signing in, the wait for the world's first kingdom, the life story, and the first step into
the world. Every crew player goes through it, so it is timed each night. enter() leaves the player standing in the world."""
import json
import sys
import time

import crew

PASSWORD = "crewcrew1"     # the crew's own, on a server only this machine can reach


def enter(limit=1500, quick=True):
    """Gets in, noting when each screen came. The times are written to films/newcomer.json. quick: without the wait for a new
    world's first kingdom (minutes of making land on a small machine), which the scene "newcomer" plays as it is."""
    start, seen, last, page, pages = time.time(), [], None, None, 0
    if quick:
        while not crew.serving():
            if time.time() - start > 600:
                raise SystemExit("the server never answered")
            time.sleep(3)
        print("first kingdom's wait:", crew.op("crewset com.jaymoskingdoms.StoryGround noRealm true"), flush=True)
    got = crew.join(600 if quick else limit)
    if "error" in got:
        raise SystemExit("never got into the world: " + str(got))
    clear = 0
    while time.time() - start < limit:
        s = crew.call("screen", t=60)
        kind = (s.get("screen") or "none").split(".")[-1]
        texts = [p["text"] for p in s.get("parts", []) if p.get("text") and not p.get("off")]
        if kind == "LifeStoryScreen" and texts != page:      # (its pages are one screen to the game)
            page = texts; print(round(time.time() - start), "the life story's page:", texts[:12], flush=True)
            pages += 1
            if pages <= 30:
                crew.shot(f"newcomer-story-{pages}")
        if kind != last:
            seen.append(dict(at=round(time.time() - start), screen=kind, title=s.get("title")))
            print(seen[-1], texts[:8], flush=True); last = kind
            if kind != "SignInScreen":
                crew.shot(f"newcomer-{len(seen)}")
        clear = clear + 1 if kind == "none" else 0
        if clear >= 5 and "pos" in crew.state():
            break
        if "Disconnected" in kind or kind in ("TitleScreen", "JoinMultiplayerScreen"):
            # (the sign-in has a time limit, which a slow machine can miss)
            crew.call("join"); time.sleep(15)
        else:
            step(kind, s, texts)
        time.sleep(2)
    json.dump(seen, open(crew.HERE + "/films/newcomer.json", "w"), indent=1)
    if clear < 5:
        raise SystemExit(f"still on {last} after {limit} s")
    print("in the world after", round(time.time() - start), "s", flush=True)
    # (the pack makes land ahead while there's disk for it, and the scenes need the processor)
    crew.op("chunky cancel"); crew.op("chunky confirm")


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
        t = has(texts, "Begin Journey", "Start in the wild") or has(texts, "Skip load")
        if t:
            crew.press(t)
    elif kind == "KeyClashScreen":
        crew.press(has(texts, "Skip all", "Later") or "Keep")
    elif kind == "LifeStoryScreen":
        # "Who are you?" has two cards to click; then "On second thought...", and everything left to fate
        # (nor is fate offered again once a page of it has opened: then the first card shown will do, and on)
        t = has(texts, "Let it go", "Live this life", "Leave it all to fate") or has(texts, "On second thought") or has(texts, "Next")
        if t:
            crew.press(t)
        else:
            w, h = s["size"]
            # (the big pair of cards, or the first of a page of small ones such as "Which realm?")
            crew.call("mouse", x=w * .75, y=h * .45); time.sleep(1)
            crew.call("mouse", x=w * .42, y=h * .19)
    elif kind != "none" and has(texts, "Done", "Close", "Continue"):       # a page to read, such as "Who You Are"
        crew.press(has(texts, "Done", "Close", "Continue"))
    elif kind not in ("none", "ConnectScreen", "LevelLoadingScreen", "ReceivingLevelScreen", "GenericMessageScreen", "ProgressScreen"):
        crew.call("close")


if __name__ == "__main__":
    if sys.argv[1:] == ["quick"]:      # the world the other machines copy: its land made, so that they are quiet
        enter(limit=2400)
        # (a busy server can take minutes to answer: that alone ends nothing)
        def ask(command):
            try:
                return crew.op(command)
            except OSError as e:
                print(command, "has not answered:", e, flush=True)
        end = time.time() + 600
        while time.time() < end and "task running" in (ask("chunky progress") or "task running").lower():
            time.sleep(10)
        any(ask("save-all flush") is not None for _ in range(3))
    else:                              # as it is for the first player in a new world
        enter(limit=3000, quick=False)
