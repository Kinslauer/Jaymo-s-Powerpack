# Deepwoken combat: vent, auto-parry, grips, shaky block, hyper armour, spit, wall bangs, string picks
- **Vent** (the evasive, as Deepwoken's): with a full Combo Clash evasive meter, dodging while stunned or knocked down
  bursts everyone within 4 blocks away (a little damage, a shove), clears the knockdown and frees you. It can be guarded,
  parried or rolled; a vent that meets no one, or is parried, leaves you stuck in place. Time Flow's escape vents too.
- **Auto-parry**: for 6 ticks after a parry, the next melee blow or arrow is parried from any side (not red blows, gun
  shots or blasts).
- **Guard cost by weapon weight**: a blow costs a guard its damage times the attacker's weapon weight (fists light, great
  weapons heavy), 10% more in two hands.
- **Shaky block**: raising the guard right after being hit (8 ticks) is a shaky block: arms up over the head, trembling,
  no block, for 14 ticks (less for fast weapons). The stamina bar trembles with a red edge meanwhile.
- **Grip** (] wheel, Grip slot): two hands on a one-handed weapon (not daggers, claws or fists; off hand empty) swings
  25% slower and hits 25% harder and weighs on guards as a two-hander; at 50 Might, one hand on a great weapon or
  polearm swings 15% quicker and hits 15% lighter. Combo Clash's wind-ups follow the grip.
- **Hyper armour from armour**: armour 12+ shrugs off the stun of one hit while winding up a blow, 18+ two, 20 with 10
  toughness three.
- **Spit taunt**: the taunt up close (2.5 blocks, in front, in sight) is a spit: blurs a player's screen or stuns a mob
  for 2 s, heals you 2%, refunds some stamina and gives a passive block back.
- **Wall bang**: anything knocked hard into a wall (any knockback: vents, parry shoves, bashes, shoves, shield bangs,
  shoulder dashes, throws) takes 2-8 damage by speed and is dazed.
- **Stealth kill / takedown prompt**: standing behind someone who hasn't seen you, the option box now says
  "Shift + hold Left Button" before you sneak: a stealth kill in red (a weapon, or Silent Snap), Quiet Word's choke
  hold, a takedown, in blue.
- **String picks** (] wheel, String slot): with Weapon Forms learnt, pick which of the weapon's own attacks each blow
  of Combo Clash's 4-hit string throws (the fourth is the finisher). Kept per kind of weapon. Without Weapon Forms, the
  default string.
- **No bars on grabs and shield or bash charges**; the lock-on bracket stays faint (30%) instead of fading out; animals
  in reach are lifted at once, no wind-up.
- Classes: combat/Vent, Grip, HyperArmor, WallBang, StringPicks, Tempo (shaky), Guard (auto-parry, weight), Taunt
  (spit), client/combat/ShakyPose, StringPickScreen, hud/ContextHints, compat/ComboClashCompat, BetterCombatClash.
- Built; not played. Not checked in game: the vent against Combo Clash's own evasive push (may double up), wall bangs on
  Kitchen ragdolls (not detected), and why the stealth kill's hold failed for Andy (no code fault found in the hold).
