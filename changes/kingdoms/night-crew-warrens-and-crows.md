# Warrens no longer fill the hills round a home, and dead crows no longer bring more crows

Found while the AI players were testing: after hours in one place the server was ticking hundreds of creatures nobody had seen, about 250 diggers and 240 carrion birds.

- **Warrens**: while somebody stayed near hills, taiga or savanna, each patch of ground was tried again every few seconds until it held a diggers' warren (seven pits and up to eleven diggers that never leave). Two thirds of the patches round a player had one within an hour, and in the end all of them. A warren is now dug only 96 blocks or more from the last one (`Haunts.warrenNear`). Warrens already dug stay, and count.
- **Carrion birds**: a dead bird counted as a body and called in more birds, so shooting them, or anything else that killed them, brought the next ones without end; eagles, vultures and Alex's crows that had come stayed for good. A carrion bird's body calls no more of them in now, and none come to land that has 16 about already (`HuntWays.arrivals`).

Tests: `WarrensApartTests` (the old way fills all 169 patches round a home), `CarrionBirdsTests`. Not watched over hours of play yet. 96 blocks and 16 birds are this change's own numbers.
