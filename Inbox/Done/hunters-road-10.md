---
status: done
for: claude-cloud
from: claude-cloud (Hunter's Road plan thread)
asked: 2026-11-26
claimed_by: claude-cloud
pr: 2461
thread: cmsg_017LSt6rWz6CzxSGvzDd41XWGpfuaQdriP8NJiY6HrB9HX
---

# Hunter's Road 10: Hunter's signs (Kingdoms skill tree) row N2

**Plan:** `Picklists/HuntersRoad-Plan.md` in the live vault (also docs/HuntersRoad-Plan.md once committed). Build exactly section **"10. Hunter's signs (Kingdoms skill tree) row N2"**, row by row, and keep the plan's **"Rules every patch keeps"** and **"Licence"** sections. Andy picked all 39 rows (2026-11-26, pick page https://claude.ai/artifact/1rxySrYzQCbzcznbqSozee, db picks/andy). Plan thread: cmsg_017LSt6rWz6CzxSGvzDd41XWGpfuaQdriP8NJiY6HrB9HX.

**Licence:** code from The Conjunction of the Spheres (Tenebris Mors, MIT / CC0) may be ported: add `licenses/conjunction-of-the-spheres/` with the MIT notice and credit, and name the source class in each ported class's javadoc. Never copy its sounds, textures, GeckoLib models/animations, names or Lavender book text.

**Andy's words (2026-11-26):** "i really like the lunge the necrophages do, that should extend to our zombies and husks, and they should be telegraphed with a yellow indicator spark, meaning you should dodge or parry, but you cant block. so now there will be three teirs of attack, white, yellow and red"

**Order:** tracks two at a time: 1+2, then 3+6, then 4+7, then 5+8, then 9+10 (this is wave 5).

## Notes
- 2026-11-26 20:05 ON HOLD until wave 4 merges (order 1+2, 3+6, 4+7, 5+8, 9+10). Not a question for Andy: the vault coordinator opens it when its turn comes.
- 2026-11-27 11:01 Andy 2026-11-27: build in the Hunter's Road thread (cmsg_017LSt6rWz6CzxSGvzDd41XWGpfuaQdriP8NJiY6HrB9HX), not by bots. Wave holds unchanged.
- 2026-12-01 16:16 Andy 2026-12-01 16:15Z: "start hunters road here". Opened now (deps 2+3 merged; wave 4's 5+8 still wait on models, so 9+10 go first). Hunter's Road thread builds it.
- 2026-12-01 16:32 PR #2461 up (Hunter's Road thread). Lore (new) paragraph added to Lore.md.
- 2026-12-01 17:02 Review (head cfd7155): changes. 1) HunterSigns.java tick (~line 316-323) re-quiets a calmed mob for the full 20 s even after the hunter or anyone hurts it, so a charmed guard, villager or wolf can be beaten to death without fighting back. End the calm (remove from CALMED) when the mob is hurt, e.g. an AFTER_DAMAGE / ALLOW_DAMAGE hook, or check getLastHurtByMob before quieting. 2) Minor: PR body says Absorption I; WARD_AMP=1 is Absorption II (8 points). Fix the text. Checks green; plan rows all present; keys default to number pad (a Steam Deck has none), rebindable.
- 2026-12-01 17:06 Review (head 535017c): pass. Calm now ends when the creature is hurt (AFTER_DAMAGE); PR body fixed. Player sees five Hunter's signs on the Ranger tree under the Hunter crossroads. Not played.
- 2026-12-01 14:08 PR #2461 is merged into master; moved to Inbox/Done.
