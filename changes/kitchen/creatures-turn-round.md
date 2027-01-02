# Creatures turn round instead of snapping, and the bogre's left leg holds still
- **Turning**: a creature that stood with its body turned from its head (the cyclops after a blow) was drawn facing the other way
  the moment it took a step. Its body now comes round over about half a second. Turns of up to 10 degrees a tick are drawn as before, and its head
  looks where it did. For every GeckoLib creature but the dragons and the actors of a scene; not while it's ridden or rides.
- **The bogre's left leg** flickered a random way each frame for half of every step. GeckoLib worked out a smoothed bone wrongly before
  its first key; it now waits at that key. Animations of the impaler, draugr, raid king, Raevyx and Varasuchus had it too.
- **Walks with a wait in them** (the bogre's, the nehemoth's, the burrow imp's run): the time a foot stands still is no longer counted
  into how fast the walk goes, so it isn't played too fast. Other walks keep their pace.
- Drawing only: where a creature faces and where its blows land are as they were. The smooth creatures button in Video Settings turns the
  turning off.
- Classes: `GeoTurn`, `GeoTurnMixin`, `GeoEarlyKeyMixin` (new).
- Checked on the real animations and on filmed turns outside the game. Not built and not played.
