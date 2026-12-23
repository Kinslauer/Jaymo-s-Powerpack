# ships' helms at the stern, and Towns and Towers' ships sail
- **The helm is where the captain stands**: on every boat we rig (Moog's, Towns and Towers', Tidal Towns') the helm now
  goes at her stern, on the highest open deck with clear sky over it, facing her bow. Which end is her bow is read from
  her shape: what reaches out past her hull, where she's broader, where she's raised, where a rudder trails
  (`SeaSites.lay`, `helmSpot`). Before, it went near whichever end had deck and could face backwards.
- **Old helms move once**: a helm the old rule set, on a boat nobody has cast off, moves to her stern when she next loads
  (`SeaSites.restern`, kept in `helms_astern`). The trader's raft keeps her own.
- **The pillager ship sails**: 374 blocks of her sails and spars touched the rest of her only at a corner, so they stayed
  in the world when she cast off and held her still. A block touching a hull at an edge or a corner now goes with her,
  never the ground, the sea bed or leaves (`Ship.AROUND`, `Ship.cornerPart`; Ship's Plans and build kits join the same
  way). A ship may be 10,000 blocks (was 7,000); she is 7,099. A dock touching your own ship only at a corner goes too.
- **Every boat in a Towns and Towers ship village has a helm** (`TownsTowersShips`), and each casts off with her own piece
  only, also when you set a helm on her yourself.
- Game tests: `ShipHelmTests`, `ShipJoinTests`. Built; not played.
