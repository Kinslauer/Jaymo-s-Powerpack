# Cryokinesis (0.15.22)

Andy (2026-10-17) asked for an ice power whose synergy is "with smoke instead of fire". The plan is
`docs/Ember-Ice-Plan.md` ("Track B" and "Ice into smoke: freezing fog"). Power id `cryo`, display name
"Cryokinesis" (the plan's open question 2: "Cryokinesis" or plain "Ice"); colour `0x8FD3F5`; icon blue ice.
Server `power/cryo`, client `client/power/cryo`, lang `lang/parts/cryo.json`, textures from `tools/gen_cryo.py`.
No mixins.

## The kit
- **R, Ice Slide** (`CryoSlide`, client `CryoSlideClient`, the starter): a toggle (`cryo_slide`, synced to all). The
  client skates you like Smoke's and Wind's flight: its own sideways velocity, W pushes off along your look (0.03 a
  tick, Sprint 0.045), top speed 0.55 (Sprint 0.85; a fresh awakening 0.4 / 0.6), S brakes 0.04 a tick, nothing
  pressed glides on (0.993 a tick), the heading turns toward your look at 10 degrees a tick standing to 2.2 at top
  speed. Up and down stay vanilla's: you jump and fall as ever, and falls hurt. A wall at more than 0.45 b/t is a
  crash: `9 x (speed^2 - 0.45^2)` damage (`CryoNet.Crash`, server-judged, none in creative). Hunger 0.006 a tick plus
  0.014 a block; it ends at 6 food, R, in deep water, riding, gliding or dead (20-tick cooldown after).
  On land the lane is drawn flat on the ground for everyone (`CryoLaneClient`, 10 s, fading at the end); nothing solid
  is replaced (snow is packed, below). Water under you and 3 blocks ahead (3 wide) freezes into frosted ice that melts back to water 10 s
  later: a real bridge.
- **Tracks** (`CryoTracks`): a slide over lying snow packs one 3 blocks wide: one or two layers become Kitchen's flat
  `snow_track` block (falling snow covers it again), deeper snow keeps its depth. Packed snow (tracks, angels, snow blocks)
  and your own track, 2 s after you made it, push and go 25% faster (`cryo_fast`, synced to you alone). For a minute anyone
  else moving over it, not sneaking, skating or in creative, has a 35% chance a step to slip, at most once in 4 s: thrown on
  and to a side, and down 1.5 s if built like a person (a player one time in five).
- **G (hold), Frost Breath** (`CryoBreath`): a cone 8 blocks long (0.3 wide at the mouth, +0.3 a block; a wall stops
  it), up to 5 s. What it catches: Slowness II, +5 freezing a tick (powder snow's `ticksFrozen`, up to 80 past frozen
  through); frozen through, it's held stiff (Slowness VII, Mining Fatigue, Weakness). Fire on creatures goes out.
  Every 4 ticks water surfaces along it freeze to ice (melting back after 30 s) and smoke along it turns to freezing
  fog. Hunger 0.02 a tick; cooldown 1.5-7 s by how long it blew.
  Head-on into another held stream (Wind Whistle, Smoke Jet, a ki wave, a spell beam, another breath) it joins the beam
  clash (`BeamClash`, `KIND_FROST`; `KIND_SNOW` in Snow mode); mash G. Overwhelming freezes through and lays 5 Frostbite; snow
  buries them instead, and nothing on snow's side of a clash hurts.
- **Clashes in the air** (`core/AirClash`, Kitchen's `SnowClash`): a giant ball or an Ice Throw (Sprint + G, now a lump that
  really flies, 2.2 blocks a tick) meeting something big coming the other way locks with it, pushed with W/A/S/D: a ball, an
  Ice Throw, a ki blast, bomb, Spirit Bomb or Nova sphere, a fighter's ki ball, Ember's fireball, and the entities in
  `jaymoskitchen:clashes_with_snow` (fireballs, cannonballs, siege stones). The bigger starts ahead; the winner's flies on at
  the other. One of the two throwers must have Cryokinesis (or be Rime). Barrages and shards never lock.
- **V, Ice Shards** (`CryoShards`): five shards 8 degrees apart at 1.7 b/t. Each is a snowball wearing the
  `cryo_ice_shard` item (a look only, no recipe), tracked like Smoke's bomb; the path ahead is checked each tick so a
  creature on it takes 4 damage (thrown), Slowness II 3 s and +70 freezing, and the shard shatters. Smoke a shard
  passes freezes. Cooldown 4 s (3 s mastered). Held in Snow mode, V goes on throwing a snowball every 4 ticks from
  alternate hands (`CryoBarrage`, thrown by Kitchen), 0.12 hunger each, until you let go or fall to 6 food.
- **B, Flash Freeze** (`CryoFlashFreeze`): the creature you look at (16 blocks, not through walls, at most 2 wide and
  3.2 tall) is shut in packed ice for 3 s, frozen through and held still. Built like Kingdoms' `FrostPrison`: the
  shell goes only into air and always melts, early if the prisoner dies. Smoke round it freezes. Snow and shards that
  hit it add half a second each, up to twice the hold; another's punch takes 0.75 s off, a blow of fire 2 s, and fire,
  lava or a lit campfire within 2 blocks burns it down twice as fast. Cooldown 12 s (9 s mastered).
- **X, Ice Wall** (`CryoWall`, the shared power skill key, taken for a Cryokinesis user in `CryoPowerClient`): a wall
  of packed ice 5 wide and 3 high where you look (24 blocks), square across your look, standing on the ground there.
  It only goes into air, water sources, snow layers and plants (not double plants, not block entities), never into a
  creature, and melts after 15 s. Cooldown 10 s. Unlocks with the third ability.
- **Sprint + X, the avalanche** (`CryoWall.slope`, Kingdoms' `Avalanches.loosen`): every ability learned, on a slope whose
  snow rises at least 5 blocks within 14 uphill, that snow comes down past you: magnitude 2 (9 wide, 50 long), 5 damage
  times the magnitude's harm to each it catches, once. At a crest, it runs from your feet. It leaves 2.5 blocks round
  you alone and passes your own side. Shares the wall's cooldown, 30 s. No such slope: the wall, as ever. Overworld only, and
  only with disaster damage on. Rime: Sprint + B, 30 s.
- **Z, Snow mode** (`cryo_snow`, saved): Frost Breath and Ice Shards turn to snow: Slowness, no damage, and
  snow piling up on the body (`compat/KitchenSnow`, Kitchen's `SnowFrost`): slower hands, slower feet, no jumping, iced
  over at 6 points (a shard is 1, the breath 1 every 10 ticks), then frozen solid after 10 more hits or 15 s. Never
  fully frozen as the game counts it, so the cold never hurts. Bosses stop at the coat. At the eyes it covers a player's
  screen till they shake their head; anything else is blinded. Without Kitchen: Slowness and Blindness only. Unlocks
  with Frost Breath.
- **Frostbite** (`CryoFrostbite`) shows as ice on the body, a tenth of the way to fully crusted a stack.
- **Sneak + R, the giant ball** (`CryoGiant`, the ball itself is Kitchen's `BigSnowballEntity`, state `STATE_HELD`): it
  gathers over your head while held, 0.035 blocks a tick from the air and twice that with snow pulled in. Biggest: 1 block
  at a fresh awakening, 2 with every ability, 5 at the top Mastery rank, 8 in your Blizzard. Let go after 6 ticks and it's
  thrown; sooner, it stays up (R throws, Sneak + R sets it down). Sneak + R at a loose ball takes that up, with whoever is
  in it. Ice mode: packed, `4 + 3.2 x size` damage at most, Frostbite by size, glass smashed, frozen solid from 3 blocks.
  Snow mode: no damage; past 2 blocks it swallows whoever it meets and rolls on; on the light road a foe downed inside is
  bound alive. One made of cold melts 12 times as fast as a rolled one. Hunger 0.03 a tick while it grows (half with snow
  pulled in, twice in a hot land, four times where water boils away), 0.004 just held; cooldown 8 s. Friends (Kitchen's
  `TeamThrow`) and companions within 4 blocks (Kingdoms' `Followers.lifters`), three at most, each add half a block, growth
  and throw speed. Rime: Sneak + V, up to 2 blocks (8 in its Blizzard), always ice.
- **Ice Slide and balls**: a loose ball ahead of a skater rolls on ahead of them and grows (`SnowHooks.skate`). A ball past
  2 blocks coming down a snowy slope lets that slope go downhill from there (Kingdoms' `Avalanches.loose`).
- **Sneak + Z, snowmen** (`CryoSnowmen`; the snowman is Kitchen's `SnowmanEntity`): one you look at within 6 blocks comes
  awake with no pumpkin; else one of two balls stands up out of the snow lying within 4 blocks (at least 6 layers, takes
  12), 1 to 2.4 blocks across at the foot by your giant ball's size. Sneak + Z while riding does nothing. One at a fresh
  awakening, three at the top Mastery rank; one more takes the oldest's place. It keeps near you, comes up out of the
  ground beside you when left far behind, takes on whoever you last hit or were hit by, never you, yours or your friends,
  and throws an ice shard at three quarters of your own's strength, or its snowball in Snow mode. It has 16 health times
  its foot squared, and melts in 3 minutes where snow doesn't lie, 1 in a hot land, 20 s where water boils away. Hunger
  3 (half with a full pull of snow), cooldown 10 s.
- **Riding a snowman** (Kitchen lets a Cryokinesis user up): use charges a big ball from its arms in 25 ticks, half
  anyone else's time. Sneak + R puts one more ball under it (six at most, room above needed): hunger 2, more in a hot land;
  cooldown 3 s. A tap of Sneak alone gets you down.
- **Lying snow** (`CryoReserve`): shards, ice ball and giant ball pull snow layers off the ground within 4 blocks (never
  snow blocks). All six layers: 7 shards for 5, an ice ball half as big again that roots half as long again, and a quarter
  off the wait. Standing in or on snow, every wait runs a quarter faster (Rime too).
- **C, Blizzard** (`CryoBlizzard`): 20 s, 16 blocks round you, moving with you. Snow drives through it (particles) and
  lies (eight tries a tick at one more layer on the top block, on a full top face: 1 to 3 deep in the open in patches,
  5 to 7 within 3 blocks behind anything that stops the wind, which blows out from you); every 10 ticks
  everything in it but you (and creative players) gets Slowness I and +20 freezing, burning things go out, and smoke
  in it freezes; mobs hunting you lose you unless within 5 blocks. Two snowmen of its own (four at the top Mastery rank)
  stand up in it over the first seconds, over and above yours, and go when it ends. From 2 s in, every 2 s until one goes: a snowy slope within 9 blocks
  that falls away from you lets go (magnitude 1). Others inside see a whiteout
  (`CryoBlizzardClient`, from the synced `cryo_blizzard`), you a faint veil. Cooldown 2 min.
  **C answers once every ability is mastered**, not on ascension: no ascension exists yet (the plan's open question
  3 about fates is still open), so `Power` gained `ultimateAnswers(Player)` (default: ascended, or corrupted for
  `ultimateWhenCorrupted`), used by `Powers.ultimate`, `JaymosPowersClient` and `KeyGuide`; Cryokinesis overrides it.
- **Frost-born** (`ZFighterLineage.of(player) == ZFighterLineage.FROST`): freezing damage never hurts a Frost-born
  Cryokinesis user (`ALLOW_DAMAGE`); where it would snow (`WindCold.isCold`) the power is 25% stronger (breath reach
  and freezing, shard damage and freezing, Flash Freeze's hold and reach, the wall's time, the breath's ice); and the
  calling comes sooner.
- **The calling** (`core/Callings`): in powder snow, or under the open sky in a snowfall, freezing (a Frost-born, whom
  the cold can't freeze, just standing in it), for 60 s in a row (Frost-born 30 s): a day off the wait (Frost-born
  two), once a day.
- **Among townsfolk** (`KitchenSnow.play` -> Kingdoms' `Splatted.snow`): Snow mode's shards and breath are a snowball thrown
  in play to children, the cheerful and the kindhearted, who aren't slowed and may throw back; the rest are slowed and
  grumble, with no other grudge. A gifted Cryo villager (`CryoGift.snowForChildren`, by day, open sky, no snow lying)
  lays 3 minutes of snow within 4 blocks of a child near by, and their snowballs freeze solid as Snow mode's do.
- **No blocks left behind** (`CryoIce`): every block the power places is recorded with what goes back (water to water,
  anything else to air) and when; it melts then if it's still our ice (broken or built over, it's left alone), and a
  server stopping melts it all. Snow layers from the fog and the Blizzard are frost, not placed ice: they stay (and
  melt by light as any snow).

## Freezing fog (`power/smoke/SmokeField`)
- `SmokeField.freeze(level, at, radius)` marks the smoke cells there (anyone's) frozen for 20 s (`Field.frozen`,
  cell -> until). Called by Frost Breath (along the cone, every 4 ticks), each Ice Shard in flight (1.2), Flash Freeze
  (2.5 round the prisoner) and the Blizzard (its whole radius, every 10 ticks).
- In the step a frozen cell neither rises, spreads, drifts nor is drawn by a draught; it keeps its smoke (losing only
  0.08% a step); other smoke can still flow into it. `blow` (Wind users scattering smoke) leaves it be. A cell whose
  time is up, or whose smoke is gone, thaws.
- Every 10 ticks whatever has its feet or eyes in a frozen cell gets Slowness II and +30 freezing (up to 60 past
  frozen through), sparing the smoke's maker, every Cryokinesis user and creative players: so a Smoke user's cloud
  and an Ice user's breath together make a killing fog for everyone else.
- Every 20 ticks six random frozen cells drop a snow layer up to 4 blocks down onto the first ground: only into air
  over a full top face, nothing removed.
- Thawing: every 5 ticks a fire, lava, magma, a lit campfire or furnace in or right under a frozen cell (`SmokeHeat.hot`),
  or a burning creature in one (thawing 1.5 round it), thaws it at once with a hiss and steam. `SmokeField.thaw(level,
  at, radius)` is public: Emberborn's Kindle thaws along its flame every 5 ticks and the fireball's burst thaws its
  radius.
- Sync: the 6th byte of each synced cell got a second flag, `SmokeNet.Field.FROZEN` (2). `SmokeFieldClient` draws a
  frozen cell still (no bobbing or turning), pale ice-blue, each puff glinting white now and then (drawn at full
  light), drops a few snowflakes out of the fog near you, and tints your view frost-blue instead of grey in it.

## What to check first in game
1. Ice Slide on grass: W/Sprint/S feel, the lane drawn behind you (and on a friend's screen), hunger going down, a
   crash into a wall at full Sprint hurting (and not in creative), a fall off a cliff still hurting.
2. Skate onto a lake: the frosted-ice bridge forms ahead fast enough at full Sprint, and turns back into water 10 s
   later.
3. Frost Breath on a zombie until it's frozen stiff; on a pond (ice, then water again after 30 s); in Snow mode on a
   villager (slowed, caked in snow, then frozen solid, never hurt).
4. Ice Shards: five in a fan, hitting, slowing; in Snow mode plain snowballs, and more from either hand while V is held.
5. Flash Freeze on a mob: the shell holds 3 s and disappears; on a mob that dies in it, it melts at once.
6. Ice Wall on flat ground, against a hillside, over water and over tall grass; it never cuts into blocks and is gone
   after 15 s. Stop the server with a wall standing: no ice after the restart.
7. Freezing fog: a Smoke user's Smokescreen, then Frost Breath into it: the cloud stops moving, goes pale blue and
   glitters, mobs in it slow and freeze, snow settles under it, it thaws after 20 s. An Emberborn's Kindle (or a lit
   campfire under it, or a burning zombie walking in) thaws it at once.
8. Blizzard (fully mastered, or creative): the whiteout on a friend's screen, snow lying, mobs losing you.
9. A Frost-born Cryokinesis user in powder snow: no freezing damage.

## Left for later
- Fates (the plan's open question 3): no corruption or ascension yet; the Blizzard comes with mastery instead.
- No `docs/Abilities.md` rows yet. (Body poses for every move came in 0.15.42: `CryoPose`, from `CryoMoves`.)
- Other players walking on the land lane don't skate (only the slider does); it's a look.
