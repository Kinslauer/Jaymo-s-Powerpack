# combat rebuild, step 1 - one fight core, real blade hits and clashes, the greatsword
- Andy (2026-12-25): "the biggest emphasis i want in combat are those real hit box collisions and clashes" and "start with
  the cleave additions for animations". The new core (`fight/Swing`) runs the **greatsword** only so far; every other weapon
  is still vanilla's until step 2. Combat mode has to be on.
- **The blade hits what it touches** (`fight/BladeSweep`): the server poses the body with the same clip that's drawn and
  sweeps the edge between ticks through body-part boxes, so a cut lands on the arm, leg, head or body it passed, once a
  stroke. Nothing behind you or beside the swing is hit.
- **Clashes**: two blades that meet mid-stroke clash. The stronger blow (damage, move, weapon weight) goes on, 30% harder,
  and the other is thrown back; within a tenth of each other both are.
- **Walls**: a blade that meets a solid block glances off into a jolted recovery. Leaves and other soft blocks don't stop it.
- **Cleave's animations** (DH1120, MIT) on the body in both views: two strokes that chain, their recoveries, the idle, walk
  and run; a trail behind the edge and a camera kick when it lands.
- **Greatsword**: a heavy core over a breeze rod. Thrown down it lands with a thud and stays till it's picked up by looking
  at it and pressing use; walking over it doesn't take it.
- Each part has its own switch in `config/jaymospowers/fight.properties`: `swings`, `blade_hits` (off = a box in front),
  `clashes`.
- Game tests: `fight/SwingTests`.
