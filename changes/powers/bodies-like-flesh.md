# bodies like flesh - a broken posture staggers, a heavy blow floors
- **Broken posture**: wearing down a person-shaped NPC's guard now leaves them reeling on their feet, open to a finisher, where it
  used to lay them flat. A heavy blow still puts them down. Beasts and players are as before.
- **Guard bash**: whoever is bashed is seen to catch their balance. Both need this Kitchen; with an older one they look as before.
- **Ordinary blows**: a swing or a kick that reels someone is now seen to: they rock the way it came, harder for a harder blow,
  from the part it struck. How long it reels them hasn't changed. The flinch no longer doubles it.
- **Hurt legs**: a limping mob no longer tips twice where Kitchen draws the limp.
- `Stagger.hit`, `Stagger.fall`, `Guard.shove`, `KitchenCompat.offBalance`, client `PoseTakeover` (Fresh Animations pauses for it),
  `HitReactionsClient`, `SwingAnim.shieldUp`.
- New game tests, `BalanceTests`: who stays up, 16 seeded shoves, ordinary blows, and the limbs a fight reads (`LimbBoxes`,
  guards, `BodyRig`) the same with balance on and off.
- Not played.
