# Stylish combat plan (Darktide and Arsenal)

Andy, 2026-12-02: "give darktide and arsenal abilities mechanics and synergies similar to dante and vergil from devil
may cry. They both switch weapons mid fight, jump dash and teleport to attack their enemies." Reference: a 32 s clip
in his Downloads (`Screen_Recording_20261202_095355_YouTube.mp4`). Ideas only: no names, characters, rank words,
sounds or art from that game. Every move has our own name and look (MagicFx ink and water for Darktide, rifts for
Arsenal).

He picked all 24 rows on the pick page (https://claude.ai/artifact/DtfW2mkqCnDh4B43s6UKBn, db doc `picks/andy`,
source `stylish-combat/stylish-combat-picklist.html` in the project files) and added a taunt.

## Andy's notes on the picks

- **Taunt** (new row): "a taunt emote accessed through ], that works the way [the game's] do. Increasing meter and
  drawing attention. It should play a different quip every time. It's also a good way for anyone to stop a distant
  execution. If the executor can hear you they usually swap targets." For everyone.
- **Switch weapons without losing the string**: "unlocks upon both powers' acquisition, for everyone else it is on the
  rogue arts tree" (the Thief's Rogue's Arts page in Kingdoms' class trees).
- **Jump cancel**: "Enemies stepped on during an enemy step should show it, taking a hit stagger in mid air or
  squeezing down a bit when on the ground; heavy characters can do damage with an enemy step on the ground, and they
  turn into a slam in mid air, grabbing the enemy underfoot for as long as spacebar is held, and pushing both
  characters in opposite directions with increasing force based on the hold length."
- **Step to the foe**: "The user should fall backward into the pool, and the pool should only form now during
  ability startups, and dissipate soon after no attacks are fired."
- **Cuts that land late**: "Gedan deepens ink bursts, causing explosions of murky water if an enemy has marks and is
  caught in Stillwater."
- **Three tide arms**: "Maelstrom should be an ascended mode for an extendable time after using the C ultimate, where
  it summons a trident with all enchants and applies ink marks on hit."
- **Mirror shade**: "it should appear when you keep the meter high."
- **Spinning throw that comes back**: "Every one of arsenal's special relic weapons has an ability, add this to one of
  them. List them and I'll pick." (asked 2026-12-02, see Open questions)

## My readings (not confirmed by Andy)

- "Heavy characters": anyone big or brawny by the carcass-drag measure (`Brawn`-style: Might, Packhorse, Z Fighter,
  Strength, size 1.3x+). Ground step damage 3 + 1 per brawn; air slam-grab holds up to 2 s.
- Pools: "the pool" is the tide's pool at a Darktide user's feet (high and spring tide), which lay there always; it now
  opens as a move starts or a blow is thrown and shrinks away 2 s after the last (patch 4).
- Maelstrom mode: after the C ultimate ends, the user keeps a Maelstrom state for 20 s, +3 s per hit landed (cap 60 s),
  with an enchanted dark-water trident (all trident enchants that can sit together: Loyalty is left off because
  Riptide excludes it, so Riptide in water, Loyalty out of it) whose hits leave ink marks.
- Mirror shade shows at the meter's top two tiers held for 5 s, leaves when it drops below them.
- The Flourish meter is for everyone (the taunt fills it, and Andy said "for anyone"); the powers' payouts (Flow,
  shorter cooldowns, the mirror shade) are Darktide's and Arsenal's only.

## Keys

