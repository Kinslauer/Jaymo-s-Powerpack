# nanite body, part 2 - your real skin once a change settles, solid forms, energy shown by light

## What

- **Your real skin at rest.** Standing as yourself with nothing of the nanites at work, you're drawn as your real skin, clothes, hair and armour, not cubes, in third person and in your own first-person arm. Cubes show only while you change: a cloud forming or unforming, a hit knocking cubes loose, absorbing, a skin copy running down you, the chameleon, a decoy splitting off, slipping through gaps.
- **The skin closes over a change.** When a change ends, a bright band runs up the body over half a second and the gaps between the cubes close behind it. Then the real skin takes over.
- **Powers at work stay seamless.** A nano tool, the grapple or grab arm, or a kinetic charge on a settled body is drawn as cubes with no gaps, so it reads as one surface. Suited up keeps the suit's own look.
- **Solid forms.** Once a cube locks into its place in a form (ball, wall, bridge, boat, glider, cushion, squeeze, climb, the letters), it grows over a quarter second until it meets its neighbours. A finished form is a solid shape in your colours, with no shimmer. Cubes still on their way show as cubes. The scout swarm, a body falling apart and a thinned-out decoy stay loose clouds.
- **Copies are the real thing.** A decoy, once it has filled in, is drawn as the real figure. Finished person, mob and block copies were already drawn as the real thing.
- **No energy bar.** Energy is shown by light: your nanites' glow dims as the pool runs down and stutters when it's nearly out. Below 15%, your skin slips to cubes for a few ticks every couple of seconds. Energy is now synced to everyone nearby, so they see it too. Guide and tooltip text is updated to match.
- Running as yourself kicks up the game's own sprint dust, not nanite grains.

## Where

`client/power/nanite`: `cloud/PlayerFrame` (`realSkin`, `openScale`, `settleSkin`, `detail`), `NanoLook.atRest`/`energy`, `look/BodyGlow` (`energyLight`, `slipping`, `fusing`), `cloud/CubeCloud` (`fused`, `FUSE_TIME`, `energyLight`), and the avatar, living-entity, equipment and sprint-dust mixins. `look/EnergyHud` is removed. `power/nanite/form/NanoAttachments.ENERGY` now syncs to all.

## Not done yet

The 18 in-game tests get their own PR at the end, because they need a client test run in CI.

Built (gradlew build passes). Not played.
