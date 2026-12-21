# Crow flocks fly in from out of sight instead of appearing mid-air
- Andy: "You can often spot birds spawning in groups in mid air and slowly floating down, they should spawn out of sight and fly up". The groups were the field crows (`FieldCrows`): a flock of up to 5 was made 5 to 8 blocks over a field 14 to 40 blocks from a player, in plain view, and fluttered down the way a parrot falls.
- **Field crows** now come in from a spot 40 to 56 blocks from the field, 6 to 10 blocks over the treetops, that no player can see (behind them or behind the land) and where the land is ticking, already flying, and fly down to the field (`Crow.FlyIn`, given up after 30 s or once on the ground near the spot). If no hidden spot turns up, no flock comes that time.
- **Karma crows** (the crows over a bloodstained player, `KarmaMarks`) come in the same way from 28 to 44 blocks off, instead of being made high in the sky near the player.
- The hidden-spot test is shared (`OutOfView`), the same one the carrion birds over bodies already used (`wild/HuntWays`).
- Built by CI only; not played. Not checked in game: that flocks reach the fields and land, how far off they're first seen.
