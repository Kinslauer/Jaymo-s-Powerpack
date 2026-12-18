# creative baubles need no bond, Alt with no direction backdodges
- **Creative**: every bauble, relic and sentient blade works the moment it's on, with no rest to bond it. No bond is written, so back in survival an unbonded thing needs its rest again. A new tooltip line says "Not bonded, but it works for you in creative." (`Bonds.works`, `BondsClient`).
- Unknown baubles show what they do on the tooltip in creative, without becoming known; wearing one in creative never counts toward knowing it (`Bonds.hiddenInTooltip`, `Bonds.viewer`).
- Curses still work in creative and show on the tooltip, but nothing clings: it always comes off, from the bauble screen, the Hands place and the wrists (`Bonds.clinging(player, stack)`).
- **Alt with no movement key** on the ground is the quick dash back, locked on or not; held, it rolls on back the same way, then prone. Landing rolls still go forward, the safety tap and boxing's evades are unchanged, and backdash then Jump still throws the backflip (`DodgeClient.tryDodge`).
- Built; not played.
