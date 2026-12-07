---
status: in-review
task: spear still broken in first person; hooded folk won't attack or aggro (Andy's clips 2026-12-07)
branch: worktree-spear-held-model-mob-aggro
with: 
pr: 2890
mods: powers, kingdoms
versions: client Powers 0.31.76 / Kingdoms 0.17.65; branch based on master 35f07350e9 (Powers 0.31.79)
started: 2026-12-07
owns:
  - src/client/java/com/jaymospowers/client/mixin/SpearHeldModelMixin.java
  - src/main/resources/assets/jaymospowers/items/held/
---
# Spear held model and folk that won't attack

**Task:** Andy's clips (`C:\Users\toopo\Videos\Clips\spear STILL broken and figh.mp4`, `broken fight.mp4`,
`broken fight (2).mp4`, `broken fight (3).mp4`): the spear still looks wrong in first person, and hooded, masked folk
walk up to him and stand there (flagged "busy (fighting)") without striking or aggroing properly.

Picked up 2026-12-07 07:51 by Antigravity (conversation 72f25fd3), who added the swap-animation hook (07:52); taken back by Claude Code at 10:07 on Andy's "resume" (no changes from Antigravity after 07:52). Earlier: paused at Andy's
request (usage). Branch pushed; worktree kept at `.claude/worktrees/spear-held-model-mob-aggro`.
Draft PR #2890 (commits 4a4e9f3c40, 1b4e0a3546, 3a504fe41c): `gradlew build` and `pr_checks` pass; not played.

## Spear: root cause found, fix written (not built)
- Held item in the clips is the game's **copper spear**. In first person it shows short and point-backwards (the far
  end near the crosshair is the plain butt); on a blow a huge arm swings it.
- **Cause: KSPACK** (enabled by our `PackResourcePacks` for Tiered Shields' textures) replaces
  `assets/minecraft/items/{wooden,stone,copper,iron,golden,diamond,netherite}_spear.json` with trim selects whose
  untrimmed fallback is `minecraft:item/<x>_spear`, the flat icon (point top-right, generic held hold), in **every**
  view. The game's `*_spear_in_hand` model is never used, so `SpearCouch` (worked out for the in-hand model: point
  top-left, hold -20/90/-35) lays the icon point-backwards. It's also icon-sized in third person.
- Ruled out: `SpearCouch` maths (re-derived, correct for the in-hand model); FPM `LogicHandler` signatures (match
  2.7.3); Better Combat first-person mode (AUTO resolves to NONE with First-person Model loaded); Pixel Perfection's
  copper spear texture (point top-left, fine).
- **Fix (commit 4a4e9f3c40):** `SpearHeldModelMixin` on `ItemModelResolver.appendItemLayers` swaps the stack's default
  `minecraft:<x>_spear` model id for `jaymospowers:held/<x>_spear` in every display context except
  gui/ground/fixed/on_shelf (vanilla's own rule). The new item definitions point at `minecraft:item/<x>_spear_in_hand`
  with `swap_animation_scale` 1.95. KSPACK's trims still show in the inventory.
- **To do:** `gradlew build`; javap-check the mixin target (one `ItemStack.get` call in `appendItemLayers` in the 26.3
  sources); add `changes/powers/<name>.md`; open the PR. Known gap: the hand-swap animation scale still reads KSPACK's
  definition (no 1.95). Not played.
- Unconfirmed: the huge arm swinging the spear on each blow. Combo Clash's `FirstPersonArms` cancels vanilla hands and
  draws posed body arms + item whenever one of its non-locomotion animations plays, and its "N HIT" counter climbed on
  every spear blow even though `ComboClashClient.yields` yields left click for spears. Check in game after the model
  fix whether the giant-arm swing remains.

## Folk that won't attack: not found yet
- Lines in the clips: "Miss me? I'm back!" (`comrades.jaymoskingdoms.back.bold.1`, `BreakOff`), "Help me! Please!
  Anyone!", "Is that all you got?". Context prompt "busy (fighting)" (`jaymoskingdoms.context.busy.fight`). Masked,
  hooded MCA folk; one carries a stone-tipped spear; they press against Andy and trees with a weapon raised and never hit.
- Ruled out: #2886 (guards take turns): talk and lodging only, no combat change.
- Deck server log for Andy's session (07:09-07:20, `~/jaymos-server/logs/latest.log`): no exceptions, only lag
  ("Can't keep up", 2-3 s behind at times).
- Next: work out which folk these are (outfit/kind), then read their melee path: `Blows` (MobBlowMixin), `BreakOff`
  step/brainStep, `BandStyles`, `DangerSense`, and whether a spear-holder's reach or `Blows.plan` stops the swing.
  #2776 ("Fix opportunity attacks from mobs without attack damage") is worth a look too.

## Done (10:30)
- Spear fix built and javap-checked, change note added, swap-animation hook kept (Antigravity's).
- Found and fixed a real leak in Powers' `Crowds`: its `jaymospowers.waiting_turn` tag is saved with the mob but the
  waiting list is memory-only, so a foe unloaded/saved while waiting kept it for good (no blows; MCA villager brain
  paused via Kingdoms `Turns.brainStep`). Now cleared on `ENTITY_LOAD` unless tracked.
- **Not proven** to be Andy's bug: scanned all 486 saved entity chunks on the Deck, none tagged. Other open candidate:
  Kingdoms `Turns.order` gives a player's MCA foes only the slots his goal-driven foes leave (min 1), brains paused
  while waiting. Asked Andy to run `/data get entity <stuck villager> Tags` next time to tell the two apart.
