# incoming-blow cues: side chevrons and block feedback
- **Side chevrons**: a middle blow, the one from the side, shows a chevron pointing to the side it comes from (the side
  the attacker's weapon is on as you see it), on the crosshair or screen-edge cue and in the shape beside the blow's
  star in the world, where it was a flat line. A player's swing forms the chevron of the line it's aimed at as it comes.
  (`IncomingBlowsClient`, `TellShapeParticle`)
- **Block feedback**: when a blow meets your guard its cue shows how for half a second: blocked, the chevron flashes
  steel blue with a ring bursting out; parried, gold; a perfect parry white with a second gold ring; past your guard,
  red as the chevron breaks apart. The edge glow flashes the same colour. (`IncomingBlows.Met`, `Guard`,
  `GuardStanceBlockMixin`)
- The middle guard still stops every blow for wind here, as Andy ruled for Vanilla+ on 2026-12-12.
- Built by the PR checks; not played.
