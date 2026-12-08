# Place films in fog, unnamed places, guards greet with weapons put away, loading screen bounce
- **Place films in rain, mist or a storm**: the wide shot came out as grey nothing with a few leaves and torch flames
  hanging in it, because the camera stood further from the village than the fog let it see. It now stands no further
  than 60% of how far the fog reaches (`FilmFogSightMixin` reads it once every fog has had its say), down to 10 blocks
  out in the thickest; on a clear day nothing changes (`PlaceIntroClient`).
- **Place films are only named when you were sent there**: a tale's place, or one a villager's rumour pointed you to
  (a treasure, ruin, illager hold or cairn; the last 16 are kept on the player, `PlaceIntros.TOLD`, from `Rumours.tell`).
  Every other place's film plays with no name written on.
- **Guards put their weapon away before shaking your hand**: a villager with a weapon out after a fight that's over
  holsters it first (a short beat, then the shake). One who still has someone to fight keeps it drawn and nods to you
  and gives their name instead of taking your hand (`Handshakes.takeHand`, `armedNod`; first meetings, a hand offered
  from the menu, and villagers coming over to you).
- **Loading screen kept restarting its tip**: a player held while making their character hung over the top of the
  stacked Overworld, past deep space's gate, and was taken out to space and put back every two seconds; each move made
  the loading screen again. The hold now puts them back in the world they're held over (`StoryStasis.keep`), Powers'
  space flight leaves held players alone, and a loading screen made again within 5 seconds carries on with the tip it
  was showing (`StoryHoldScreen`).
- Built; not played.
