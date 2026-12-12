# Hang from a ship's rail while she's under sail, and pull yourself up onto her deck
- Andy (2026-12-12), asking for the part cut from the ship climb: "CAN YOU MAKE THIS POSSIBLE?"
- The ledge grab found only blocks in the world, which a ship under sail isn't. With no block in reach, `Ledge#find` now looks at her side (`FreerunWalls#elsewhere`, from Kingdoms): her highest box in the column ahead is the edge, under the usual height and reach rules (any of her blocks holds, a rail included). Climbing her side with Climber, Space or right-click by her rail, all catch it as they would a wall's top.
- The hang and the climb go along with her (`FreerunWalls#carrier`, from Kingdoms; `LedgeClient#travel` moves each point of the hold with her), and the climb ends on her deck or rail. The server keeps the hold while her side is within reach of your hands (`Ledge#heldAfloat`), not by a block.
- No shimmying along a rail under sail (A and D do nothing there); letting go, the castaway and Sneak + Back work as usual. Her planks' sound as you take hold.
- Needs Kingdoms' side for the carrying (its own PR); without it nothing changes.
- Built in CI only (this machine can't reach Fabric's maven); not played.
