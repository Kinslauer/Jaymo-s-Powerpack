# Ragdoll Deaths port: plan

Source: Ragdoll Deaths 1.2.2 and Frostfleee Library Modules (Frostfleee, MIT, github.com/Frostfleee). Ported into
Jaymo's Kitchen's ragdolls (kitchen/src/main/java/com/jaymoskitchen/ragdoll) with the MIT notice; the jar itself is not
shipped (its client-only bodies would double our lasting corpses).

Andy's picks (2026-12-10, picks page db picks/andy): engine-port, rigs-measured, rigs-geo, sleep-crowds, reflexes,
twitches, death-blow, knees, riders, blast-walls, surfaces, pistons, fluids, impacts, elytra, skel-apart, rods, scorch,
hold-scroll. Not picked: engine-ours, shulker, outline, death-cam. Andy, same day: "keep the blast throws" (explosions
throw dead bodies far, ~35 blocks at the centre, walls block; melee and crushing blows stay under the knockback caps).

One PR per patch, Kitchen only, one at a time.

1. **Engine** (engine-port, sleep-crowds): the rigid-box solver (physics/), our four rig shapes as boxes and joints
   (RigidParts), RagdollBody runs it while a body is free; held, dragged, pinned, keeling-over and slumped bodies keep
   the point physics. Dead bodies topple; drowned people turn face down.
2. **Rigs** (rigs-measured, rigs-geo): measured part boxes for vanilla mobs (rigs.json, patch 2).
2b. **Modded and GeckoLib rigs**: our server has no models, so the first client to draw a mob nobody measured reads
   its model (game parts at rest, GeckoLib bones straightened) and sends the measurement; the server checks it, keeps it
   in config/jaymoskitchen/learned_rigs.txt and hands it to every client. Babies use the grown body, smaller.
3. **The fall** (reflexes, twitches, death-blow, riders): fall reflexes, fading twitches, the killing blow landing
   on the part struck, riders thrown off with their mount.
3b. **Knees and elbows** (knees): each arm and leg split at the middle into two boxes on a hinge (knees bend forward,
   elbows back, up to 89°). The rig keeps its points; the snapshot carries each limb's bend, and the client cuts the
   model's limb (and sleeve or armour on it) in two with LimbSplitter. Humanoid bodies only; four-legged mobs keep
   straight legs.
4. **World contact** (surfaces, pistons, blast-walls, fluids, impacts, elytra): ice, slime, webs and powder snow; pistons;
   far blast throws with walls blocking (BlastThrows; the dead only, the living keep the caps); part-by-part floating
   with currents and bubble columns; landing sounds and dust. Elytra left for later: corpses don't draw a worn elytra
   at all yet, and limp players' wings already turn with the whole model.
5. **Special bodies** (skel-apart, rods, scorch, hold-scroll): a skeleton comes apart (every part off, ribs, spine and
   bones thrown) only on a crushing blow (a mace smash, or 8+ from a blunt weapon) or a blast, dying or lying; a gentle
   death falls whole, no more skull and arms loose at death. A blaze's twelve rods and a breeze's three fall from their
   rings and roll out (RodFall); the loot rods are real items among them, the rest crumble; the body is drawn without
   them. Lava scorches only the parts under it (Scorch: head, arms, legs, trunk, painted charcoal by Dressed with a
   darker ring); only the trunk going under burns the body away. Scroll while dragging holds the body out in front,
   1 to 3 blocks, short of walls (HoldScroll payload). Armour isn't scorched: it's drawn by its own layer.

Checks: tools/ragdoll_sim (RagdollSimCheck, RagdollRealismCheck) after each patch, then the Kitchen build.
