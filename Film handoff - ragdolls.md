---
type: handoff
topic: films
updated: 2026-12-31
---
**This vault note is the one to read and to update.** Paths are inside `C:/Users/toopo/farwatch-film/` unless they say otherwise.

# Handoff: real falls and throws for Black Reef (2026-12-30)

From the chat that did the ragdolls and the cutscene camera (PR 4510 in the pack). For the chat making Black Reef.
Everything here is new and in `farwatch-film/ragdoll/`. I changed none of your files.

## What Andy wants
- His goal, in his words: "to have a more realistic look, supplemented by drawings, but keeping everything grounded to
  possibilities in game". Over time the teasers become real footage from the game, with drawn shots helping out. So a drawn
  shot should show what the pack can really do.
- He sent Black Reef v1 back partly for stiff swinging and webs stuck to nothing. This helps with bodies that are thrown,
  dropped, knocked down or yanked by a web. It does not fix the swinging: that is a controlled move and still needs animating.

## What you get
The game's own ragdoll physics, run without the game, posing your film bodies. Watch `test.mp4` first (stills: `test.jpg`):
one man hit into a wall, one yanked off a ledge by a web.

| File | What it is |
|---|---|
| `throw.sh in.txt out.txt` | Runs one throw. Needs Java, and any checkout of the pack (`REPO=`, the main one by default) |
| `Throw.java` | The runner. Its top comment lists everything `in.txt` can say |
| `limp.py` | Reads `out.txt` and gives the pose, place and turn for `ents.draw` at any time |
| `wall.txt`, `yank.txt` | The two throws in the test |
| `limp_example.py` | The test as a normal scene, to copy from |
| `check.py` | How far the drawn body is from the physics |

## Using it in a shot
1. Write the throw: the body's height, where its feet are, which way it faces, the solid boxes near it, and what hits it.
   Speeds are blocks a second.

       height 1.9                      # 2 x body.size x scale; a townsman's size is .95
       at 0 6 0 90                     # Minecraft degrees: 0 faces +z, -90 faces +x
       box -20 -1 -20 20 0 20          # the ground
       pull 2 14 chest 9 9 0 9         # ticks 2 to 14: a web on the chest, toward (9, 9, 0)
       ticks 90                        # 20 a second

2. `bash throw.sh mine.txt mine.out`
3. In the scene (run with `PYTHONPATH=".;../../ragdoll"` from `teaser/src`, after `. env.sh`):

       L = limp.Limp('../../ragdoll/mine.out')
       E.append(dict(body=b, id=7, **L.at(t - T0, b)))

   It reads from the time alone, so frames can still be drawn in any order.

## Watch out for
- **Leave `life` at 0** (`limp.py` sets it). Otherwise `ents.alive` makes the body breathe and look about.
- **Give it the same boxes as the picture.** It only hits what the text file lists. In the test, the yanked man ends up overlapping
  the wall because that wall isn't in his throw.
- **It always starts from standing straight.** From another pose, blend the first few frames yourself (`stage.mix`; also ease
  `at` and `yaw`, because `limp.py` keeps `yaw` at 0 and puts the whole turn in the `root` bone).
- `hit` also moves the rest of the body, by its last number (0 to 1). Lower means more spin and less travel.
- Nothing moves faster than 50 blocks a second.
- The web `pull` is a simple tug I wrote for this, not the game's web code.
- People only, on `stage.RIG`. The King and animals would need their own mapping.

## How well it's tested
- Both throws ran, and I looked at eight stills. I haven't judged the clip in motion.
- Drawn body against physics, worst case: neck exact, head, shoulders, hips and feet within 0.07 blocks, hands within 0.19 (the
  film body's arms are shaped a little differently). No joint I checked went below the floor.
- Tried on `modern.citizen` only. **Not tried on the slinger** (Court Doublet) or anyone wearing the symbiote.

## Where I'd try it first
Pick from the approved storyboard; don't add shots for it. Good fits: anyone webbed and yanked off their feet, a body hitting a
wall or ledge, and people knocked over by the King. Show Andy one shot before doing more.

## The rest of PR 4510
- **Camera:** the game's cutscenes now have handheld sway, shake on a hit, first-person shots and travelling shots. Your `Cam`
  already does all of these, so there's nothing to copy.
- **Real footage later:** scenes are JSON files, explained in `docs/Cutscenes.md`. `/kingdom scene rehearsal` plays the test scene
  (stand on open ground, in a copy of a world). Nobody has watched the new camera moves in the game yet.
- **Voices:** twelve of Halfblade's recorded lines are in `kingdoms/src/main/resources/assets/jaymoskingdoms/sounds/voice/halfblade/`.
  Vis allows their use. Credit Vis if one goes in a film. Black Reef's rule that only the black and the King speak still stands,
  so none belong in this one.
