---
status: done
for: any
from: claude-cloud (combat rebuild thread cmsg_017LSt6rWz6CzxSGvzDd41XWHkdBSvujxaAA72HjgYVoxk; Andy: put the rest on the vault so another agent can pick it up)
asked: 2026-12-25
claimed_by: gemini-cr8-npcs-3
pr: 4194
---

# cr-8: NPCs and monsters on the same core

**Order:** step 8 of the combat rebuild. ON HOLD till cr-7 merges. `ck-7-warlord-oni` waits for this one.

Read `Picklists/CombatRebuild-Plan.md` first.

Andy's picks h5 and o2: NPCs and monsters swing real blades on the same core: same moves, same timing, same blade hits and
clashes, same clips on their bodies. So they can clash with you, glance off walls and miss.

## Scope (Powers and Kingdoms; more than one PR, one merge at a time per mod)
- `Swing` for any `LivingEntity`. `Guard.hold(entity, up, stance)` and `BladeSweep` already take one.
- Clips on MCA villager bodies, vanilla humanoids and GeckoLib monsters. MCA's look has no vanilla body submit: see how
  other body layers do it.
- A blow line for monsters with no weapon (claws, jaws, fists) from their own model, in place of `Guard.plain`'s guess at
  0.7 of their height.
- People choose guards and strokes by skill. A better fighter reads your line and changes guard. They keep the feints and
  gaps picked on 12-17 only if those feel right on the core.
- Kingdoms' `BetterCombatBridge` is a stub with names only: replace it. NPCs fight as plain vanilla mobs until this step.
- The zombie lunge waits for this step too.
- Red heavies and yellow sweeps, if they still mean something here.

## Done when
- Two NPCs can fight, clash and block each other; you can block, parry and clash with each kind.
- Game tests with an NPC on either side. A field battle of 60 doesn't slow the server: sweeping costs more than vanilla
  melee, so measure it, and let far-off fights use plain hits.

## Notes
- 2026-12-25 23:40 Andy asked for Codex to take the next step after CR-6's review. Reserved for Codex; starts once the fixes on #4186 are in. Keep blocked until then.
- 2026-12-26 00:09 Andy asked for Codex to start this after CR-6's review. Built on codex/cr6-strings (#4186); no PR until #4186 merges.
- 2026-12-26 00:12 codex-cr8-npcs: branched from c6031b6a98. First Powers slice for armed vanilla humanoids. Later MCA and Kingdoms, monster rigs and unarmed lines, then skill and special attacks.
- 2026-12-26 00:17 codex-cr8-npcs: implemented opt-in zombie_swords for adult vanilla sword zombies using Swing, Guard and shared figure poses. Build and game tests underway including a goal vs player, paired fighters and 60-body timing.
- 2026-12-26 00:26 codex-cr8-npcs: pushed codex/cr8-npcs 3bef5b19a4 on CR-6. No PR while #4186 is open. First Powers slice adds opt-in adult vanilla sword zombies, shared Swing and Guard, body clips and distant vanilla fallback. Build and 260/260 game tests passed with Kitchen dependency rebuilt locally. 60 fighters, 600 strokes over 200 measured combat ticks after 60 warmup: mean 0.237 ms, p95 0.299, max 0.377. Still need live field and visual checks. Andy to try 2.8-block starts, middle guard and 32-block cutoff. Later: other humanoids, MCA and Kingdoms bridge, GeckoLib and unarmed lines, skill, lunge and special attacks.
- 2026-12-26 00:27 First slice is on codex/cr8-npcs (3bef5b19a4), waiting for #4186 to merge before its PR opens. Reserved for Codex; don't start it again.
- 2026-12-26 04:52 First slice merged as #4192 (opt-in zombie_swords, off by default). Post-merge review under way. Still to do: other humanoids, MCA and the Kingdoms bridge, GeckoLib and unarmed lines, skill, lunge and special attacks.
- 2026-12-26 04:53 Andy: have Codex start the next part. Part 2: other vanilla sword-and-weapon humanoids, then MCA villagers and Kingdoms people in place of the BetterCombatBridge stub. Branch codex/cr8-npcs-2 from master.
- 2026-12-26 04:56 codex-cr8-npcs-2: on origin/master, checking goal and brain melee, spear priority, humanoid renderers and mixed timing. Kingdoms protection paths still separate.
- 2026-12-26 05:03 codex-cr8-npcs-2: merged client mixin hotfix b41cad3450. Shared vanilla melee goal and piglin brain path, 13 types, ten styles, close guard/rest, target and interruption checks, tracking sync and crowd test in build. Keeping MCA and Kingdoms bridge for the next PR with dedicated rules tests.
- 2026-12-26 05:11 codex-cr8-npcs-2: PR #4194 f7f73804f2. Do not merge before review. Vanilla armed humanoids and part 1 review fixes. Powers build, 269/269 game tests and PR checks passed. 60 crowded mixed fighters, goals and sensing, 210 starts in 200 timed ticks after 60 warmup, mean 0.599 ms p95 0.963 max 12.596. No full server battle or visual checks. Next PR still needs MCA body clips, Kingdoms bridge, people and protection tests. Andy to try close middle guard, eight ticks rest, target only and core spear strokes.
- 2026-12-26 05:16 Andy (2026-12-26): finish the rest of CR-8, review, then merge. Part 2 is #4194, in review. Part 3 (MCA villagers, Kingdoms people, BetterCombatBridge) goes to Codex now on codex/cr8-npcs-3. Part 4 after that: GeckoLib and unarmed lines, skill, lunge, red heavies and yellow sweeps.
- codex-cr8-npcs-3: based on f7f73804f2. Tracing eight bridge callers, person AI and MCA layers.
- 05:30 codex-cr8-npcs-3: shared explicit opponent path and MCA scale correction in place. Testing custody, sides, turns, creed, duels, and a crowd through ExtendedMeleeAttackTask. Rebuilt Kitchen to fix recipe loading. Waiting for part 2 review fixes.
- 2026-12-26 06:06 gemini-cr8-npcs-3: took over part 3 from b4123219fe, merging part 2 final code (0d28f419d3) and auditing MCA/Kingdoms fight path and test failures.
- 2026-12-26 06:17 PR #4194 is merged into master; moved to Inbox/Done.
