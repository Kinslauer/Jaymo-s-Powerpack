# Incursions: another world falls on one of ours

Andy (2026-12-25): "so our existing planets have more threats, and saving planets can involve more than just skirmishes
within it's atmosphere, the empowered NPCs and players can fight the incursions". After Incursions: Colliding Worlds by
Davitotty1 (davit), whose developer gave Andy leave to spin it off. Its best parts are ported into our own deep space;
its round world, ships, universes and Marvel names are not.

## What Andy picked

| Choice | Pick |
|---|---|
| Worlds | The Pale Moon, Rustfall, Glacia, Cinder, the Verdant World, Solmere once found; the Overworld from the Dread tier. Never the Maw |
| How often | About every 40 days, starting after somebody's first trip to another planet |
| How long | Two days of warning, two of closing in, counted only while someone plays |
| Who's on it | Rolled: people like ours with powers of their own, or a tyrant's army on a dead world |
| In space | Land on it, fight through its broken city, break its heart. Big attacks (meteors, spirit bombs, anything of that tier) can destroy it from outside |
| On the ground | Sirens, bombers, landing parties, and a great cannon loaded with star metal that pushes it back |
| The empowered | They answer unasked: Patrol officers and ki villagers go up and carry others in pods, the rest hold the ground |
| Nobody goes | They win about one time in four, better the more of them there are. Some don't come back |
| Winning | A choice: push it away (slower, its people live) or break it (quicker, star metal, counts as killing them) |
| Losing | The planet is gone for good, wreckage like the Maw. For the Overworld, the world's ending we have |

One at a time, and never over a tyrant's siege, a Solmeri conquest or the world's ending. Learned in the world, not from
chat. No player commands; operators have `/incursion`. Reason only (Vanilla+ has no planets).

## Patches

1. **The falling world** (`power/zfighter/incursion/Incursion`, `client/.../sky/FallingWorldClient`): its clock, its place
   in deep space, its look there, in its target's sky and on the star map, and the sky going red. Only an operator starts
   one, and it stops just short, until there's a way to win or lose.
2. **Pushing and breaking** (`Blows`, `Endings`): in deep space a wave held on its face pushes it away, and any blast on its
   face cracks it by the square of its size (Spirit Bombs and full Meteors are what count). From the ground, once it's
   closing in, a wave or a Spirit Bomb aimed at it in the sky counts for a third. The prize is shared by what each did.
   Breaking a living world weighs as killing its people, and star metal rains on ours.
2b. **Losing** (`LostWorlds`): it lands, and the world under it is wreckage for good, closed to landings, pods and starts. On
   the Overworld the world's ending begins. The Pale Moon isn't taken out of the Overworld's own sky yet.
3. **Landing** (`Landing`, `FallingWorldFeature`, `FallingCity`, `HeartBlock`): fly into it and you're over its broken city, in
   a dimension of its own (`jaymospowers:falling_world`; each incursion gets fresh ground 256 chunks along, dead worlds on the
   other side). Three champions by the square: three with powers on a living world, three tyrants on a dead one. Then the heart
   opens: break it, or stand by it for thirty seconds to still it and send the world back whole. The
   Patrol's lift (the fifth patch) takes those who can't fly.
4. **The ground** (`Raids`, `RaidBomber`, `RaidBomb`, `StarGun`): while it closes in, horns every few minutes, then three
   bombers or a landing party. A star gun is set up by the planet's landing ground, or the kingdom's seat nearest you on the
   Overworld; it fires star metal, each piece a twelfth or so of the push, and the raids go for it. Iron mends it.
5. **The empowered answer** (`Answer`, `Lifts`, `Comings`; Kingdoms `StarMuster`): pods come down for up to four of the gifted
   near you, who go up and are seen firing on it in deep space; the rest turn on landing parties, and a patrolman may come
   down. If it's still coming at the end they stop it about one time in four, better the more went and the more you did.
   Some are brought home dead. A Patrol pod by the star gun takes whoever can't fly up to its city and back. One now comes by
   itself about every 40 days of play after somebody's first trip to a planet, never over a siege, a conquest or the
   world's ending.
