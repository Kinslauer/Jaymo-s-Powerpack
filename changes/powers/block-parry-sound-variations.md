# more block and parry sounds
- **Blocks and parries sound different each time**: a blow on a raised weapon or shield guard now plays one of seven block cuts, and a parry one of nine rings (the seven new parry cuts from the freeflow combat study on the vault, `Assets/skyrim-freeflow`, plus the two old ones). The old anvil or wood knock still plays under it, quieter, so heavy weapons keep their lower note. Bare-arm and fist guards sound as before. NPCs' guards use the same sounds, since they share the core's guard.
- The cuts are mono now, so you hear them from where the blades meet, trimmed to start on the hit and peak-matched. The two old parry rings were stereo (heard at full volume from anywhere in range) and are mono now too.
- New sound event `guard.block` (subtitle "Blow blocked"); `guard.parry` has 9 variations. Code: `fight/Contact.edges(..., guarded)`, called from `Guard.met` and `Guard.ring`.
- Built; not played.
