# Hunter's Road 8 (gear): the hunter's armour sets
- **Hunter's leathers** (light, 4 pieces): each piece worn quickens the step and cuts how far mobs notice you. Chosen from quiet, quick, dodge: quick and quiet.
- **The alchemist's coat** (4 pieces): each piece worn gives more room for toxin before harm, quicker drinking of hunter's brews and the flask, and longer brews (monster brews' ten minutes too); every second piece makes a bottle of spirit refill one more slot.
- **Hunter's mail** (heavy, 4 pieces): each piece worn is faster than other heavy armour, hits monsters (Kingdoms' monster kinds, not people) harder, and outlines monsters under half health for the wearer alone, from further off with more pieces. Forged at the Smithing Anvil from iron ingots (no grid recipe).
- The leathers and the coat are sold by tailors (Kingdoms).
- Classes: `armory/hunters/HunterSet`, `HuntersGear`; client `MailMarkClient`. Hooks: `Toxicity.ROOM`, `Draughts#drink`, `Refills#refill`, `DraughtItem` and `HuntersFlask` use time, `ArmourEase#noticed`, `AlchemyPicks#incoming`.
- Built; not played.
