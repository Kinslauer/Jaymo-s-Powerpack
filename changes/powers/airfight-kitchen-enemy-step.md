# AirFight enemy step & air tracking with Kitchen ragdolls and web launchers
- **AirFight + Kitchen ragdolls** (`AirFight`, `KitchenCompat`): Kitchen-ragdolled launched mobs now keep apex hang, rising spacing, enemy-step dip, and plunge drag via `KitchenCompat.setLimpSpeed` instead of being skipped or losing `STEPPABLE` after 3 ticks.
- **Web launcher integration** (`WebLead`, `WebRisingKick`, `AirFight.markLaunched`): foes yanked up (`Sneak+B`), pulled up mid-air (`B`), or launched by Web Rising Drop Kick now immediately enter `AirFight` launch tracking so Enemy Step, aerial juggles, and Plunge Slam chain cleanly off them.
- Built and verified in-game on Steam Deck (`film1` Web Slinger aerial fight).
