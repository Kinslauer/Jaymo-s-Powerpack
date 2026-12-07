# starts never stop searching: no more "No place could be found"
- **Camp starts look past the first camp**: Rock bottom, Escaped captive, Still in chains and Hideout now try the six
  nearest free camps in turn, closest first (`LifeStory.campSpot`). Before, they looked only round the nearest one, and a
  camp ringed by water ended the search at once (Rock bottom, caught on the Deck). With fewer than six camps standing, one
  is raised, as it already was when none stood.
- **A start that finds nowhere keeps looking**: rather than holding the player with "No place could be found for ...
  Skip the wait to start alone in the wild instead", it waits 3 s behind the loading screen and tries again from a new
  point, what it needs (a capital, a harbour, a milestone) made first again, till a place turns up
  (`LifeStory.Departure#elsewhere`, `StoryGround.pause`). The skip load button still comes up after its usual 2 minutes.
- The "stuck" note is gone from the loading screen (`StoryHoldScreen`), its packet field (`StoryBegin.Wait`) and its lang
  line. Client and server need the same build.
- Built; not played.
