# bodies like flesh - a shoved person catches their balance
- **Staggers**: someone shoved, bashed or kicked leans, steps to catch themselves, throws free arms out and stands again, each
  time a little differently. Weapons, shields, packs and clothes lean with them. A raised guard or a swing keeps the arms.
  Scenes, climbing, lying, riding and swimming have the body to themselves.
- **Vanilla+**: the damage of a shove, a bash or a kick, or of hitting a wall after one, no longer lays a body flat on its
  own. What is meant to floor (a charged bash that catches a wind-up, a kick at someone already down) still does.
- **Fixed**: a player knocked down by Vanilla+ combat was told they hadn't been, and could be staggered on top of it.
- **Shoved off a height**: a mob shoved, bashed or kicked off a drop of three blocks or more goes limp and tumbles down it, and is
  hurt by the landing as before. It used to fall standing up. Players keep their own chance of being floored. (`ShovedOff`)
- **Falling**: someone who goes limp while catching themselves falls out of the pose they were in, without a jump.
- **Folded arms**: an illager that loses its balance takes its arms off its chest, throws them out and folds them again once it stands.
  One that is fighting does too: only a swing, a guard, an aim or a spell holds an arm. Villagers' folded pair lifts and tips.
- **Animals** that go limp while catching themselves do the same, and nobody hops up by a foot's thickness as they go limp.
- **Getting up** starts from the way the body lies, with the feet planted once they're under it; arms and noses stay out of the ground.
- **Animals getting up** start from the way they lie, fold their legs under and heave up one end at a time, cattle and sheep the hind end first.
- **Lying down**, limp, dead or getting up, arms and legs keep out of the trunk, the head and each other, and elbows and knees fold without one half going into the other.
- **The Plague Bearer and players born illagers** have their arms out while limp or getting up; an angry Plague Bearer was drawn with four arms. Armour's sleeves come out of the fold with the arms in them.
- **Cheaper to draw**: a body catching its balance asks for no new memory, a limp or rising one for about half or less.
- **Limp bodies and corpses no longer turn round on the spot**: two parts of one body lying in each other pushed each other at two places, which turned the whole body from nothing. Every limp body may come to lie a little differently.
- **A limp body strapped down or lying still** comes to rest: the small speeds the game drops each tick were taken for shoves, and it crept along the floor. (`MobRagdolls`)
- **Two limp bodies** falling together no longer sink arms and trunks into each other so often or so deep, and far fewer bodies of any kind stay restless where they lie.
- **How long a mob lies** before it gets up is as it was, though bodies come to rest sooner: it goes by its kind and by chance. (`LyingTime`)
- **Lying limp and getting up**, arms, heads and upper legs stay out of the ground and the trunk far more.
- **A shoved horse** keeps its feet down and catches itself instead of rearing. Animals' knees bend evenly as they step, where they used to snap.
- **An animal that's caught its balance** goes over to its walk one leg at a time, each on a step, instead of gliding.
- **Animals running**: a front leg and the hind one behind it no longer swing through each other, in wool, saddle and armour too; they swing
  a little less far towards each other. One that's knocked along faster than it can step runs at once, where its legs whipped from step to step.
- **Animals walk and run without sliding**: a foot that's down goes back just as fast as the animal goes forward, then lifts and comes round
  again. Short legs take quicker, shorter steps. (`BeastGait`)
- **Animals' legs** stay in their hips and shoulders as they catch themselves, where they slid up into the body.
- **Illagers lying limp or getting up** keep their arms out of their coat, and the coat out of the floor.
- **Cheaper to work out**: muscles and footholds ask for fewer sums a tick, with the same motion.
- **A limp body in a web** comes to rest. The web holding it was taken for a shove, and it crept down stairs.
- **Limp horses**, donkeys and mules that come down on their rump tip over to the side instead of sitting there upright.
- **Animals lying limp** keep their legs, heads, tails and manes out of their trunks, each other and the ground.
- **Broken posture**: one who reels from a blow is seen to step after it, and no longer slides with still feet.
- **Held things**: an elbow bends with a weapon or a shield in the hand, and it stays in the fist, limp or getting up too.
- **Hurt legs and shields**: with Jaymo's Powers, a mob with a badly hurt leg limps on planted feet. Anyone standing behind a
  raised shield sets their legs. With Entity Model Features installed, the game's own mobs are left as they were.
- **Fixed**: illagers and villagers catching their balance were posed as if 7% bigger than they are drawn.
- Game rule `jaymoskitchen:balance` (on) turns the look off. Reduced motion halves it. At most 12 bodies at once, 4 on a
  low-end setting.
- `BalanceShoves`, `RagdollNet.Shoved`, `BalanceClient`, `BalanceDraw`, `BodySigns`, `GeoBalance`, `ClientRagdolls`, `LimbFolds`,
  `BalanceLayersMixin`, `BalanceFoldsMixin`, `BalanceHandMixin`, tag `jaymoskitchen:filmed`;
  `Bash`, `Shove`, `WallBang`, `Tripped`, `StaggerPose`, `PoseTakeover`. Plan: `docs/Flesh-Bodies-Plan.md`.
- Filmed in the game and checked by numbers. Of GeckoLib people only film actors, when a film asks, and the tormented villager have it.
