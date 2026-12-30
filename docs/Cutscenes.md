# Cutscenes

Andy (2026-12-28): "Can we build a reliable in game cutscene engine for things like this, so your character can act things
out without your direct input, and there are scripted scenes that play out reliably because of?"

A cutscene is a story scene (`StoryScenes`, `data/jaymoskingdoms/story_scenes/<id>.json`) whose nodes are **acted out**: a
node's `play` is a list of cues, run by `Staging` on the server's clock. Your own body is one of the cast. The words, the
choices, the letterbox and the box they're spoken in are the story scene's own, so a scene can go from acting to a choice
and back. Try one in a copy of a world with `/kingdom scene rehearsal` (stand on open ground).

## Why it plays the same every time

What went wrong in the scenes we had, and what the engine does instead:

| Before | Now |
|---|---|
| People walked by pathfinding while lines and shots ran on fixed delays, so a late walker missed their own line. | Each way is worked out whole before the piece begins (`SceneRoute`), and where someone is depends on the clock alone (`SceneTrack`). |
| A villager's own mind could drop the walk or turn away. | The cast's AI doesn't run while they're on (`SceneHoldMixin`). It's kept in memory only: nothing is left frozen in a save. |
| Someone who was dead or not loaded was skipped without a word. | A stand-in under their name plays them, and is gone after. |
| A blocked path left them standing. | A dark moment, and they're on their mark. |
| You could walk out of the shot, or be hit in it. | Your game walks your body along the same track; nobody on the stage can be hurt or gone for. |
| Skipping or leaving lost what the scene was meant to do. | Skipping ends the piece just where it would have ended, with everything that lasts done. |
| A shot could be filmed from inside a wall, or through a passer-by. | A shot without room is taken from higher, then nearer; strangers in the lens and monsters aren't drawn. |

A left or right click (or Esc) while a piece is acting skips it. When a scene ends, skipped or not, the camera glides back
into your eyes over 14 ticks instead of cutting, and your own body isn't drawn while the camera is that close (Andy
2026-12-30, for the guided first hour; it holds for every acted scene).

A scene that can't begin (you're down, asleep, in another scene) says so by returning false, and changes nothing. One broken
off because you left the game is told as unfinished, and a tale plays it again.

## A scene's file

```json
{
  "speaker": "<lang key>", "color": "D8C090", "start": "open",
  "marks": { "gate": { "ahead": 4, "side": -2, "face": 180 } },
  "cast": { "you": { "at": "here" }, "reeve": { "at": "gate", "name": "<lang key>" } },
  "nodes": { "open": { "play": [ ... ], "by": "reeve", "say": "<lang key>", "replies": [ ... ] } }
}
```

- **`marks`**: spots measured from the middle of the stage, in blocks `ahead`, to the right (`side`) and `up`; `face` turns
  whoever stands there (degrees from ahead). Each is put on the ground that's there.
- **`cast`**: the roles. `you` is the player, `ally` a second one. `at`: the mark they're on when the first dark moment
  lifts. For a stand-in: `name`, `type` (an entity id; left out, a villager), `female`, `child`, `head`, `holds`. `maybe`: the scene
  does without them if they aren't there.
- **A node**: `play` first, then its `say`, `replies`, `ask` or `rite`, then `next` or `end`. `by`: who says it. `names`: roles
  whose names fill `%s` in it. `both`: with two players, both must choose the same; if they don't, `torn` is where it goes.
  `outcome`: a code hook. `result`: how the scene came out.

## Cues

Each begins when the one before it is done. `wait` (ticks, may be negative) moves that; `together` begins it with the one
before; `after_all` once everything so far is done; `at_tick` at a moment of its own.

