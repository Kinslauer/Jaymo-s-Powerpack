# The Reason teaser in the game, part 1 - the frozen field: two hosts, a stopped clock, one knight walking through it

- Andy (2026-12-23), of the drawn teaser: "this. was. incredible. can you do an in game render for both now?". His
  answers on the questions pages: "Staged: the same shots and timing as the drawn films, acted by the game's real
  models, animations and effects"; the teaser plays "Only by a command, for recording. Players don't run into it", "In
  parts, each merged so you can watch it: the frozen field's opening and ending first"; for where: "Both: it plays
  where I stand, and a second command finds a fitting place and takes me there"; "About 300: the front ranks as thick
  as I drew them, thinner behind, and the orcs still coming over the hill"; "The film's own actor bodies, as in The
  Long Defence, wearing the pack's real harness, helms, weapons and shields"; "Always a clear dawn on my screen,
  whatever the world's own time and weather". From his notes on the drawn film: "Have him remove the plume helmet
  sheate the sword, and drop the shield. The glyphs should follow him as he moves".
- **`/kingdom film teaser [players]`** (op) plays it where you stand, on the world's own ground, facing the way you
  face: the blue lion's men come from behind you, the orcs from ahead. 36 seconds, no words, no voice. Until the
  middle parts exist it plays the opening and then the ending. No book and nobody in the world plays it.
- **`/kingdom film place teaser`** (op) looks for open ground for it and takes you there, facing east so the sun comes
  up behind the orcs. It plays nothing: look the place over, then run the first command. It reads the land as the
  world would make it, out to 1,536 blocks, without loading any of it: dry, level within 3 blocks where the lines
  fight, no forest, swamp, shore or realm's land. It can't see what was built or has grown there, and the film leaves
  anything on its ground standing, so it looks for bare country first (grassland, a snowfield, desert) and takes country
  where scattered trees grow (a savanna, a mountain meadow) only when it finds none, saying so. In either it prefers
  a place whose far end rises 5 blocks or more (the orcs' hill).
- **The opening** (26 s): the orcs come over the far end at a march, drums and horns going; both hosts break into a
  run; ten knights ride in with couched lances, one of them over the front rank; arrows fill the air. A step before
  the lines meet, time stops, with Time Stop's own look and sound from Jaymo's Powers when it is loaded: the drums and
  horns cut dead, every man, horse and arrow hangs where it was, the front ranks caught in the middle of their blows.
  One knight walks out between the lines with the glyphs about him, lifts off his plumed helm, sheathes his sword and
  lets his shield fall, and walks down the gap to a farmer with a hoe. White.
- **The ending** (10 s): out of the white he walks clear of the last of them; time starts; every arrow comes down
  (one that lands on a man kills him, the rest stand in the turf); the lines meet, the horse comes down among the
  orcs; Notus passes low overhead at its true size with a rider; black; the title and "what's yours".
- **Who is in it**: 236 on foot in the two lines (thick in front, thinner behind) with the orcs' warlord and the
  farmer, 40 more orcs on the march with 5 drummers wearing the game's waist drums, 3 horn blowers and 4 bearers, 10
  knights on destriers and coursers of the pack's own breeds, 12 standards, 335 arrows. The men wear the pack's mail,
  tabards with the lion, helms, plate and lion shields; the orcs their own gear and red shields. Low-end mode: 130
  in the lines, 27 on the march and half of the arrows.
- **The harness bends**: the pack's worn pieces are laid on the film's actors bone by bone, cut at the elbow, knee and
  waist so a sleeve or a greave follows the arm or the leg (`FilmHarnessLayer`).
- **On the land as it lies**: every figure stands on the ground under it, steps and banks included, under the crowns
  of trees. The knight's close shots, his shield and what the camera looks at keep their heights by the ground under
  his feet (within 4 blocks of him, easing to the land's own by 10), so a bank beside him doesn't leave the camera
  looking up at his belt.
- **Skipping** (hold sneak, or the Skip Film key) goes to the title's last second from anywhere, the stopped clock
  included: the clock is started again and Time Stop's look taken off as it goes.
- **Always a clear dawn**, on your screen only, whatever the world's hour and weather. Shader packs light the world
  themselves and take none of the film's own light.
- **Different from the drawn film**, each because of how the game works: the camera never changes its field of view
  (a rule for every film here), so the drawn film's long-lens close shots of the knight are seen from about two
  blocks, head to waist; standards are the game's banners and their cloth doesn't move in the wind; the knight's helm
  has no glowing eye slit; without a rise at the far end the orcs come across the flat.
- **Cost**: staging reads the ground once (about 11,000 columns) and makes the cast, before the first frame. While
  the hosts run and after time starts, each tick sets about 300 figures' places and gaits and the arrows' places;
  while the clock is stopped, only the knight and his shield. Each frame: the camera from its table and two ground
  readings, and each actor's harness (4 to 12 baked pieces, turned into the actor's measure once and kept). Particles:
  turf at most 6 a tick (120 a second) while the lines run and for a second and a half as they meet, blood where a man
  falls; low-end mode shows every other one. Nothing runs when no film is playing, and the server only sends the one
  packet that starts it.
- For filming: `-Djaymoskingdoms.filmSlow=N` on a dev client plays any film N times slower by its own clock, so a
  slow machine can capture every frame (the game's `/tick rate` can't slow the stopped part: a frozen game ticks at
  full speed).
- Classes: client `films/TeaserField` (new: the script), `TeaserKnight` (new: the knight's walk and his shield's
  track, written by `tools/bake_teaser_knight.py` from the drawn film), `FilmHarnessLayer` (new), `FilmArrow` (new),
  `FilmCamera`, `FilmActorRenderer`, `FilmGear`, `LoreFilmClient`, `WaistDrum`, mixins `FilmNoFiltersMixin`,
  `FilmSlowClockMixin` (new); `films/FilmFields` (new: the finder), `LoreFilms`, `FilmActor`, `Moves`, mixin
  `FilmFreeActorMixin` (new); `tools/teaser_moves.py` (new) and the film actor's model and animation files.
- Played in a dev game in the cloud (Kingdoms, Powers and Kitchen, software drawing, no sound): on the flat test world
  and on normal land, on open plains the second command chose 576 blocks from where it was asked (its first pick,
  before it learned to look for bare country, was a savanna with trees all over the field). To the title card each
  time; in low-end mode; skipped from inside the stopped clock, which left the world running and nothing of the film
  behind.
- Not tested: under a shader pack, on a real graphics card, by ear, with a second player, in the full pack, on a field
  with a hill at its far end (none was within the search on the test world) and among trees.
