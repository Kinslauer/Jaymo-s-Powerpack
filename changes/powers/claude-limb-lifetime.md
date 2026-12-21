# untouched severed parts sink after a minute, armour stands splinter
- **How long a severed part lies** (Andy's pick, "A minute, unless someone has moved it"): a head or limb nobody has
  touched lies a minute (`SeveredPart#UNTOUCHED_LIFETIME`), sinking 0.35 blocks into the ground over its last 2 seconds,
  then it's gone. One that's been picked up or carried (`Carry`), thrown, set down standing, had its spine or a bone
  pulled off, or taken from a corpse into the hand, lasts the 5 minutes it always has (`SeveredPart#LIFETIME`), and stops
  sinking if it had begun. Trophies (a hook's head, a head on a wall) stay for good, and a head an archer nailed up keeps 5
  minutes. Beasts dragging or eating it (`LimbEaters`), a bird's talons and being walked into don't count as handling it,
  so animals still find the ones left lying. The handled mark is saved; parts saved before this count as handled, so
  nothing in an old world goes at once. Cost: one comparison a tick per part (the age its lying next comes to something).
- **Armour stands lose parts as splintering wood** (`core/ArmourStands`, `mixin/ArmorStandSplinterMixin`): the blow that
  would break a stand (the game's second quick hit, or a creative player's) takes off the part it lands on instead, as a
  killing blow does a mob's: a blade at `Dismember#LETHAL_HEAD_CHANCE` / `LETHAL_LIMB_CHANCE` (short blades at theirs), a
  blunt weapon at `BlastGore#CRUSH_SEVER`, less the armour over the part; a fist or a tool breaks it as before. The stump
  is drawn as torn wood (the Kitchen's torn ends; `Dismembered` now reads an armour stand as wood), the part flies off as a
  wooden `SeveredPart` in a shower of oak splinters with a wood crack (`WOOD_BREAK`, `ARMOR_STAND_BREAK`), and nothing
  bleeds. A stand that shows no arms can't lose them. What the part wore or held drops: the helmet with the head, the
  hand's item with the arm, the boots with the first leg, the leggings with the second; the slot of a lost part then
  takes nothing more (`ArmorStand#isDisabled`). Breaking the stand drops what it always has. Lost parts are kept in
  `Dismember#MISSING`, so they last through a reload.
- Not built here (no access to Fabric's server) or played: compile checked by the PR's CI only. Not looked at in game:
  the sink, the wooden stumps and parts on a stand's thin sticks, the splinters and sounds, a small stand.
