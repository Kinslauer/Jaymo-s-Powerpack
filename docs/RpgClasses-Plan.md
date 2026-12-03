# RPG Classes Plan (six RPG Series class add-ons)

Andy picked all 86 rows on 2026-12-02 (page https://claude.ai/artifact/7Ehqimp22XwDUvA2KgWq2L, db picks/andy). Source mods:
Witcher, Berserker, Archers Expansion, Forcemaster, Elemental Wizards (ProfessorFichte) and Death Knights (nvb-uy). All are
**All Rights Reserved: ideas only**. Write your own code and use your own names. Never use these names: Aard, Igni, Quen, Yrden,
Axii, Baraqijal, Belial, Asal, Nen, Obliterate, Remorseless Winter, Death Knight runes, Ashe. Never use the Witcher sounds. Art is
original and in vanilla style ([[Vanilla-Style]], docs/Vanilla-Style.md). Lore goes in Lore.md first. Hints use the next free
HINTS numbers. No discovery chat text. No slash commands.

## Andy's rulings (2026-12-02, with his picks)
1. **The Hunter is the monster specialist.** Andy: "one of the two ranger classes should specialize only in monsters and fight
   like the witchers, learning signs if they multiclass mage or warlock." The Ranger's level 10 crossroads is Hunter or Beast
   Master, and the Hunter is the monster one:
   - Taking the Hunter road fixes the favoured foe to **monsters**. For a Hunter, monsters means every MonsterKinds kind, the
     undead, spiders, the cursed (Hunter's Road 9 cursed people), trolls, burrow-imps and lair beasts. It never means people,
     raiders, greenskins or animals.
   - The Hunter's +25% and their trail reading apply only to that monster set.
   - Every Witcher-style row below (W) belongs to the Hunter alone.
   - Beast Master keeps today's favoured-foe pick.
   - **Changed 2026-12-02 (Andy, on the life story screen):** "only hunters get the monster, dead and greenskin, ranger gets
     all the others. no more paths." No favoured-foe picks: a Hunter favours monsters, the dead and greenskins
     (`Rangers.hunterQuarry`, which no longer counts spiders, raiders or beasts); a Ranger favours raiders, beasts and spiders
     (`Rangers.rangerQuarry`). The youth "Hunted with the Green Huntsman's folk" makes a Hunter; "Lived off the land through
     hard winters" stays a Ranger.
   - **Then (same day):** "change it all to hunter, as they can multiclass and gain access to sigils and bombs, where rangers
     dont" and "yes based of witchers". The Hunter is its own class (`PlayerClass.HUNTER`, `trees/HunterTree`): everything
     that stood under the Ranger's Hunter road moved to it, from level 1 (levels moved down 8). Its class perks: swords +25%,
     a heart more, a little quicker, its favoured foes. Bombs (Powers' hunter's alchemy) only a Hunter throws. The Ranger's
     level-10 node is the Beast Master alone; Monster Lore (`ClassForks.HUNTER`) is a Hunter tree perk.
2. **Signs need Mage or Warlock.** The Hunter's five signs (HunterSigns, Hunter's Road 10) and every sign row below can only be
   learned and cast while the player holds Mage or Warlock as their other class (SecondClass), on top of the Ranger's Hunter road.
   Either order counts, first or second. A Hunter without one keeps the blade, cuts, senses, reflexes and adrenaline, but has no
   signs. The sign perks show locked with a hint that points to a master of magic.
3. **The Sorcerer can't be a second class.** Andy: "it is natural attunement so you cant learn that."
   - SecondClass and ClassTeachers stop offering the Sorcerer. Remove the librarian's waking rite from MASTERS.
   - ClassesSeen and the class screen never offer the Sorcerer as a calling to learn.
   - A Sorcerer who started as one keeps it and may still take a second class. Andy didn't forbid that, so it is kept; ask him
     if unsure.
   - Past worlds don't matter.
4. Death Knights: Andy ticked **both homes**, K0 and K0b. Either road opens the grave knight's way: a fallen Paladin (a broken
   oath never atoned, then a dark altar) or a Warlock who has the Reaper pact and Pact of the Blade.

## Patches (one PR each; ids are the page's rows)

