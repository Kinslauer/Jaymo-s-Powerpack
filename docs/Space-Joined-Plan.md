# One space: the outer dark

Andy (2026-12-29), of a second space mod made for the pack (`farwatch-space`, by Gemini): he wanted a more active outer space and
sleeker travel. That mod has a space of its own, copies of our planets, its own Patrol and another mod's art, so nothing of it is in
the pack: what he picked is written new, in Powers, on top of `Space-Travel-Plan.md`. Reason only.

| Choice | Pick (saved 2026-12-29) |
|---|---|
| Space | One space, the one we have |
| Flying | Our ships' handling stays; a smooth cruise is added, and the ship flies itself to a place picked on the star map |
| Without a ship | Wreath wearers too: the wreath carries them and drains |
| Planets | New ordinary ones (eight kinds), gas giants to fly into, strange worlds, three more galaxies |
| Out there | Trader ships, ten new peoples with settlements, trouble to fly into, creatures, a living world |
| Law | One law: our warrants, but a crime in space needs a witness who lived, and rescues earn some leave |
| Wreaths | Space fights, a suit for each wreath with signs of our own, a copy of yourself. Not picked: the workshop for shapes of light |
| Made how | New code and art of our own |

His note: "you should be able to leave the galaxy by flight, not just tears."

Settled with it: no player commands and no chat text; no Ender Dragon needed first; K and G keep what they do; both players see the
same planets, ships and trouble; pods pay fuel for lift-off and boost only.

## Patches

1. **Smooth cruise** (`pod/PodSpace`): the fast gear opens to nine times cruise and does it softly, and eases off by what the ship can
   slow by before a world's air. Worlds it will only pass hold it back less. The autopilot sees what stands in the way from far off
   and goes wide round it (`wayRound`). The star map opens under way (V), and the places out there you know of are on it.
2. **Out by flight** (`galaxy/Galaxy`): every galaxy has an edge 7,000 blocks out. Past it the others hang ahead as whirls
   (`sky/GalaxySky`), and halfway across you're carried over to the other's side with the same sky about you. The tears stay the
   short way.
3. **Uncharted worlds** (`outer/`): seventeen of eight kinds, all in one level, `outer_worlds`, 100,000 blocks to each
   (`OuterWorld`; never reorder). The land (`OuterLand`, `OuterRuins`) is worked out from the seed and a place, a chunk at a time.
   Eight on our rim, three in each of three new galaxies: the Corvid Spiral, the Tessaly Drift, the Hollow Crown. Found by coming
   near (`Outer#KNOWN`), then on the star map. Courses 500 on go to a galaxy, 1000 on to one of these worlds.
4. **Giants and strange worlds** (`outer/OddLand`, `OuterAir`): five gas giants (islands afloat, the dark floor, pressure, diamonds, rising
   air), each with its own colours, rock and biome, and seven strange worlds. In the same level, after the first seventeen.
5. **Weather** (`outer/OuterWeather`): by the clock alone, so both sides and both players have the same; a spell in about half the spans of
   9,000 ticks. Heat goes through `breath/Heat`, cold through `breath/BreathCompat`. Op tests: `/uncharted go|weather|find`.
6. **Ten peoples** (`outer/OuterPeople`, `OuterTowns`, `OuterFolk`, `OuterFolks`, `OuterFolkTalk`): one to a world, towns laid with the land,
   people out while somebody's near (never saved), the talk window, trade and mending. Shapes and skins: `tools/gen_outer_folk.py`.
7. **Trader ships** (`outer/OuterShips`, `OuterCrews`, client `pod/TraderShips`): twenty, two to a people, on routes worked out from the game's
   time alone; a ship that waits for somebody is only late, and how late is all that's sent (`OuterShips.Late`). The trader is a real one of
   their people, put out while somebody's near. Shapes: `tools/gen_outer_ships.py`. Op test: `/uncharted ship <ship>`.
8. **Trouble** (`outer/OuterTrouble`, `OuterTroubles`, `pod/OutlawShips`): distress calls (one in four a lure), hijacked trader ships, wanted
   outlaws and fresh wrecks, two to a galaxy with somebody out in it. Courses 2000 on, on the glass and the star map (`SpacePlaces#only`).
   Whoever comes in a ship meets the outlaws in theirs, anybody else meets them in person. `RESCUES` counts who has helped, for the law.
   Op test: `/uncharted trouble distress|hijack|outlaw|wreck`.
9. **Ten creatures** (`outer/OuterBeast`, `OuterLife`, client `outer/OuterBeastRenderer`): one class, each by its `Kind`; who lives on which kind of
   world is `OuterLife`'s table, and it looks round each player every two seconds. Out in the dark one look in fourteen finds something; leeches come
   to wrecks. Shapes, skins, moves, eggs and what they leave: `tools/gen_outer_beasts.py`. Op test: `/uncharted beast <name>`.
10. **The living world** (`outer/OuterMind`, `OuterMinds`; land in `OddLand`, kind `LIVING`): Ommer, in the Tessaly Drift. A face of moss comes up to talk; rest,
    news of worlds not found, eight things it would like, and how sore you've left it, all kept on the player. Shape, words, cutting and biome:
    `tools/gen_outer_mind.py`. Op tests: `/uncharted go ommer`, `/uncharted mind`.
11. **One law** (`outer/OuterLaw`): crimes among the stars wait a minute on whoever saw them; what's told is heat and a fine on the player (synced, on the star
    map), fading; at 3 it writes a `PatrolLaw` warrant, which does all it did before, for anybody and not only officers. `RESCUES` buys leave.
12. **Wreath masks** (`client/wreaths/WreathMask`): the suit comes on with the wreath (`SigilWreaths.putOn`, by hand only) and has a mask; crouch and
    Wreath Suit takes it off (`WreathSuit.BARE`).
13. **Space fights on a wreath** (`pod/SpaceSolo`, `wreaths/WreathDuel`, client `DuelClient`): a wreath flyer in deep space is an `Afloat` like a ship, so the
    raiders, cutters and the raid ship go for them, and `SpaceField` keeps running with nobody in a ship. Light Bolts, Shield of Light and Slip Aside go on the
    bar with every wreath. Op test: `/uncharted raiders`.
14. **A copy of yourself** (`wreaths/WreathEcho`, `WreathEchoes`, client `WreathEchoScreen`): one a player, not saved, its chunks kept awake while it's out. Jobs are
    `WreathEcho.Job`; the pack taken home goes straight into the chests by the bed.
