# armour stands splinter in Vanilla+, a handled severed part lasts longer
- **Armour stands lose parts as splintering wood** (Vanilla+; `pw/core/ArmourStands`, `pw/mixin/ArmorStandSplinterMixin`,
  one of the combat mixins, so off with Jaymo's Powers, which does its own): the blow that would break a stand (the game's
  second quick hit, or a creative player's), struck with a blade, takes off the part it lands on at
  `Severing#KILL_CHANCE`, less the armour over it, instead of breaking the stand. The stump is drawn as torn wood
  (`TornKind#of` reads an armour stand as wood) and the part flies off as the stand's own wooden part (`Gibs#severed`, a
  small stand's too), in oak splinters with a wood crack; nothing bleeds (`KitchenBlood` gives armour stands none). A stand
  that shows no arms can't lose them. What the part wore or held drops (helmet, the hand's item, boots with the first
  leg, leggings with the second), and a lost part's slot takes nothing more. Breaking the stand drops what it always has.
- **Severed parts with no blood** (a skeleton's bone, an armour stand's wood) no longer drip red as they fly: they're hard
  pieces now (`Gib#hard`), bouncing and clacking down.
- **A handled severed part lasts longer** (Andy's pick, "A minute, unless someone has moved it"): a severed part lies a
  minute and sinks away as before, but one whose spine a player pulled off lasts 5 minutes (`Gibs#HANDLED_LIMB_LIFE`),
  as Jaymo's Powers' handled parts do. Pulling the spine is the only way Vanilla+ lets a player handle one.
- Licence: `LICENSE_limb_by_limb` notes that these are our own code, written to do what Limb by Limb does.
- Not built here (no access to Fabric's server) or played: compile checked by the PR's CI only.
