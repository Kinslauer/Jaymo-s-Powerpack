# Immersive Armors faction, guard and stall placement

Added optional compatibility for **Immersive Armors** (`ImmersiveArmorsCompat`, by registry id with no compile dependency):

- **Steam Towns (`GuardKit`, `SteamTrades`, `FrontierWear`):** Steam Town guards wear varied mixed pieces of the Steampunk set (1 to 3 slots per guard, hashed per guard so they don't all wear identical full suits), and Steam Town armourers and engineers sell Steampunk pieces.
- **Tideborn havens (`GuardKit`, `FrontierWear`):** Tideborn guards can be issued Prismarine armour, and Tideborn armourers sell the set.
- **Barbarian camps (`GuardKit`):** human barbarian raiders can wear pieces of Warrior (cold/temperate camps) or Bone (dry/swamp camps) armour.
- **Realms, villages and undead (`GuardKit`, `FrontierWear`, `MonsterGear`):** village militia and armourers carry Wooden armour; northern armourers sell Warrior; iron-rich realms' heavy veterans and armourers carry Heavy armour; Faith-creed realm leaders wear Divine armour and their armourers sell it to sworn followers at favour tier 2+; shepherds sell dyeable Robe armour; high-tier undead (`MonsterGear`) rarely spawn in Bone or Wither pieces.

Not tested in a live server/client run with Immersive Armors loaded yet (compiled cleanly against 26.3).
