# Crumbs, part 2 - lantern echoes: grey figures replaying the last deeds done somewhere, seen only with a soul fire lantern
- **The soul fire lantern**: held in either hand, its flame flickers when an echo is close. Crouch and hold use for
  about 3 seconds (soul wisps gather, a soft soul sound) and the echo plays. Nothing else shows it, and no chat line
  says one is there. Crouch-using on a block near an echo plays the echo instead of placing the lantern.
- **What an echo looks like**: grey, see-through figures in the very clothes, armour and looks the people had (a
  villager looks like that villager, a player like that player), rising out of the air, acting it out, and thinning
  away. They can't be hit or talked to. Held items aren't shown.
- **Real echoes**: the last 5 killings or crimes in each 64-block patch of ground are kept for 7 in-game days (240 at
  most in a world): a killing up close or a shot, and the crimes Theft already knows (reaching into what isn't yours,
  pickpocketing, breaking things, assault, arson, feeding on someone, forbidden craft). Up to 16 blocks away.
- **Not proof**: an echo convicts nobody. It only goes in your journal's Secrets page, with names you know (else "a
  man", "a woman", "someone"), under the realm it happened in or near.
- **Lore echoes** (16): the keep above the ford, the Pillared city, the Sunstep tomb, the Mound-kin hall, the Walled
  Court, the Anvil-Father's hall, the Deep Mother's colonnade, the Huntsman's grove, the Truth's house, the council
  halls, Stormborn tombs, old battlefields (found by their brushable ground), barrows, fallen towns, hanging trees and
  cairns each play their old scene once you stand in them with the lantern. The Lore.md paragraph is waiting on Andy.
- **Clue echoes in tales**: a search step can now hold echo clues (`echo`: who, act, with, count), only seen with the
  lantern at that scene. Watching one finds it like a picked-up clue (journal line, Secrets note) but it never counts
  as proof and nobody needs one to finish. Added to The Empty Fold, Salt And Iron, The Night Bell, Hail Glass and The
  Novice: who really took the sheep, doused the forge, opened the postern, took the glass, took the lamp.
- tools/tale_check.py checks echo clues.
- Classes: Echoes, EchoesClient; mixins EchoLookMixin, EchoArmorMixin, EchoLayerMixin, McaEchoLayerMixin; hooks in
  Tales, Theft, LivingEntityDeathLootMixin.
- Known limits: GeckoLib-drawn creatures and other mods' extra layers may draw solid instead of see-through.
- Built; not played.
