# nanite body, part 8 - game tests

- **The nanite body has game tests (Z4).** `gradlew runGametest` starts a bare server with Powers and only the mods it needs, runs every test in `src/gametest`, and fails the build if one fails. Every pull request runs them, as the "Nanite game tests" check. The 17 tests cover:
  - powers opening bit by bit;
  - the mineral store and energy costs;
  - a tag and a hunter's mark showing only to their owner, and the mark running out;
  - nanite folk landing unhurt;
  - streaming through bars and leaves, and a jail holding a body that isn't the scout swarm;
  - dead neons flickering while sound panels stay lit;
  - the suit's colours.
- Cut, named: Nanotech Body's own 18 tests were screenshot films of a running game. They need a display and the whole dev pack, which doesn't start on its own (MC2 Interactive Foliage wants Sway). So these tests check the same rules on a server instead, with no pictures.
- Fixed along the way, for a server without the rest of the pack: the Armored Foes loot overrides load only with Armored Foes. The Los Perrito Alex's Caves gear table now leaves its items out when Alex's Caves isn't there, instead of failing every other future loot table.
