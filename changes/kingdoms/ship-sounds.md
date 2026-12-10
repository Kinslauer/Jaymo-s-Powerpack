# Ship sounds: creaks, sails and storms
- **Helm ships sound like ships** (Andy, when Shippy Ships left: "we should reuse the sounds"). Shippy's licence forbids copying its files, so the same three jobs are done with fresh CC0 Freesound recordings (credited in `sounds/ship/CREDITS.txt`), on top of the game sounds a hull already made under way:
  - **Creaking timbers** (`ship.creak`, 10 recordings): often under way and louder the faster she goes; now and then while she lies still afloat; deeper on a bigger ship; more and louder in a storm.
  - **Sails** (`ship.sail`, 4): canvas flaps and snaps while her sails are set, harder and more often in a strong wind or when she points too close to the wind to fill them. Letting the sails fall or furling them rustles (`ship.sail_set`).
  - **Storms** (`ship.storm`, 5): under a thunderstorm her hull groans and the swell heaves against her.
- Class: `sailing/ShipSounds`, called from `Ship.tick`. Subtitles in `lang/parts/ship.json`.
- Built; not played or listened to in game.
