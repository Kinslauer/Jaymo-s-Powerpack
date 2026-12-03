# tornadoes - solid leaning funnels, the sky closes over first
Andy's Disasterpiece picks, patch 1 of docs/Disasterpiece-Plan.md (ideas only; our own code and art).
- **Solid funnel**: a tornado is now drawn as a tapered funnel of turning cloud (client/disasters/TornadoFunnels: a dense inner shell and a soft outer one, a scrolling streak texture from tools/funnel_art.py) that reaches up into the storm's belly and fades into a lowered, turning wall cloud. Browner at the foot, tinted by the ground it tears at; a dust devil is sandy and thin, a waterspout pale. The old wisps still whirl round its edge, fewer.
- **Leans and stretches**: the top trails the foot on a spring (Tornado.topX/topZ, synced, Tornado.follow), so the funnel leans back along its track, bends as the foot turns, and stretches into a snaking rope as it dies.
- **Wedges**: a monster is a broad wedge, nearly as wide at the ground as at the cloud, once it's fully down.
- **The sky closes over first**: a tornado (not a dust devil) now gathers for 12 seconds before touching down (Tornadoes.BUILDUP, negative age): the cloud decks round it go black and hang lower (TornadoFunnels.gloom into CloudDecks), thunder rolls, a stub of funnel feels its way down, then it comes to the ground with a crack of thunder. Folk already take cover while it gathers, and the storm bell rings.
- **Debris skirt / spray**: a flaring ring of dust round the foot the colour of the ground, and chunks of that ground flung out; a waterspout's foot is a column of spray.
- **Shadow**: the funnel casts a soft shadow across the land away from the Sun (none at night or under the closed deck).
- **Steady track**: it keeps a steady line with its storm (barely any weave now) and hooks left, slowing, over its last minute.
- **Through, not over**: its foot follows the land under trees and houses (Tornadoes.ground/land), not their tops.
- **Grab matches the look**: its pull and lift are measured from the funnel's own leaning middle at your height, out to its drawn width; its torn-up path is as wide as the foot you see.
- Not done: ships don't heel over by a waterspout (our ships have no roll); they're still dragged round, flooded and have sails torn as before. Works the same with or without a shader pack.
- Built; not played.
