# ops: what Kingdoms keeps for a dead character's restore
- `KeptLives` (called by Powers' `/deadcharacters`): keeps, as a life ends, the MCA look, name and gender, the player's last MCA rebirth, how many lives they've had (villagers' memories), when their life ended for animals and companions, their story's start, and their bank balances and loans (realm banks and the trade city bank). A restore puts all of it back, so villagers, animals and companions still away remember the old life when they load, MCA shows the old face, and the bank books are as they were.
- Not undone: villagers about at the rebirth already forgot (MCA hearts, memories), animals then about went wild, companions then about were lost, a marriage or family the rebirth ended, a party left, and what an heir was paid (they keep it).
- After a restore the new life's story stops what it was doing (road, landing) and the body's perks are put on again (`Skills.refresh`, `Feats`/`Paths.attributes`).
- New: `KeptLives`; `Banks`/`CityBank.kept`+`bringBack`, `McaBridge.kept`+`bringBack`, `LifeStory.lifeRestored`.
- Built; not played.
