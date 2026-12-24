# Weather: rain seen under far storms, and fog inside clouds
- **Rain under far storms** (Andy's pick from BetterWeather Renewed, our own code): a storm cell off toward the horizon now has
  grey veils of rain hanging under its cloud, from the cloud's base to the ground, thickest at its heart, fading with the
  cell's strength and darker at night. They show from about 40 blocks past the cell's edge (nearer than that, the real rain is
  falling round you) out to where the storm clouds stop showing. Not drawn with a shader pack; Low-end mode draws half as many.
- **Fog inside clouds**: fly up into a cloud deck or a storm's cloud and the world closes in to a few blocks of white (a storm's
  is dark grey), easing in as you enter and out as you leave; skimming a deck's edge is a haze. The cloud decks no longer stay
  40 blocks over your head wherever you fly: they keep clear of the ground under you instead, so a flier can reach them.
- Code: `RainVeils`, `CloudFog`, `CalamityFogMixin#cloudFog`, `CloudDecks` (where each deck was drawn, kept clear of the ground).
- The clouds already follow the weather overhead now that rain only falls under storm cells. Not in this one: storms on Solmere.
  Built by CI; not played.
