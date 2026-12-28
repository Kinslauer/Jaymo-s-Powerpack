# the Far Shore - six worlds round the red sun
- **Six worlds** to land on, on foot, on ki, in a pod or a Wayfarer (Andy's picks, `docs/Far-Shore-Plan.md`):
  - **Halfday**: one side always noon and burning, the other always night and frozen, a strip of evening between.
  - **Fathom**: all sea, with mats of weed for land and the ore on drowned peaks.
  - **Twain**: two lands facing each other. Go up past the middle and you fall onto the other. Rings of pale stone lift you over; the Eye, a round hole overhead, is the way out.
  - **Cullet**: a desert melted to glass. The ground hums for three seconds before lightning strikes there.
  - **Longbone**: the body of something, with ribs for bridges. Every four minutes it beats, once, and sweeps its deep caves.
  - **The Works**: halls without end, still running.
- **Six metals**, each knapped from its world's loose rocks, for tools, weapons and armour: Duskiron (harder by day, quicker in the dark), Tidesteel (as good
  under water as out), Twinsilver (thrown, it comes back), Stormglass (every tenth hit lets a charge go), Marrowsteel (mends itself in a fight), Gearbrass (wind it up for half a minute of speed). Your gear starts over once: any one of them works the ore of all six worlds.
- **Eighteen beasts**, three to a world, as strong as you make them. They begin about where the Maw's leave off:
  - Halfday: **Duskstriders** to win over with food and ride, **Sunbacks** that shut like an oven when they're hurt, **Palehounds** that hunt by sound and won't come into the light.
  - Fathom: the **Raftback**, a turtle big enough to stand on, and going somewhere, **Lampjaws** behind a lure like a lantern, **Skimmers** (feed a big one to ride it).
  - Twain: **Twinhorns** that only ever leap from a well, the great slow **Gapwing** that lets you ride along, **Underlings** that let go of the land overhead when you're under them.
  - Cullet: **Shardbacks** of clear glass, clouds of **Glasswings**, and the **Chimer**, whose song brings the lightning to whoever's nearest.
  - Longbone: **Hidewalkers** for wool, milk and meat, **Gorgeticks** asleep in the hide (tread softly), and the **Whitecells** that come if you dig.
  - The Works: **Porters** that ignore you until you take what they carry, **Lamplegs** whose light calls the rest, and the **Dropforge**, slow until it isn't.
- **The star map** has a second side for whoever has been through the tear.
- Code: `farshore/life/` (`ShoreKind` has every beast's numbers), `farshore/ShoreWorld`, `ShoreLand`, `ShoreGenerator`, `TwainWeight`, `ShoreWeather`, `ShoreSky`, `FarShoreSky`, `tinkering/ShoreTraits`; made by `tools/gen_far_shore.py` and `tools/gen_shore_beasts.py`.
- Built; not played. The test server has only the Overworld, so the worlds' skies, landings, weather and Twain's turning over are unchecked there.
