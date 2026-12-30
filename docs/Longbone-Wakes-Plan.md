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
| 4 | The hand: it closes round you to keep the rocks off, and what lived in the wound comes | Built, not played (`wakes/LongboneShelter`, `land/LandHand`) |
| 5 | The splinter: Wendle's broken bit, got out with Longbone's help | Built, not played (`wakes/LongboneSplinter`, `wakes/LongboneBit`) |
| 6 | From space: the whole world turns over | Built, not played (`wakes/LongboneTurn`, client `LongboneTurnSky`) |
| 7 | After: who was there is remembered; the crew stay or go | Built, not played (`wakes/LongboneBook`, `LongboneCrew.left`) |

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

## How step 4 works
Andy settled that the hand closes round you, keeps the rocks off, and that what lived in the wound comes. The rest here is Claude's choice, for Andy
to change once it's played.
- **What starts it:** hauling didn't work ("I think it has to be let"), so after the run Tatter, who can feel it, will ask it to let go. You stand with
  them on the bare ground south of the drill; the other three wait on the nearest rib.
- **The rocks:** it lets go of the bit, and what was shut in behind it is thrown up out of the wound. They fall on the hand and all about it, for as
  long as the fight lasts. Outside, each does 14 damage, and a ring shows where one near you will land. They break no blocks.
- **The hand** is hide, not bone: bone doesn't move, and everybody has been told so. Four fingers on the wound's side, a thumb across from them.
- **What lived in there** is the Gorgeticks Longbone already has. They come up between the fingers three times, and the last time there's an old
  one, half as big again. When it's nearly done for, Longbone puts a finger on it.
- **Dying** is as anywhere else. If nobody's left, the hand goes under and Tatter can ask again.
- **Kept for the world** once it has opened; Tatter takes you back through it. The bit is loose, and still in there: that's step 5.
- **Ops:** `/farshore dig hand`, from the dig.

## How step 5 works
Andy settled that the bit comes out with Longbone's help. The rest here is Claude's choice, for Andy to change once it's played.
- **What starts it:** after the hand, Wendle says how it's to be done, and everybody takes hold of a cable that runs over the top of the tower.
- **The haul:** crouch by the cable while it breathes out (about 2.5 seconds), stand easy while it breathes in (about 3). Lathe calls each over the
  hotbar. Hauled in time it's about five breaths. Hauled on the way in, it hurts and slips back a little; nobody can be hurt or fail.
- **The last of it:** Wendle said it "has to be let". Everybody lets go, and it pushes the bit out on a heartbeat two minutes early.
- **What's left:** the sore closes, and the bit hangs in the tower where the shaft was. The drill can't run again.
- **What it leads to:** Longbone wants to turn over, and is waiting till nobody's standing on it. That's step 6.
- **Kept for the world**; Wendle takes you back through it. **Ops:** `/farshore dig splinter`, from the dig.

## How step 6 works
Andy settled that the whole world turns over, seen from space. The rest here is Claude's choice, for Andy to change once it's played.
- **What starts it:** the bit is out and nobody is on Longbone. Anyone in deep space 220 to 1,900 blocks off its face hears its heart, and Tatter
  calls to them to turn round. It starts once somebody has looked at it for a second: you come off a world facing away from it, and would miss it.
- **One friend still down there** holds it up. That's meant: it won't move with anyone on it.
- **What's seen** is worked out by each player's game from when it began, so everybody sees the same, and it's no cutscene: you can fly on.
- **The great eye** comes round to face whoever looked back first; its pupil turns to each player. The eye at the camp is a small one, then.
- **The crew** come up behind you in Wendle's pod, out of sight, and are heard through a speaker Lathe gives you.
- **What's left:** the shut eye on its face, and the sun on the other side of the sky. The land isn't changed.
- **Kept for the world**; Tatter asks it to do it again, the next time everybody's off it. **Ops:** `/farshore dig turn`, from anywhere, in creative.

## How step 7 works
Andy settled that who was there is remembered, and that the crew stay or go. The rest here is Claude's choice, for Andy to change once it's played.
- **Who was there:** each part marks whoever took part the first time. A replay marks nobody, but the turning over is real each time, so somebody
  who joins the server late can still be there for that.
- **Kerrec's book** is given once it has turned over: five short pages of what happened, and the names after each.
- **What Longbone does about it:** its hide gives under them when they fall, and the camp's eye, asleep, opens for them alone.
- **Stay or go** is the players' to say, not ours. Wendle asks. Told to go, he and Lathe are gone the next time nobody's within 130 blocks. Kerrec can
  ask them back, so nobody is stuck with somebody else's answer. Replays put them back in their places for as long as one lasts.
- **Ops:** `/farshore dig forget` clears all of it.

## What was taken from the mod, and what wasn't
- Taken: four pieces of music (Longbone, Lastlight, fights out there, the waking), 26 sounds, the screen ripple, the drop and click, and how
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
- **Confirmed for step 4** (`LandHandTests`, `LongboneShelterTests`): shut, it's a roof with a way in at every gap; it pushes pigs aside and never
  comes up through one; no rock touches anything under it; the ground for it is bare on four seeds; and it plays from the asking to the opening.
- **Confirmed for step 5** (`LongboneSplinterTests`): the cable and everybody's places are clear of the camp; hauled at the wrong time the bit slips
  back, in time it comes, and the last of it comes only once they've let go; the sore closes, and one bit hangs there.
- **Confirmed for step 6** (`LongboneTurnTests`): with backs turned it waits, once looked at it goes, it ends just half a turn on without a jump,
  and the eye is on whoever looked. The drawing itself was looked at in stills from 220, 420 and 1,000 blocks, made outside the game.
- **Confirmed for step 7** (`LongboneBookTests`): names go in once done and not before, a copy has them, hide gives for them and bone doesn't, and
  only Wendle and Lathe can go. The real crew leaving and coming back needs Kingdoms and MCA, and hasn't been run.
- **Not checked:** how any of it looks, sounds or feels in the game, the camera shots, the ripple on a real screen or with Iris, the music's
  loudness, the late laying in a real old world, or two players in the scene together.
