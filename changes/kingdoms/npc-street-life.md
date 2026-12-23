# NPC street life - townsfolk react to you, feel the weather, make scenes, have inner lives, play festival games
Andy (2026-12-22): "an extensive addition to NPC actions, talk, behavior ... work with existing systems, and rival the AAA
interactions seen in games like GTA6". Everything below is said in bubbles (never chat), in the speaker's temper (soft,
plain, hard, and a child's own lines), 833 new lines in all; nothing opens the talk box by itself; no new hail acts.

- **They read what you do** (`StreetSense`): walk at someone's heels and they ask what you want, then by temper hurry
  off, square up or call a guard's eye onto you (a friend just asks you to walk beside them). Stand nose to nose and
  they ask for room. Hop about and children laugh, elders have a word. Gallop through a street and people leap aside
  and shout; a guard tells you to walk the horse. Burn in front of people and the bold run over and beat the flames
  out, the rest shout what to do, the spiteful enjoy it. Drop something and walk off: an honest soul runs it back to
  you, a greedy one pockets it and hands it over sheepishly if you come and stare. Hold a drawn bow or levelled
  crossbow on someone: hands up, the timid bolt, a guard orders it lowered, and holding it frightens the street as a
  swing does (`ArmedFright`). Walk about badly hurt and the kind ask after you, a friend presses bread on you. Eat in
  front of a child or the hungry and they say so. Stand on a table, workbench or bed and you're told to get down (its
  owner takes it personally). Stand in one spot for minutes and someone asks if you're waiting; at night a guard asks
  your business. People who like you nod as you pass.
- **The weather is felt** (`WeatherLife`): first drops of rain or snow turn faces up and get a remark; thunder close by
  starts the timid and the children, the brave shrug; the weather-wise warn you a couple of minutes before rain; after
  rain children jump in puddles; with snow about children have snowball fights (puffs of snow, no entities, nobody
  hurt), dare you to throw, and a thrown snowball joins you in and is liked; at midday in hot lands people rest in the
  shade; in the cold their breath shows.
- **Things happen in the street** (`StreetScenes`, one at a time a town, three in the world): a busker plays a real
  tune on note sounds to a gathered ring (drop a coin at their feet for thanks by name and a flourish; listen through
  and pay nothing and the sharp ones say so); a hen gets loose and its owner chases it (use it to catch it for eggs
  and thanks, kill it and you've an enemy); with a real town trouble (`TownTroubles`) someone stands up and speaks on
  it in three beats, then asks where you stand as a hail question (side with them and they tell you what needs doing
  through `LifeTalks`' trouble talk, hush them, or stay out); after dark a drunk weaves home singing, takes you for
  someone else and lets slip what the town says of you (`Deeds.gossip`) before a guard sends them home; tradespeople at
  their work call their own trade's wares to you by name.
- **Inner lives** (`InnerLives`, four more talks through `SmallTalk.open` and `TalkThreads`): everyone has a name day
  each year (wish them well, or give what's in your hand as a present, worth more that day; friends wish them well in
  the street); in the early morning they tell last night's dream, drawn from their life (the storm in the night, an
  empty belly, the town's dead, you, or the old ones); why they're in today's mood (mourning, festival, rain they love
  or hate, glad of you); and once warm to you, the one thing they want from life. Your answer moves their spirits and
  how they bear toward you. The high-spirited whistle as they walk; the low sigh.
- **Festival games** (`FestivalGames`): an afternoon footrace round a post and back (stand on the line at "Run!" to be
  in; win the purse and the town's good opinion), and a raffle sold in passing talk, up to three tickets, drawn at dusk
  at the square (be there to win).
- Shared helper `StreetFolk` (who's free, holding someone off their rounds via `Routines.idle`, cooldowns, voiced
  lines). `Festivals.excuse`, `SmallTalk.open` hooks. Lang parts street-sense, weather-life, street-scenes, inner-lives,
  festival-games. Game tests `StreetLifeTests`.
- Cost: each system looks at a player every 10 to 100 ticks with one box query, nothing with nobody near; scenes, races
  and snowball fights tick only while they last and are capped.
- Built and compiled; not played. Untested in play: every timing and range, how the scenes sit with MCA's own schedules,
  the footrace's runners on rough ground, and whether the reactions come too often or too seldom.
