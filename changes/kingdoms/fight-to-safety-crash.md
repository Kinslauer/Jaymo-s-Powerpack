# server crash when villagers ran from a fight
- **Fixed a crash**: a villager running for safety near a zombie or another mob with no attack target in its brain could stop
  the server ("Unregistered memory fetched: minecraft:attack_target"). It now looks at those mobs' ordinary target only
  (`FightToSafety#after`).
- The same mistake fixed in the vigilante trials' master (`VigilanteTrials#masters`), only met without MCA.
- Game test: `FightToSafetyTests`.
