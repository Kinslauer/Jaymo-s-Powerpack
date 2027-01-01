# faults seen in the night's films: the ultimate's light, the long punch, the body block and more
- Charging a great ultimate no longer fills your own view with its ball of light; everyone else still sees it at your chest. The
  same goes for any ball held at your own body, never for a dome (`MagicFxClient`).
- Heaven's Armoury's gates are gold against a day sky, no longer pale cyan, with the added light on their rims only
  (`ArsenalArmouryRenderer`), and the nanite flurry's fists are amethyst, no longer white boxes (`BarrageLook`).
- Nanite long punch: a dropped item in front of a block in digging reach can be snatched. Press on the item and the hold is the
  punch's, and the block behind isn't dug; with the right tool for that block in hand you still dig (`PunchClient`, `HeldInput`).
- The Pallbearer's steps leave grass, podzol, moss and mud alone, as they already left dirt and stone (`Pallbearer`).
- The key clash window waits while you ride, are off the ground, are down, have a boss's bar up, or something near is out to hurt
  someone (`KeyClashes`).
- The body block shows bad water: the Thirst bar turns murky and the word "Thirsty" stands under it while it lasts. The chat's
  lines move up over the block instead of being written across it, except while the chat is open to type in (`BodyBlock`).
- On a slow game the key panel stays under the map instead of slipping behind it (`HudZones`, all three copies).
- The interact key says "See to the animal" for a dragon, camel, llama or anything else you ride that isn't a horse, donkey or mule
  (`InteractShare`).
- Type-checked only: not built with Gradle, not played. The colours, the chat's lift and the snatch need a look in the game.
