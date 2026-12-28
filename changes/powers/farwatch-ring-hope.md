# Azure Hope, the first of the Farwatch's nine rings
- A fallen star can hold a ring: **Azure Hope**, star iron with a drop of water in it (one star in four, while nobody has it). There
  is only ever one in the world. While it's out no star holds another, and if it's destroyed it goes back up to fall again.
- Wear it in a ring slot and bond with it by resting. It slowly closes your hurts, and puts four powers on the skill bar whatever is in
  your hand: **Mend** heals you and your side, **Sanctuary** lays a circle that pushes monsters out, **Ward** turns foes' shots back for
  two seconds, and **Cleanse** puts out fire and washes off poison, wither, weakness, slowness and blindness.
- It holds a charge, shown on the ring and after each power. Sitting, meditating or lying down brings it back slowly, a good night fills it,
  and dying costs a quarter of it. A power that would do nothing costs nothing.
- It's strongest for somebody with no power (60% beside one). The Solmeri's blood turns it away.
- Code: `rings/WatchRings` (the count, charge, wearing), `rings/HopeRing` (the powers), `rings/WatchRing` (the nine), `WatchRingItem`;
  `FallenStarBlock`, `Takedowns`, `Bonds`. Plan: `docs/Farwatch-Rings-Plan.md`, step 1. The icons are stand-ins until the finished art comes.
- Cost: one look at each player's ring slots a second; a sanctuary or ward searches its own few blocks while it's up, and nothing otherwise.
- Game tests: `HopeRingTests`. Not played.
