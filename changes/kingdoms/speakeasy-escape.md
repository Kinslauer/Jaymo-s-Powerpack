# frightened people climb out of the speakeasy
- Andy: "npcs still have issues escaping the speakeasy" (clip: two of Storgard's people stuck in the fight pit's ring
  and one hanging under the hatch, all "watching for danger"), then: "Ive seen villagers climbing the ladder even in
  that video, why cant they continue".
- Why: only a humanoid in a fight planned paths up ladders, through a shut hatch and through a fence gate
  (`Climbing`, `Passages`). To a frightened villager's pathfinder the ladder was air. One bumped onto it climbed a
  way, then dropped its path once off the ground, and hung there under the shut hatch it couldn't open. The ring's
  gate held the others in. A den hand who did get out was snapped back to his spot every 2 seconds.
- Now a villager running scared plans and climbs like a fighter (`Passages.passes`: ladders, trapdoors and fence
  gates opened and shut behind it). One frightened down in a den, its shaft or its fight pit runs for the way out,
  up beside the hatch (`Underworld.wayOut`), when it has a path there. It tries that again when stalled, before
  any other spot.
- A frightened hand isn't put back at his spot until he's calm. As a last resort, anyone frightened down there who
  hasn't moved in 3 checks running (about 6 s), or is still there after 8 checks (about 16 s), is put out beside the
  hatch and runs on from there (`Frights.outOf`). This holds with a player below too. A fighter on the card is in a
  bout and is left where he is.
- Frightened villagers anywhere else now use ladders, trapdoors and fence gates on their way too.
- Built; not played.
