# Longbone's ground moves, and you can be made to run from it
- **Swells**: out on Longbone's hide, each beat of its heart (every four minutes) now sends a low swell down the body. You see it coming, it
  lifts you a block as it goes under you, and puts you down again. It's the ground's own blocks that rise, and nothing is dug or left behind.
- Only bare hide gives. Ribs, the camps, and anything anybody has built or dug hold it still, and it dies away around them.
- **The run**: once Longbone has woken, tell Wendle you'll help get the broken bit out. The four haul on it from the big rib to the south while
  you watch the drill. It hurts, Longbone flinches, and a swell as tall as a house comes after you. Get to the rib: bone doesn't move.
- If it goes under you, you start again from the camp's edge with a longer lead. Everyone at the dig is in it, and nobody has to wait for anybody.
- It happens once in a world. Afterwards the four have new things to say, and Lathe can take you back through it.
- For ops: `/farshore dig run` from the dig; `/farshore dig swell` and `/farshore dig chase` send one swell on any bare hide.
- Cost: the server looks over about 3,700 columns once for each low swell and 7,200 for each tall one, then sends its ground once. Only the part
  that's up is drawn. While somebody's running, the way to the rib is kept loaded.
- Classes: `farshore/ShoreSwell`, `farshore/wakes/LongboneRun`, `farshore/land/LandPiece` (`roll`), `LandMotion.ROLLS`, client `LandPieceRenderer`.
- Game tests: who's caught and who's safe, the rib and the way to it on four seeds, a pig lifted and put down, what gives and what doesn't.
  Not seen, felt or heard in the game.
