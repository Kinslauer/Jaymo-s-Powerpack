# Disasterpiece picks: plan

Andy (2026-12-03) linked Disasterpiece (Northwire, All Rights Reserved) and ticked all 35 rows of the pick page
(https://claude.ai/artifact/58NbmQS9ZvqTc3s2DSurDn, db `picks/andy`). Ideas only: our own code, names and art. Nothing is
copied from its jar. Everything is drawn as in-world geometry and particles, so it looks the same with or without a
shader pack (we may not change Complementary, and Andy plays without shaders).

All of it lives in Kingdoms (`com.jaymoskingdoms.disasters` and its client side). One PR per patch, one at a time.

## Patch 1: tornado look and motion
Rows: t-funnel, t-lean, t-wedge, t-buildup, t-skirt, t-spout, t-shadow, t-track, t-through, t-grab.
- `client/disasters/TornadoFunnels`: a solid funnel mesh (two shells, inner dense, outer soft) with a scrolling,
  turning cloud texture, browner at the foot, fading up into the wall cloud; a wall-cloud cone at the top; a dust skirt
  ring at the foot made from the blocks under it; a pale spray column for waterspouts; a soft ground shadow cast away
  from the Sun. Wisps stay, fewer, round the edge.
- `Tornado.topX/topZ`: the top trails the foot on a spring (server and client both run it, synced), so the funnel
  leans, and stretches into a snaking rope as it dies. `Tornado.centre(h)` is the funnel's middle at height h.
- Monster size draws and grabs as a wedge (wide at the foot).
- Touchdown build-up: a tornado starts at negative age; while it gathers, the sky near it closes into a black deck
  (CloudDecks), thunder rolls, then the funnel comes down.
- Steady track with the storm (barely any weave), hooking left over its last minute.
- Its foot follows the land under trees and houses, not their tops.
- Its grab is measured from `centre(h)` with `radiusAt(h)`, so it pulls you across the width you see.

## Patch 2: tornado damage
Rows: t-scale, t-scour, t-debris, t-proof, t-hunt, t-firenado.
- `Tornado.ef` 0..5 (rolled by size; hurricanes and a Blood Moon lift it): width, life, what it tears (fences and
  leaves at EF0 up to stone and the ground at EF5).
- Scoured path: grass to dirt, crops flattened, trees snapped mid-trunk and stripped (Trees), from EF3.
- Heavier debris through `BlockBudget`; `jaymoskingdoms:storm_proof` block tag that tornadoes and quakes skip.
- A slight lean of its track toward herds and settlements inside its storm.
- Fire whirl: a small burning whirl off big wildfires in wind; throws burning blocks.

## Patch 3: earthquakes
Rows: q-jolt, q-after, q-unzip, q-floor, q-mud, q-collapse, q-world, q-soft.
- A sharp jolt a few seconds before the main shaking (animals bolt first); aftershocks from magnitude 3.
- Cracks that run across the ground over seconds and widen with magnitude; magnitude 5 opens a ravine. Lake and sea
  floors crack, and a lake over a crack drains.
- Mud kind of slide in `Avalanches` on wet ground.
- Quakes bring down badly braced building parts through `Collapse` (beams hold).
- World shake: lanterns and bells swing and ring, frames and shelves drop things, cauldrons slop, the view rolls.
- Soft ground by water: you sink, and builds on sand go first.

## Patch 4: warnings and villagers
Rows: w-bell, w-horn, w-signs, w-nochat, n-cellar, n-open, n-missing, n-chaser.
- Storm bell also rings for foretold quakes and waves; a dye picks the kind.
- Town storm horn when a funnel is near a keep with a bell.
- Tornado signs: green sky, hail burst, hush, then the roar.
- No touchdown chat line.
- Storm cellars built in villages; folk run to them, a guard holds the hatch.
- Quakes send folk outdoors, away from walls.
- Thrown-and-missing relief quest after a tornado; scattered goods; lost animals.
- Storm chaser wanderer NPC.

## Patch 5: shockwave, plants, dust
Rows: x-wave, x-bend, x-gaps.
- A ring you can watch roll out from meteors, volcanoes and the biggest blasts; flash and ringing ears in the open.
- Plants lean toward a funnel and away from blasts (our own sway, no shader); the same sway shakes trees in a quake
  (q-world's tree sway, moved here from patch 3).
- Disaster dust and smoke stop at walls and come in through gaps.
