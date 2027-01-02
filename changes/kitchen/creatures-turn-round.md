# Creatures turn round instead of snapping, and the bogre's left leg holds still
- **Turning**: a creature that stood with its body turned from its head (the cyclops after a blow) was drawn facing the other way
  the moment it took a step. Its body now comes round over about half a second. Turns of up to 10 degrees a tick are drawn as before, and its head
  looks where it did. For every GeckoLib creature but the dragons and the actors of a scene; not while it's ridden or rides.
- **The bogre's left leg** flickered a random way each frame for half of every step. GeckoLib worked out a smoothed bone wrongly before
  its first key; it now waits at that key. Animations of the impaler, draugr, raid king, Raevyx and Varasuchus had it too.
- **Walks with a wait in them** (the bogre's, the nehemoth's, the burrow imp's run): the time a foot stands still is no longer counted
  into how fast the walk goes, so it isn't played too fast. Other walks keep their pace.
- **Winding up a charge**: the imp on the ground, the frenzied shade and the sentinel construct wind up a charge in an animation named like
  a run, and it was played as fast as they happened to move. It keeps its own time now, in step with the blow. Charges that are run
  (the frost giant's, the grave brute's, the silver skeleton's) still go by the ground covered.
- **Never back in time**: a creature asked how it looks at the end of a tick and then drawn part way through it could stop dead in its
  built pose. It's drawn as it last was till its time comes round (`GeoTime`).
- Drawing only: where a creature faces and where its blows land are as they were. The smooth creatures button in Video Settings turns the
  turning off.
- Classes: `GeoTurn`, `GeoTurnMixin`, `GeoEarlyKeyMixin`, `GeoTime`, `GeoTimeMixin` (new), `GeoPace`.
- Checked on the real animations and on filmed turns outside the game, and filmed in it. Not played by people.
