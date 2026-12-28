# Naturalist animals

Andy’s picks, 28 December 2026. Start with a beach town. The choices below describe the intended game. The controls below are implemented in Kingdoms. Live play and timing checks are still outstanding.

## Shore watch in this build

A town becomes a candidate when the world seed plus its faction ID is divisible by three. A player must be within 112 blocks of the seat, with that seat ticking. During work hours a candidate can enlist one free Naturalist crab on a beach every 30 seconds. The search covers 80 blocks horizontally and 32 vertically from the seat. Named, tamed, leashed, persistent, ridden-as-passenger and armed crabs are excluded. Look for the town herbalist or a designated druid and a guard. A village without soldiers can appoint a local watch captain.

The recruit follows the druid for 30 seconds and then joins a captain. Six places make a squad. Squads share captains if needed. The roll has 30 places including unloaded soldiers. Once two adults are present, the druid can spend one tropical fish from town stores to raise a juvenile when there are no wild recruits. Weaponsmiths issue stored swords or axes, then forge from two iron ingots and a stick when no blade is available.

When a Kingdoms war party attacks, squads can engage raiders within 32 blocks. A loaded adult on the local roll past drill earns a win when the town beats a raid, even if it did not personally land a hit. After two wins it earns a starred name. A nearby player who killed raiders can receive one such veteran. The captain chooses the highest kill count within 48 blocks. No new animal is created for the award.

Crouch and use a tropical fish in the main hand on your own crab to order up to 30 nearby owned crabs to hold or follow. The signal does not consume the fish. Use normal Naturalist taming and dropped weapons to assemble a personal squad.

## Play checks still needed

- Compare an eligible and ineligible shore, and a town with no wild crabs. Check recruitment, druid handoff, follow behaviour, smith stock and visits to the neighbouring town for the joke.
- Split the squad across a chunk boundary and reload the save. Check the roll, owners and weapon retention. Kill one soldier and check that one place opens. Test player capture and other non-death removals for stale places.
- Defend against two Kingdoms raids with two players. Check targets, veteran names, a single transfer, and that a lost raid grants nothing. Check controls with two owners standing together.
- Compare the same beach without a squad, at rest and under attack with 30 crabs. Profile client and server with spark including low-end mode on the Deck. If 30 fails, set the legion cap to 12 and repeat.
## Beach town additions

On recruitment the watch looks for clear, flat sand near a wild crab. Its 5 by 4 timber shelter has berths, a barrel, a hanging lantern, a shelf facing the landing and an open apron. The watch never clears structures or replaces the post after demolition. Without a suitable site, training can still happen. Players can leave blades on the shelf for the weaponsmith. The first six hold the landing, the remaining files follow their officers. Loss of an officer scatters nearby followers for ten seconds. During a town festival the watch leaves its posts, forms up near the lead officer and uses Naturalist’s own dance. Veterans wear painted gold chevrons and pale scar marks. The crier announces a successful defence.

## Playing the next features

- A druid with Beast Tongue can study local species, then crouch and use matching food three times at least ten seconds apart. This works on free crabs, rats, birds, hedgehogs, capybaras and tortoises, and young giraffes, ostriches and elephants. Big cats keep their orphan rules.
- Crouch and use a lead on a studied, tamed animal to bond or unbind. The saved roster allows one large, two middle-sized or four small animals, all in one size class. A shield calls the bonded group to guard, a feather to fetch loose items and a stick to follow. Use wheat while crouching on a chest for nearby bonded rats. A crouched oak sapling interaction releases a bonded animal. The first release near a settlement earns standing.
- Crouch and show an emerald to your animal beside a druid for training or to a druid’s own town pet for purchase. Repeat within six seconds to pay three or eight silver respectively. Nearby villagers can recognise named companions with victories. A druid permanently remembers a player or NPC who killed a recorded animal they raised. This covers town-raised crabs and orphan cats, bonded young and player-raised cubs. NPCs confront the killer and refuse their services.
- Animal Instinct on the Druid tree or Voice in the Wild enables signature moves. Crouch to ready tiger or rhino and sprint to launch. Sprint past enemies as an ostrich or swim up under an occupied boat as a hippo. A giraffe gains block reach. A crouching elephant can take an empty-handed rider. Crabs collect nearby blades into a free hand. Hover over crops as a butterfly, crouch on ripe crops as a rat, fly as a vulture to locate free non-player corpses, or crouch as a bear to smell ripe berries. Bears guard wounded allies. Old grove druids share bear guarding.
- Ride your own adult giraffe, ostrich or zebra to the stablehand. Finish on the animal you entered with. A matching local giraffe or ostrich with its keeper at the start may race you. The time trial still determines the purse. When a visiting faction member races a local, both towns hear the result the next day. The losing side asks for a rematch. The crier and race book use the first rider’s name. Crouch with paper at the stablehand for recent winners. Offer an apple to a druid while mounted to practise once per day, up to three lessons. A nearby idle coach grants a starting boost.
- Local keepers can adopt, feed, ride and show animals. Birds perch on their owners. A druid can take in orphaned young cats with food from the stores. A grown tiger raised this way can guard a villager ruler. Free hippos, rhinos and elephants join the feared beasts. Savanna couriers try a saddled ostrich. Elephant towns try elephant teams on existing wagons. Cargo stays in the caravan ledger.
- A town’s animal reputation follows observed local species and can fade after an absence. Rumours include all five selected boasts and warnings about dangerous animals. Nearby rats can deliver crops into stores, butterflies help fields and a druid takes surplus food only from unowned ant hills.

