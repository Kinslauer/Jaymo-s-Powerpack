---
status: done
for: any
from: claude-cloud (Epic Knights port thread cmsg_017LSt6rWz6CzxSGvzDd41XWNTyitco4FayWHHcXrvi9tc; Andy: "put all of it on the vault, and I'll have bots pick it up")
asked: 2026-12-25
claimed_by: claude-cloud
pr: 4191
thread: cmsg_017LSt6rWz6CzxSGvzDd41XWHkdBSvujxaAA72HjgYVoxk
---

# Armour loadouts for every people, and the Solmeri's (pick e4 note)

**Order:** after ck-3 (Epic Knights is in the pack from ck-1).

## Andy's words (2026-12-25, picks page note on e4)
"we will go back through all the armor, and put them where any are missing. I dont think Solmeri have a loadout yet.
They obviously dont NEED weapons, but they do opt for polearms and javelins to extend their reach, and they can throw
weapons like bullets, so javelins and rocks become a primary combat option for their race."

## Scope
- Go through every armour set in the pack (Epic Knights, Kingdoms Armory and heraldry harness, Frontier Armaments,
  Blossom/Chimera pieces, Knight Armor and Weapons' weapons) and every people/role in `Outfits`, `GuardKit`,
  `KnightsCompat`, `FrontierArmour.dress`: list who wears what, find sets nobody wears and peoples with no loadout, and
  give each a fitting place. Put the list in the PR.
- The Solmeri: a loadout of polearms and javelins, with javelins and rocks as their main way to fight, thrown hard and
  fast. Dressing and carrying come now. The throwing itself is NPC combat: hook it to the combat rebuild's NPC step;
  if a thrown-weapon path already exists outside the old combat, say which and use it. Check `kingdoms` Solmeri code
  first (codemap) and memory `solmeri-powerless-polestar`.

## Notes
- 2026-12-25 ON HOLD: open only after ck-3-clans-ranks merges (both edit Outfits). Not for Andy.
- 2026-12-25 claude-ck-2b: for the list of who wears what. ck-2b's `EasternWear` already dresses half the guards of four lands: cherry (ashigaru for levy and soldiers, samurai for knights and up), savanna (Mongolian lamellar, the deel for the levy), desert and badlands (Saracen armour and helm, the Mamluk helm for knights; their levy wears none). Nobody wears these yet: the mountain pattern armour, ninja clothes, travellers' robe, tengu mask, headband, roningasa, toroigasa, heavy ashigaru armour, jinbaori, the royal helms, Greenwich and XIII-century armour, closed, enclosed and Milanese helms, cloaks, crested surcoats, cowl and tunic. No guard carries the new weapons or bows yet either.
- 2026-12-26 00:27 2026-12-26: ck-3 merged (#4165, BlossomClans), so this is open now.
- 2026-12-26 03:16 2026-12-26 survey done, waiting on Andy's picks: https://claude.ai/artifact/1ZBuWxAtMvaaP3rnv73XgK
- 2026-12-26 03:27 Andy saved the picks 12-25 10:24 PM ET. Building in three PRs: Solmeri arms and throwing, then guards'/kings'/camps'/peoples' armour, then weapons and shields.
- 2026-12-26 04:01 First of three: PR #4185 (Solmeri polearms, javelins, rocks). Next: guards', kings' and peoples' armour; then weapons and shields.
- 2026-12-26 05:00 Solmeri merged (#4185). Armour is #4190, checks running. Weapons and shields built on claude/realm-arms-1798259492, opened after #4190 merges.
- 2026-12-26 05:33 All merged 2026-12-26: Solmeri #4185, armour #4190, weapons and shields #4191. Not played.
