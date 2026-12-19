# Air combo: foes hang at the top, you stay in reach
- **Hang at the top**: a foe up in your air combo stops near the top of each throw for half a second (`AirCombo.tickHangs`, `HANG_TICKS` 10; its gravity off, limp ragdolls too), and if you're within 3 blocks you sink no faster than 0.02 a tick beside it (`AirCombo.HANG_BY`, `EnemyStepClient.hold`). A fresh throw (juggle, kick, slam, step) ends the hang and lets it hang again at the next top.
- **Follow-up aims at the top**: the launch tells your client how high it throws the foe and when it gets there; Jump after the launcher springs you to that height, not to where the foe was at the press.
- **Air tug**: a juggle blow pulls you toward the foe to within 1.5 blocks over 4 ticks (`AirCombo.tug`), still at least the old hover up.
- **Web Slinger's swing ends in reach**: the swing-up and pendulum kicks bend off their circle toward a spot 1.5 blocks short of the foe and level with its feet, and let go rising as the foe rises; no more lift past it onto roofs (`WebUptilt.tick`, `LEVEL_GAP`). The kick always lands.
- Built; not played.
