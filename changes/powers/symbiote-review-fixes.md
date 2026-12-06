# Symbiote review fixes: sleep walk keeps the suit, lava heave, rescues respect protected land, Carapace and Aegis
- **Sleep walk**: a host who went to bed suited wakes suited again (the tick's closing save wiped the suit straight after it came back) (`WebSymbioteSleep`).
- **Lava heave**: costs 12 satiety and 15 stress once, not twice; at most once a second; leaves you alone under Fire Resistance (`WebSymbioteReflexes`).
- **Rescues**: breaking ice over you, tearing you out of sand or gravel and clearing powder snow no longer break blocks in spawn protection, adventure mode or land you can't build in (`WebSymbiote.mayWork`, as the arm's digging uses).
- **Item saves**: an apple or totem save no longer throws away the tick's other symbiote changes; the totem never lowers your health.
- **Carapace**: its 8 soak hearts now actually appear (room is made for them), and when it softens it takes back only the hearts it added, not a golden apple's. Carapace and **Aegis** no longer strip a potion's or beacon's Resistance when they end.
- **Aegis**: answers in a suit rescue and in creative like the radial says, not only from bond 30.
- **Wall crawl**: no stamina spent while flying, riding, in lava, swinging or gliding next to a wall.
- From an ultra review of the Symbiote 1.1.3 PR (#2169). Built; not played.
