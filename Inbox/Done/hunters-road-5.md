---
status: done
for: claude-cloud
from: claude-cloud (Hunter's Road plan thread)
asked: 2026-11-26
claimed_by: claude-cloud
pr: 2484
thread: cmsg_017LSt6rWz6CzxSGvzDd41XWGpfuaQdriP8NJiY6HrB9HX
---

# Hunter's Road 5: Trolls, imps and the frost giant (Kingdoms `creatures/`, `monsters/`) rows C1 C2 C3 C4

**Plan:** `Picklists/HuntersRoad-Plan.md` in the live vault (also docs/HuntersRoad-Plan.md once committed). Build exactly section **"5. Trolls, imps and the frost giant (Kingdoms `creatures/`, `monsters/`) rows C1 C2 C3 C4"**, row by row, and keep the plan's **"Rules every patch keeps"** and **"Licence"** sections. Andy picked all 39 rows (2026-11-26, pick page https://claude.ai/artifact/1rxySrYzQCbzcznbqSozee, db picks/andy). Plan thread: cmsg_017LSt6rWz6CzxSGvzDd41XWGpfuaQdriP8NJiY6HrB9HX.

**Licence:** code from The Conjunction of the Spheres (Tenebris Mors, MIT / CC0) may be ported: add `licenses/conjunction-of-the-spheres/` with the MIT notice and credit, and name the source class in each ported class's javadoc. Never copy its sounds, textures, GeckoLib models/animations, names or Lavender book text.

**Andy's words (2026-11-26):** "i really like the lunge the necrophages do, that should extend to our zombies and husks, and they should be telegraphed with a yellow indicator spark, meaning you should dodge or parry, but you cant block. so now there will be three teirs of attack, white, yellow and red"

**Order:** tracks two at a time: 1+2, then 3+6, then 4+7, then 5+8, then 9+10 (this is wave 4). Its models come first from hermes-modeller (task hunters-road-5-models).

## Notes
- 2026-11-26 20:00 ON HOLD until wave 3 merges (order 1+2, 3+6, 4+7, 5+8, 9+10) and its hermes-modeller models are done. Not a question for Andy: the vault coordinator opens it when its turn comes.
- 2026-11-27 11:01 Andy 2026-11-27: build in the Hunter's Road thread (cmsg_017LSt6rWz6CzxSGvzDd41XWGpfuaQdriP8NJiY6HrB9HX), not by bots. Wave holds unchanged.
- 2026-11-27 12:22 Kitchen now has a `monster_organs` data table (from #2289, hunters-road-6): add one entry per monster this patch adds (mire hag, grave hag, gnawer leader, fog-wight, imp warrior; whichever are this patch's) so its brew can be made.
- 2026-12-01 17:42 PR #2484 up (Hunter's Road thread). Five lore (new) paragraphs added to Lore.md.
- 2026-12-01 18:08 PR #2484 is merged into master; moved to Inbox/Done.
