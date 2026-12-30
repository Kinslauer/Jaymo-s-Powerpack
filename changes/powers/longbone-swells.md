# Longbone's heartbeat moves the ground
- **Swells**: out on Longbone's hide, each beat of its heart (every four minutes) now sends a low swell down the body. You see it coming, it
  lifts you a block as it goes under you, and puts you down again. It's the ground's own blocks that rise, and nothing is dug or left behind.
- Only bare hide gives. Ribs, the camps, and anything anybody has built or dug hold it still, and it dies away around them.
- For ops, standing on bare hide: `/farshore dig swell` sends one now. `/farshore dig run` sends a tall one from behind you, a little slower
  than a sprint: walk, and it throws you on ahead of it. That's a trial for the run along Longbone's back; nothing in the game starts it yet.
- Cost: the server looks over about 3,700 columns once for each swell, then sends its ground once. Only the part that's up is drawn.
- Classes: `farshore/ShoreSwell`, `farshore/land/LandPiece` (`roll`), `LandMotion.ROLLS`, client `LandPieceRenderer`.
- Game tests: a pig is lifted and put down where it was, and a rib and bare air give nothing. Not seen, felt or heard in the game.
