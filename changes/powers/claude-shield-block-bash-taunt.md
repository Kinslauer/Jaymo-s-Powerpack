# Block what you hold, click to bash, charge to throw, sparks and parry impact back
- **F raises what's in your hands** in Combo Clash's combat mode too: a shield raises the shield arm, a guarding weapon
  raises that weapon. Combo Clash's own block (and its poses) had F for every weapon since it became standard, going round
  our guard, so weapon blocks had no sparks and no parry. It is left only to hands with nothing that blocks
  (`GuardKey.guards`, `GuardKeyClient`, `ComboClashClient`).
- **Shield bash is one click** with the shield up, bare-handed or armed, when someone is in reach. **Shield throw is the
  hold**: a bar charges, let go to throw; damage (3.5 to 7), range and hops (1 to 3) grow with it. It still needs the Shield
  Throw perk. The **taunt** is the same click with nobody in reach and a weapon in hand (`ShieldBang`, `ShieldMoves.hurl`).
- **The taunt throws sparks and splinters** by what the shield and the weapon are made of, and so do the bash and a thrown
  shield landing (`ClashFx.clang`).
- **Every weapon's block sparks or splinters by its material**: wooden weapons (Tool Station ones by their head) splinter, a
  club on steel chips, Darktide's weapon guard and a braced shield's turned shot join in, and a weapon still on Combo Clash's
  block (a trident, a spear) does too (`ClashFx.met`, `ComboClashCompat.feel`).
- **Parries hit harder, by material** (`ParryImpact`): shove, lift, stun, both screens' shake, a moment's hold, the
  attacker's chest snapping back and a ring, crack or thud. Metal most, then wood, then bare hands.
- Built; not played.
