# Frost, Tide and Magma Titans (ported from Celestial Ascent)
- **Frost Titan** (`titans/FrostTitan`): slam, a line of ice spikes, frost breath; **Glacial Wrath** (second stage): a ring
  of packed ice as it changes, and a blizzard; **Absolute Zero** (third stage): the ground ices over and whoever stands
  still freezes ("Keep moving or freeze!"). Its cold takes body heat through Kitchen's body temperature when Kitchen is
  there, and freezes like powder snow either way.
- **Tide Titan** (`titans/TideTitan`): tidal wave, whirlpool, thrown tridents; **Rising Tide**: drowned rise to fight
  for it, a water jet, three tridents at once; **Tsunami**: a wide wave rolls out across the arena and knocks down and
  half drowns whoever is on the ground when it passes ("Jump over the wave!").
- **Magma Titan** (`titans/MagmaTitan`): falling meteors, eruption, flame breath, a burning ring round it; **Molten Core**:
  lava pools; **Cataclysm**: six fissures glow, then burst, then six more turned between them; rock they cross is
  scarred to magma and heals back (the volcano's block budget) ("Stay off the glowing cracks!"). Faster in its last stage.
- **Sigils**, never at a crafting grid: **Frost** – snow falling into an empty cauldron on a block of amethyst; **Magma** –
  lava dripping from dripstone into an empty cauldron on a block of amethyst (the amethyst turns to calcite either way,
  `mixin/TitanSigilCauldronMixin`); **Tide** – now and then a catch on the open ocean on a full moon's night.
- **Shrines and altars**: each titan's own shrine and altar (the storm altar is now `titans/TitanAltarBlock`, one class
  for all four). Frost shrines on frozen peaks, snowy slopes and ice spikes; tide shrines as sea stacks in the oceans
  (not the deep ones); magma shrines in the Nether's nether wastes and basalt deltas, and on the ashlands.
- **Drops**: each titan's core and 3-5 Titan Shards. A **core** used with the spell tome of its element in the other hand
  (storm: lightning, frost: ice, tide: water, magma: fire) binds into it: the tome glints, names whose core it holds, and
  its bolts hit 30% harder. One core per tome.
- **Shrine maps** (`titans/ShrineMaps`): armorers, weaponsmiths and toolsmiths add maps to the storm and frost shrines from
  journeyman and to the tide and magma shrines from expert (emeralds and a compass, priced in the local coin); the Keeper
  sells any of the four in talk ("The titans.").
- **Boss constellations** (`bosses/BossConstellations`): killing a staged boss lights its constellation in your night sky
  for good, in its colour: Storm Titan – Aquila (+0.5 luck), Frost Titan – Corona Borealis (+2 health), Tide Titan –
  Cetus (+0.5 luck), Magma Titan – Scorpius (+2 health). For the players who earned its loot and whoever struck the last
  blow.
- Fixed: discovered constellation lines in the night sky looked their stars up by the wrong number, so they joined the wrong stars or didn't show.
- Five new story hints (353-357).
- Built; not played. The three titans, their moves, the sigils, shrine placement, maps and the lit constellations haven't
  been seen in game.
