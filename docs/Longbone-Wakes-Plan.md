# Longbone wakes (plan)

Andy, 2026-12-30: "Can we use the mechanics and framing from this mod for our living planet? the one where we land on *something* our end is
already upgraded, and the whole planet is involved with the cinematic." The mod is **The End Update** by Vis ("we have the same permissions
from vis": `licenses/end-update/PERMISSION.md`). First drafted for Ommer; Andy then asked for "a planet made of something dead, like a
dragon's bones protruding", and settled on **Longbone**, on the Far Shore ("yes longbone!").

## Settled by Andy
1. Longbone. Everyone takes it for dead. It's in pain, and never the enemy.
2. A mixed crew, names picked by Andy: **Wendle** (tinkerer, leads the dig, and is wrong), **Lathe** (android, works out that it's a pulse),
   **Tatter** (Bio-built, feels its pain first), **Kerrec** (Warrior-born scholar, first to say stop).
3. Ommer keeps its secret, and may get a story of its own later.
4. It happens once in a world, with everybody there, and there's a way to live it again.
5. Start with the landing, the camp, the slow breathing, the click and the eye. No moving land yet.
6. The effects and soundtrack of the Fable version of the mod go in too.
7. Wendle and Tatter are men, Lathe and Kerrec women.
8. The run starts when you help Wendle haul on the broken bit and Longbone flinches. It ends at the next big rib south, with the crew already
   holding on: ribs don't move, so bone is safe. ("Those are good", 2026-12-30.)

## Steps

| # | Step | State |
|---|---|---|
| **1** | The dig, the breathing hill, the click, the eye, talk before and after, the replay | Built, not played |
| 2 | Moving land on a small test piece: two players stand on it and turn with it | Built (`farshore/land/`, ops: `/movingland`), ridden by pigs in game tests; no player on it yet |
| 3 | The run along its back, ahead of a swell in the ground | Built, not played (`wakes/LongboneRun`, `ShoreSwell`): Wendle asks for help, it flinches, and you run to the big rib |
| 4 | The hand: it closes round you to keep the rocks off, and what lived in the wound comes | |
| 5 | The splinter: Wendle's broken bit, got out with Longbone's help | |
| 6 | From space: the whole world turns over | |
| 7 | After: who was there is remembered; the crew stay or go | |

Step 1 leaves the hook for the rest: the drill's bit snapped off in it, and Wendle won't go home till it's out.

## How step 1 works
- **The place** (`farshore/wakes/LongboneDig`): camp at 44, -192, the eye 40 blocks east of it in a hill of its own. It's part of the land, so
  new worlds have it. A Longbone that was already made gets it laid once nobody is within 64 blocks, and only if the ground there is untouched.
- **What starts it:** telling Wendle to go on drilling, or walking right up to the hill.
- **The scene** (`story_scenes/longbone_wakes.json`): the ground gives at tick 133, everything stops, everyone turns, the lids part 35 ticks
  later. The eye's own clock and the scene's are held together by a game test.
- **Afterwards** the eye opens for whoever comes near, and shuts for half a minute if it's hit. Lathe takes you back through it.
- **Ops:** `/farshore dig wake`, `forget`, `lay`.

## How step 3 works
- **What starts it:** once it has woken, Wendle has "I'll help you get it out." The four go round the big rib with the cable; you watch the drill.
- **The run** (`wakes/LongboneRun`): the bit moves an arm's length, it hurts, and a swell 5 blocks high comes south from under the camp, a little
  slower than a sprint. It's about 150 blocks from the drill to the rib. The smaller rib on the way is safe too, but it isn't the end.
- **Caught:** it throws you, and you start again at the camp's edge with a new swell behind you and a longer lead: a walk will do it.
- **Together:** each runner is judged by the swell behind them, so nobody waits. Once one makes it, it has happened for the whole world.
- **Afterwards** everyone has something new to say, and Lathe takes you back through the run. The bit is still in there: that's step 5.
- **Flying or jumping over it** isn't stopped. Somebody who can fly isn't in any danger from the ground.
- **Ops:** `/farshore dig run` (the whole of it, from the dig), `swell` and `chase` (one swell, on any bare hide).

## What was taken from the mod, and what wasn't
- Taken: four pieces of music (Longbone, Lastlight, fights out there, the waking), 23 sounds, the screen ripple, the drop and click, and how
  it films something huge with small people in front.
- Left out: its fog, bloom, black hole, lights, mirror and final grade. They're a renderer of their own, and would fight Iris and our own lensing.
- Our rule that cutscenes never change FOV stands, so its zooms became camera moves.

## In the lore
**The dig on Longbone** (new) (Claude's placement for Andy's living-planet ask, 2026-12-30). Four people came to the Far Shore from home, with
a drill and a great many biscuits, because Wendle had worked out what the marrow of a rib that size would be worth. Lathe came to keep the
count, Tatter to carry, and Kerrec because somebody had said there were bones. They had been drilling for nine days when the hill behind the
camp opened its eye. Nobody has worked out what to say to it. The end of Wendle's drill is still in there.

Andy approved it as written on 2026-12-30. It stands in the live vault's `Lore.md`.

## Confirmed and not checked
- **Confirmed:** what the game tests cover (`LongboneDigTests`, `CutsceneTests.longboneWakesPlaysToItsEnd`): the land's shape on four seeds, the
  camp's structure, the eye's timing, everyone's words, the scene from start to end with stand-ins.
- **Not checked:** how any of it looks, sounds or feels in the game, the camera shots, the ripple on a real screen or with Iris, the music's
  loudness, the late laying in a real old world, or two players in the scene together.
