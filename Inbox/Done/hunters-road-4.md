---
status: done
for: claude-cloud
from: claude-cloud (Hunter's Road plan thread)
asked: 2026-11-26
claimed_by: pc-claude
pr: 2377
thread: cmsg_017LSt6rWz6CzxSGvzDd41XWGpfuaQdriP8NJiY6HrB9HX
---

# Hunter's Road 4: The drowned, hags and fog (Kingdoms `monsters/`) rows B2 B3 B4

**Plan:** `Picklists/HuntersRoad-Plan.md` in the live vault (also docs/HuntersRoad-Plan.md once committed). Build exactly section **"4. The drowned, hags and fog (Kingdoms `monsters/`) rows B2 B3 B4"**, row by row, and keep the plan's **"Rules every patch keeps"** and **"Licence"** sections. Andy picked all 39 rows (2026-11-26, pick page https://claude.ai/artifact/1rxySrYzQCbzcznbqSozee, db picks/andy). Plan thread: cmsg_017LSt6rWz6CzxSGvzDd41XWGpfuaQdriP8NJiY6HrB9HX.

**Licence:** code from The Conjunction of the Spheres (Tenebris Mors, MIT / CC0) may be ported: add `licenses/conjunction-of-the-spheres/` with the MIT notice and credit, and name the source class in each ported class's javadoc. Never copy its sounds, textures, GeckoLib models/animations, names or Lavender book text.

**Andy's words (2026-11-26):** "i really like the lunge the necrophages do, that should extend to our zombies and husks, and they should be telegraphed with a yellow indicator spark, meaning you should dodge or parry, but you cant block. so now there will be three teirs of attack, white, yellow and red"

**Order:** tracks two at a time: 1+2, then 3+6, then 4+7, then 5+8, then 9+10 (this is wave 3). Its models come first from hermes-modeller (task hunters-road-4-models).

## Notes
- 2026-11-26 19:59 ON HOLD until wave 2 merges (order 1+2, 3+6, 4+7, 5+8, 9+10) and its hermes-modeller models are done. Not a question for Andy: the vault coordinator opens it when its turn comes.
- 2026-11-27 11:01 Andy 2026-11-27: build in the Hunter's Road thread (cmsg_017LSt6rWz6CzxSGvzDd41XWGpfuaQdriP8NJiY6HrB9HX), not by bots. Wave holds unchanged.
- 2026-11-27 12:22 Kitchen now has a `monster_organs` data table (from #2289, hunters-road-6): add one entry per monster this patch adds (mire hag, grave hag, gnawer leader, fog-wight, imp warrior; whichever are this patch's) so its brew can be made.
- 2026-11-27 14:11 hunters-road-7 merged (#2290); still waits on hunters-road-4-models.
- 2026-11-28 08:41 ON HOLD (2026-11-28): hr7 and hr4-models merged, so its deps are done; now waits only on Andy's harness pick (Codex out till Dec 1, Antigravity till ~Dec 3).
- 2026-11-29 Andy: PC Claude builds this in its own session now ("finish it here, disregard the pipeline for now"). Bots leave it.
- 2026-11-29 PC Claude built it on branch kingdoms/hunters-road-4 (worktree jp-hr4, not committed or pushed yet): river wretch, mire hag + mud clump + mud scoop, grave hag, fog-wight + wisps, kinds, organs, eggs, lang, change notes. Kingdoms build passes; not played, runServer not booted. Lore (new) paragraphs added to Lore.md. Waiting on Andy to open the PR.
- 2026-11-29 PR #2377 opened (kingdoms/hunters-road-4, commit 3daae27063). Not played.
- 2026-11-29 Andy: "merge". PR #2377 squash-merged (72a8580d65) after all 5 checks passed. Not played.
