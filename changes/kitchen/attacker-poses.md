# whoever bashes, pushes or kicks moves as one body
- **Bash and push**: the body now leans into the blow (it leaned away from it), about the hips, over its feet. The step
  forward is drawn as a step: the front foot goes, then the back one. The weapon stays in the fist while a blow connects.
- **Kick**: leans back as the leg comes up, as it was meant to, on a standing leg that stays planted.
- **No jumps**: between a stance, a swing, a parry and a bash, arms and legs go over in a fifth of a second.
- **A bash, push or shove is thrown from the stance** and ends in it. It was taken for a blow of the weapon, whose wind-up it then played for
  three ticks: the arm turned half round in one tick as that ended, and again into the recovery after.
  The swing of the hand that goes with it lasts a tick longer than the strike, more with mining fatigue, and now counts as the strike's to its end.
- **One clip into the next** (a guard raised, a swing, a parry) goes on from the pose the body had, arms and held item alike; it used to start from
  the plain standing body. Going down to sneak, and up again, no longer drops or lifts the body at once.
- **Feet stay put** while a fighter stands: through a sneak, a charge and a changing stance each foot stays where it was put down, on the
  ground with the knee bent for it, and moves only by a step. A step leaves the ground before it goes anywhere. Armour that can't bend at the
  knee keeps its legs straight.
- **Changing stance**: a player's legs stay under the hips while one stance gives way to another, and changing to another weapon's stance takes a
  quarter of a second.
- **Arms stay out of the chest and the head** in any pose laid over the walk, by the least turn that clears them.
- **Illagers** get the same, their crossed arms too; piglins, zombies and skeletons no longer jump when they turn hostile.
- **An illager in armour** whose model lacks one of a body's parts no longer stops the game here; that armour is left as it is.
- **The step of a bash or push** is lower and a little slower: the knees no longer snap up and back within a tick, and the feet are off the ground
  while they move.
- **Stepping in a crouch** no longer pushes the thigh into the trunk: a folded leg folds further, and steps a little slower; only a straight one gives at the hip.
  In leggings that don't fold, the foot is lifted half as high there, so the thigh stays out of the breastplate.
- **Legs stay out of a stair or block** beside the body: a wide stance's foot is drawn in under its hip.
- **A broken posture shows**: reeled back, then down on a knee. Its clip was missing, so the fighter kept the pose before it.
- Left-handers bash and charge with the left. Your own first-person body leans, but takes no drawn step.
- **One-piece armour** (GeckoLib sets) keeps its knees straight, so its boots stay on the ground in a sneak.
- **Setting off and stopping**: a fighter's foot stays on the ground where it stood until the walk swings it on, and comes after the body off the ground.
  A small step of a straight leg lifts the foot high enough to clear the ground. A runner's knees fold and straighten over a few ticks; they snapped straight as it stopped.
- **Two feet that stand in each other** as the body turns: the one further from its place steps out, past the other foot and not through it.
- **Worn models go with the body**: armour that poses itself (Epic Knights) stands, fights, crouches and lies as the body in it does. Its surcoats hang
  over the thighs and are taken along by the leg that comes against them. Fantasy Armor and other GeckoLib armour takes its wearer's pose, its boots go
  along with a bent knee and its cape stays on the chest plate. Immersive Armors' capes hang from the body as it's turned and lowered.
- **What's held or worn on a body** follows it through a run, a roll, a climb, a ledge, a seat and an emote too; it kept to the plain walk.
- **Finishers stand on their feet**: knees bend, shins stay out of the ground, and feet take real steps and keep their place in between. The executioner walks in
  before the first blow and back after the last, and no longer jumps back to where it stood as the move ends. One that's broken off gets up over a third of a second.
  Its knees no longer snap on the way: the second foot sets out before the first is down, the steps are done before the first blow is drawn back, and nobody
  walks back while still crouched. If there's no time left for that it steps back after the move, also if you walk off at once.
- **Stamped Out** walks right up to the head, lifts the knee high and stamps down on top of them, three times. The foot came down beside the other one, on the ground.
- **A knee folded for a step** unfolds from there if the body stops in the middle of it, and a foot that stood apart is lifted to its place as a finisher starts.
- **A finisher in combat mode** isn't overlaid by the weapon's stance or a guard any more.
- **A weapon's stance gives way** to whatever else has the arms (carrying, hanging from a ledge, climbing...): the held item was still turned as the stance has it.
  Sitting down to meditate, shadow arts and emotes are no longer covered by it either.
