# Weapons that go through a guard
- New item tag `jaymospowers:through_guard`: every blow of a weapon in it is a violet (yellow) blow, as though its wielder carried `jaymospowers.unblockable`. It beats down a held guard and lands; a fresh guard still parries it; a late shoulder-turn doesn't stop it. Kingdoms' studded clubs are in it.
  - A raised vanilla shield (one held up without the guard key, as a mob's) is beaten aside by such a weapon: lowered, and for a player out of use for 1.5 s. Other violet blows still meet a vanilla shield as before.
- Smithing anvil: the studded club (`knights_arm/kanabo`, 3 ingots) in iron, gold and steel.
- Fight lengths for the clubs (`weapon_lengths.json`).
- Classes: `fight/Unparryable` (`THROUGH_GUARD`, `violet`), `fight/Guard`, `fight/Evade`, `fight/Coaching`, `tinkering/smithing/HeraldryForging`.
- Tests: `GuardTests.aClubPassesAHeldGuardButNotAParry`, `ShieldTests.aClubBeatsARaisedShieldAside` (in the tests a blaze rod is a club).
- Not tested: not seen in the game.
