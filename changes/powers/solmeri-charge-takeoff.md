# Solmeri take off with the charge jump
- **Let go in the orange and you fly** (Andy: "It should be attached to their charge meter, and do the launch if they release in the
  orange"): for anyone who flies by Gravitas, a charge jump (stand still, hold Sneak, hold Jump) let go in the orange of the bar is
  Kingdoms' take-off instead of the leap. Anywhere else on the bar it is the charged leap it always was, and so it is in the orange
  when they can't fly just then (the scourge's pulse, say). The launch costs no feathers; the leap costs what it did.
- The orange moves with every charge, or keeps its place with the Charge Jump perk, as for everyone.
- For them the bar comes up even with a bullet jump ready (60 Agility, or an air jump to spend), which used to keep it away. The
  bullet jump is still there on a quick Sneak + Jump, on the move and out of a slide.
- For them, letting go of Sneak and Jump in the same moment still counts.
- Nobody else's charge jump or bullet jump changes. Kitchen's own copy (Vanilla+) isn't touched.
- Code: `RunMovesClient#tickCharge` and `#barUp`, `BulletJumpClient#takes`, `KingdomsCompat#canTakeOff` and `#takeOff`.
- Built by CI; not played.
