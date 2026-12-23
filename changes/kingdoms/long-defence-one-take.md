# The Long Defence in one take - the lore film restaged as the two-minute version, hero to hero down the line

- Andy (2026-12-23), of the drawn one-take film: "can you do an in game render for both now?"; his answers on the
  questions page: "Replace it with the one-take version: hero to hero down the line, clearings spread through the wood,
  then the chase, about two minutes", "Staged: the same shots and timing as the drawn films, acted by the game's real
  models, animations and effects", "In the game the film stays wordless". Carried over from his notes on the drawn film:
  "the skirmishes should be spread furhter apart in the forest", "the soldiers should stomp on the fires instead of
  everyone doing the same animation", the Quiet One in "the white symbiote ... it's supposed to adapt to the armor he
  is in, and become the cape at rest", and "brighter" (strong moonlight, the firelight taking over).
- **One take, 1 min 57 s** (was 57 s in cuts). The camera leaves the Keep's wall, comes down the road to the ford where
  the line holds, and goes up the road through the wood from one of the four to the next, each in a clearing of their
  own 13 to 17 blocks from the last: Ambrose's day, Thessaly's wall of light, Grimsby's blade, Varro's fire. At the
  road's end the sorcerer raises the dead under black flame; Varro's marked orc turns on them; the line comes up, holds
  and opens a road. The white comes up over the fifth, who runs that road, slings himself from two trees and comes down
  on the sorcerer. The dead drop. The camera goes back the way it came, past soldiers stamping out the fires, to the
  four walking home, who fade, and the last figure on the road. Every shot is from the same side of the line.
- **A real set, on your screen only**: the Keep, the road and its torches, the ford and its stream, and the wood are
  blocks laid over the land where the film plays (they were floating boxes), with the burning trees in real fire. The
  film waits in the dark (3 s at the most) until they are drawn. The world's own land is back when the film ends or is
  skipped; the server never hears of any of it. As before, anything somebody built on that ground is left standing, so
  open country suits the film best.
- **A bright, clear night**: strong blue moonlight, a moonlit haze that turns to firelit smoke where the wood burns,
  and warm firelight on whoever stands by a fire. The film clears rain for its length. Shader packs light the world
  themselves and take none of this.
- **Stamping the fires out**: 18 new ways of doing it (what the legs do, and what the arms do meanwhile), so no two
  soldiers match; a spent man stands with his hands on his knees or an arm across his brow.
- **The fifth's white**: where Jaymo's Powers is loaded, his suit is its white symbiote laid over whatever he wears
  (with Fantasy Armor, the Redeemer's plate shows through it in white). At work it throws out cords; at rest it hangs
  as his cape. Made in code from the two mods' own textures; nothing was painted.
- **Gone from the film**: the relay of blows down the line, the pairs back to back, each hero's own cut-away shot, the
  sorcerer's guards and the stakes. The imps stay.
- **Low-end mode**: every other recorded particle, half the fire, smoke and spark allowance, and no extra light from
  the fires.
- A game that had recorded the old film for itself no longer plays that recording in place of the new one. The player
  is kept from harm through the opening wait as well as the film.
- Commands are as they were: `/kingdom film long_defence [players]` (op), and in creative `/kingdomfilm play
  long_defence` and `/kingdomfilm record long_defence`.
- **Cost**: the camera is worked out from the tick alone. The shipped recording is 428 KB (was 3.4 MB): 173 figures
  (was 122), 19,517 particles over the whole film, 972 in its busiest second and 82 in its busiest tick (was 245,926,
  7,127 and 372). Effects that aren't recorded are capped each tick at 36 black flames, 10 sparks and 8 smoke plumes.
  Laying the set is done once, before the first frame.
- Classes: client `LongDefenceTake` (new: the script), `LongDefenceSet` (new: the ground, wood and Keep),
  `FilmCamera` (new), `FilmNightAirMixin` (new), `LoreFilmClient` (the old film's staging taken out), `FilmTape`
  (version 2), `FilmGear`, `FantasyArmourLayer`, `DarkNights`; `LoreFilms` (length), `FilmActor` (drawn from 144
  blocks), `Moves`; `tools/humanoid_moves.py` and the three animation files it writes.
- Played six times in a dev game in the cloud (software drawing, 1280x720): staged and recorded in normal mode, then
  replayed from the shipped recording in low-end mode; both keep real time (118 s), and the shots match the drawn film
  at 16 moments. The Second Defence was played from its recording as well. Not tested: under a shader pack, by ear (the
  cloud has no sound), on a kingdom's seat, in multiplayer, in the full pack, or on a real graphics card.
