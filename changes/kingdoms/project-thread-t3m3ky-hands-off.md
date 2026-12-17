# No swings or item use in films, or right after one or a talk
- Andy's ask: "the left click fires swing often when unintended can you stop it from firing within cutscenes". He took every suggestion on the picks page, plus "and for a few seconds after so buffered clicks are swallowed".
- **New `client/HandsOff`**: during place and boss entrances, lore films, the farmhand's wake, handshakes, spirit clashes and story scenes, attack and use read as up and their presses are spent (`mixin.tweaks.HandsOffKeysMixin`). Nothing swings, digs, uses, eats or places (`HandsOffActionsMixin`, priority 900). The click that skips a film only skips it: `PlaceIntroClient` and `BossIntroClient` read the real keys through `HandsOff.raw`, and so does a barrage's beat (`BarrageClient`).
- A place's entrance gives your hands back as soon as you walk off (`PlaceIntroClient.mouseHeld`).
- When a film ends, and when the talk camera ends (its clicks are already its own while it runs), a button still held stays dead until you let go, and every click is swallowed for 2 more seconds (`HandsOff.GRACE_MS`).
- Built; not played.
