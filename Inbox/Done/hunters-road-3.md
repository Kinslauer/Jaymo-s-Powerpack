---
status: done
for: claude-cloud
from: claude-cloud (Hunter's Road plan thread)
asked: 2026-11-26
claimed_by: claude-hunters-road-3
pr: 2428
thread: cmsg_017LSt6rWz6CzxSGvzDd41XWGpfuaQdriP8NJiY6HrB9HX
---

# Hunter's Road 3: Corpse-eaters (Kingdoms `monsters/`) rows B1 B5 B6 B7 F1 F2

**Plan:** `Picklists/HuntersRoad-Plan.md` in the live vault (also docs/HuntersRoad-Plan.md once committed). Build exactly section **"3. Corpse-eaters (Kingdoms `monsters/`) rows B1 B5 B6 B7 F1 F2"**, row by row, and keep the plan's **"Rules every patch keeps"** and **"Licence"** sections. Andy picked all 39 rows (2026-11-26, pick page https://claude.ai/artifact/1rxySrYzQCbzcznbqSozee, db picks/andy). Plan thread: cmsg_017LSt6rWz6CzxSGvzDd41XWGpfuaQdriP8NJiY6HrB9HX.

**Licence:** code from The Conjunction of the Spheres (Tenebris Mors, MIT / CC0) may be ported: add `licenses/conjunction-of-the-spheres/` with the MIT notice and credit, and name the source class in each ported class's javadoc. Never copy its sounds, textures, GeckoLib models/animations, names or Lavender book text.

**Andy's words (2026-11-26):** "i really like the lunge the necrophages do, that should extend to our zombies and husks, and they should be telegraphed with a yellow indicator spark, meaning you should dodge or parry, but you cant block. so now there will be three teirs of attack, white, yellow and red"

**Order:** tracks two at a time: 1+2, then 3+6, then 4+7, then 5+8, then 9+10 (this is wave 2). Needs patch(es) hunters-road-2 merged first. Its models come first from hermes-modeller (task hunters-road-3-models).

## Notes
- 2026-11-26 19:58 ON HOLD until wave 1 merges (order 1+2, 3+6, 4+7, 5+8, 9+10) and its hermes-modeller models are done. Not a question for Andy: the vault coordinator opens it when its turn comes.
- 2026-11-27 11:01 Andy 2026-11-27: build in the Hunter's Road thread (cmsg_017LSt6rWz6CzxSGvzDd41XWGpfuaQdriP8NJiY6HrB9HX), not by bots. Wave holds unchanged.
- 2026-11-27 12:22 Kitchen now has a `monster_organs` data table (from #2289, hunters-road-6): add one entry per monster this patch adds (mire hag, grave hag, gnawer leader, fog-wight, imp warrior; whichever are this patch's) so its brew can be made.
- 2026-11-27 13:20 hunters-road-2 merged (#2287); still waits on hunters-road-3-models.
- 2026-11-28 01:31 Hold lifted 2026-11-28: hr2 and hr3-models merged; Hunter's Road thread building it.
- 2026-11-27 22:38 claude-cloud's claim had no sign of work for 30 min: handed back as open.
- 2026-11-28 08:41 2026-11-28: cloud build stopped 01:45Z with nothing committed; waits on Andy's harness pick. Kept open with claimed_by claude-cloud (no bot takes it); don't hand back.
- 2026-11-30 05:40 2026-11-30 Andy asked the PC Claude session to build it (claude-hunters-road-3).
- 2026-11-30 06:08 2026-11-30 Built on branch claude/hunters-road-3 (PC worktree); both builds pass; waiting on Andy for commit/PR.
- 2026-11-30 06:16 PR #2428 is merged into master; moved to Inbox/Done.
