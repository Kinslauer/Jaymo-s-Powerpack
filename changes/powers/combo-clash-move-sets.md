# Combo Clash: the other move sets in the 4-hit string
Part 2 of the string rework (part 1: `combo-clash-string-rework.md`). Andy (2026-11-29): Webbed Fists, Boxing's three
styles, the katana forms, Chrono's overclocked flurry, Sword Technique, the Great Ape's swipes and Better Combat's weapon
swings go into the 4-hit string too. Combo Clash still decides each blow's timing, reach and damage; the set picks the
move, draws it, and adds what that move does as it lands. Every set gets part 1's held blows (red, through guards) and
lunges (yellow, out of a forward dash).
- **Who throws which blow**: the sets are asked in this order and the first that fits throws it: the Great Ape,
  overclocked Chrono (fists), Webbed Fists, Boxing (fist gear and a style), the Z Fighter's martial arts (bare hand),
  the katana forms (katana, forms known), Sword Technique (Z Fighter who has learned it, sword or spear), then Better
  Combat (any other weapon it knows; a work tool only while locked on).
- **Webbed Fists**: hits 1 to 3 step through the jab, kick, uppercut and twist (each string picks up where the last left
  off), hit 4 is the crush, each posed as it starts. They land as the fists' blows do: the stick and slowing, the third
  blow's cocoon, the extra damage and shove, a webbed foe staggered. The crush keeps Combo Clash's soft throw (a webbed
  foe goes 15% further) instead of its own long one.
- **Boxing**: hits 1 to 3 are the style's own string (Arrow Slit jab, lead hook, cross; Long Guard jab, jab, cross;
  Bastion right jab), hit 4 the style's finisher (Arrow Slit uppercut, Long Guard straight, Bastion cross). A strong
  attack an evade earned still comes first. Stamina, gassed, Boxing's own damage (levels add none; the 4th is 1.5 times
  a punch), the evades, training, pressure points and gear wear all follow the punch. In combat mode Boxing's own
  click-a-punch and the string's hand-off to it stand aside.
- **Katana forms**: hits 1 to 3 are the first two ground cuts in turn, hit 4 the finisher cut, or the launcher with
  jump held (Combo Clash's uppercut, already our launcher). A blow out of a forward dash is the dash slash. A charged
  draw, or a held blow, makes it the draw slash (75% more damage).
- **Chrono's overclocked flurry**: hits 1 to 3 are quick jabs from alternating fists that pin the foe, hit 4 the
  uppercut that throws it limp; while time is slowed the blows pose and disarm (ChronoBlitz). A held blow lets the
  flurry loose: jabs every 2 ticks through its longer wind-up, then the blow. The held flurry of its own (fists or
  weapon) stands aside in combat mode.
- **Sword Technique**: each blow is a ki-lit cut and a thrust of the blade arm; hit 4 ends in the technique's ki burst
  round the foe (6 ki, half the full burst's damage, 2.5 blocks), a plain cut with too little ki. A held blow puts 4 ki
  behind it for 30% more, as the fists' do.
- **Great Ape**: hits 1 to 3 are wide swipes, left and right in turn, hit 4 the two-handed overhead slam. Combo Clash's
  blow strikes the foe in its reach; the swipe's sweep catches everyone else across his front out to the swipe's reach.
- **Better Combat**: hits 1 to 3 step through the weapon's own Better Combat attacks (all but its last), hit 4 is its
  last. Each swing peaks as the blow lands, scales Combo Clash's damage by that attack's damage share, and warns the one
  it's aimed at.
- `ClashMoveSet` (new: a set's swing, held, reach, damage, landed), `ComboClashCompat` (`addSets`, `OWNERS`, `ownedBy`,
  hooks routed to the set that threw the blow), `BetterCombatClash` + `client.compat.BetterCombatClashClient` (new; the
  swinger is sent the swing, since Better Combat's own packet skips them), `WebClash`, `BoxingClash`, `ChronoClash`,
  `ApeClash` (new), `ZFighterCombo.CLASH_SET`, `KatanaForms.CLASH_SET`, `ZFighterSwordTechnique.CLASH_SET`;
  `Boxing.clashThrow`/`clashDamage`/`clashLanded`, `WebFistCombo.pose` and its `inString` blow, `ApeMoves.swipeArc` and
  `nextLeft`, `ChronoFlurry.jab` opened to its package; `ComboClashClient`, `BoxingClient`, `ChronoFlurryClient`.
- Built locally; not played.
- **Longer strings in a mode**: Andy (2026-11-29): "When z fighters enter a mode they get an extra attack per string.
  So super 1 is 5 hits then finisher, super 2 is 6 etc". A Z Fighter in a form throws one more light blow before the
  finisher per tier of the form (Super 1: 4 light blows then the finisher, 5 in all; Super 2: 6 in all; the newer forms
  by their set tier, `ZFighterForms.tier`), whatever he holds. Combo Clash's fourth blow is held back as a light one
  until the string is long enough (`ComboClashCompat.comboIndex`, `CombatManagerMixin`'s `startM1` local 6,
  `ZFighterCombo.clashExtraBlows`).