| `do` | takes | |
|---|---|---|
| `walk` | `who`, `to`, `pace`, `near`, `face`, `ticks` | To a mark or a role (`near` blocks short of them). `pace`: `walk`, `run`, `creep`. |
| `leave` | `who`, `to` | Walks off, and is out of the scene. |
| `put` | `who`, `to` | Stood there at once: behind a `dark`, or a cut. |
| `face` | `who`, `at` | Turns to a mark, a role, `ahead` or `away`. |
| `say` | `who`, `line`, `names`, `gesture`, `still`, `ticks` | A line, up as long as it takes to read. Hands move with it unless `still`. |
| `act` | `who`, `pose`, `ticks` | `kneel`, `break_down`, `sit`, `fall`, `raise`, `guard`, `hold_out`, `hand_on_shoulder` and `hang_head` last until `rest`; `strike`, `stagger`, `push`, `bow`, `beckon` are over by themselves; and every talking gesture (`Chats.Emote`). |
| `rest` | `who` | Stands easy. |
| `strike` | `who`, `at`, `guarded`, `misses` | A blow, and how it's taken. Nobody is really hurt. |
| `hold` | `who`, `item` | Something in hand (`none`: nothing; empty: what they had). Never a player's. |
| `shot` | `kind`, `on`, `with`, `from`, `out`, `glide` | The camera: `two`, `over`, `close`, `wide`, `low`, `high`, `track`, `back`, `sky` (low behind `on`, up where they look), `still` (from a mark), `eyes` (out of `on`'s own eyes, at `with` if given; they aren't drawn). |
| `shot`, `kind` `path` | `on`, `through`, `up`, `up_to`, `time` | The camera travels through the marks in `through` in `time` ticks (60), from `up` blocks over the first to `up_to` over the last, turned to `on`. |
| `shake` | `strength`, `ticks` | Shakes the camera (0.6 is a landed blow, 1 a great one). A `strike` that lands does it by itself. |
| `dark`, `pause` | `ticks` | `dark` with `through`: what follows begins in the middle of it. |
| `sound`, `particles` | `at`, ... | |
| `outcome` | `run` | A code hook, done whether the piece is watched or skipped. |

The camera keeps Andy's rules by itself: every shot from one side of the line between the two in it, whoever it's on off
the middle of the frame, no change of the field of view. Shots near people sway a little, as if held in a hand. Reduced motion
stops the sway, the shakes and the travelling (a path is then its first and its last view), and the shake strength setting scales the rest.

The eyes, the path, the sway and the shake are from Vis's mod Halfblade, used with permission (`licenses/halfblade`).

## In a tale

```json
"truth": { "do": "cutscene", "play": "hill_truth", "at": "hill", "near": 8, "cast": { "reeve": "giver" },
           "then": { "?cut=told": "told", "?": "kept" } }
```

`TaleCutscenes` begins it when the player comes near and isn't fighting or talking. Whoever shares the tale and is close by
is in it. The scene's `result` is the condition `cut=...` for the steps after.

- `after`: seconds the step waits once it's open before the scene begins (the first hour's waking scene waits out the
  eyelids).
- `toward`: another place; the stage faces from `at` to it, so a scene's marks stay right however a written start was
  turned when it was raised.
- `who`: whom the step is about, as for any step: someone marked `late` in the tale's cast is set out for it.
- Someone in `cast` who isn't there yet (not set out, or dead) is waited for up to 10 seconds before a stand-in plays them.
- It doesn't begin while a place's entrance film is playing for the player, and the film doesn't offer itself while a
  scene is playing. A cast part's `name` overrides a real person's own name on the stage, so leave it out for tale people.
- The one who speaks is named as they are in play: a player by their character's name, never the account name.
- `toward` can also be two places, `["yard", "gate"]`: the stage faces along the line from the first to the second, so a
  stage set at a third place (the ring) still faces as the build does.
- `ride_to` (a place) and `ride_with` (one of the tale's people): when the scene ends, you're set down that far along,
  40 blocks short of the place, with them beside you. End the scene in a `dark` so the ride is the time it was dark; the
  camera cuts home instead of gliding when you're further than 32 blocks from where the last shot was.
- A lesson step's `show` is the same kind of object (`play`, `at`, `toward`, `cast`): the scene the one teaching plays to
  show you how, after three misses (`LessonSteps`).

## From code

`StoryScenes.play(players, id, middle, yaw, cast, ended)`; hooks with `StoryScenes.outcome(name, ...)`.

## Checks

`python3 tools/story_scene_check.py` (run by `tale_check.py` and the PR checks) finds a mark, role, pose, shot, line or node
that isn't there. `CutsceneTests` plays scenes on the test server.
