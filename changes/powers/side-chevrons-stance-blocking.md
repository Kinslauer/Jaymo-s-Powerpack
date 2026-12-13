# guard stances: every stance is a line, side chevrons and block feedback on the incoming-blow cues
- **Middle stance is a line now**: it used to stop every blow at the weapon's guard share, so high and low blows were
  still blocked from the middle. A raised weapon or shield guard now stops a blow on its stance's line whole and only a
  tenth of one on any other line, the middle included; its parry window is 2 ticks longer on its line and 2 shorter off
  it. A shield from the front no longer stops an off-line blow whole either. The powers' own guards (Z Fighter, Darktide)
  keep the middle as it was. (`GuardStances`, `GuardStanceBlockMixin`)
- **Side chevrons**: a middle blow, the one from the side, shows a chevron pointing to the side it comes from (the side
  the attacker's weapon is on as you see it), on the crosshair or screen-edge cue and in the shape beside the blow's
  star in the world, where it was a flat line. A player's swing forms the chevron of the line it's aimed at as it comes.
  (`IncomingBlowsClient`, `TellShapeParticle`)
- **Block feedback**: when a blow meets your guard its cue shows how for half a second: blocked, the chevron flashes
  steel blue with a ring bursting out; parried, gold; a perfect parry white with a second gold ring; past your guard
  (another line, or knocked aside), red as the chevron breaks apart. The edge glow flashes the same colour.
  (`IncomingBlows.Met`, `Guard`, `IncomingBlowsClient`)
- Built by the PR checks; not played.
