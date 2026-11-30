# Mohknee's tribes - red ironstone, the pillager band, those who went east
- **Red ironstone** (`RedIronstone`, Andy 2026-11-29: the tribes' scarce ore, players can mine it, it and everything
  built from it carries a low-noise damascus streak of redstone and differs from iron only in looks). It lies only in
  Mohknee's open hill country (meadows and windswept hills, 24-90 blocks above the sea, not forest): about one new such
  chunk in 12 gets a seam bared across the slope, half of those a lump buried 8-28 blocks under it. Stone pick or
  better; it drops raw red iron (fortune works as on iron ore), which smelts or blasts to a red iron ingot. The ingot
  is in `c:ingots/iron` and crafts 1:1 into a plain iron ingot. The red iron sword, axe, pickaxe, shovel, hoe and four
  armour pieces have iron's exact numbers and mend with either ingot (`jaymoskingdoms:red_iron_materials`). Red iron is
  kept out of vanilla's `iron_tool_materials` tag on purpose: the iron sword recipe uses it, so red iron would match
  both swords' recipes. Art from `tools/gen_red_ironstone.py` (vanilla iron art with the streak; rerun with a 26.3 jar).
- **Mohknee tribes**: round a Mohknee realm only barbarian camps rise now (no illager, goblin, orc, pirate or sky
  camps, and no bandit camps on Mohknee roads). A camp for a mainland realm never pitches on Mohknee, and the other
  way round. A Mohknee camp pitches beside a cut of red ironstone (a few blocks bared just behind it) and starts with
  6 raw red iron and 3 ingots in its stores. Half its raiders carry a red iron axe or sword, one in three wears the red
  iron helm, and its chief has the red iron axe and chestplate.
- **The pillager band** (`MohkneeBands`): one Mohknee camp in 5 has 2 pillagers and a vindicator living in it, as
  camp illagers of the barbarians' own camp. They wear the tribe's hide jerkin and red iron helm, the vindicator a red
  iron axe, and bring 16 arrows and a crossbow to the stores. While any of the band lives, every third member of the
  camp's raid party is one of the band. The band and its camp never target each other (`ThrallTargetMixin`,
  `Barbarians.prey`, the illagers' own hunt), and the band spares whoever its camp spares. Other Mohknee tribes keep the
  mainland feud with them. The band understands the camp's tongue: a player who speaks it hears them plainly and can
  talk with them without the illager tongue. The camp's barbarians understand illager talk: a player at the illager
  tongue's talking level understands them. Half the band's chatter is new mixed lines, and time on a banded camp's land
  teaches the illager tongue as an illager camp does.
- **Those who went** (`MohkneeTravellers`, Andy 2026-11-26): a few home-continent villagers made the crossing (1 in 4
  of a ship's crew, 1 in 20 by the shore, 1 in 150 inland; always the same villagers) and brought back a keepsake (iron
  sand, raw red iron, a red iron ingot, a maple or ginkgo sapling, a red spider lily). "Ask About the East" on the
  Interact page: half tell it gladly and name the keepsake, half deny they ever went. About a third of a villager's
  talk of the east names a neighbour within 48 blocks who went, and what they brought back.
- Built; not booted or played. Not checked in game: seam frequency on a real Mohknee map, the cut beside a camp, MCA
  barbarians and the band side by side, the mixed raid party, the Interact button.
