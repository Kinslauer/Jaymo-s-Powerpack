# Better Combat out - NPCs fight vanilla until the new fight reaches them
- Better Combat left the pack with Powers' old fight (2026-12-25, Andy's ground-up combat rebuild). `BetterCombatBridge`
  no longer reads it: a weapon gives NPCs no moves or hold pose, so they fight with vanilla's melee until the rebuild's
  NPC step; a scythe still mows and a katana still has its grip and demand, by the item's name. Its attack-pick mixin,
  the 103 weapon files and the Within moves are gone, and it is no longer compiled against or suggested.
- PowersCompat follows Powers' moves: combat mode is `fight.FightMode`, the skill bar keys `core.BarKeys`, how a weapon is
  carried `gear.WeaponKind.carry`. Everything it reached in the old fight (guards, strings, takedowns...) is looked up
  and found missing, as with an older Powers.
- Built; not played.
