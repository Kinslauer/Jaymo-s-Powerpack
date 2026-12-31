# a new life starts with a blank map
- **When a new life begins**, everything the old one left on Ember's Atlas goes: its death markers, its other markers, the pins you made yourself, and the land it explored. Realm seats come back by themselves, and Distant Horizons' land fills in again. An op bringing an old character back starts the map over too.
- **Skulls already on your map** are swept once, the first time you join after this.
- **Death markers are never drawn in the world** any more. They stay in Ember's Atlas's marker list and on its maps until that life ends.
- Classes: `LifeMarks` (server: tells the player's game which life they're on), `LifeMarksClient` and `EmbersLives` (client: the last life seen for each map is kept in `config/jaymoskingdoms/embersatlas-lives.properties`).
- Built, not played: the wipe while you're in the game wasn't tried in a client.
