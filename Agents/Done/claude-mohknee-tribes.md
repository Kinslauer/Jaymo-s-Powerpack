---
status: done
task: structures-4-mohknee
branch: claude/quirky-cerf-t1uaki
with: 
pr: 2418
mods: kingdoms
versions: 
started: 2026-11-30
owns:
  - kingdoms RedIronstone.java, MohkneeBands.java, MohkneeTravellers.java
  - kingdoms Camps.java, Barbarians.java, Raids.java, Illagers.java, Languages.java, IllagerTalk.java, IllagerTongue.java, InteractActions.java, MohkneeTalk.java, BanditCamps.java
  - kingdoms lang/parts/mohknee-tribes.json, tools/gen_red_ironstone.py
---
# Mohknee tribes (structures-4-mohknee, the rest after #2250)

**Task:** Mohknee generates only blossom kingdoms and barbarians, the tribes with their own ore-derived gear (Andy
2026-11-29: red ironstone, minable, iron in all but a damascus redstone streak); a rare pillager band joined to a
camp (spawn together, share gear and tactics, relation, each other's tongue); travellers who went east come back with
keepsakes and tell it gladly or keep it secret (Andy 2026-11-26).

## Plan
- Red ironstone block, raw red iron, red iron ingot, tool and armour set; seams in Mohknee hill country; a cut by each Mohknee camp.
- Only barbarian camps round Mohknee realms; no bandit camps there.
- MohkneeBands: one Mohknee camp in 5 has a pillager band.
- MohkneeTravellers: Ask About the East, neighbours' gossip.
- Three (new) lore paragraphs in Lore.md after "The ashlands".

## Notes
- 2026-11-30 Built on branch claude/quirky-cerf-t1uaki (commit f94027f374d); kingdoms build and pr_checks pass. Not booted (AGENTS.md: no server runs unless Andy asks) or played.
- My reading of "they fight with Mohknee tribes the same way they do on the mainland": the band stands with its own camp only; other Mohknee tribes keep the barbarian/illager feud with it.
- My reading of "dry foothills": Mohknee has no desert/savanna/badlands, so its meadows and windswept hills 24-90 above the sea, not forest.

## Done
See changes/kingdoms/mohknee-tribes.md on the branch.
- 2026-11-30 09:53 Its Inbox task `structures-4-mohknee` is done; moved to Agents/Done.
