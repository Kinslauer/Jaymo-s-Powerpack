# downed bodies fall face up or down, a tap of sneak rolls you over
- **Players**: going down from your feet you land on your back or on your face, half and half (already flat, you stay as
  you lay). Landing on your back you fall backward about the feet instead of pitching forward. A **tap** of sneak (let go
  within 5 ticks) rolls you over, belly to back or back to belly: a 2 s wounded roll (heaved onto your side, a stall there
  straining with a hand pushing off the ground and the other arm clutched to your middle, then flopped the rest of the
  way), a groan and a rustle. A longer hold is still getting up or giving up, counted from past the tap; holding to get up
  while on your back rolls you onto your belly first. No roll while passed out, knocked out, carried or dragged, sat
  against a wall, in water, getting up or pinned under an execution. Dragged by the shoulder, you're left on your back.
  The first-person view follows the head through the roll. Hints: "tap it to roll over".
- **Mobs**: a downed person lying still is now a third each curled on their side, on their back, or **face down** (new
  style: one arm flung past the head, a leg drawn out, cheek on the ground; tries to push up now and then, claws and kicks
  in its fits). Crawlers unchanged (face down or shuffling on their back). Corpses start lying the same way.
- Fix: a player who died on their back left a corpse with the head pointing the wrong way.
- `core/wounds/DownedTurn` (new), `Downed` (tap vs hold, rise), `DownedLie` (`faceDown`, shares, `markPlayer`),
  client `CrawlPose` (slow wounded turn, backward fall, eye shift while downed), `DownedPose` (`FACE_DOWN`).
- Built in the cloud; not played.
