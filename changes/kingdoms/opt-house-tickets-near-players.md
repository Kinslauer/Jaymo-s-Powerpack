# House commissions keep their town loaded only while someone's near
- A player's house commission kept its site and the town's storehouse loaded (every villager in them ticking) with nobody there, and each builder kept his own chunk loaded even asleep. Now the land is kept loaded only while a player is within 128 blocks of the site, the storehouse or the builder, never while the commission is stalled waiting for materials, and never by a sleeping builder (`HouseSites`, `Construction`).
- A house goes up only while someone's near; it carries on where it stopped when you come back.
- Built by PR checks; not played.