## Work still open

The following are partial or outstanding and should not be counted as finished just because they have a selection ID below.

- Dedicated architecture for the six inland specialities, animal export markets, wider training specialities, escort and caravan assignments, giraffe scouts, frightened parents calling children home and distinct companion orders for more species.
- A separate elephant-form cargo inventory, higher giraffe camera beyond existing shape scaling, broader NPC shape selection, more visible wind-up and stalking, testing non-death roster cleanup and injuries on recovering animals.
- Full championships, long-term intertown standings, rivalry beyond post-race gossip, wagering, physical winner boards, zebra opponents, ostrich jumps and judged bird competitions. Current results appear when the player completes a timed race.
- Loaded elephant chest logistics, ostrich egg husbandry, bear and bee intervention, territorial lion behaviour, actual ferrymen and wildlife rites, investigation of vulture sightings, and regional population recovery beyond recruitment and releases.

## Verification

Run the Kingdoms build, then run `python kingdoms/tools/check_naturalist.py` from the repository root. The script checks packaged translations, asset dimensions, registration files and optional method signatures. It does not run Minecraft or establish AI behaviour. In addition to the shore tests, check NPC steering and arrival on uneven ground, riding across chunk boundaries, charging and refunds, druid grudge persistence, release and recall with two owners, shelf updates, client rendering and mod-absent startup.

## Selection ledger

Each identifier comes from the pick sheet. All listed rows are on.

- Townsfolk — pets, heads, ride, tend, fear. Ordinary villagers do not require druid teaching.
- Handling — train, assign, group, raise, sell, home. Both player and town druids. Never forgive a player or NPC who kills a creature the druid raised.
- Wild shapes — s_crab, s_rhino, s_tiger, s_eleph, s_gir, s_butter, s_rat, s_hippo, s_vult, s_bear, s_ost, s_npc. Use natural gestures, only with the skill enabled or during wild spell casting. Include old druids.
- Companions — bond, orders, named, known. Choose one large, two medium or four small.
- Specialities — t_race, t_crab, t_eleph, t_tiger, t_rat, t_butter, t_lion. About a third of towns, earned and lost as circumstances change.
- Military — legion, arms, officer, vets, award, mini, tguard, gscout. Locals are serious and outsiders laugh.
- Events — enter, rivals, champ, crowd, record, coach, ostr, zebra, cfest, birdc.
- Work — w_rat, w_butter, w_eleph, w_cour, w_egg, w_ant, w_honey, w_export.
- Pride — b_over, b_face, b_crier, b_rival, b_lose, b_far. Tall tales allowed. Keep both crab lines, “Three summers running we’ve won the giraffe races. Nobody breeds them like we do.”, “You should’ve seen old Berrin fall off his giraffe last spring. Took half the market with him.” and “Those rats bring in more wheat than my three sons put together.”
- Wild — j_hippo, j_vult, j_rhino, j_lion, j_tiger, j_less, j_back. Others dismiss rhino hunting as “old jungle bullshit”. Practitioners carry on.

Off — taught, sanct, learn, t_ost, breed, parade. The specific tiger town remains on.
