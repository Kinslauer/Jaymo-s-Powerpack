# the wroth stacked - our world's double, all the way up and down
- **The Wroth is stacked as our Overworld is**: the high sky, the Aether and the cloud sea over its land and a Nether of its own
  under it, one world from top to bottom, with the same heights as ours (`WrothStackMixin` gives it the Overworld's stack from
  One Dimension; its heights are copied to `config/customchunks/jaymospowers_wroth.json` the first time).
- **Space is as far up there as here**: over the top of its high sky, about 1,370 blocks up instead of just over the clouds
  (`SpaceFlight.exitY`). You also come back in at the top of it, and champions and pods keep to its heights (`Landing`, `Wayfarers`).
- **Only its own land is burnt and dry.** The Aether, the clouds and the Nether round it keep their water, grass and air (`WrothLand`).
- **Its Nether is its own**: a portal lit there, or its obsidian floor dug through, leads to its own Nether, and that Nether's
  portals lead back to the Wroth, not to our world (`WrothPortalMixin`).
- **Land of the Wroth already explored stays as it was**, with open sky over it and nothing under it; the realms over and under
  come with land made from now on.
- Without One Dimension the Wroth is as it was, but you have to climb 64 blocks over its build height to leave it.
- New game tests on a server with the realms stacked (`runStackedGametest`, in the PR checks too): the heights, the burning, and
  old land loading unchanged. Built, all game tests pass; not played.
