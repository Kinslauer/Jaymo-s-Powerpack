# the Dying Star - Gravity's god-tier ultimate
- **The Dying Star** (`power/gravity/GravityDyingStar`), after God Wand's Supernova, to Andy's picks of 2026-12-27. For a Gravity
  holder both ascended and corrupted, at the last rank of training (or anyone in creative). Like Heaven's Armoury it first offers
  itself in a fight you are losing during an incursion, with a film, and is yours at will after that, once a Minecraft day.
- Sneak + hold C for two seconds and let go. A tap of Sneak + C is still Nothing Stops Me, now as you let go; C is still Skyfall.
- A black hole opens over where you aimed (up to 64 blocks out) and grows for seven seconds, dragging in every foe within 40 blocks while
  lumps of the ground wind up into it. It falls in on itself, goes quiet, and bursts 120 blocks across: 120 damage at the middle, twice
  the Meteor, bosses the same as anyone, falling off to nothing at the edge.
- Another player loses at most 7 hearts, and nothing where you can't hurt them. Allies, your own beasts, villagers and peaceful folk aren't
  pulled or hurt. Nothing hurts you while it lasts.
- The crater is 60 blocks across and stays, dug as the Meteor's is. It leaves ores, chests, water and settlements, and digs nothing with
  mob griefing off.
- `core/GodTier` now holds what these ultimates share (the key, the wait, the aim, who is hurt); Heaven's Armoury runs on it with no
  change in play. `client/fx/Flat` holds the shapes both draw with.
- Cost: one synced record a caster; foes looked for every other tick for seven seconds; about 2,200 flat quads a frame at the most, a
  third in low-end mode. How a foe is dragged is ported from God Wand 1.11.2 by HyIsNoob (MIT, `licenses/god-wand/LICENSE`); none of its
  art, sounds or names are used.
- Game tests: how hard it bursts, that what it pulls ends in the middle, and whose it is. Not played: the look, the feel and the frame rate
  on the Deck are unchecked.
