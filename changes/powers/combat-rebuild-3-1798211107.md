# combat rebuild, step 3 - guards, blocks, parries and the guard bash
- Andy (2026-12-25, pick h3): "A block happens only if the blade really hits the raised weapon or shield. A blow that comes
  round the guard ... lands. A perfect parry is a clash at the start of your guard", and "our high mid and low guard, and
  hanging and long guards should be adapted too. those are key to our defense and combat identity".
- **Hold right click or F in combat mode** to guard. It comes up on the middle guard; the wheel steps low, middle, high, and
  past them the long and hanging guards (swords, greatswords, daggers and rapiers only, as set on 12-21). Right click still
  talks to folk, opens chests and doors, uses a weapon's own right click, and raises a shield in the off hand; Sneak with it
  leaves all of it to vanilla.
- **Each guard is where the weapon is** (`fight/GuardStance`, `fight/Guard`): the server poses the body and a stroke stops
  only where its edge meets the guarding weapon. Measured over every weapon against every stroke: the middle guard stops
  nearly everything, the high and hanging guards stop chops at the head and let low cuts by, the low guard stops low cuts and
  lets chops by, the long guard stops what comes straight in.
- **Plain mobs** have no drawn blade yet, so their blow comes at their own height: a zombie at the chest, a spider at the
  legs (low guard), a golem at the head (high guard). Arrows are turned only if they'd hit the blade. Nothing is stopped from
  behind.
- **Block**: no damage, you're pushed back by the blow's weight, the weapon wears. The attacker's stroke ends there.
- **Parry**: a blow met in the first 8 ticks of the raise throws the attacker back like a lost clash (a mob reels), and your
  next stroke within 30 ticks hits 30% harder. Letting go and raising again within 12 ticks can't parry.
- **Guard bash** (Cleave's): attack with the guard up shoves what's in front of you, no damage, every 40 ticks. While it's
  spent, attack strikes out of the guard.
- Your own guards are drawn clear of the crosshair in first person (`client/fight/GuardView`).
- A quarterstaff's strokes reach a quarter of a block further.
- Switches in `config/jaymospowers/fight.properties`: `guard`, `parry`, `guard_bash`. Vanilla shields are untouched (step 9).
- Game tests: `fight/GuardTests`, 6 tests.
