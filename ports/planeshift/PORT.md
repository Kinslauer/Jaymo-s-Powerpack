# Planeshift, patched

Original: Planeshift 1.1.1 by Codx, CurseForge project 1714620, file 9083764 (`upstream.jar`, unchanged). Licence CC0-1.0
(`LICENSE_planeshift` in the jar); source at github.com/Codx-org/Planeshift. One Dimension needs it for its stacked worlds.

## What changed

Only `codx/planeshift/mixin/BucketSideMixin.class` and the version in `fabric.mod.json` (`1.1.1+jaymo.1`). Every other
entry is byte for byte the upstream jar's.

`BucketSideMixin` wraps `BucketItem.emptyContents(LivingEntity, Level, BlockPos, BlockHitResult)` so a bucket emptied
by a player reaching through a plane lands on the far side. It looked up `entity.getUUID()` first, but the game passes
no entity and no hit when a dispenser empties a bucket (`DispenseItemBehavior`), so any dispenser holding a water or
lava bucket crashed the server ("Exception ticking world", NullPointerException; Deck, 2026-12-06, twice, the second 74
seconds after a restart). Now a bucket emptied with no entity or no hit is emptied as the game would. Everything a
player does with a bucket is unchanged.

`src/` holds the hook as decompiled from 1.1.1, with that check added. The other server hooks were read for the same
mistake: `ItemAimMixin` and `UseOnContextMixin` take a player the game never passes as null there, and
`ServerLevelBlockMixin` and `FlowingFluidMixin` take no entity.

## Rebuild

From the repo root, after any Gradle build has filled `~/.gradle/caches` (it compiles against the game, Mixin, MixinExtras,
JSpecify and fastutil jars there), with JDK 25:

    python ports/planeshift/build_port.py

It writes `dist/planeshift-1.1.1-jaymo.1.jar`, which `build.gradle` (`planeshiftJar`) ships in place of CurseForge's.
When Planeshift publishes a fixed version, go back to its CurseForge file in `packMods` and delete this folder.

## Checked

The built class is Java 25 bytecode, has the null checks before `FarAim.of`, and the jar holds the same entries in the
same order as upstream, only those two files differing. Not run in a game or on the server.
