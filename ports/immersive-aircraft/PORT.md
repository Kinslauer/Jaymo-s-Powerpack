# Immersive Aircraft 1.7.0 for 26.3 Fabric (Jaymo's Powers port)

Source: github.com/Luke100000/ImmersiveAircraft, branch `26.2` at ca215f5 (1.7.0, its 26.2 build, Architectury-style
common/fabric/neoforge layout), by Conczin (Luke100000). Official page:
https://www.curseforge.com/minecraft/mc-mods/immersive-aircraft

Licence: GPL-3.0-only (`LICENSE`, also in the jar). The port stays GPL-3.0-only, keeps its name, Immersive Aircraft, and
credits Conczin. Andy has Conczin's permission to port his mods (2026-12-23), and picked on the Immersive mods picks page
(row r1): "Port it to 26.3 as its own jar in ports/, keeping its name and Conczin's credit, like Ancient Remnants and
Dynamic Waters. Everything we change sits in a Kingdoms compat layer, and we switch to his jar once he releases for
26.3". So this folder only makes his mod run on 26.3; how the pack plays it (no biplane, iron parts from Tinkers and the
steam towns, coke, the bombs, where it may fly) is in Jaymo's Kingdoms and Jaymo's Powers, not here.

## What changed
- **Build**: one Fabric Loom project (`build.gradle`) compiles upstream's `common/` and `fabric/` folders together, as
  the Ancient Remnants port does. The folders keep upstream's layout so the work can go back as a pull request.
  Minecraft 26.3, loader 0.20.1, Fabric API 0.169.0+26.3, Java 25. Upstream's Gradle files, its `neoforge/` module and
  its `wiki/` are left out. The optional mods it talks to are compiled against only: Mod Menu, Cloth Config, JEI, REI
  (with Cloth's basic-math), Controlify 3.5.3 for 26.3, and the 26.2 jars of Controllable and MidnightControls (neither
  has a 26.3 build; their hooks only run if the mod is there). MidnightControls' gamepad constants come from LWJGL's
  GLFW jar at compile time only.
- **26.3 API changes**:
  - Input moved from GLFW to SDL: the default keys, the seat keys (Ctrl + 1-9) and the press/release/repeat checks use
    `InputConstants` (`KeyBindings`, `MultiKeyMapping`, `KeyboardHandlerMixin`); `InputConstants.Type.KEYSYM` is
    `KEYBOARD`, and `InputConstants.isKeyDown` no longer takes the window.
  - `PoseStack.mulPose(Quaternionf)` is `rotate(Quaternionf)` (every renderer, the camera and the rider pose mixin).
  - `InterpolationHandler` is an interface held by `Entity`: `VehicleEntity` makes its own with
    `createInterpolationHandler()` (`LinearInterpolationHandler`, the same 10 steps), and reads the target position
    through `target()`.
  - `VertexConsumer.setUv3` (a third texture set) is accepted and ignored by `DeferredRenderBuffer`.
  - `EntityRenderer.shouldRender` takes the partial tick.
  - Furnace fuel is the `COOKING_FUEL` item component (`FuelValues` is gone): `CobaltFuelRegistryImpl` reads it,
    working out a burn time that isn't a constant with a furnace-like loot context.
- **Data**: its recipes and advancements already match 26.3; nothing changed.
- `fabric.mod.json`: needs Minecraft 26.3, and breaks Controlify 4 (a new API its Controlify support doesn't know) as
  well as Controlify before 3.5.

## Sending it back to Conczin
Every change above is a plain 26.3 fix and carries over as it is to a 26.3 branch of his repository.

## Not checked
- Started in a development client (2026-12-24), with every mixin applied and each aircraft ridden once on the ground in third person.
  Checking mixins by name alone let through one whose method had lost its argument in 26.3 (`GameRendererMixin`), which
  crashed every client at start-up: run the client after changing one.
- Not seen: the aircraft flying, the controls and the seat keys, controller support, shaders.
