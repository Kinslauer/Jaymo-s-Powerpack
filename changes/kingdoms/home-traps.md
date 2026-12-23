# Some homes are trapped against thieves

- Once a nanite nest has taken root in your world, a few houses and shops in fiefdoms and kingdoms keep a trap by a chest: about one house door in
  seven and one shop door in four.
- **Moss Trap.** A square of purple moss in the floor before the chest. At night it snaps on anyone who isn't welcome there and wakes the house. Sneak
  over it, or dig it up. The household, their guests and the town's friends walk over it safely.
- **Sentry Eye.** Set in the wall across from the chest, watching for people. A theft it sees counts as seen by the household, even if they're asleep.
  Stay out of its sight, block its view, or right-click it to watch for something else.
- You can spot a Moss Trap the way you spot a tripwire, and a Tinkerer with Dismantle can take either one apart.
- Technical: new `HomeTraps`, run once for each door as `NightLocks` first locks it. `Theft.crimeWitnesses` asks it when nobody saw. One game test
  covers laying them; not seen in a game yet.
