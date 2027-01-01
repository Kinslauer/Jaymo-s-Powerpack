# the rising drop kick really pulls them in
- **Rising drop kick** (tap Yank on a webbed foe): the pull now moves the foe. It used to do nothing at all, so the kick only landed on a foe already within 4.5 blocks. Two things held it back:
  - the web's own hold stopped every sideways move, the web's pull too. `WebHaul.steer` now marks what it is carrying and `Webbed`'s hold lets that through; let go, the web holds as before.
  - a foe shot into a cocoon is put back on its spot every tick. The kick tears it out first (`WebStrength.unbind`), as the fists' last blow does.
- The other hauls on a webbed foe (the symbiote's counters, the creatures it rides) move it now too.
