# The Reason teaser in the game, part 2 - Kingdoms, the city half: a dawn and a court, a festival, four seasons, a stolen crown, a dragon

- Andy (2026-12-23), his picks for the teaser's Kingdoms part, every one as suggested: "In two halves, each merged so
  I can watch it: the city first (the dawn and the court, the festival, the four seasons, the stolen crown, the
  dragon), then the water (the shipyard and the whale hunt)"; the town's own people "are hidden on my screen until it
  ends, so only the film's cast is seen. Nothing happens to them in the world"; "The film's own actor bodies in the
  pack's clothes, as they were drawn and as you picked for the soldiers"; "The blue lion's, as drawn and as the men on
  the frozen field wear. The film hangs its own banners and dresses its own guards, on my screen only"; the dawn "In
  legs joined by hidden cuts: the farm and the gate, the market square, the hall. Each leg fits itself to the real
  gate, square and hall, and the cuts hide in the gate's dark and at the castle door"; "The game's seasons only: fresh
  green, high summer, gold and rust, then snow. The film runs the year over that one street on my screen"; "Always
  Boreas, as drawn, in the snow the seasons shot leaves behind, with his tamer walking up to him". Earlier, for all
  of the teaser: "In real places of a world prepared for filming: a real capital, a real sea, the real Aether. No two
  recordings match exactly"; Boreas at "His true size, with the shot framed closer so he still fills it".
- **`/kingdom film teaser_city [players]`** (op) plays the five city shots in the capital you stand in or near (a
  kingdom's, or a fiefdom's where no kingdom is in reach, within 200 blocks). 44 seconds, no words, no voice. By
  command only.
- **`/kingdom film place teaser_city`** (op) takes you to the bell of a capital to film in: of the twelve nearest
  within 12,000 blocks, the nearest that a city wall rings, kingdoms before fiefdoms. It plays nothing, and says so
  when no wall rings the one it found (the first shot then comes in along the road instead of under a gate).
