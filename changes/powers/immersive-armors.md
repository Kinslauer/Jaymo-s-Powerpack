# Immersive Armors pack integration, Slime off and Wither 3rd-hit rule

Added **Immersive Armors 1.8.3+26.3** (GPL-3.0-only, Conczin / Luke100000; shipped untouched via Modrinth) to the pack (`build.gradle`).

- **Preset (`ImmersiveArmorsPreset`):** sets `config/immersive_armors.json` once per install so random vanilla mobs don't spawn wearing Immersive Armors sets (`mobEntityUseImmersiveArmorChance: 0.0`), leaving faction and mob placement to Kingdoms.
- **Slime Armor off (`ImmersiveArmorsRules`, `ImmersiveArmorsJei`, `data/immersive_armors/recipe/slime_*.json`):** Slime Armor's four recipes are disabled, its pieces are removed from creative tabs and JEI, and its chest loot entries are stripped from Immersive Armors' loot lookup.
- **Wither Armor retaliation (`WitherThirdHitMixin`):** Wither Armor's wither retaliation now triggers on every 3rd hit taken by the wearer instead of every hit (keeping its Wither damage resistance).
- **Durability:** all enabled sets automatically pick up `ArmourWear`'s 30% durability and broken-piece rules.

Not tested in live multiplayer or with the Immersive Armors jar running in a client session yet (compiled cleanly against 26.3).