### rpg-classes-1: Hunter as monster specialist + rulings (W3 W4 W5 W6 W7 W11, rulings 1-3)
- Rulings 1-3 above. TreeLocks/ClassForks/Rangers handle the monster set. HunterSigns.knows() also asks Mage|Warlock.
- **W3 Hunter's cuts** (Ranger skills on the Spell Engine bar, with a sword):
  - A quick lunge of 3 short cuts.
  - A charged overhead that knocks aside a guard or shield, stronger the longer it is held. It carries a YELLOW tell (AttackTells).
  - A spin that hits everything round you.
- **W4 Adrenaline**: up to 3 points. A clean hit without being hit gives +1, and taking a hit loses one. Each point is +5% to
  blows and signs. A battle trance on the bar spends them all on a burst of +15% a point for 8 s. Draw it as a small bar like
  ComposureHud.
- **W5 Reflexes**: with a hunter's sword held, the F guard turns arrows aside, and a parried arrow flies back at the shooter. The
  first blow within 1 s of a block hits +30%.
- **W6 Senses**: hold the Ranger's track key to dim the world. Tracks, blood and lairs show, and foes in sight are marked
  **Exposed** (+15% harm taken for 5 s). A hunter's charm hums near magic. All of this is drawn on this client only; no text.
- **W7 Roll tricks** (choose one on the tree): a roll (Dodge.onDodge) leaves a small snaring glyph (needs signs), puffs a ring
  of flame (needs signs), or gives footwork (+speed and a dodge chance for 3 s).
- **W11 Two swords**: steel and silver both ride on the back, and a key swaps them. Silver steel (HR8) does +30% to the monster
  set; steel does +10% to everything else. Silver suits sign builds (+10% sign strength with silver drawn).