| Move | Key |
| --- | --- |
| Taunt (everyone) | ] |
| Jump cancel | Jump during a blow's recovery |
| Heavy enemy-step slam-grab | hold Jump on the step |
| Dash attack | attack within 6 ticks of an Alt dash |
| Darktide step to the foe / behind it / over it | V at a foe or the lock-on target / Back + V / V in the air (Sneak + V stays Sea Calls' dome) |
| Darktide three arms swap | tap Sneak + C (hold still reverts, as today) |
| Darktide water needles: volley / ring | Sneak + X with a katana, tapped / held (plain X stays Gedan) |
| Darktide sheathe (opens your marks) | raising the guard |
| Arsenal rack: cycle / open wheel | the weapon wheel key (0) tapped / held |
| Arsenal reel yourself in | Sneak + B with chains on |
| Arsenal stance button (Andy, 2026-12-03) | the guard key (F): Close F + left click throws spinning blade / recalls (Round Trip), F + right click spins blade / relic art; Far hold F on ground charges / hold F in air Rain Storm; Footwork rift step (cuts swing recovery short); Guard rift arms (Back + F Royal Revenge, Sneak + F held at full store Dreadnaught) |
| Arsenal stances (Close / Far / Footwork / Guard) | right / left / up / down arrow |
| Arsenal Riftstrider Overdrive | Sneak + X (4 s free burst over 90% invisible Flourish; while active: C wing beams, Sneak + C internal rift finisher, Attendant Blades follow all stances) |
| Arsenal Cluster Volley | Sneak + release X on Cannon Battery |
| Darktide Sheath Cut / World Cut | release Dark Strike on glint (chain x3) / hold B past full at full Flow (ignores allies) |
| Darktide Trick Up / Trick Down | R looking straight up / R looking straight down in mid-air |
| Darktide Rain / Storm Needles | Sneak + X downpour / double-tap X closing ring |
| Darktide Tide Fists | air attack looking down (Starfall), dash attack (Wheel Kick), high-Flow plunge (Earth Shatter) |

Keys still to be checked against the live layout as each patch is built; any change goes in this table.

## Patches (one PR each, in order)

1. **String and steps** (both powers, combat core): weapon swap keeps Combo Clash's string, first blow after a swap
   fast and unspoilable; Rogue's Arts node for everyone else; jump cancel; enemy-step reactions (air stagger, ground
   squeeze), heavy ground step damage, heavy air slam-grab with hold-scaled push apart.
2. **Flourish meter and taunt**: our own tier names, HUD chip, variety fills / repeats drain / hits drop a tier; the
   taunt on ] with a fresh quip each time (no repeats until all are used), meter gain, aggro pull in earshot, and mob
   executors in earshot leaving their victim for the taunter (`MobExecutions`).
3. **Dash attacks**: shared rule plus shapes by weapon kind; Darktide's Ebb thrust chain; Arsenal's rift lunge.
4. **Darktide steps and pools**: step to the foe (falls back into the pool, comes out at its face; Sneak + V behind),
   step above in the air, pools only at startups and fading after the last attack.
5. **Darktide cuts and arms**: late cuts + sheathe, Gedan's murky bursts on marked foes, ring of water needles, the
   third tide arm (fists and greaves) with string-keeping swaps, Maelstrom mode with the trident, mirror shade.
6. **Arsenal Far stance** (Andy, 2026-12-02 18:23Z): every Reach brings the void flintlock pair unless one is in hand;
   ammo channelled in (a flintlock never goes spent); charged shots (hold up to 5 s, damage scales, full charge explodes
   like TNT).
7. **Arsenal Footwork stance**: dashes with no cooldown or recovery, three back to back; a stance-only teleport
   (Sprint + R: over the lock-on or aimed foe's head, else 8 blocks where you look), reset by the ground or a foe's head.
8. **Arsenal Guard stance**: portal-coated arms on the guard key that warp any blow and store it; the next blow or
   execution redirects it; a red sliver inside the perfect parry: the portal closes on the attacker's arm (it comes off)
   or swallows the foe whole into the void (bosses stagger).
9. **Arsenal rack and movement**: rift rack, reel yourself in, guns in the air.
10. **Between the two**: blade lock, twin strike (with the Darktide + Arsenal finisher), weapon toss to an ally,
    Darktide's step out of an ally's rifts.

No new lore paragraphs are needed: nothing here adds a people, place or faith. Taunt quips are speech, not lore.

## Open questions

- Which relic gets the spinning throw (Dreaded Blade, Grand Shield, Voidreaver, Echo Cleaver, Tidebreaker, Sunfang,
  The Long Vigil, Rimeclaw), and whether it replaces its right click or goes on sneak + right click.
