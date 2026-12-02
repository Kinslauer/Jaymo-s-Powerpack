# Tempestra 2.0.0 for 26.3 (Jaymo's Powers port)

Source: github.com/SyntaxyBoi/Tempestra, `main` (2.0.0, Stonecutter, active target 1.21.11, Yarn mappings), by Moth.
Licence: CC BY-SA 4.0 (`LICENSE`), kept for this port, which is shared under the same licence with Moth credited.
Andy asked for it on 2026-12-01 (waves thread) beside Living Horizons. Client-only: lightning looks different, nothing
about where it strikes, its damage or fire changes.

## What changed
- Stonecutter comments resolved to the 1.21.11 branch; Yarn names swapped for 26.3's Mojang names.
- Butterfly API is no longer needed: the four math helpers Tempestra used (`Basis3`, `Vecs`, `Scalars`, `Angles`) are
  copied, trimmed, into `moth.tempestra.math` with Butterfly API's MIT notice (`LICENSE-butterfly-api`, also in the jar).
  `TempestraMod` takes its logger and ids from SLF4J and `Identifier` instead of Butterfly's `ModContext`.
- `TempestraClient`: the renderer goes in through `EntityRenderers.register(EntityTypes.LIGHTNING_BOLT, ...)` and the
  bolts are drawn in `LevelRenderEvents.COLLECT_SUBMITS` (was `WorldRenderEvents.END_MAIN`).
- `ClientLightningVisualManager.render`: one `submitCustomGeometry` call with `RenderTypes.lightning()` (the same render
  type the original used) instead of drawing straight into a buffer; the drawing code inside is unchanged.
- `TempestraLightningRenderer`: 26.3's `extractRenderState`/`submit`/`affectedByCulling` in place of
  `updateRenderState`/`render`/`shouldRender`; it still draws nothing itself and only starts the bolt's visual.
- Lightning rods are found by the `#lightning_rods` block tag (26.3 has a lightning rod per copper stage) instead of
  `Blocks.LIGHTNING_ROD`. Cloud height comes from `EnvironmentAttributes.CLOUD_HEIGHT` (was `CLOUD_HEIGHT_VISUAL`).

## Left out
- Nothing from the 1.21.11 build. The 1.20.1/1.21.1 branches aren't needed.

## Not checked
- Built only; not seen in game. Not checked beside Living Horizons' lightning glow or Iris shader packs.