6. **The Farwatch** (`farwatch/Farwatch`, `FarwatchMeetings`, `FarwatchTalk`; Kingdoms `FarwatchFolk`): Andy's fourteen, saved
   2026-12-26 with his own notes on each. Met on about one flight in twenty, and one to three of them at half of all falls.
   Dunna, Halla and Sissel slow it, Oskar winds it back once, Ondric holds it for half a day (twice, and the second kills him).
   They die for good, and somebody new has the place 30 days later. What each player does at a
   fall is kept (`FarwatchJoining.Work`); one who was there and liked it speaks for them. Then `StarIronToken`, which grows a
   world at a time, and the `FarwatchStation` in deep space.
7. **The Wroth** (`wroth/Wroth`, `WrothLand`; Andy's picks): an evil Overworld, one falling world in twenty. The land is your own for about 3,000 blocks and
   ruin past it; every village is a hold run by its strongest. The Vile soul start swaps whoever you made for their evil
   alternate, shown on the last screen, at the bottom of a hold's crew. The urge takes you over if you refuse it. A good other
   you lives on our side. Built so far: the land, `WrothHolds`, `WrothUrge`, `WrothTwin`, `WrothWorlds`, `WrothHunted`, and the start
   (`WrothStart`; Kingdoms `WrothSoul`, `RaisedPeoples.People.WROTH`, client `WrothLook`). Conquered worlds pay tribute, destroyed ones make you stronger for good; the Overworld can only be
   conquered. Our worlds hunt you harder the more you do.
   Andy, 2026-12-26, after a visit ("a little *too* chaotic"): all hostility there is between three sides (`WrothSides`: human
   bloods, other bloods, monsters), its beasts are left be, and its people live and grow on what they can find. It has no water
   above height 0 (`WrothLand.drain`), so the holds drink blood (`WrothBlood`: cistern, pen, chains) and each has two to four other
   ways to get by (`WrothWays`, `WrothThings`: well, cellar, monster meat, mist nets, by night, ice, roots, the dead). A hold is
   lived a day at a time in numbers (`WrothLife`, `WrothHolds.Life`), grows or starves, puts up what it needs (`WrothBuilds`,
   `WrothPlan`), sends people off to pitch camps, and raids the other sides (`WrothRaids`); near a player its people are about
   (20 at most) and can be seen at it (`WrothChores`). Op tests: `/wroth holds`, `days 10`, `camp`, `raid`, `raid monsters`.
8. **Gravity turning over** (`incursion/Upfall`; Andy, 2026-12-26, with a clip of drops rising under a huge planet: "incursions
   should gradually cause the gravity to invert, pulling lighter things off the ground and into each other, but starting with
   water/dust particles"). Five stages by how near it is (`Upfall.Stage`; an operator jumps to one with `/incursion near
   10|30|60|80|97`). His picks: it builds from the first hour; only small animals ever float (people are a question of their
   own); you get lighter, then surges pull you up near the end; globes of water rise and real water stays; clumps grow as big
   as a house and come down when it ends; pieces of the wild ground tear out and the holes stay; pushed away it settles over
   half a minute, broken everything drops; people take cover but it can kill them; Gravity holders stand against it, and
   Dunna holds a whole street down.
   - Built: the pull's clock, and rising drops, dust and rain (client `RisingDrops`).
   - Built: things and small animals adrift, by weight, drawing together; flatter shots (`Adrift`).
   - Built: you, lighter and then surges (`Footing`); Dunna in a town (`FarwatchMeetings.stand`).
   - Built: ground tearing loose (`Upheaval`) and gathering into masses of up to 160 blocks (`Clump`).
   - Built: globes of water (`Globe`).
   - Built: people taking cover, holding on and carried off (`Swept`; Kingdoms `UpfallFolk`).
9. **Talk about it** (`incursion/Aftermath`, Kingdoms `SkyTalk`; Andy, 2026-12-27: "Can you research the events that led to battleworld and use
   the influence for our talk options and responses?"). Marvel's 2015 Secret Wars and what led up to it, for its shape only: our words, none of
   its names. What we took from it:
   - Two worlds, one sky and a few hours, with people on both: *are there people on it?*
   - One can be saved by killing the other, and somebody has to be the one to say so: everybody's stand, and yours.
   - The few who know keep it to themselves: a ruler asks you whether to tell the people.
   - The one who says there must be another way isn't listened to: the ruler's one adviser; Vesna's world.
   - Whoever does it when nobody else will is thanked and shunned: what's said to you after.
   - The last day, and too few seats: *what will you do*, *who'd you give a seat*.
   - It isn't the first: only said once one of our worlds is gone.
   Still to come, and hanging on Andy's Pangaea picks: the joined land's own talk (`docs/Pangaea-Talk.md`).
10. **The meeting of worlds, and who's behind it** (Andy, 2026-12-28, with clips of worlds colliding: "The impact should be more extravagant in game and out, and
   after the impact both, (or up to three planets) expand then implode then reconvene into pangeaea like it does"; "gravity reversing to entrr the approaching
   planet to beat it back once it is close enough"; the hooded one who trades after a challenge "should be the incursion orchestrator, meaning finding him after
   an incursion and defeating his challenege could free the world, without the chrono farwatch sacrifice"; "You can gain the god emperor world
   breaking/creating power by killing him").
   - Built: the light, the ring, both worlds in blocks, the shaking and the wall of air (`Impact`, client `WorldsBurst`).
   - Built: the line you fall up from (`Crossing`), 200 blocks over the sea when people first lift and 45 as the worlds touch.
   - Built: the Gatekeeper behind it (`Orchestrator`; Kingdoms `TheGatekeeper`, `GatekeeperGate`), and what he took (`WorldPower`).
   - Lore (new): **The Gatekeeper.** The patrons were letting every world go out, and quarrelling over the candles. He took what they make worlds with.
     A broken world can't be mended with it, only made again out of pieces, so he breaks others for the pieces: he lines them up and lets them
     fall, and means to end with one whole world made of all of them. The gates he sits by are where he watches from; the trial is how he looks for
     anyone who could stop him. God Emperor Doom is where the shape comes from (Andy's own reference): none of its names or looks.
   - **How he took it** (Andy, 2026-12-28: "for the incursion lore, the gatekeeper should have achieved his power from the patron dieties", "he fooled some
     by faking fealty, or killed the others to take it", "He took it from them"). The rest is Claude's placement, for Andy to change:
     - *Fooled:* the seven. He swore himself to each as theirs alone, and each gave him a portion of what they had. That's why there are seven
       left, and they still hear prayers. Each thinks only they were fooled, and none will say so to the other six.
     - *Killed:* the rest. There were many more patrons once, and the ones who saw through him are dead. Nobody can call their names to mind.
       A shrine with no mark on it was one of theirs.
     - *Neither:* the Truth. Its cleric told him he didn't mean it, and there was nobody there to kill.
     - The seven portions are what he fights with: the Anvil-Father's weapons, the Green Huntsman's bow, getting up again (the Hearthkeeper), being
       at every gate and the blink (the Deep Mother), never sleeping (the Lantern Warden), the golden carrots (the Crowned Sun), the fire (the Ash
       Whisperer).
     - Heard: "Whom do you serve?" from anybody ("All seven of them"); the rest once he's faced with what he did (Kingdoms `GatekeeperScreen`,
       `lang/parts/gatekeeper-patrons.json`). Under a falling world, townsfolk asked "What do the patrons say about it?" have a tale of a man in a hood who
       swore himself to theirs, each faith its own (`SkyTalk#patrons`), and where he's been seen since. Oskar has a line of it on the joined land.
     - The Cradle still lets the worlds go (`docs/Far-Shore-Plan.md`), and nobody there meant it. He only chooses what's underneath. No line says so yet.
   - Invented along the way, for Andy to change: his gate is 420 blocks from the joined land's middle; every player who's on has to agree to the old land
     coming back; killing him takes his wares out of the world for good; a lost world is made whole for the asking once he's beaten; World Breaking cracks a falling
     world half through once in twenty minutes; World Making also mends lost worlds and raises land.
   - Built: the **Patron Portion** (Andy, 2026-12-28: "cloak the ball of worlds in light as it passes to give it more of a legendary pickup feel. and it should
     also be an item animated like that in game when players are given the power. im still working on a name but maybe the "patron portion""). It rises out of him
     when he's killed and goes to whoever killed him (`PatronPortion`). Its line, for Andy to approve: "What seven patrons gave him, and the rest never did."
11. **Closer to the comics** (Andy's picks, 2026-12-28, all nineteen of `Incursions-SecretWars pick-list`; the steps are in the vault's
   `Picklists/Incursions-SecretWars-Plan.md`). This replaces "about every 40 days" and "one at a time" above.
   - Built: the pace (`Pace`): a landing brings the next one sooner, one stopped wins some of it back, half as often with the Gatekeeper dead,
     about one in eight with no warning; stars go out for worlds lost, and for worlds broken with people on them (Kingdoms `StarsOut`); town bells
     count down the last day (Kingdoms `SkyBells`); only whoever broke a living world answers for its people.
   - Built: two at once (`Falls`, `Comings#second`, `Pace#two`). Never with the first three, then about one in six has a second over another of our worlds, a few
     hours to a day after the first. Each has its own clock, ground, raids, gun, prize and end. The Farwatch can only be at one of them, and four
     of the gifted at most go up altogether. How the Overworld's own ended is kept apart, as the lands join by it.
   - Built: their champions are people (`Parley`; Kingdoms `FallingFolk`, `SkyDoubles`). On a living world nobody attacks until you strike one of the
     champions, put a great blast into it, or ask for a fight. One deal goes for all three: push together, or a day for their people to leave,
     after which they stand aside. They have the names and faces of townsfolk your players have been near while it was on its way, those they
     know first, and the one at home can be told. Without Kingdoms and MCA they're the old fighters, who hold off but can't be talked round.
   - Built: the rulers (`SkyCouncil`, `ForgottenAdviser`, `Council`; Powers `Endings#rulerBreaks`, `Blows#rulerHelp`, `Aftermath#acted`). When a world
     falls on the Overworld, the rulers meet out of turn at the island cathedral without touching the 30-day sitting and vote to push or break it; you
     can speak and lose, and the vote only decides what their people help with. If a living world gets within 10 minutes with no player having acted, a
     hard NPC ruler warns everyone (3 minutes) before shattering it; stopping them by acting, confronting them, or downing them cancels it, otherwise
     our world is saved with zero karma on any player and other realms turn on the culprit. After a vote, an adviser in an attending court who argued
     the other way forgets the sitting; a short court quest lets you find out who did it and give the memory back (townsfolk only).
   - Invented along the way, for Andy to change: 10 minutes left before a hard ruler warns, 3 minutes warning countdown (with a 1-minute follow-up),
     realms' help capped at 85% cracking on a living world so none breaks silently, +50 tension and rival status from other realms, 20 days before an
     untouched adviser quest fades, and a Soul Lantern (Lantern Echoes) as a backup way to restore the memory alongside the caster's counter-word.
   - Built: what they do back. `Charge`: on the last day one of a living world's champions comes down and sets a charge by the star gun; stopped by killing,
     beating or talking, or else the gun and the time it bought are gone for that fall. `Survivor`: break a living world and one champion may get out,
     and come for whoever broke it weeks later.
   - Invented along the way, for Andy to change: three minutes on the charge, and only while somebody is within 96 blocks of the gun; it never leaves less than
     about five minutes; a survivor half the time, after 14 to 21 days, who gives you 35 seconds; karma of 25 turns either of them back.
   - Built: the bomb (`WorldBomb`, `HeartBlock`, `jaymospowers:world_bomb`). Crafted from star metal, crying obsidian, TNT and iron; single use,
     slow to carry (Slowness II), and does nothing off a falling world. Carried down to a falling world's heart, using it once primes it for 10 seconds
     so you choose whether to set it off or step back; using it again consumes it, counts through `Aftermath.breaks`, and costs the same karma on a
     living world as breaking it any other way.
   - Invented along the way, for Andy to change: recipe is 4 star metal ingots, 2 crying obsidian, 2 TNT and 1 iron block; Slowness II while carried;
     8-block reach to the heart, a 10-second confirm window before it disarms itself, and the button let go for a second in between.
   - Invented along the way, for Andy to change: each champion standing makes a push count for a quarter more; all the people are away in a day of
     play, and it still comes nearer meanwhile; the soldiers hold off as long as the champions do; the six lives they may have led.
   - Invented along the way, for Andy to change: a tenth of the stars for each world, a mended world has its stars back, and the
     constellations' own stars never go; twelve strokes at first, one fewer every two hours; what people say of his death.
   - Built: the trail to him (`HeartShard`; Kingdoms `GatekeeperGate#nearest`, `GatekeeperScreen` / `gatekeeper-patrons.json`). Breaking a
     falling world while the Gatekeeper still lives gives each breaker who doesn't already carry one a Heart Shard (`jaymospowers:heart_shard`).
     Used on the Overworld, it hums, streams motes, and pulls toward his gate on the joined land or the nearest of his five ruined portals
     (via `Scout` over `jaymoskingdoms:portal_ruins`, with zero chunk generation); once he's dead it goes cold and quiet. When faced with the
     incursions, he can now be asked why he broke worlds and claims he did it to stop something worse, with a follow-up asking if he's lying
     that leaves the answer open.
   - Invented along the way, for Andy to change: 16 structure-spacing rings of reach on the Overworld (cached per 8×8-chunk cell), a 2-second
     use cooldown, "right here" within 48 blocks and "close now" within 250 blocks.
   - Built: big power footprints (`Footprint`, wired from `Future#go`, `FutureWindUp#leap`, `ChronoWormhole#cross`, `WorldPower#use`, reset in `Comings`, explained in `FarwatchTalk`). Each future/Wroth wormhole leap, World Breaking, or World Making use trims half a day off the wait until the next incursion, capped at 5 days per wait and never trimming below a 1-day floor; short same-world wormhole hops don't count. A Farwatch member warns you once unprompted after you leave a footprint and can be asked about it.
   - Built: the stripped world (`Incursion.Kind.STRIPPED`, `FallingWorldFeature`, `FallingCity#camp`, `Landing`, `Raids`, `Endings`, `FallingWorldClient` 5th disc in `tools/gen_falling_world.py`, Kingdoms `SkyTalk` `people.stripped`). About one in five non-Wroth falls is a bleached grey husk already emptied by raiders who ride incursions from world to world. Its streets are silent, unlit, and picked clean with no ambient soldiers until you reach the raiders' camp just north of the square (dark tents, soul campfire, lookout scaffold, salvage chests with a spyglass), held by three powered raider captains and iron-armoured scavengers. Breaking it costs no innocent karma and puts out no stars.
   - Invented along the way, for Andy to change: 1 in 5 non-Wroth falls is stripped, raids come a quarter sooner when a stripped world closes in, and its three captains hold the camp just north of the square instead of the outer city streets.
    - Built: the last incursion (`LastIncursion`, wired into `Incursion`, `Comings`, `Blows`, `Landing`, `Raids`, `Endings`, `Aftermath`, `Orchestrator`, `WorldPower`, `OskarsWay`, `IncursionCommand`, and Kingdoms' `SkyTalk`). Once four worlds are lost in `LostWorlds` (mending one steps back below the threshold), the next Overworld incursion before the lands join is the last incursion, once nothing else is falling (also `/incursion start home last`). No paired second incursion runs beside it, and its people throw everything at you: 1.4× push/break resistance, 1.6× champion max health with a callout from the first champion, +3 street defenders, twice the raid tempo, and combined bombers + landing parties on the last day. Winning ends all future incursions for good; losing seals the joined land permanently, closing both Oskar's way back and the Gatekeeper's / World Making's way back for that ending (lost worlds can still be mended, and hills raised). After either, patrons can still be fought and killed, with no world falling for it. Townsfolk recognize the last incursion in `SkyTalk` during the fall, after a win, and on a sealed joined land.
    - Invented along the way, for Andy to change: threshold of 4 lost worlds, 1.4× push/break resistance, 1.6× champion max health, +3 street defenders, 2× raid tempo, and combined bombers + landing party on the last day.
    - Built: the scene for your first one (`FirstSkyScene`, `data/jaymoskingdoms/story_scenes/first_incursion.json`, `Aftermath#skyLook`, `PowersCompat#skyLook`, elevated `face` sightlines in `Staging`, and `sky` shot in `SceneCamera`). The first time a world falls on the Overworld while a player is on foot under open sky near townsfolk, a short cutscene plays once per player (and for a nearby unseen second player): townsfolk halt in the street, one points up, a neighbour reacts, and you turn up into a low-angle sky shot aimed directly at the falling world overhead.
    - Invented along the way, for Andy to change: triggers when at least one adult villager is under open sky within 32 blocks (up to 3 join), shares with a second unseen player within 24 blocks, and holds the final sky shot for about 3 seconds.

12. **Two worlds, one Pangaea** (Andy's picks, 2026-12-31: all sixteen ideas; the pull upward stays as it was built). What the joined land itself got is in
   `docs/Pangaea-Plan.md`.
   - Built: it hangs back, then rushes in (`Incursion.State#off`). Its clock (`gap`, `near`) runs steadily as before and everything the pull does goes by that; how
     far off it is, in deep space and in the sky, is the time gone to the power of 2.5: half its time gone, it has come 18% of its way.
   - Built: the last day underneath it (Kingdoms `disasters.LastDay`): shocks from one rumble to hardly a gap, slides in the mountains, and a gale toward the other
     world that shoves whoever stands on a crest and leaves the valleys alone (`Winds`, `WindPush#groundDrift`). Overworld only, like the disasters it uses.
   - Built: the moon wanders (`MoonDrift`): drawn off its way toward the falling world, by up to 40 degrees at the end, in the sky it falls through, the high sky
     and on the falling world; a telescope and Nadir find it where it's seen. The sun, the stars, the month and the lunar nights are left alone.
   - Built: the sea (Powers `SeaTides`, on its own while a world falls on the Overworld, whatever `/tides` says): each high water higher than the day before's, a
     block and a half up the shore the first day and three the last, each low water as far down, at the hours the tide table has. The almanac and a Tideborn
     elder's table say how high and when the shore is safe. On the last day (`LastDay`) the sea draws back for twenty seconds, then a wave comes in.
   - Built: the last ten seconds (`Scorch`, client `SkySeam`): a line of white fire from horizon to horizon, and heat that burns whoever is in the open and sets
     what grows alight; a roof keeps it off. Then the blow comes through the ground too (`Impact#through`), late by how deep and how far you are.
   - Built: pushing is easier (`Blows#EASIER`), and broken from 90% of its time on it comes down in pieces (`Endings#comesDown`, Kingdoms `Wreckage`).

- **The Unmarked (7b).** On the first two falls where they can reach a player (never the Wroth's, and never the last incursion, which nobody ends for you), about four minutes after the world shows in the sky, two women descend near somebody under the falling world or on its streets. They wear a hood and a blank silver disc. Accepting breaks that world with the ordinary consequences for the stars and anyone who helped break it. Refusal dismisses both for that fall. Striking one is no crime in a town. A blow that would leave a sister at a quarter health or less disarms her. Question her to learn the name the Gatekeeper uses, then ask townsfolk or confront him. His death scatters the order. Each visit belongs to one stretch of the falling land, including across saves and paired falls.
