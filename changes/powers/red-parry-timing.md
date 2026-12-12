# red blows can be parried with tight timing; gunshots go through guards
- **Red blows parry with precise timing**: a red-glint blow is no longer block-only. Raise the weapon guard or shield
  just as it lands (no more than 2 ticks before untrained, up to 4 at Keen Timing 3, no lock-on bonus) and it's a
  perfect parry: ring, sparks, the attacker shoved and stunned, a riposte owed. Raised any earlier it's blocked as
  before. Gun shots, the auto parry and the Kingdoms spark still never parry a red blow (`Guard.RED_PARRY_TICKS`,
  `Guard.timing`).
- **Gunshots are unblockable**: a gun's ball or bullet (and a gunman's hitscan shot) now goes through a raised weapon
  guard or shield whole, on players and mobs, and costs nothing to hold. The guard isn't knocked aside: it stays up for
  the next blow (`Guard.shot(DamageSource)`, `Guard.knockAside`). Power guards are unchanged.
- Built; not played.
