# Old age spaced out, and arrests that put people first
Andy's picks after 45 of Ardenstead's people died of old age within ten seconds of him arriving, and a guard was seen
beating a monk in the street.
- **Longer lives** (a2): three times as long. Grown 72 to 108 days before dying of old age (was 24 to 36), elders from
  day 24 (was 8), frail for their last 18 days (was 6). Ages still run on game days, near anyone or not (a1).
- **One death a night** (a3): a settlement (a realm's land, else a 128-block square of the wilds) loses at most one of its
  people to old age a night. Those ready are put in line for 10 seconds and the most overdue goes; the rest wait their
  turn, however overdue. A town nobody was near no longer loses everyone the moment someone comes back.
- **Ages over a whole life** (a4): someone first seen already grown is given any age from just grown to 3 days short of
  their end (was up to 16 days), so a town has its young, middle-aged and old from the start.
- **Arrests in the log** (b1): every arrest goes to the server log as `[arrest]`: the realm, the guard, who, the charge,
  where, and how it went (wrestled, bound, beaten down, let go, lost, the sentence).
- **People first** (b2): no arrest is started while there's danger in sight of the guard or the crook (a monster loose, a
  fire); one under way (chase, wrestle, beating, march) is let go for now ("Not now. Get indoors"). It's taken up again
  once it's quiet about the crook, for up to 5 minutes.
- **Wrestled, not beaten** (b3): someone who won't come quietly with nothing in their hands is held still (three holds,
  no blows), then roped to the guard (a lead from their hands to his) and walked off. Hit back or take up a weapon and
  they're beaten down as before.
- **Onlookers** (b4): during an arrest, townsfolk within 5 blocks step back to about 7 and watch; timid folk go home; the
  crook's own family plead with the guard, once each.
- `OldAge` (turn, settlement), `CourtWizards.age`, `Arrests` (Stage.WRESTLE, DEFERRED, onlookers, log); lang in
  `arrest.json`.
- Built; not played.
