# Octo Core harness picks: plan

Andy, 2026-12-03: "I'd like the octorig to get mechanics from these" (Adventurer's Harness by Lixvach, CurseForge
1780287, and its Create add-on 1780307). Both are All Rights Reserved with no public source, so this is a clean-room
remake on the Octo Core's own code (`rig/RigOcto`, `client/rig/RigOctoClient`, `client/rig/RigOctoWalk`): behaviour
from the mod's public page only, our own code, names and art.

Picks page: https://claude.ai/artifact/XRohytWDtkpcCeXi42XU4T (db `picks/andy`). Andy picked all 22 rows. His notes:

- B5: "It should all generate from the Core, the way it looks when the suit is hidden, but it goes through your chest
  and is visible through the front as well."
- E2: "only steam, not sold by the tinkerer"
- E3: "they should be a steampunk thing only." (the steam towns, Kingdoms `SteamTowns`, Cloud Sea only)

## Patches (one PR each, in this order; all Powers unless marked)

1. **Work arms** (A1, A2, A4, A5, B1, B2, and C5's arm split): the Core's hold (tool, weapon, 12 blocks, 4 fuel),
   the Work Arms switch (left click a block or drag a box, the arms dig it with the hold's tool), dug blocks into
   your pack, the torch-setter, fuel burned into charge. `rig/RigOctoWork`, `rig/RigOctoHoldMenu`,
   `client/rig/RigOctoWorkClient`, `client/rig/RigOctoHoldScreen`.
2. **Arm build shapes** (A3): a shape wheel (filled or hollow plane, filled or hollow circle, stairs), corner clicks
   with a ghost preview, blocks from the hold.
3. **Climbing** (C6, C4): wrap round outside and inside corners and over wall-to-ceiling and wall-to-floor edges with
   no key; arms let go one at a time at empty charge.
4. **Cable** (C1, C2, C3): Arm Anchor tap zips, hold swings (Web's swing feel); the two-hook slingshot.
5. **Charge on the Core and the tank** (B3, B4): the reactor plate dims, the arms slow and hiss as charge falls; a
   pressure tank slung between the arms as a second store, filled at a bellows.
6. **Fighting and wear** (D1, D2, D3, B5): the flurry and Arm Watch strike with the hold's weapon (enchantments,
   wear); a shield there guards one side; the Forge builds the Core into plate, Kingdoms plate and mail drawn over it;
   the Core in the Baubles back slot (after the Trinkets move merges), drawn as the hidden-suit look, through the
   chest and seen from the front too.
7. **Forge grades** (E1): reach, dig speed, box size and charge per grade; a fifth and sixth arm at the top grade.
8. **Steam work harness** (E2, E3; Powers + Kingdoms): a lesser two-arm harness that only digs and builds, made only
   in steam towns, never sold by the Tinkerer; steam-town miners who wear and use one.

Each new piece gets a Lore.md paragraph for Andy's OK before it ships.
