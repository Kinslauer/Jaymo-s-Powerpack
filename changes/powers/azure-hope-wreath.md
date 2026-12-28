# Azure Hope, the first of the nine sigil wreaths
- A fallen star can hold a sigil wreath: **Azure Hope**, two waves plaited round a drop (one star in four, while nobody has it). There is
  only ever one in the world. While it's out no star holds another, and if it's destroyed it goes back up to fall again.
- Wear it in the amulet slot and it draws itself in the air over your chest and hangs there, turning. The amulet's eye button hides it.
- **Its suit**: call it from the skill bar and water pours out of the wreath and runs over you until you're in a suit of light, in two and a
  half seconds. Closed, it gives 8 armour and 4 toughness (60% of that beside a power). It drains the wreath, about eight minutes from full, and
  the same skill sends it back. It also goes back when the charge runs out, or you take the wreath off, sleep, go down or die. It covers
  the body and limbs and never the head. It goes on over armour, and shows on your arm in first person.
- All nine suits are drawn and animated, each by its element, though only Azure Hope can be found yet.
- Bond with it by resting. It slowly closes your hurts, and puts four powers on the skill bar whatever is in your hand: **Mend** heals you and
  your side, **Sanctuary** lays a circle that pushes monsters out, **Ward** turns foes' shots back for two seconds, and **Cleanse** puts out
  fire and washes off poison, wither, weakness, slowness and blindness.
- It holds a charge, shown on the wreath and after each power. Sitting, meditating or lying down with the suit away brings it back slowly, a good
  night fills it, and dying costs a quarter of it. A power that would do nothing costs nothing.
- It's strongest for somebody with no power (60% beside one). The Solmeri's blood turns it away.
- Code: `wreaths/SigilWreaths` (the count, charge, wearing, the bar), `wreaths/WreathSuit` and `WreathFx` (the suit), `wreaths/HopeWreath` (the
  powers), `client/wreaths/` (the look); `FallenStarBlock`, `Takedowns`, `Bonds`. Plan: `docs/Farwatch-Wreaths-Plan.md`.
- Cost: on the server, one look at each player a tick, and a sanctuary or ward searches its own few blocks while it's up. On the client, at
  most 240 quads for a wreath and 1,950 for a suit, for its wearer alone, of whom there can only be one per wreath.
- Game tests: `HopeWreathTests`. Not played, and not tried with low-end mode or shaders on.
