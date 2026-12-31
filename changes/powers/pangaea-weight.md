# the joined land is heavier, and you feel it in falls, throws and training
- **A fifth heavier** (Andy's Pangaea picks, 2026-12-31): once the lands have joined, everything on them weighs a fifth more than it did, over what each piece's own world weighs. An ordinary jump still clears a block (1.10 blocks, was 1.25).
- **Falls hurt more** on the joined land, by as much as the ground is heavier, up to twice as much on Rustfall's piece. Somebody with the Solmeri's gold is at home on heavy ground and falls as before.
- **Throws land short**: arrows, thrown weapons, everything thrown and dropped items come down as the ground there weighs, and people and things you throw with Grab and Carry go less far. On the Moon's piece they go farther.
- **Heavy pieces train a Z Fighter faster**: Rustfall's piece as Rustfall itself does (twice as fast), Solmere's piece about 1.4 times.
- `pangaea.PangaeaRules#weight` (server and client; `PangaeaSky.Over` tells the client), `ZFighterSpace#weigh`/`#fallHurts`/`#training`, `mixin/UpfallShotMixin`, `core.Carry#fling`. Operators: `/pangaea here` says how heavy it is where you stand.
- Game tests: the sums, and an arrow's fall before and after the lands join. Built; not played.
