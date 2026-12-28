# the sigil wreaths' suits are real armour
- **The nine suits** are no longer blocks of light: each wreath calls up a set of Fantasy Armor's, the one nearest to what its element's people
  wear, darkened or lightened in the wreath's colour with its trim alight. Resolve is Forgotten Trace, Hope Wandering Wizard, Wrath Dark Lord,
  Dread Golden Horns, Avarice Evening Ghost, Mercy Wind Worshipper, Devotion Fog Guard, Eclipse Grave Sentinel and Dawn Dawncrest. No headgear.
- It comes on over the body, then the arms, then the legs, and is whole as the suit closes. The wreath hangs out over its breastplate.
- Code: `client/wreaths/WreathFantasyArmor`. Nothing of Fantasy Armor is copied: its models (as GeckoLib baked them) and textures are read as the
  game has them loaded, and coloured in memory. Without it the old suits (`WreathSuitMesh`) are drawn.
- Cost: two draws a bone and at most 198 quads each time over, for a wearer alone.
- The plates and colours were drawn outside the game from the built classes and looked at from three sides. Not played: the coming together, first
  person, slim arms, over worn armour, shaders and low-end mode haven't been seen.
