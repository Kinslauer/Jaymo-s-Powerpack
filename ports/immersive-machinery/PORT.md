# Immersive Machinery 0.2.3 for 26.3 Fabric (Jaymo's Powers port)

Source: github.com/Luke100000/ImmersiveMachinery, branch `26.2` at 5e1f685 (0.2.3, its 26.2 build,
common/fabric/neoforge layout), by Conczin (Luke100000). Official page:
https://www.curseforge.com/minecraft/mc-mods/immersive-machinery

Licence: GPL-3.0 (`LICENSE`, also in the jar; its `fabric.mod.json` says GPL-3.0-only). The port keeps that licence and
its name, Immersive Machinery, and credits Conczin. Andy has Conczin's permission to port his mods (2026-12-23). This folder
only makes his mod run on 26.3. How the pack plays it lives in Jaymo's Kingdoms (`MachineryCompat`: steam towns sell the
tunnel digger, keep a storehouse bee and a field sheep; Tideborn havens sell the copperfin; cave-ins over the tunnels) and
in Jaymo's Powers (the iron drill forged at the Tool Station; the cave-ins themselves).

It is built on Immersive Aircraft: it compiles against our 26.3 port of it (`ports/immersive-aircraft`, built first by
the root build's `buildImmersiveAircraft`) and needs it in the game, as upstream does.

## Sounds
Its sounds come from freesound.org (`licences.txt`, also in the jar as `SOUNDS_immersive-machinery.txt`). All are CC0
but one: the tunnel digger's sound uses freesound.org sound 555048 by **GregorQuendel**
(https://freesound.org/people/GregorQuendel/sounds/555048/), licensed CC BY 4.0
(https://creativecommons.org/licenses/by/4.0/). Credit to GregorQuendel; it may have been cut or mixed for the mod.

## What changed
- **Build**: one Fabric Loom project (`build.gradle`) compiles upstream's `common/` and `fabric/` folders together, as
  the Immersive Aircraft port does. Minecraft 26.3, loader 0.20.1, Fabric API 0.169.0+26.3, Java 25. Upstream's Gradle
  files, its `neoforge/` module and `hotswap-agent.properties` are left out. Immersive Aircraft is compiled against
  only (our port's jar).
- **26.3 API changes**:
  - Input moved from GLFW to SDL: its one key (the tunnel digger's drill, H) uses `InputConstants.KEY_H`, and
    `InputConstants.Type.KEYSYM` is `KEYBOARD` (`KeyBindings`).
  - `Util.getPlatform().openUri` is gone: the bamboo bee screen's help button opens its wiki page through
    `ConfirmLinkScreen.confirmLinkNow` (the game asks before opening a link).
- **fabric.mod.json**: its Minecraft, loader and Java depends are written out (`~26.3`, `>=0.19.5`, `>=25`)
  instead of filled in at build time, so the pack's mod check can read them.
- **Data**: its recipes, advancement and tags already match 26.3; nothing changed. Its mixins were checked by name
  against the 26.3 jar (`Entity.isEyeInFluid`, `LocalPlayer.getWaterVision`, `SubmitNodeCollection.submitCustomGeometry`
  and its `waterMask` phase).

## Sending it back to Conczin
Both code changes are plain 26.3 fixes and carry over as they are to a 26.3 branch of his repository.

## Not checked
- Started in a development client (2026-12-24), with every mixin applied and each machine ridden once on the ground in third person.
- Not seen: the machines working, their rendering and screens, the copperfin's water mask and sonar.
