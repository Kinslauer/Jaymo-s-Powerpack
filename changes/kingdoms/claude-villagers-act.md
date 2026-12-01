# NPCs act on what they say: run for help, work, bury the dead, hold umbrellas; diggers only want a body
- **Threatened**: someone you threaten runs to the nearest guard (64 blocks) and tells them, and the guard comes and warns you; with none about they run and hide. A guard you threaten answers back instead of calling for guards. Neither has small talk for you for 5 minutes. `RunForHelp`.
- **Civilian armor**: one who is no longer a guard gives back their issued armor and harness, but for mail. What they found or were given stays. `GuardKit.civil`.
- **Diggers** go for people only when unfed, with no body about and none of the pack hauling one. They carry a corpse, or drag off someone downed alive, to the warren or well away; that feeds the pack for a day. They still fight whoever strikes them, corners them or falls in a pit, and leave iron golems alone. `Digger`.
- **Mounted fights**: short foes and riders can reach each other (mounts up to 2.5 blocks tall). `MobMountedReachMixin`.
- **The dead**: one called to a fire no longer says they are burying the dead. Gravediggers stick to it, hold a shovel, fetch the body and carry it to the hole. `Gravediggers`.
- **Trades**: anyone with a workplace near a player is seen working in any town and world, modded trades too, and is sent to work if dawdling. Butchers cut meat. `WorkScenes`. Soldiers on the march no longer carry letters.
- **Umbrellas and tools** stay in hand (MCA emptied them), and an open umbrella is held upright. `Parasols.keepsHand`, `UmbrellaArmMixin`.
- Built; not played.
