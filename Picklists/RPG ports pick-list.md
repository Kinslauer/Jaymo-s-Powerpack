---
type: picklist
source: rpg-ports-26.3, the folder of eight small RPG mods in Reference Mods
url: Andy's folder (no page)
licence: MIT written in each fabric.mod.json, author "Jaymo's Powerpack Port", no licence file · verdict: ideas only, built on our own classes
status: picked
created: 2026-12-28
tags: [inbox, picklist, rpg, guilds, relics]
picked: 2026-12-28
---

# RPG ports pick-list

Eight small mods for our version (26.3 Fabric): Runeknights, Iron Palm, Three Guilds, Monster Wardens, Relics, Skill Trees, Artificers and Guild Contracts. **I wouldn't add the jars.** They are one mod copied eight times with different names: 64 items, each casting one of 51 listed moves when you right-click, and those moves share 21 simple effects.

**Most of it is already in our pack, and deeper.** You picked these same ideas on 2026-12-02 (RPG classes) and 2026-12-18 (Taverns & Adventurers). What's below is only what I couldn't find in our latest code. The best of it is the three rival guilds.

I read all the code and compared it with our newest master. I haven't run the mods in the game. Anything you don't tick stays out.

## Questions

### Where did this folder come from? ^rp-origin
**Andy's answer:** An AI wrote it from nothing for us ^rp-ours
Each mod says "clean-room" and MIT, but the folder has no notes on what it was made from. Several of the mods it resembles are All Rights Reserved.
- (*) **Not sure, so use the ideas only** ^rp-ideas
  We write our own code, names and art. We'd do that anyway, so it costs nothing.
- ( ) **An AI wrote it from nothing for us** ^rp-ours
  Its names can be kept too. The code still isn't worth keeping.
- ( ) **It was made from other mods** ^rp-from
  Name them in the note and I'll check their licences.

### How do three rival guilds fit with the guilds we have? ^rp-guilds
**Andy's answer:** Three houses inside the adventurers' guild ^rp-houses
Our lore has the adventurers' guild in its taverns, the hunters' guild, the four hunter lodges and the assassins' guild. This only matters if you tick a guild row.
- (*) **Three houses inside the adventurers' guild** ^rp-houses
  Every guild tavern flies one house's colours, and yours picks one. Nothing in the lore has to change.
- ( ) **Three new guilds of their own** ^rp-new
  They compete with the adventurers' guild. Bigger, and needs more lore.
- ( ) **Use the guilds we have as the rivals** ^rp-existing
  Adventurers, hunters and assassins. No new names, but those three don't do the same work.

## Three Guilds

In the mod a guild is only an item: the Gilded Compass, Ashborne Watch and Thornward Syndicate seals each cast one move. Its description promises reputation, but no code does it.

### Rival guilds
- [x] **Three rival guilds you can side with** `L` ^rg-three
  The Compass for explorers and traders, the Watch for fighters, the Syndicate for spies and thieves.
  For us: guild taverns, their boards, member trips and renown are built, so the guilds would sit on top of those. The names would be ours.
  Notes:
- [x] **Helping one guild costs you with the others** `M` ^rg-standing
  Not in the mod's code, only its description.
  For us: realms already keep a reputation for each player. This adds the same for guilds, shown by how people greet you and what they charge. Needs the row above.
  Notes:
- [x] **A guild seal you wear** `M` ^rg-seal
  In the mod: speed and strength (Compass), a ring of fire (Watch), or a blink and invisibility (Syndicate).
  For us: a bauble earned by standing, with a small everyday gift such as better prices, sturdier company or quieter steps. The mod puts it in the amulet slot, where your wreaths go, so I'd use another slot.
  Notes:

## Guild Contracts

In the mod, right-clicking a scroll says "contract logged" and counts it as done. There is no job to do.

### Your own name in the guild
- [x] **Your own adventurer's rank** `M` ^ga-rank
  Five ranks, one for every three contracts. Each makes that mod's moves 8% stronger.
  For us: today renown belongs to a tavern, not to you. Yours would grow from real board work and trips, and open harder jobs and better hires instead of adding damage.
  Notes:
- [x] **A guild mark that shows your rank** `S` ^ga-mark
  A gold token. In the mod it heals everyone near you.
  For us: a token that changes with your rank, so guild folk know you on sight. Needs the row above.
  Notes:
