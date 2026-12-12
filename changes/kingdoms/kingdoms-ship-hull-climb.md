# Climb a ship's side while she's under sail (with Powers)
- Andy (2026-12-12), picked on the climb picks page: climb the side of a ship under sail and be carried along with her.
- Powers' freerunning now asks for her hull (`PowersCompat#shipWalls` sets `FreerunWalls.elsewhere` to `Ships#collisions`), so a cling, wall slide or wall kick holds to her side while she sails. The server looks a block wider, as it has her a little ahead of where your game sees her.
- In the air against her side (clinging, or a moment off it) she carries you along as she carries those on her deck (`ShipClient#clinging`), up to 1.2 blocks out from her. Not when swimming beside her or flying.
- Needs Powers' side (its own PR); nothing changes without Powers.
- Built in CI only (this machine can't reach Fabric's maven); not played.