### rpg-classes-2: Sign depth, lodges, glyph stones, graves (W1 W2 W8 W9 W10 W12 W13)
- **W1 Strong forms**: hold the sign key instead of tapping. Shove becomes a ring, Flame a held stream, and Ward an active ward
  that heals a little per blow it soaks. Glyph becomes a wide slowing circle. Charm makes the foe fight for you for 10 s
  (Thralls' targeting). Strong forms obey the Mage/Warlock gate like everything sign-related.
- **W2 Upgrades**: pick-one ranks per sign on the Ranger tree:
  - Shove: chill or stun.
  - Flame: soften armour or leap to other burning foes.
  - Ward: bursts outward or throws back attackers.
  - Glyph: lasts longer.
  - Charm: spreads to one more foe.
- **W8 Four hunter lodges**: our names and lore. Each lodge has a way:
  - signs,
  - quick bleeding cuts,
  - heavy armour that shrugs off harm,
  - balanced.
  Each has armour from journeyman to master (needs models). A full master set gives the lodge's gift.
- **W9 Medallion**: a neck bauble. Worn with its lodge's master set, it adds a stronger gift (e.g. a cast halves your sign waits).
- **W10 Glyph stones**: a new stone kind for our gem sockets (#910), carved at the jeweller. They give longer charm, a stronger
  ward and more flame crit, and can be upgraded.
- **W12 Graves and lost lodges**: tag-placed small structures with hunter loot tables (beside HR9's places).
- **W13**: each Mutagens step adds +5% sign strength.

### rpg-classes-3: Brute the berserker (B1-B9)
- **B1 Twin axes**: an axe in each hand (Better Combat dual wield, after the skill-web lock) swings hand after hand. While raging,
  every other blow adds a free off-hand chop (Fury column perk).
- **B2**: blows gain +1% per 2% of health missing, to at most +40%. Blood Up scales it.
- **B3 Blood-price blow**: pay 15% of your health for a x2 blow and absorption equal to the health paid.
- **B4 Haul in**: a 120° sweep that pulls foes 3 blocks toward you and cracks armour (-20% for 6 s).
- **B5 Reckoning**: absorption equal to missing health for 8 s. Half of whatever is left heals you when it ends.
- **B6**: each blow while raging gives +5% attack speed, to +25%.
- **B7 Headsman's leap**: leap up to 8 blocks onto a foe. It always crits under 30% health. On a downed humanoid it is an
  execution and may behead (Finishers, Dismember). YELLOW tell.
- **B8 War axes**: flint and stone in the grid; iron and up only through Tinkers. A few unique axes come only from rare chests.
  Models needed.
- **B9 Northman furs**: light fur/bone/leather sets (models). Juggernaut Brutes keep their plate.

### rpg-classes-4: Monk's Way of Force (F0-F9)
- **F0**: a third choice at the Monk's level 10 crossroads, beside Open Hand and Iron Body.
- **F1 Force gauge**: kept apart from ki and built in the fight. +8% per fist blow, +15% per Force move hit; it ebbs out of a
  fight. Full, fist blows add magic harm. Draw it like the rage bar.
- **F2 Stone fists**: a 10 s stance with +20% fist damage and a 20% stun chance (Grit save).
- **F3 Rushing fists**: a 6-block dash along your look that punches everyone in the path.
- **F4 Great palm**: a charged punch that spends all force: x(1 + 2·force). It winds you (Exertion) and breaks a boss's posture at
  full force.
- **F5 Binding light**: a mote that sticks and stacks: burn over time and -10% foe blows a stack, up to 3. Costs force, not items.
- **F6 Hundred fists**: a held finish to Flurry that drains force while held.
- **F7 Force sphere**: charge up to 3 s, then release a piercing beam (Powers' beam code). Past 3 s it overloads and hurts you.
- **F8 Knuckles**: from wood to netherite, iron and up through Tinkers. They count as bare hands for the Monk; Jung's boxer gear
  counts too. Models needed.
- **F9 Light fighter's garb**: 3 light sets (models).

### rpg-classes-5: Ranger's archer crossroads (A0-A16)
- **A0**: a second Ranger crossroads at level 15 with three ways (bounty hunter, frost tracker, war bowman), taken whichever way
  you went at level 10. Every shot spends real arrows or real items ([[free-projectiles]]).
- **Bounty hunter**:
  - A1 quick draw: the next 3 shots draw 2x faster.
  - A2 ricochet: one arrow, up to 3 bounces.
  - A3 crippling shot: slows, and springs you back 4 blocks.
  - A4 gas arrow and venom flask: crafted items whose cloud uses Kitchen poisons.
  - A5 decoys and a 3 s vanish: decoys burst when a foe reaches them.
- **Frost tracker**:
  - A6 chilling shots: 4 stacks freeze (ICE_FREEZE scaled).
  - A7 shatter: +10% harm per chill stack, and -15% foe blows.
  - A8 volley of real arrows, and a crystal arrow that stuns and freezes.
  - A9 Beast Master's bond takes polar bears for this way.
  - A10 ice burst: slows foes and quickens friends.
- **War bowman**:
  - A11 double nock: 2 arrows.
  - A12 bursting fire arrow: it lights things, so it feeds forest fires.
  - A13 point blank: harm scales up inside 4 blocks, with knockback.
  - A14 pin to the ground: rooted 3 s, using the pins system.
  - A15 a line-of-fire bolt, plus a real powder keg trap (Sappers' powder) that bursts on approach or on a hit.
- **A16**: three armour sets (models).

### rpg-classes-6: The grave knight (K0 K0b K1-K12)
- **K0**: a Paladin whose oath is broken and unatoned (Vows) prays at a dark altar (new block, or a Necropolis altar) and takes the
  grave knight's road. Smite becomes death, and the aura becomes dread (foes save worse). Temples and clerics refuse them.
- **K0b**: a Warlock with the Reaper pact and Pact of the Blade gets the same road as a Warlock tree fork.
- **K1**: pick a path when the road opens. Blood (Hemomancy), frost (ice) or plague (death).
- **K2 Rune-carved blades**: a carving stone fuses a Runes-mod reagent into a sword or axe and makes it the path's focus. It keeps
  its own name and wear.
- **K3 (blood)**: a x1.5 blow that heals 10% of max health, or gives that as absorption at full health.
- **K4 (blood)**: everyone within 8 blocks bleeds (Powers' Bleeding). Hits on bleeding foes heal 10% of the harm. Bloodless things
  are spared.
- **K5 (blood)**: a rend blow gives 3 bone stacks (max 4). Each stack is -10% harm taken and is lost on a hit. Bone motes orbit
  the knight.
- **K6**: a taunt shout. The foe must attack you, at -20% harm, for 6 s.
- **K7**: a death's grip that pulls a foe to you and slows it.
- **K8 (plague)**:
  - Blows give a random sickness: weakness, Blight (no healing) or rot.
  - A burst pops the sicknesses for harm and spreads one to neighbours.
  - It adds forbidden-art corruption, and it is a crime where folk see.
- **K9 (frost)**:
  - A crushing blow that freezes for 2 s.
  - Striking a frozen foe throws shards at foes near it.
  - A cold breath cone.
- **K10 (frost)**: a killing-winter aura with harm every second within 6 blocks and a small freeze chance. It is held, so
  Concentration applies.
- **K11**: the grave knight's armour, with three path finishes (models).
- **K12**: raise one fallen foe as a ghoul until dawn (Necromancy, Thralls).

### rpg-classes-7: Sorcerer water, earth, air (E1-E18, E21, E23)
Each is a Sorcerer spell for its element on the skill bar, a scroll or staff spell (Arcana), and on sneak+J where the element
has room (SorceryPicks style). Held spells use Concentration.
- **Water**:
  - E1 bubble spray: a held cone that harms foes and heals friends.
  - E2 water orbs: 4 in a spread.
  - E3 spring burst: cleanses, heals friends, harms foes and douses fires.
  - E4 pressure jet: a held beam that pushes and soaks.
  - E5 rain cloud: heals friends, stings foes and douses fires.
  - E6 tidal wave: rolls out and back, knocks down foes and carries items.
  - E7 water whip: soaks and drags.
  - E8 bubble ward: soaks one blow and lets the friend breathe underwater.
- **Earth**:
  - E9 stone skin for the band.
  - E10 impale: a spike that pins.
  - E11 stone ring: a temporary wall circle.
  - E12 shatter stone: bleeding shards.
  - E13 earthquake: held, and it grows.
  - E14 earth golem: one at a time; it crumbles after 60 s.
- **Air**:
  - E15 updraft: feeds air combos.
  - E16 twister and windfield.
  - E17 a small held tornado, kept apart from the weather Tornadoes.
  - E18 air blades and stunning bursts.
- **E21**: a staff and a wand for each element, each holding one spell, up to netherite (models). This is a focus for bladeless
  Sorcerers.
- **E23 Avatar**: a late perk. A spell that lands has a 15% chance to wake the element's echo (falling stones, a healing pool, a
  lifting wind, and so on).

### rpg-classes-8: The other seven elements at the same depth (E19 E20 E22)
- Fire, ice, lightning, restoration, death, blood and wild each get four spells:
  - a held beam or cone,
  - a field,
  - a wave,
  - a summon.
  That is 28 spells. Spec them in the PR's plan section first. Examples: fire wave and fire spirit; ice field and frost wraith;
  chain storm and storm hawk; mending rain; grave field; blood tide; wild bloom.
- Death and blood stay forbidden arts, with corruption and the law.
- **E22**: a light robe set per element (models).
- If 28 spells is too much for one PR, split by element as 8a/8b and keep the ids.

### rpg-classes-models (hermes-modeller), open now
Models and textures, vanilla style:
- W8 four lodge armours (journeyman to master) and the W9 medallion
- B8 war axes (flint to netherite plus uniques) and B9 Northman furs
- F8 knuckles and F9 garb
- A16 three archer sets
- K11 grave knight armour with three finishes
- E21 element staves and wands
- E22 element robes

## Waves (one Kingdoms merge at a time; parallel tracks never share files)
1. rpg-classes-1 (Ranger) + rpg-classes-3 (Brute). Models open now.
2. rpg-classes-2 (Ranger, after 1) + rpg-classes-4 (Monk).
3. rpg-classes-5 (Ranger, after 2) + rpg-classes-6 (Paladin/Warlock).
4. rpg-classes-7 (Sorcerer).
5. rpg-classes-8 (Sorcerer, after 7).

Items that need models (B8 B9 F8 F9 A16 K11 W8 W9 E21 E22) ship with placeholder textures if the models aren't in yet, and the
models PR swaps them in.
