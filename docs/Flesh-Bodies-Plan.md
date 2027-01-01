# Bodies like flesh: how the balance physics meets the game

A shoved person catches their balance: leans, steps, throws an arm out, and mostly stays up. Kitchen's own engine
(`ragdoll/balance/BalanceBody`) works the steps out; this is how the game starts it, draws it and ends it.

## Who decides

- **The server decides who falls.** The engine never does: in the game it runs with `mayFall(false)`, for looks only.
- A shove sends one small packet (`RagdollNet.Shoved`) to players within 48 blocks (`BalanceShoves.shove`). Nothing is
  read back, and the server does no work for it each tick.
- **Each client** runs one body per shoved person at 20 steps a second and blends between steps when drawing
  (`BalanceClient`). Two players may see a foot land in slightly different places. Someone who arrives mid-stagger sees none.
- **Gameplay limbs never move.** `LimbBoxes`, `BodyRig`, guards, hits and arrows read the entity, never the drawn pose.

**The ruling:** a posture break without a heavy blow staggers a person-shaped NPC; a heavy blow still puts them down.
Beasts and players are as before (a player already reeled on a light break).

## Drawing

Every model is animated twice a frame: once before held items and layers are placed, once before it is drawn. MCA's clothes
copy the first pose. So:

1. `BalanceDraw.extract` samples the body into the render state.
2. `BalanceDraw.rotate` puts the trunk's lean on the pose stack, so weapons, shields, packs, capes and a raised guard all
   come along. It decides once a frame whether balance shows.
3. `BalanceDraw.apply` sets head, arms and legs against that trunk, in both passes (`BalanceLayersMixin`,
   `RagdollModelMixin`). Copies that took an already posed model (`PosedCopy`) are skipped.
4. `BalanceDraw.fold` bends knees and elbows just before drawing (`BalanceFoldsMixin`). It runs first because the first pose
   to fold a limb has it. `LimbSplitter` is not used on a living body.

| Case | What happens |
|---|---|
| Scene, film, climb, downed, or another pose that owns the body | Balance hides at once and eases back. A film can ask for it: `BalanceClient.shove(..., overScene = true)` |
| Raised guard, swing, bow, item in use | The arms keep their pose on the leaning trunk; the legs still step |
| A hand that holds something | The item turns about the elbow with the forearm (`BalanceHandMixin`), so it stays in the fist |
| An ordinary blow's flinch (`HitReactionsClient`) | Shown only as far as balance doesn't: the struck head or arm keeps its own snap |
| `StaggerPose` (Vanilla+) | Gives way while balance runs |
| Limp, getting up, riding, swimming, in water, gliding, asleep, a baby | No balance |
| A resource pack's own rig | No balance |
| GeckoLib people | Trunk lean and legs only, and only on a model built like the game's figure (see below). The rest have none |
| Your own body in first person | Not drawn with it |

**Head:** the engine's lean goes under the way the head looks, so eyes stay on their target. This departs from the engine's
"whole rotations" on purpose.

**Size:** a model pixel is asked of the body's renderer (`BalanceDraw.pixel`). Illagers, villagers and players are drawn
smaller than their height says.

**Hand-over to the ragdoll:** when a balancing body goes limp, `ClientRagdolls.Track` starts its drawing from
`BalanceBody.handover`, at the speed it was going, and is wholly the ragdoll's after 5 ticks. Only the drawn points do this:
physics, collision, grabs and the head camera read the real ones. A body killed outright becomes a corpse with a new id, and
isn't handed over.

**Hurt legs and shields:** `BodySigns` reads them from what clients already know. While `BalanceBody.WALKS_HURT` is on, a mob
with a leg under half limps on the engine's steps, standing or walking. Behind a raised shield it sets its legs while it
stands. In both the arms stay the game's. Players keep Powers' own wound pose. With Entity Model Features installed, the
game's own mobs are left out, or Fresh Animations would be paused on them for good. These bodies give up their place to a
shoved one.

**GeckoLib:** the census has four models whose legs fit (two hip-high legs 2 pixels aside, knees at half, no turn at rest):
Kingdoms' `film_actor`, `film_actor_slim`, `film_actor_piglin`, and the Graveyard's `tormented_villager`. Film actors
(`#jaymoskitchen:filmed`) balance only when a film asks. One-piece legs (`silver_skeleton`, `plague_bearer`,
`nameless_hanged`) would sink through the floor, `pyre_keeper`'s hip plates would be walked through, and `draugr`'s legs are
too long; it is the next to try.

**Switches:** game rule `jaymoskitchen:balance`; Reduced motion halves it; 12 bodies at once within 32 blocks, 4 on a low-end setting.

## Steps

1. **Done in code:** the packet, the client bodies, the drawing, Vanilla+ shoves, bashes and kicks, and Powers' guard bash.
2. **Done in code:** Powers' posture break, as ruled above.
3. **Done in code:** the hand-over above, and held items that follow a bent elbow.
4. **Done in code:** ordinary blows and kicks (`Stagger.hit`, scaled by how long the blow reels), hurt legs, shields, the four
   GeckoLib models. The game rule and Powers' `FightModules.STAGGER` switch blows off. Bracing at walls is the engine's.

## The first films

Filmed at b9fa417e12. The body that hung above its shadow, and the jumps of 4 to 12 pixels, came from the engine: fed the same
path, that engine alone gives the same heights, and no fade or hide was running. The engine since then doesn't do it.

## To check in the game

- Guard stances that sink the hips, while balance sets the legs: up to about 2 pixels of overlap is possible.
- A sound body that walks on at 0.06 to 0.16 or 0.28 blocks a tick after a shove never steadies in the engine. Until it does,
  `BalanceClient` gives it back to the game's walk after 8 even ticks.
- A limping mob's arms swing to the game's walk, not to its own steps.
- Fresh Animations pauses for a body catching its balance; the change in and out may show.
- The frame cost of 12 bodies on real ground.