- **The first step out of a stance** lifts its foot clear of the ground: it was dragged forward 3 to 4 pixels. (`FootHold`)
- **Left-handers** kick with the back leg (it was the one they stand on), and a finisher turns their body the right way round.
- **A sprinter's heel** no longer swings up into the trunk.
- **Cost**: a fighter's pose is worked out on kept memory, and feet and legs beyond 48 blocks are left alone.
- Only with Kitchen's own fighting (without Jaymo's Powers). Only the drawing changed: reach, timing and damage are as before.
- `FinisherPose`, `KneelWalk`, `KneelLegs`, `PoseTakeover`, `BashPose`, `TrunkLean`, `PoseEase`, `ArmClear`, `StepClear`, `StepStance`, `FootHold`, `RunPose`, `WornView`, `HungCoat`, `DrawnPoses`, `ArmedPose`, `DecorationLayerBodyMixin`, `ImmersiveCapeMixin`, `ModelPartViewsMixin`, `GeoArmorPoseMixin`, `FantasyCapeMixin`, `WornFolds`, `KneeBend`, `ModelPartCubesAccessor`, `TurnedBox`, `CombatPoses`, `HitStopClient`, `HitPoseModelFeatureRendererMixin`,
  `PoseLayersLivingEntityRendererMixin`, `WornFoldsHumanoidArmorLayerMixin`, `WornFoldsSubmitNodeCollectionMixin`, `FieryAnimations`,
  `FieryCombatClient`.
- Compiled and checked by numbers on filmed poses; partly filmed in the game, not played by people. The charge and its step
  were replayed outside the game; the worn models were only compiled; mobs were not checked at all, left-handers only by reading and by numbers.
- **Both hands on one hilt, raised over the head in a finisher**: both stay on it, as far apart as the move has them. The head goes back and to the side, the shoulders come
  up and the elbows go out, so the arms and the blade pass the head, which was in them; the blow comes from about as high (up to 1.3 pixels lower) and lands where it did. Each move's way is worked out
  once, beside the game's own work. In chest armour whose arms can't bend, the arms still go round the head and the second hand leaves the hilt for a moment. Checked by numbers outside the game only. (`SharedHilt`, `ArmClear`, `FinisherPose`, `WornFolds`, `WornFoldsHumanoidArmorLayerMixin`)
- **Hanging from a ledge or a bar, running up a wall, climbing onto a mount, or carrying someone**: a weapon lies across the back for as long and comes
  back into the hand after; it stuck through the wall, the ground or the head. It stays the held item all the while. Knives, daggers and other small flat things stay in the hand, turned back along the outside of the forearm. Shields and thick things stay as they are. (`StowedHold`, `StowedItemInHandLayerMixin`)
- **Hanging arms** go up beside the head, not into it. (`LedgePose`)
- **Knees while walking up to a finisher** unfold evenly; a nearly straight leg folded 60 degrees in a frame for a lift of a pixel. (`KneelWalk`)
- **A fall** leaves the feet where it throws them: after getting up they were pulled back to where they stood before. (`StepStance`)
- **Boots and leg armour set a little to the side** fold with the knee. (`KneeBend`)
- These last ones were worked out and checked by numbers outside the game, or by reading; they weren't seen in the game yet.
- **A lunge from a stand, as in a grab**: the foot left behind no longer snaps its shin up and back. Its knee bends only as far as it has to and opens again no faster than a knee can. (`FootHold`)
- **The knees at the start of a finisher out of a fighting stance** fold with the move; they stayed nearly straight for four ticks and then folded 75 degrees at once. (`BashPose`, `FinisherPose`)
- **A finisher broken off**: a foot that was just in the air stays where it was for the first moment; it dropped or jumped by up to 3.5 pixels. A knee that is up already no longer throws its foot higher. (`KneelWalk`, `KneelLegs`, `FinisherPose`)
- **The guard of a greatsword** passes the head too when raised over it in a finisher, and nearly passes a helmet. (`SharedHilt`, `FinisherPose`)
- **Arms and a blade held in both hands in a finisher** keep out of the legs of a body on one knee: the hands go a little aside. They were up to 3 pixels in them for half a second; the moment
  of the blow itself still touches. (`SharedHilt`, `KneelWalk`, `FinisherPose`)
- These four were checked by numbers outside the game, or by reading; they weren't seen in the game yet.
- **A greatsword's guard raised over the head in a finisher** is now measured as wide as it is, so it stays further out of the head and a helmet. Elbows and head also give way more evenly. Worked out on Powers' moves by numbers; here it was only compiled. (`SharedHilt`)
- **Knees** no longer snap as a finishing move ends or is broken off, nor as a dodge, flip or run begins out of the fighting stance.
