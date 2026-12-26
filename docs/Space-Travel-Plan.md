# Space travel: how ships fly, more ships, and taking them

Andy (2026-12-26): "what kind of spaceships do we have? the space travel needs improvement", and what bothers him most is
"How flying feels". He asked for ideas from Star Citizen and Elite Dangerous, "Marauders too for boarding". Only ideas are
borrowed: ships, sounds and names are our own.

## What Andy picked (saved 2026-12-26)

| Choice | Pick |
|---|---|
| Feel | Full drift: cut the engine and you keep sliding, so you can turn round and shoot behind you |
| Pace | A fast gear for empty stretches (about five times cruise), dropping out near a world or a fight. Boost kicks in at once |
| View | A much thinner cockpit that leans with the ship; the view key swings out behind, trailing and pulling back on boost |
| Travel | Free: take off, fly into any world you can see, turn back, stop, visit several. The star map only marks the way |
| Landing | By hand, down through the sky onto any spot; the autopilot can still land it |
| New ships | The Dart (one seat, two guns, quick, little fuel), the Mule (slow four-seat hauler, crates, carries a Dart or a wreck), the Wayfarer (walk-around, block-built, round a star engine) |
| Ideas | Wind-up jump, slide key, best turning at half speed, power points, slowing near worlds, jumping together, snares, fuel from the sun, strange signals, parts that come off, calling ahead to dock, escape pods. Not picked: fires and fuses, mapping from orbit |
| Out there | Lasting places (rock belts, wrecks, a raider hideout, trade stops) and trouble that finds you |
| Boarding | Breaching pods both ways, and stepping out on a line |
| Prize | Beat the captain, take the key, keep the ship; raiders can take yours and you hunt them down |
| Others' ships | Raiders in tusked hunters, the Patrol in cutters, Solmere's copper raid ship crossing space |
| Falling worlds | Only land on one and lift people off. No star metal guns on ships |
| Fuel | Paid for lift-off and boost; cruising is free. The return stage is a spare that gets you off a world with a dry tank |

His note: "The new ships are all still tinkerer design, just he made them over the several thousand years he spent in the
future, and distributed them to different factions." So every new ship shows the Tinkerer's hand.

Pods, parts, modules, beacons and charts keep working, and the pod flies the new way too. Both players see the same things
out there. Flying on your own power is unchanged. Reason only (Vanilla+ has no planets).

## Patches

1. **Handling** (`pod/ShipHandling`, `client/.../pod/PodLean`): a ship has a way of its own apart from its nose. Forward is
   the engine, let go to slide, sprint lights the boost at once, back brakes, the slide key (left Alt) holds the slide. The
   nose has weight and turns best at half of cruise; the hull and whoever sits in it lean.
2. **View and sound**: thin cockpit, the view from behind, the wider view and streaks on boost, engine hum, a slider for the lean and shake.
3. **Free flight and landing by hand**, fuel for lift-off and boost, fuel skimmed from the sun.
4. **The fast gear and the wind-up jump** (`pod/ShipJump`, `PodSpace#fly`): engine held on a clear run opens to five times
   cruise and eases off near worlds; the jump key (G) held with the nose on the course winds up and leaps, a ship close by can go
   along, and raiders on the way may snare it.
5. **A shared space** (`pod/SpaceField`, `SpacePlaces`, `SpaceSignals`): one field of rocks, wrecks and raiders for everyone out
   there; places that stay put in the gaps between the worlds' ways round the sun; strange signals. Then the trade stops, built of
   blocks out in deep space, and calling ahead to dock.
6. **The Dart and the Mule**, power points, parts that come off.
7. **Ships for the raiders, the Patrol and Solmere**, and ferrying people off a falling world.
8. **The Wayfarer** (Kingdoms `sailing/StarShips`, `StarEngineBlock`, `StarDesigns`; Powers `pod/Wayfarers`): a ship of blocks with a
   star engine flies in the air by Kingdoms and out in space by the same `PodSpace` as a pod. You're kept by where on her deck you
   stand. Star guns, escape hatches and forty seconds to reach one when her hull goes. The first engine and her plans are in a wreck
   out in space (`SpacePlaces.Kind#DERELICT`); her plans raise her whole. Both ships of blocks are drawn by
   `kingdoms/tools/gen_star_ships.py`.
9. **Breaching pods and taking ships** (`pod/RaidShips`, `pod/SpaceLine`, Kingdoms `sailing/StarCrews`): the raiders' ship comes, is
   battered till she hangs dead, and is boarded by pod, by escape hatch or on a line. Her captain's key turns her lock. She sends
   lit breaching pods at a ship you walk about in; if only raiders are left aboard, she's theirs, and lies by their rock till you
   take her back.

All nine are built, none played.

Left out, and why: a Wayfarer can't dock on a pad or a post (she lies alongside, and you cross on a line), can't mine or strip
wrecks, and won't go into a world with a roof (Cinder); people ferried off a falling world aren't drawn in the seats; a pilot the
Patrol wants is fought, not arrested.
