# Nanites switch straight between forms, build from the air and ride Lattice

- **Form to form.** Most nanite forms now change straight into another, with no standing up as yourself in between: swarm to
  thrusters, a disguise to the nanite legs, the glider to the swarm. Use the wheel or the form's own key or gesture. In the air
  you can only become something that flies or lands safely, and there has to be room for the new shape. The Unbound still ends
  only its own way.
- **Building platform**, a new power on the nanite wheel (it opens after the bridge). Your legs spread into a 3 by 3 pad that
  stays put in the air. Hold jump to raise it, hold crouch to lower it, and tap a direction twice to slide it a block. Friends
  and animals standing on it ride along. It costs 1 energy, then a trickle. Jump twice to take it in, and you land softly.
- **Riding Lattice.** As the scout swarm, touch Lattice and jump to ride along it at 30 blocks a second. Look the way you want at
  a fork, and crouch to drop out. It works along any Lattice you place, and round a nest's spire.
- **Any gap.** A nanite body now slips past anything with a gap in it: a slab, a stair from its open side, the sliver round a
  chest. Jail cells and locked barred doors no longer hold one. Solid doors do, and a captive's collar still keeps you from
  coming apart. Rubber-folk are held by cells and locks as before.
- A bridge you leave for another form stays up while someone is still on it.
- Technical: new `FormSwitch`, `NanoForm.PLATFORM`, `PlatformShape`, `LatticeBlock`, `LatticeRideRules`, `LatticeRide` and
  `SlipGaps`, with changes to `NanoServer`, `SlipRules`, `HeldRules`, `NanoInput` and `PowerWheel`. Ported from Nanotech Body
  (MIT). Game tests cover switching, the platform, getting on and off Lattice, and gaps. Not played in a real game: how the
  platform looks and how riding feels.