- [x] **A wayfarer's horn for your company** `S` ^ga-horn
  Heals those around you by 6 health.
  For us: a horn that calls the guild members travelling with you to your side and steadies them. The guild bell only works in the tavern, and goat horn calls are for lords and hunters.
  Notes:

## Frontier Relics

Weapon arts belong to the Arsenal's sword stance by your ruling, so these would be trinkets anyone can use. Each would be a rare find in a place that suits it, with a long wait between uses.

### Relics to find
- [x] **Storm compass** `M` ^fr-storm
  A blast where you look, up to 10 blocks away, that throws foes up.
  For us: it points toward storms, soaks up lightning, and lets one strike go where you aim.
  Notes:
- [x] **Guardian's gaze lens** `M` ^fr-lens
  A blast where you look, up to 26 blocks away.
  For us: a guardian's eye from an ocean monument. Hold it steady on a foe and the beam builds, as a guardian's does.
  Notes:
- [x] **Void-rift shard** `M` ^fr-shard
  Jumps you up to 22 blocks to where you look and hides you for 3 seconds. The mod can put you inside a wall.
  For us: a blink for people without a power, found in the End, that always lands somewhere safe and wears out.
  Notes:
- [x] **Tide-caller's diadem** `M` ^fr-tide
  Heals everyone near you who isn't a monster by 6 health.
  For us: a circlet from ocean ruins that mends your friends, stronger in rain or water.
  Notes:
- [x] **Hearthwine flask** `S` ^fr-wine
  The same heal as the diadem.
  For us: a Kitchen drink. Pass it round a campfire and everyone who shares it is warm and mends slowly for a while.
  Notes:

## Runeknights

Our grave knight has the rest. These two moves reach further than anything on that road now, except Grave Grasp.

### Grave knight moves
- [x] **Rime Chains, for the frost path** `S` ^dk-chains
  Holds a foe nearly still for 7 seconds from up to 18 blocks away.
  For us: chains of ice from the ground. A Grit save can break them, and great foes are only slowed. Rime Blow has to be struck up close.
  Notes:
- [x] **Ruin Coil, for the plague path** `S` ^dk-coil
  A bolt of death up to 22 blocks that heals you for 40% of the harm.
  For us: it hits harder for each sickness on the foe. The Sorcerer's Soul Siphon is close to this, so skip it if that's enough.
  Notes:

## Iron Palm and Monster Wardens

### Gear
- [x] **Star metal knuckles** `S` ^ip-star
  One of the mod's five knuckles.
  For us: star metal is already smelted for our tools, but our knuckles stop at netherite. Forged at the anvil like the steel ones.
  Notes:
- [x] **A silver sword sworn at a lake** `M` ^mw-lake
  The mod's Lake-Oath blade is a plain item that gives strength, speed and toughness for about 10 seconds.
  For us: a short quest for a Hunter of Glassmere, the lodge by the cold lake, ending in a named silver sword. We have an Excalibur, but it isn't tied to a lake.
  Notes:

## Already ours

- **Runeknights:** the grave knight's blood, frost and plague paths, rune-carved blades, grave plate, and a pull like Ashen Grasp.
- **Iron Palm:** the Monk's Way of Force (Great Palm, Force Sphere, Stone Fists), knuckles, hand wraps and a sashed jacket.
- **Monster Wardens:** the Hunter's five signs and their strong forms, silver and steel swords, four lodges with medallions, reflexes, draughts and the bestiary.
- **Artificers:** traps, mines, powder bombs, the pocket mortar, the box crossbow, flintlocks and the spring-back shot. Nothing new here.
- **Skill Trees:** class trees and the Orb of Forgetting. The mod's "tree" is a list of six buttons, and its points can't be spent. Nothing new here.
- **Guild Contracts:** town boards, bounties, monster contracts, guild trips and the journal.
- **Three Guilds and Relics:** fire and ice staves, rumours, and relic weapons that steal life, burn or freeze.

## Leave out whatever you pick

- **The jars.** Nothing in them can be crafted or found; items come from creative or a command. The swords have no attack damage, and the cast keys work with empty hands.
- **The eight cast keys** (J, K, M, N, O, P, U, Y). Our pack already uses every one.
- **The commands.** One is `/skills`, which we already have.
- **The art.** 64 pictures drawn from seven shapes in different colours. The crossbows and staves are the sword picture.
