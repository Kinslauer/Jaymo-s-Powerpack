---
type: handoff
topic: films
updated: 2027-01-02
---
# Black Reef, drawn film, v3 (the game's new models)

**Andy's words (2027-01-02):** "Can you redraw the black reef cinematic with the new models?" Asked which film: "Not in game yet." So this is the drawn film. The real-game refilm stays on hold in [[black-reef-rerecord]].

**The film:** project files `black-reef-film/Black Reef v3 - full film, new models (720p).mp4` (397 MB; a cloud session can only write files up to 25 MB to Andy's PC, so Andy was asked to save it into `C:/Users/toopo/Videos/Clips/Modpack Cinema/Black Reef/`). 11,226 frames at 30 fps, the same length, cuts and sound as v2. v2 is untouched beside it.

**What was redrawn:** every scene from the day the black falls to the end (`p2a` to `p6`). The Old Town opening and the bell (`op`, `thru`, `wa`, `bad`) are v2's own pictures, because nothing in them changed.

**What follows the game now** (all read from the repo's own files, so a later change only needs a fresh export):
- Xanu's wings: a port of `WingRig.java` + `Xanu.java` (`newwings.king_wings`). His body, hair and mantle are still the film's own, because the game's model was baked from that rig.
- The taken's wings: `WebSymbioteWingsLayer` (`newwings.taken_wings`).
- The Reef drakes and the great drake: Raevyx, with Raevyx's own animations (`raevyx.py`). Riders sit either side of the back spines.
- The Big Suit: The Wound, `WebHulkMesh` with the glowing veins (`bigs.py`, `reef.Big`).
- The tall red one: `WebSlenderMesh`, with the ropes, loose strands and sinews of `WebSlenderFlesh` (`reef.Tall`).
- The tendrils' flesh texture (`goo.py`).

**Shots refitted because the new bodies are bigger:** the winged one in the street moved beside The Wound (`p3a`), the reflection drawn smaller (`p2e`), the car held higher (`p4b`), the camera further back when the drake carries the two off (`p4b`), the camera and the riders on the great drake (`p5a`, `p5b`).

**How to draw it again in a cloud session (no PC needed):**
1. Source: project files `black-reef-film/teaser-src-v3.zip` (only our code: no art, no Minecraft files). The rest (assets, `packfiles`, Fantasy Armor) comes from `C:/Users/toopo/farwatch-film` on Andy's PC, read only.
2. Put it at `/Users/toopo/farwatch-film`, build `librast.so` from `rast.cpp`, export the repo's `src`, `kingdoms/src` and `tools` into `packfiles/new`.
3. Check one moment: `python3 ab.py out.jpg p4b 13.5 20` puts the old film's frame beside the new one. `strip.py` makes a contact sheet.
4. Draw a scene: `SCENE=r_p5a python3 render.py ../tmp/v3/p5a 1280 720 30 2 0 27.0 4`. Four workers, about a quarter of a second a frame. It picks up where it stopped. More than about nine workers runs out of memory.
5. Join: `join.sh` (one clean encode with `film7.wav`), then compare cuts, black and frozen frames with v2.
6. Subtitles use Gelasio (free, the same widths as Georgia), since Georgia isn't on Linux.

**Checked:** frame count, cuts, black and frozen frames match v2 (one extra jump at 5:16 is Xanu's wing sweeping past the camera). Stills through every scene. Nobody has listened to it, and Andy hasn't watched it yet.

**Never in the repo:** film art, Minecraft's files, Fantasy Armor.
