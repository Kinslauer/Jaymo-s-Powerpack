---
branch: claude/incursion-trail
pr: 4391
status: done
updated: 2026-12-29
---

# Incursions Step 7a: The trail to him

Implements Step 7a of `Picklists/Incursions-SecretWars-Plan.md`:
- Row `^iw-shard`: **Heart Shard** (`jaymospowers:heart_shard` in `power/zfighter/incursion/HeartShard.java`), dropped to breakers when a falling world is broken while the Gatekeeper still lives. Used on the Overworld, it hums, streams `END_ROD` / `SOUL_FIRE_FLAME` motes, and pulls toward his gate on the joined land (`Orchestrator#gate`) or his nearest ruined portal (`GatekeeperGate#nearest` over `jaymoskingdoms:portal_ruins` via `Scout` with zero chunk generation). Goes cold and quiet once he is dead.
- Row `^iw-worse`: When faced with the incursions in Kingdoms `GatekeeperScreen` (`lang/parts/gatekeeper-patrons.json`), the player can press him on why he broke worlds; he claims he did it to stop something worse, and a follow-up asks if he's lying, leaving the answer open beside the lore that he breaks worlds for the pieces.

Step 7b (the women in black / order serving his other name) is held back for Andy's approval on name, look, and lore.

## Files touched
- Powers: `HeartShard.java`, `Incursion.java`, `Endings.java`, `incursion.json`, `heart_shard.png`, `items/heart_shard.json`, `models/item/heart_shard.json`, `IncursionTests.java`, `changes/powers/incursion-trail.md`, `docs/Incursions-Plan.md`, `tools/check_lang_keys.py`
- Kingdoms: `GatekeeperGate.java`, `portal_ruins.json`, `GatekeeperScreen.java`, `gatekeeper-patrons.json`, `PlayerStoryTests.java`, `changes/kingdoms/incursion-trail.md`

## Notes
- 2026-12-30 01:39 PR #4391 is merged into master; moved to Agents/Done.
