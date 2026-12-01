# body menu: roll over
- Andy: "add an option to the window for rolling the body, so you can identify people on a battlefield". The body menu
  (tap use on someone downed) has **Roll over** for anyone downed who's built like a person (not a machine), lying loose:
  not carried, sat against a wall, pinned under an execution or in water. Out cold counts.
- A downed player is turned the way their own sneak tap turns them (`DownedTurn.turnedBy`, the slow 2 s roll).
- A downed mob is drawn the other way up (`DownedLie.ROLLED`, synced): face down to its back, its back to its face,
  curled onto its back, a crawler to a back shuffle and back; turned about its length over 16 ticks. Its corpse starts
  lying the way it was rolled. Cleared when it goes down afresh or gets up.
- `BodyMenu` row `jaymospowers:roll_over`, `DownedLie.offersRoll/roll/rolled`, client `DownedPose` (`rolled`, `spinOf`).
- Built in the cloud; not played.
