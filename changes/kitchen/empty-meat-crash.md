# a scavenger chewing meat that was already gone no longer stops the server
- **Crash fixed**: a zombie (or wolf, or any scavenger) eating meat off the ground stopped the server with "Item must be
  non-empty" when the meat it was chewing had been emptied but not yet removed (Deck, 2026-11-28 7:17 PM). The likely
  other eater is an Alex's Mobs animal, which takes the last piece and leaves the empty item lying until its next tick.
  Scavengers (`Scavengers.EatMeatGoal`) now drop meat with nothing left to it. Farm animals going for food on the ground
  (`EatGroundFoodGoal`) had the same gap and are covered too.
- Built; the crash wasn't reproduced in game and the fix wasn't played.