- **Not in this part**: the one command that plays the whole teaser and carries you from place to place (Andy's pick:
  "Both: one command plays the whole teaser and carries me from place to place, and each part can also be played alone
  at its place for a retake"). Each part plays alone today; the whole-teaser command comes with the water half.
  Until then the five city shots play back to back: in the finished teaser the shipyard stands between the festival
  and the seasons, and the whale hunt between the seasons and the crown.
- **The dawn and the court** (17.6 s), in legs joined by cuts that hide in dark: a farmer hoeing rows outside the
  wall looks up (the rows are tilled on your screen only); in under the gate as its portcullis is wound up, guards
  either side and on the wall; cut in the gate's dark to the square, about thirty people going about, children, pairs
  talking by the bell, a led horse, the lion's standards; up to the keep's real doorway and in; cut at the door to the
  throne room, measured from the real room: the king crowned on the real chair between two standards, his court
  either side, a man answered and sent off, a woman kneeling, the fool capering and at the last leaping at the lens.
  Where the castle stands more than 64 blocks from its bell (a castle outside its town's wall), one more cut hides in
  the sky on the way to it. Where the throne stands at the head of a banquet table, as the game seats rulers in the
  pack's castles whose largest room is a dining hall, the court sits down the table's sides, the petitioners stand
  beside it and the fool vaults onto the board.
- **The festival** (6.6 s): night on your screen. A bonfire in the most open ground by the bell (lit on your screen
  only), a ring of thirteen dancers and six inside it turning the other way, up to 46 watching, children, a drummer,
  a horn and the fool; eight rockets climb over the keep and burst in blue, gold and white (the game's own
  fireworks).
- **Four seasons** (6.5 s): one flight down the street by the bell while a year passes over it, by the game's own
  seasons (Jaymo's Kitchen: fresh green, high summer, gold and rust, midwinter), each coming down the street from
  ahead: the leaves turn, rust leaves fall, pumpkins sit on the doorsteps, then snow lies on ground, roofs and trees,
  flakes fall, and the people in the street pull on fur hoods, hats and cloaks. 34 people, 3 children, 8 standards.
  All of it on your screen only; summer's colours and the bare ground are back when the film ends or is skipped.
  Without Jaymo's Kitchen the leaves stay as they are and the rest still plays.
- **The stolen crown** (3.3 s and 5.0 s): the king alone on his throne at night; his face slips, a few squares at a
  time, to the game's shapeshifter's under the crown. Then a vault the film builds on your screen 26 blocks under
  the keep: the real king kneeling in chains from the walls, two shapeshifters keeping him, a lantern, cobwebs; the
  camera backs out and up the ladder shaft into white.
- **The dragon** (4.6 s): out of the white, Boreas on the keep's highest flat roof in the snow, the game's own
  dragon at his true size, lying low; his tamer walks up and holds out a hand; he wakes, folds his wings, sits up and
  turns his head to the hand.
- **A fault in the game's dragons, found here and fixed**: the sitting, crashed and gliding poses of Notus and Boreas
  were clips one frame (0.05 s) long. GeckoLib steps over a clip shorter than the time between two frames and never
  settles into it, so on a screen drawing under 20 frames a second a sitting dragon stood in its modelling pose,
  wings spread. The three clips are 2 s long now (`tools/gen_fire_dragon_geo.py`); the poses are unchanged.
- **Only the film's cast is seen** in every lore film now: while one plays, the people and animals of the place are
  not drawn on your screen (armour stands stay), nor is what would give them away: the sparkles, hearts and puffs the
  world sends to be shown round them, the puff of a compost bin filled or a block broken, their arrows and other
  thrown things, whatever else they set loose that names its maker (a spell's cloud, a lingering potion's, an
  evoker's fangs; what merely lies dropped stays), their thought bubbles, the flames, smoke and swirls this game draws
  round them itself (a smith's forge hand, a burning body, a potion), and (with Jaymo's Powers) the magic effects the
  world sends, such as the gold ring when a lookout rings the alarm bell. Nothing happens to them in the world, and they are back when it ends. What
  they change still shows (a door opens, the bell swings) and they are still heard. With Jaymo's Kitchen the interact
  key has nothing while a film plays either: the film stands you under its camera, and the key's gold outline flashed
  round whatever door, chest or person was nearest you there.
- **A film's sky is its own** in every lore film now. The films already cleared the ordinary rain on your screen;
  this game's own storms still rained on them and darkened them (one passed over the test town in the middle of a
  take). While a film plays, the storms, tornadoes, sandstorms, blizzards, hail and ash of the place are not shown on
  your screen, nor is the world's lightning or the flash it lights the sky with. They go on in the world and are back
  the tick the film ends. A film's own lightning still strikes. The teaser's two parts also take
  the whole screen (no hotbar, map or hints, nor the game's "Saving world" note); The Long Defence keeps its screen as
  it was. No lore film shows rain.
- **Nor does a film's sky hold the world's big smoke.** The hidden storms' lightning still fells and burns trees, and
  in a take the game's tall smoke over them hung dark over the market shot, under a clear sky with no storm in it.
  While a film plays, the plumes and the far-seen smog of the world's fires are not hung on your screen: what was in
  the air goes out the tick the film begins, and it is back within seconds of the film's end. The fire itself still
  shows (its flames, a small wisp over a lone flame, the tree falling, what it leaves burnt). A film's own fires keep
  their smoke, since The Long Defence burns a wood of its own; that smoke now goes out when the film ends, where
  before it hung on over the place for a few seconds.
- **You are carried with the camera**, unseen, so the land it flies over is loaded for you, and put back where you
  stood when the film ends or is skipped (hold sneak, or the Skip Film key). Being carried sets you down all over a
  town, on whatever lies on its ground, so **while any lore film has you, you pick no items up**: they lie where they
  lay (before, the test player came out of a take with two more of something in the pack).
- **The notes at the top right wait for the teaser to end.** An advancement, "New recipes unlocked" or a mod's own
  note is drawn apart from the game's readouts, and one slid in over the festival in a take. While the teaser's parts
  play such notes are neither drawn nor counted down: one that comes during the film slides in when it is over (one
  already showing when the film begins is cut short). The Long Defence keeps its notes as before.
- **The town's cooking fire, out of the lens.** A town sets out a cooking fire by its bell (`SquareSeats`). The test
  town built its one in the lane the four seasons ride down, and its smoke blew across the lens for half a second. When
  a shot begins, lit campfires within 5 blocks either side of its camera's way and up to 20 under it are shown unlit on
  your screen for that shot, and burn again when it ends. The smoke such a fire already has in the air goes out with
  it (a puff lives up to six seconds, long enough to hang before a lens that comes by early in the shot); smoke from
  any other fire is left alone. A fire the shot lights itself (the festival's bonfire) is lit after that look and is
  left burning.
- **Different from the drawn film**, each because of how the game works or what the real place gave: the camera
  never changes its field of view (a rule for every film here), so the court's last shot is wider than drawn; the
  rockets burst at about half the drawn distance, where the game still draws them; the festival's strings of paper
  lanterns are left out; the women's faces are the game's own default skins, as drawn; Boreas has no sleeping pose in
  the game, so asleep is his own crashed pose (lying low, wings out on the snow) and awake his own sitting one, his
  eyes open throughout; the dragon shot ends on the two of them, where the drawn camera flew on past his head (at
  his true size his folded wings stand there); the year shows in leaves, pumpkins, falling leaves, snow and clothes,
  but the grass keeps its green, because the game's own seasons did not turn the grass in the test game either (see
  below).
- **Cost**: when a shot begins it reads its place once (a square of ground, the hall, the street: a few thousand
  columns at most, 0 to 110 ms each on the test machine) and makes its cast: at most about 75 figures at once (the
  festival), about half in low-end mode. Each tick: every figure of the shot on screen takes a step (one reading of
  the ground under it) and the shot's particles are made: festival fire 3 a tick, autumn leaves at most 3 a tick (60 a
  second), snowflakes at most 9 a tick in the street and 7 on the roof (180 and 140 a second); low-end mode shows
  every other one. Each frame: the camera from its keys. The dear part is the year: at each of its three turns the
  chunks within 8 of the street (5 in low-end mode) are drawn again, a few columns a tick as the season's front
  reaches them, and once more over the whole view when the film ends; snow is laid on your screen in at most 220
  columns a tick. With no film playing nothing of it runs but a yes-or-no where the hiding and the sky ask whether
  one is (where the game lists what to draw, round a creature's tick, once a tick for the storms and once for the
  calamities, once a tick and once a frame for the notes at the top right, and on the server when a player touches an
  item on the ground); the server sends the packet that starts it and moves you with the camera. The look for cooking
  fires is made once as each shot begins: at most about 85,000 block reads (every fourth tick of the camera's way, 11
  by 11 by 21 blocks each), not timed apart from the shot's own start. Each puff of campfire smoke asks once a tick
  whether its fire is one a shot has put out: an empty list says no at once, film or no film. The big smoke asks once
  a tick, and each of its puffs once a tick, whose screen it is (one comparison); while a film plays, a fire the smoke's
  look finds (at most 96 columns a tick, as before) is also looked up among the blocks the film put there.
- Classes: client `films/TeaserCity` (new: the shots' engine, the site, the camera's flights, what is lent to the
  screen), `CityDawn`, `CityHall`, `CityFest`, `CitySeasons`, `CityCrown`, `CityRoost`, `CityFolk` (all new),
  `FilmGear` (a face slipping to another skin), `LoreFilmClient`, `TeaserField`, mixins `FilmOwnScreenMixin` and
  `FilmOwnParticlesMixin` and `FilmHiddenDoingsMixin` (both new), `FilmOwnToastsMixin` and `FilmQuenchedSmokeMixin`
  (both new), `FilmHidesViewerMixin`,
  `ThoughtBubblesClient`, `disasters/StormsClient` and `disasters/CalamitiesClient` (what the world told of is kept by
  while a film plays), `disasters/FireSmoke` and `disasters/StormParticle` (smoke belongs to the screen it was made for); `FilmCity` (new: the finder and a capital's places), `films/LoreFilms`, `films/Moves`, mixin
  `FilmNoPickupMixin` (new); `tools/teaser_moves.py` and the film actor's model and animation files; `tools/gen_fire_dragon_geo.py` and the fire dragon's animation files.
- Played in a dev game in the cloud (Kingdoms, Powers, Kitchen and the pack's castle and town mods, software
  drawing, no sound) in one capital: Bramreach, a walled farm town whose castle (a sandstone one from ATi
  Structures) stands 114 blocks outside its wall, its throne at the head of a banquet table. To the end each time;
  in low-end mode; skipped in the middle of winter, which put the viewer back at the bell with summer's colours, no
  snow and the town's own people on screen again.
- The hiding was checked by force, with the film slowed: eight glass blocks broken round the camera while the film
  played threw no shards (with no film playing the same break throws them); a husk put over the bell brought out the
  town's guards and wizards, whose shouts, sparks, spell flashes and fire all show with no film playing, and none of
  it showed during the film, over the square or at the festival, nor did the bell's ring. With no film a barrel put
  beside the player flashes the interact key's gold outline; four barrels put in front of the player during the film
  showed none. With a thunderstorm called overhead (`/kingdom disaster thunder`) the sky was dark and raining before
  and after the film and clear blue all through it; lightning struck at the bell showed its bolt and flash with no
  film playing and neither during the film. A whole take recorded under a rain storm called over the bell had a clear
  sky in every shot; the capture handed over was recorded afterwards in clear weather.
- The later rules were each forced the same way, with a look with no film playing beside it. A new item handed to the
  player in the middle of the festival raised no note there, and the note slid in the moment the film ended (with no
  film it slides in at once). Four emeralds dropped on the carried player all stayed on the ground and none was in the
  pack (with no film one is picked up at once); an emerald dropped on the watcher of The Long Defence lay there
  through the film, asked after every five seconds, and was in the pack the moment it ended. The cooking fire's logs
  lay unlit and no smoke crossed the lens in the street shot, and the fire burnt again after; two takes side by side
  show the puffs it already had in the air by the tower before that rule and none after. With a fire lit on a stone
  pad 42 blocks east of the bell and a lingering potion cloud hung at the bell, a tall dark plume and the cloud's
  swirls show with no film playing, neither shows in the film's market shot, and both are back within half a minute
  of the film's end.
- The last take was recorded after all of this, on the build with every rule above: 43 seconds, 54 to 60 new frames
  in every second (59 on average), all nine shots fitted, no errors from the film, every shot looked through, the
  market and the street closely. The Long Defence was then played to its end on the same build: its fires burn with
  their dark smoke and ground haze as before, and none of it hangs over the place after the film ends.
- Not tested: a tornado, sandstorm, blizzard, ash fall or quake during a film (a hail shower was called and was not
  seen even with no film playing, so its hiding is unproven); under a shader pack, on a real graphics card, by ear,
  with a second player, in the full pack; a capital no wall rings; a castle inside its town's wall (the leg without the cut in the sky); a hall with an aisle and no
  table; a keep with no flat roof; without Jaymo's Kitchen; a signal fire (hay under it, taller smoke), a cooking fire
  more than 5 blocks from the camera's way whose smoke leans in on the wind. A house chimney's thin wisp far down the
  street still shows in the four seasons, as the place's own. Experience orbs and arrows stuck in the ground are still picked up by a carried viewer; only items are
  held back. Of the things that name a maker only a lingering potion cloud was tried: the storm mages' Thunderstorm
  cloud needs Spell Engine, which the test game does not load, and an evoker's fangs and lit powder were not tried. The dragons' clip fix was seen on Boreas sitting and crashed in the film; gliding and Notus were not
  looked at again.
- Seen while testing, not changed here: in the test game `/season set` turned the leaves but left the grass the same
  green in every season (measured on screen: 69, 106, 51 in summer against 72, 110, 54 in midwinter); not checked in
  the full pack. On today's master two of Kingdoms' animation files are logged as failing to load
  (`entity/sunlight_wave` and `item/plague_doctor_mask`: each holds no animations); this branch does not touch them.
- The court wizard's ward, the blue ring the game draws 40 blocks over a kingdom's seat, is one of the magic effects
  the world sends, so it is not drawn while a film plays either (it showed in the festival's night sky before).
- What a storm leaves on the ground still shows, as the place's own: in the test town the storms' lightning felled
  and burnt the oaks beside the bell, and a take had their charred logs lying in the square; nine more felled trees
  lay east and south of the bell by the end. A film hides the storm and the big smoke of its fires, not the trees it
  brought down.
