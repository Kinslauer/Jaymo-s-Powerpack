# Soulslike weapon keys, upgrades and the first boss weapons - Ruinblade, Daybringer
- **Weapon keys**: a Soulslike weapon's ability and a trick weapon's form switch sit on Kingdoms' skill bar (Soulslike Ability, Switch Form), on keys you bind there. No commands.
- **Upgrades**: at a smithing table, a Netherite Upgrade template and a Starforge Shard raise a Soulslike weapon one level, up to 5. Each level adds 1 damage and a little speed, and makes its moves stronger. The moonlight swords upgrade too.
- **Ruinblade** (the Decaying King drops it): ultra heavy (11 damage, a shield it strikes stays down 5 s). Hold and let go: Sword Leap, a leap whose landing blasts the ground, wider and harder the further you fall, with no fall damage; let go early, the blast at once. Omnivamp: strikes heal 4, every 2.5 s.
- **Daybringer** (the Day Stalker drops it; or a golden sword and a Sovereign Soul): strikes set foes alight and build holy wrath in the undead; an undead slain with it may burst, burning and striking the undead around.
- **Empowered Daybringer** (a Daybringer and the Day Stalker's Sovereign Soul): the same, harder. Hold and let go: Chaos Storm, the Day Stalker's flame pillars rise all round you (25 mana). Ability key: Veil of Fire, holy fire bursts from you and a veil of fire burns everything at arm's reach for 10 s (20 mana).
- The three are drawn in 3D with their old animations (GeckoLib, item model type `jaymospowers:souls_geo`).
- Classes: `soulslike/SoulsWeapon`, `SoulsBar`, `SoulsLevel`, `SoulsFall`, `BossArms`; mixins `SoulsSmithingMixin`, `SoulsFallMixin`, `SoulsHurtMixin`; client `soulslike/SoulsGeoModel`.
- Built; not played.
