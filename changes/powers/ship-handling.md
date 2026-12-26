# Pods drift, lean and kick (space travel, part 1)
- **Drift**: a pod now has a way of its own apart from its nose. Hold forward for the engine; let go and it keeps sliding, so
  you can turn round and shoot behind you. Back brakes to a dead stop. A new slide key (left Alt, rebindable, "Ship slide")
  holds the slide with the engine key still down.
- **Weight**: the nose swings up to speed and eases onto where you look, quickest at about half of cruise and slowest flat
  out. The pod tilts up and down with its nose and leans into turns, with whoever sits in it, for everyone watching too.
- **Boost lights at once**, with a roar and a shove: about full speed in a quarter of a second instead of two. It takes a
  little of the boost bar to light. Let go of everything after it and the extra speed fades over about ten seconds.
- **On the glass**: a ring where the nose points, a cross where you're sliding, and "engine off" by the speed bar.
- The climb flies the same way, except that the air ends a slide sooner. Autopilot, the Maw, throws, docking, stripping a
  wreck and raiders' aim all go by the new way of flying; another world's air now glances you off instead of turning you.
- Before, a pod cruised by itself with no key held: now it takes forward (or the autopilot).
- `pod/ShipHandling` (the numbers, no Minecraft in it, run on its own to tune), `PodSpace`, `PodClimb`, `PodEntity#tilt`,
  `client/.../pod/PodLean`, `FlightClient`. Plan and Andy's picks: `docs/Space-Travel-Plan.md`.
- Built; not played.
