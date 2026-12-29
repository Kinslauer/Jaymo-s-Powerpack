# Game tests no longer pass or fail by where they land
- Nothing changes in the game: this is only the tests that run on every pull request.
- A test's plot lands anywhere in its chunk, and only the plot's own chunks were kept awake. Whoever stepped a few blocks over the edge could be in
  a sleeping one, frozen or not to be found. Now the ground a chunk out is awake before a test begins (`PlotGroundMixin`, `PlotWaitMixin`), and
  `PlotGroundTests` fails if it ever isn't. This is the likely cause of the Mercy wreath's Exchange failing now and then.
