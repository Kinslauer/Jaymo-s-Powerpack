# Climb a ship's side while she's under sail
- Andy (2026-12-12), picked on the climb picks page: climb the side of a ship under sail and be carried along with her.
- A ship under sail isn't blocks in the world, so the cling, wall slide, wall kick and wall run never saw her hull: you slid off her as if she wasn't there. They now ask Kingdoms for her hull too (`FreerunWalls#elsewhere`, set by Kingdoms; nothing without it), through `FreerunWalls#free` in `WebWallRun#wallAt`, `FreerunWalls#wallAtBox` and `Freerun#climbable`. Her planks hold like any wall.
- At her top there's no ledge to hang from yet (the ledge grab only knows world blocks): climbing on with Space or forward held, you scramble over her side onto the deck, as at the top of any wall with no ledge.
- Kingdoms' side (her hull, and carrying you along as you cling) is its own PR.
- Built in CI only (this machine can't reach Fabric's maven); not played.
