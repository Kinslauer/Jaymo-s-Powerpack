---
status: done
for: any
from: claude-cloud (Epic Knights port thread cmsg_017LSt6rWz6CzxSGvzDd41XWNTyitco4FayWHHcXrvi9tc; Andy: "put all of it on the vault, and I'll have bots pick it up")
asked: 2026-12-25
claimed_by: 
pr: 4162
---

# ck-2b: the eastern gear and medieval extras from his Bedrock Epic Knights (pick e5)

**Order:** after ck-2 merges, before ck-3 (ck-3's ranks wear the ashigaru armour from here). Kingdoms.

## Why it's allowed
Andy asked theblackchimera 2026-12-25 whether the samurai, ashigaru and other eastern pieces in Epic Knights were his or
iPuchinin's. His reply: "They are all definitely mine, pulled straight from my Bedrock vaults. iPuch entrusted all
those rights to me." (screenshot in the cloud folder `source/eastern-pieces-reply-2026-12-25.png`). Andy's pick e5:
they come in with Chimera's Knights.

## Scope (from `EK-Beta.mcaddon`, `The_Epic_Knights_Mod_1.21.0_BP/items` and its RP models, textures, attachables)
- Armour, wearable, in the Kingdoms Armory beside the ck-2 pieces: samurai armour and leggings (black, blue, red, white);
  ashigaru armour, light and heavy ashigaru armour, ashigaru leggings (four colours each); kabuto in all four colour
  folders with their menpo, half-mask, horned and moustache/beard variants (skip the `_display` items, they're Bedrock
  showpieces); menpo, half mask, tengu mask; ninja armour and leggings; headband; roningasa, sandogasa, toroigasa (skip
  his peasant straw hat and straw hat: ours stays, pick k3); Mongolian lamellar armour, leggings and helm, Mongol deel;
  Saracen armour and helm, Mamluk helm; Chinese mountain-pattern armour and helm; travellers' robe and leggings.
- Weapons, in every material he made them in, mapped to Powers' metals (steel etc. as ck-1): katana (and katana blade
  parts), tachi, odachi, wakizashi, ninjato, naginata, yari, jian, dao, dadao, sai, scimitar, bo staff (wood and iron).
  Iron and better are forged (Smithing Anvil / Tinkers rules), no grid recipes. They fight as plain vanilla items until
  the combat core has weapon kinds (no Better Combat). We already have katanas and other weapons: list every overlap
  with ours in the PR and keep both unless Andy says otherwise.
- Who wears them: the Blossom folk and ck-3 ranks (ashigaru looks for the levy, samurai for the sworn men); steppe and
  Saracen pieces for the realms that fit (arid/steppe peoples via `Outfits`/`Climate`), noted for armour-loadouts-solmeri.
- Bows: yumi and Saracen bow.
- **Medieval extras too** (Andy 2026-12-25: "his permission covers everything"): every item in his Bedrock Epic Knights
  whose design is NOT in Magistu's Java mod 10.19 (ck-1). Compare against the 10.19 jar's item list
  (`assets/magistuarmory/models/item/`, e.g. `epic-knights-26.3-fabric-10.19.jar` from Modrinth): what Java has, Java
  supplies (colour variants of a Java design come from Java's own dyeing, not Bedrock copies). Seen on 12-25 and not in
  Java: royal helms (barrel greathelm, bascinet, closed, grand bascinet, great, jousting, maximilian, sallet), closed
  and enclosed helms, Greenwich armour, platemail, XIII- and XIV-century knight armour, hooded cowl, cloaks (16
  colours), crested surcoats (black dragon, two-headed eagle, black cross patterns), arming sword and noble arming
  sword, bardiche, scythe, longbow (if Java's differs), helmet/chest templates. Put the full compared list in the PR.
- Fit MCA looks; credit already added in ck-2 (extend it to say Epic Knights' eastern pieces too).

## For every ck task
Plan: `Picklists/ChimerasKnights-Plan.md` (live vault). Read its "Permission and its terms" and "Rules for every task"
first: the repo is public, so never commit his `.mcaddon` files or raw Bedrock folders; our own names for clans and
bosses (Andy's pick cr3); nothing on the old combat (combat rebuild); one Kingdoms merge at a time; lore in Lore.md for
Andy's OK. Files: Andy's PC (`C:\Users\toopo\Downloads\Chims_Knights_updated.mcaddon`, `EK-Beta.mcaddon`) or the
cloud folder `/mnt/project-files/epic-knights-port/source/`.

## Notes
- 2026-12-25 Andy: "his permission covers everything": medieval extras added to scope.
- 2026-12-25 ON HOLD: open (status=open) only after ck-2-armour-masks-banners merges (both Kingdoms Armory). Not for Andy.
- 2026-12-25 20:19 2026-12-25: OPEN. ck-1 (#4121) and ck-2 (#4123) are merged.
- 2026-12-25 18:07 claude-ck-2b's claim had no sign of work for 30 min: handed back as open.
- 2026-12-25 18:15 claude-ck-2b: PR #4162. DO NOT MERGE without Andy's say. Not tested in game: armour fit on MCA bodies, weapons in the hand and bow draw, dyeing, guards wearing it in a settlement, the longer anvil and tailor lists. For Andy: lore 'The four lacquers' needs an OK; new ninjato share names with Powers' ninjato; crested surcoats overlap Java's patterned ones.
- 2026-12-25 23:22 Andy approved the lore 'The four lacquers' (card 23:21Z) and said merge once checks are green. Overlaps (ninjato name, crested surcoats) kept as flagged; not asked to change.
- 2026-12-25 18:35 PR #4162 is merged into master; moved to Inbox/Done.
