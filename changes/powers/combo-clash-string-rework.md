# Combo Clash: a softer finisher, dashes that cancel, and a Z Fighter's moves in the 4-hit string
- **Finisher knockback**: the 4th hit of Combo Clash's string (and the jump uppercut and air downslam, which land as
  it) throws the foe about 2 blocks instead of a long flight: 0.5 along and 0.2 up a tick (its own 1.45 and 0.42),
  and the Knockback enchantment adds 0.15 a level along (was 0.45). The uppercut still launches into our air combo.
- **Dash cancels**: a dash in the middle of a swing ends the swing and goes at once; the string keeps its place, so
  the next click throws the next hit. A dash also clears the wait before the next hit, the 26-tick wait after a 4th
  hit too, so dash, hits, dash, hits chain. A press while the dash is still cooling down leaves the swing alone, and
  a stunned dash is still the evasive, as before.
- **Dash cooldown**: 30 ticks every way (forward and back were 50), 12 inside a string (a hit thrown in the last 26
  ticks). Holding Left Alt still carries the dash into the long roll, and lying prone still blocks it.
- **Z Fighter moves in the string**: bare-handed, a Z Fighter's Combo Clash hits are his own martial-arts moves,
  drawn on everyone's screen, in place of its punch motions. Hits 1 to 3 step through the light moves he has unlocked
  and hit 4 through his finishers (chi palm, double palm, spinning back kick, spinning hook kick, rising dragon fist),
  each picking up where the last string left off: 4 moves at the start, about 15 at the top; kicks only with both arms
  broken or full. The moves keep what they do on a hit: the leg sweep trips and slows, knees pop the foe up, the
  double palm shoves, the hooking kicks drag it in, the tornado kick catches everyone round him, the chi palm puffs
  light, the dragon fist lifts the foe, and a finisher that throws a foe into a wall or the ground slams it. Combo
  Clash decides the timing, reach and damage (its damage reads the attack damage, so a Z Fighter's fists count).
- **Held hits (red)**: holding the attack key 3 ticks into a hit of one of our move sets makes it a held hit: its
  wind-up is 6 ticks longer, a red star and the heavy bell warn of it, and it gets through every guard, Combo Clash
  block and parry (only a dodge stops it). Tap and hold can be mixed hit by hit; holding the key down throws held hits
  one after another.
- **Lunges (yellow)**: a hit thrown straight out of a forward dash shows a yellow star and goes through a plain block,
  though a parry in its window still meets it.
- **Z Fighter held hits**: a Verdant's held hit shoots that hit's arm or leg (both arms for the double palm and the
  finishers) out to the foe, up to 7 blocks, with the old hold combo's stretch, snap and slime splat, and lands there
  at the stretched blow's damage; a tap stays a plain hit in reach. Anyone else's held hit is ki-charged: 4 ki for 30%
  more, with a flash of his aura. A Verdant's dash attack is the jump kick with the leg stretched out to the foe.
- **Jump kick as a dash extender**: a Z Fighter (abilities unlocked) who attacks right out of a forward dash throws
  the running two-footed jump kick, carried on toward the foe (no further than it, never over a ledge) with a low
  hop, so he's down for the next hit.
- **The old hold combo** stands aside while Combo Clash's combat mode is on (it still runs with combat mode off).
  Left out in combat mode: its own timing and tier speeds, its step-in and lunge (Combo Clash steps you in itself),
  the rush after a foe sent flying, the sprint opener (now the dash's jump kick), the hops into the flying moves, the
  finisher's clash of blows, and the Verdant's random show-off stretches (his stretches now come from holding).
- `ComboClashCompat.Held` (client to server: the attack key down in combat mode), `heldTick`, `beforeHit`/`afterHit`
  (around Combo Clash's `m1Hit`), `ZFighterCombo.clashHeld`/`clashReach`/`clashDamage`, `ComboClashClient`.
- `ComboClashCompat` (`FINISHER_ALONG`, `DASH_COOLDOWN`, `STRING_DASH_COOLDOWN`, `beforeDash`, `afterDash`, `knock`,
  `ownSwing`), `CombatManagerMixin` (m1Hit's throw, dash's start, cooldown and end, startM1's motion),
  `ZFighterCombo` (`clashSwing`, `clashLanded`, `clashMoves`), `ZFighterPowerClient`.
- Built in CI; not played.
