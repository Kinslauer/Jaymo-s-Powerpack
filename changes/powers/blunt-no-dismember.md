# Rarer dismemberment; blunt blows cave in armour instead
- **Rarer**: every chance to take a part off is halved again. A blade that overkills a limb now severs at a quarter of
  its old base rate. A blade's killing blow takes the head 25% of the time and a limb 12.5% (daggers 37.5% and 6.25%).
  Halving at the waist is 10% (zombies 25%) and a double-leg cleave 12.5% (zombies 30%). Undead knocked apart, blast
  limbs (at most 25% at a blast's centre, 50% on the downed) and crushing blows' limbs are all half as likely.
- **Blunt blows don't dismember**: a club's, mace's, hammer's or fist's killing blow breaks the limb or caves in the
  skull, and never takes the part off. A knock only takes an undead limb off behind a blade, a power's cut, a crushing
  blow or a blast, or when the knock alone is extreme (power 2 or more). Crushing blows (a slam, a blow of 18 or more,
  or one from something far bigger) still tear parts off, and so do blasts.
- **Armour caves in**: a blunt blow of 8 or more on an armoured part (the helmet over the head, the chestplate over an
  arm, the leggings over a leg) costs that piece 15% of its whole durability, up to 30% for a blow twice as hard, with
  a clang and flakes of metal. It can break. Nothing is drawn dented yet.
- Kept as they were: skeletons' bones still shatter under a blunt blow (they're only bone), animals still eat limbs off
  the downed (`LimbEaters`), and Nadir's grip still tears a body apart.
- Classes: `Dismember` (`RATE`, the lethal, halving, cleave and knock chances, `tears`, `KNOCK_EXTREME_POWER`),
  `BlastGore` (`LIMB_FROM`, `LIMB_MAX`, `CRUSH_SEVER`, `CRUSH_LIMB`), `Fractures#caveIn`.
- Built; not played.
