# fighters change pose without a jump, and keep their arms out of their chests
- **Raising and lowering a shield**, or changing stance: the arm and the shield turn over in a fifth of a second. They
  changed from one frame to the next. What the shield stops still starts when it did.
- **The weapon behind a shield** no longer goes through it: it's turned in the fist, the shortest way past the shield, the head
  and the chest, and stays on the hand's side of the shield through a bash.
- **A lowered shield's handle** no longer sticks in the chest: the shield is carried a little further out.
- **Every change of pose** of a player or an armed mob (walk to stance, guard to blow, blow to walk, a pillager's crossed arms coming
  undone) is eased over a fifth of a second, the weapon staying in the fists. Poses with a hand at one spot (grabs, finishers, ledges,
  webs, carrying) keep it there from the first frame; only a head that nobody holds is eased. Pressing Sneak no longer straightens a
  fighter's back in one frame.
- **Arms stay out of the chest and the head** in most fighting poses, and go in less deep in the rest (long weapons above all), while sneaking too. With a weapon, the arms and the weapon are drawn a little further
  ahead of the chest (at most 0.18 blocks, the blade still pointing the same way); what it hits is still the server's own sum.
- **Long weapons** (greatsword, hammer, staff, spear, polearm) are held with bent elbows: both hands stay on the shaft, the rear
  one slides along it out of the belly. Illagers and wearers of nanites or of armour that doesn't fold keep straight arms: theirs
  now reach the shaft too, the shoulders giving way, and stiff shoulder guards are held a little further from the helmet.
- **Landing a plunge, and every other change of pose with a long weapon**: both hands stay on the shaft. They came up to 11 pixels off it for a
  quarter of a second, and the shaft turned with the wrist. The weapon itself now goes over from one pose to the next, in any hand, and the arms follow it.
- **Staffs, spears and polearms** went through the trunk, the head or a leg nearly all the time, resting too. They're now turned and moved a little
  out of them, and their ends and a greatsword's tip stay out of a flat floor as a plunge lands. A strike is turned less, to keep pointing where it goes,
  but a spear, a staff or a polearm is moved up to 6 pixels to the side for it, past the hip: a thrust went right through the belly.
  For a frame or two in a fast sweep it still goes in. One-handed weapons are turned in the fist the same way.
- **A flinch** no longer pushes an arm into the chest, and what's held or worn flinches along.
- **Fantasy Armor** takes its wearer's pose (fighting, crawling, downed); it walked on inside it. Nanite suits keep to the corrected arms too.
- **Going down to crawl or swim**: the arms no longer swing half round through the ground. The game's own swimming stroke turned them over under the pose.
- **Crawling with something in hand, or in stiff armour**: the straight arms go out to the side, clear of the head, and stay up off a flat floor. A
  weapon points on along the body and lies on its flat, in the fist; it stood in the ground, and a spear's shaft went through the trunk.
  The head is held a little up off the back, and getting up in the middle of a stroke goes on with it: a forearm turned 50 degrees in a frame.
  No weapon is raised into a stance while the arms are still on the ground, unless it strikes or guards.
- **Going down to crawl and getting up**: arms, chest, head and weapon go over to the lying pose on the way, not when it's over; the arms and the
  blade went through the ground first. The knees give as the body sinks, a little at first. At rest the forearms
  lie beside the face, not in it. A second hand lets go of a long weapon plainly and lies flat. Each foot goes out behind, or comes back under the
  hips, in one step; they slid along the ground, and a shin whipped round as the body stood. Stiff leggings keep the old way.
- **Feet stay put**: a player or armed mob that stands keeps each foot where it is on the ground and takes a short step when its pose wants it
  elsewhere. Sneaking no longer pushes the feet along or into the ground: the knees bend for it. Where the body is, and what can hit it, is unchanged.
  Setting off lets a foot go into the walk without a jump, and a body that turns on the spot steps before its feet cross, without the old turning step on top of that.
- **Sneaking in leggings or boots that don't fold**: the body is drawn bent but no lower; the boots were 2 pixels in the ground and slid.
- **Armour that doesn't fold at the elbow or knee** is now told by how it's drawn, whichever mod it's from, not by three names: Epic Knights,
  Tinkering plate, Alex's Caves, Alex's Mobs, Chameleon, the hoglin and goat fur and the storm robes' leggings too. The limbs in it stay straight with it.
- **An illager in armour** whose model lacks one of a body's parts no longer stops the game here; that armour is left as it is.
- **Blows** start and stop over a moment, not in one frame. They land at the same tick as before.
- **A blade that meets something** stands still for three quarters of a tick and catches up over the next three. It stood for one and made up for it in
  one more, which threw a fast blow 60 degrees and more on in a frame.
- **A swung blade's trail** stays with the blade while that stands still.
- **Setting off and stopping**: a foot stays on the ground where it stood until the walk swings it on, and comes after the body off the ground; both feet were dragged along.
  A small step of a straight leg lifts the foot high enough to clear the ground. A runner's knees fold and straighten over a few ticks; they snapped straight as it stopped.
- **A long weapon's way out of the body** is looked for where the weapon will be in a tick, so a fast sweep goes through the body for fewer frames.
- **Elbows** stay on their side when an arm comes past where they point: looking down with a long weapon, an arm turned 100 degrees round within a tick.
- **A plunge** comes down over a slightly longer moment. When it lands is unchanged.
- **Turning on the spot**: the legs turn about the middle of the hips, not each about its own, and a foot that stands in the other steps out past it.
- **Two-handed blows**: the forearms go less deep into each other, elbows bend no faster than an arm does, and a wide guard stays out of the head.
- **Fantasy Armor sneaks with its boots on the ground**: the knees stay straight under its one-piece legs, which only shuffle in a step there: lifted, they went into the chest plate.
- **Fantasy Armor**: its boots go along with a bent knee, and its cape stays on the chest plate in any pose.
- **Cost**: a long weapon's way out of the body is looked for about once a tick near where it was, all round only now and then, and not at all more than 48 blocks away.
  Nobody's arms, feet or legs are looked after beyond that. What a fighter's pose is worked out with is kept and used again each frame,
  and what kind of weapon or shield is in a hand is asked once a tick.
- **Cheaper pictures**: a pose or look that isn't on a body is no longer written down for it in every picture (there are hundreds), which every
  question about its pose had to search through. Whether another pose has a mob is worked out again only when something on it changed, bent
  limbs are kept on the model part itself, the blocks beside a moving body are looked up once a tick, and armour takes the turns worked out for the body.
- **Gauntlets, web shooters, the web shield and the xenoform band** go along with a bent elbow.
- **Mobs with a shield** now hold it up in their guard, in the same stance as a player.
- **Small steps** of a standing fighter no longer snap the knee: the hip gives a little as the foot lifts.
  Only on a straight leg: in a crouch it pushed the thigh into the trunk, so a folded leg folds further instead, and steps a little slower. A step no longer
  folds and unfolds the knee as fast as it can go.
- **Two hands on a long weapon** are further apart and may hold it a little to the side, so the forearms cross less. The weapon is out of the body sooner,
  and a landed plunge, like any change of pose, goes on with the turn it was in and slows down, where it stopped and set off again.
  A hand slides along the shaft at half the pace, and elbows bend a little slower: a spear's thrust had an arm jump 45 degrees.
- **Looking down over folded arms**: the head is raised on its neck until the chin lies on the arm (2.6 pixels at most, and no further than it's tipped). It went into the arm.
- **Epic Knights' surcoats** hang over the thighs: below the belt each half, in front and behind, is taken along by the leg that comes against it. Over legs set
  apart it's wider towards the hem, so a knee no longer stands out through its side. The coat was
  one stiff board that every step and crouch went through. Its underside, which has no picture, is left out. The model itself isn't changed.
- **Legs stay out of a stair or block** beside the body: a wide stance's foot is drawn in under its hip.
- **Armour that poses itself** (Epic Knights, Knight Armor Weapons) now stands, fights, crouches and lies as the body in it does, and bends at the elbow and the knee
  where its plates allow. Surcoats and plumes stay on their own wearer.
- **Immersive Armors' capes** hang from the body as it's turned and lowered. They kept the game's own place for a standing or a crouching one, and the
  armour went through them.
- **Fantasy Armor and other GeckoLib armour** steps with the leg in it, and eases and turns with the body everywhere else: a bare leg came out of its leggings in a crouch.
- Only the drawing changed: `Shields`, `Guard` and `BodyRig` are as they were.
- `PoseGuard`, `PoseEase`, `ArmClear`, `HeldArms`, `TwoHands`, `ShaftClear`, `StepClear`, `FootHold`, `WornFolds`, `WornFoldsHumanoidArmorLayerMixin`, `WornFoldsSubmitNodeCollectionMixin`, `Extent`, `HeldKinds`, `HeldLine`, `KneeBend`, `TurnedBox`, `SwingAnim`, `MobSwingPose`, `ShieldDraw`, `SwingPose`, `SwingItemInHandLayerMixin`, `ItemLayerAccessor`,
  `HitReactionsClient`, `HitPoseModelFeatureRendererMixin`, `PoseLayersLivingEntityRendererMixin`, `ModelPoses`, `BodyAnim`, `NpcHolsterClient`, `ModelPartCubesAccessor`, `GeoArmorPoseMixin`, `NanoLook`, `LimbBends`, `CrawlPose`, `ProneTransition`,
  `PoseBlend`, `PoseTakeover`, `CrouchPose`, `FantasyCapeMixin`, `ItemStateLayersAccessor`,
  `StateDataMixin`, `StateChanges`, `ModelPartFoldedMixin`, `ComponentPatchAccessor`, `WornView`, `DecorationLayerBodyMixin`, `ImmersiveCapeMixin`,
  `SwingTrails`, `RunPose`, `HeadClear`, `HungCoat`, `LongGunItemInHandLayerMixin`, `DownedPose`.
- The blade and the handle are measured against the game's own shield shape only; other shields just get the smooth turn.
- Compiled and checked by numbers on the clips and filmed poses; partly filmed in the game, not played by people. Worn models (Fantasy Armor, nanites,
  wrist gear) were only read and compiled. Elytra still hang straight behind a turned body.
- **A long weapon's tip stays out of the ground** when you strike or plunge looking down, however fast it comes: the last bit is tipped up, and a
  weapon that stands nearly upright keeps to the side it leant to. Where and when the blow lands is as it was. (`ShaftClear`)
- **Finishers stand on their feet**: the shins no longer sink into the ground, the feet stay where they are while the body bends and turns over
  them, and a foot that goes somewhere else is lifted there, one after the other where there's time. A lunge lower than straight legs reach
  bends its knees. Arms raised past the head go round it. (`FinisherPose`, `KneelLegs`, `HeldArms`, `PoseGuard`)
- **Steps in a finisher take their time**: a foot sets out before the blow it belongs to, about a third of a second for a step, and the knees no longer
  snap as the move starts or ends. (`KneelWalk`, `FinisherPose`, `PoseGuard`)
- **The symbiote's executions** (the thin suit) stand on their feet the same way: no shins in the ground and no sliding, and a leap leaves the ground
  with both feet. The big body keeps its old legs, but one that grows big during the move
  keeps its feet where they stand. In the suit the arms of a guard or a blow keep clear of body and weapon as without it. Neither was seen in the game yet. (`PoseGuard`, `WebExecutionPose`, `WebSuitGrowth`, `KneelWalk`)
- **A stamp goes up and down on a nearly straight leg**, without the knee folding and opening again on the way, and a body a hair lower than standing keeps its
  knees straight; they popped as it stood up. (`KneelWalk`, `KneelLegs`)
- **A finisher on someone a little too far off** is walked up to in two or three steps before the first blow, and stepped back from as it ends; the body glided
  there on both feet and jumped back in one frame. That holds if they're gone by then, too. One that's broken off is stood up from. (`FinisherPose`, `KneelWalk`)
- **Arms go over from a two-handed stance into a finisher** and back in a fifth of a second; they snapped. A foot that stood apart is lifted to its
  place as the move starts. (`PoseEase`, `PoseGuard`, `FootHold`)
- **An armed finisher's own strokes are seen again**: in combat mode, and always with a greatsword or hammer, the weapon's stance was laid over the move, so arms
  and weapon stood still while only the legs and the trunk went through it. With that the arms no longer snap at its start either. In first person nothing changes.
  (`SwingPose`, `PoseGuard`, `HeldArms`)
- **Walking up to a finisher** no longer snaps the knees: the second foot sets out before the first is down, the steps are done before the first blow is drawn
  back, and nobody walks back while still crouched. If there's no time left for that it steps back after the move, also if you walk off at once. One that's
  broken off in the middle of a step goes on from where its feet are. (`KneelWalk`, `FinisherPose`)
- **A drop attack** lands on its knees without one more lift of the feet. (`PoseGuard`, `FinisherPose`)
- **In stiff plate, or a coat of arms over it**, the sleeves stop at the plate and not at the shirt under it. (`PoseGuard`)
- **A knee folded for a step** unfolds from there if the body stops in the middle of it; it snapped straight. (`FootHold`)
- **A sprinter's heel** no longer swings up into the trunk: the knee folds to about 105 degrees at the most, not 140. (`RunPose`)
- **A plunge cut short by the ground** goes on into the landing at the speed the weapon had; it stopped dead and then caught up in one frame. (`SwingAnim`)
- **Stepping in a crouch in leggings that don't fold** lifts the foot half as high, so the thigh stays out of the breastplate. (`FootHold`)
- **Everyone kneels on a shin that lies on the ground, not in it**: tending, washing, drinking and being pressed down by Gravity too; the hips are
  a little higher for it, and come down no further than the legs under them. (`TendPose`, `WashPose`, `GravityKneelPose`, `GravityGraspPose`)
- **Drawing back for a grab** no longer snaps the arms out of the guard in one frame. (`GrapplePose`)
- **With the Dark Scythe in hand or its suit on**, legs no longer vanish as you walk, run, crouch, climb or strike: both mods bent the same knee,
  and then neither drew it. (`ScytheBend`, `KneeBend`)
- **Someone being finished on their feet** rocks on the edge of their feet instead of through the ground, their legs no longer swing as if they ran,
  and each blow comes on over two ticks, not in one frame. (`VictimPose`)
- **A stance at rest gives way to whatever else the body is doing**: with a greatsword always, and in combat mode with anything, it was laid over tending,
  washing, carrying, throwing a rock, hanging from a ledge or a bar, balancing, swimming, sitting, emotes, flying and most powers, so the arms stood in the stance while the body did the rest. A blow or
  a raised guard still shows over those, but not over a body that is carried, held, downed or falling limp, or whose hands are full. Armed mobs the same.
  The arms ease out of the stance. (`PoseTakeover`, `SwingPose`, `MobSwingPose`, `PoseGuard`, `GravityArmPose`, `MaskPose`)
- **The first step out of a stance** lifts its foot clear of the ground: it was dragged forward 3 to 4 pixels. (`FootHold`)
- **Left-handers**: long weapons find the same way out of the body as a right-hander's, in a mirror (elbows were up to 67 degrees off), a finisher turns the body the right
  way round (the fists were up to 19 pixels from where the move has them), and an axe or a blade leads with its edge, not its back.
  Left-handed mobs too. (`ShaftClear`, `TwoHands`, `HeldArms`, `FinisherPose`, `HeldLine`, `SwingPose`)
- **In GeckoLib boots** the elbows ease as well when a guard goes up or down; they snapped up to 110 degrees in one frame, as the boots, which have no arms, were asked how the arms
  are bent. (`PoseGuard`, `PoseEase`, `KneeBend`)
- These last three were checked by numbers outside the game only. The symbiote's held grab and the Darktide moves still use the right arm whichever hand is the main one.
- **Both hands on one hilt, raised over the head in a finisher**: both stay on it, as far apart as the move has them. The head goes back and to the side, the shoulders come
  up and the elbows go out, so the arms and the blade pass the head, which was in them; the blow comes from about as high (up to 1.3 pixels lower) and lands where it did. Each move's way is worked out
  once, beside the game's own work. In chest armour whose arms can't bend, the arms still go round the head and the second hand leaves the hilt for a moment. Checked by numbers outside the game only. (`SharedHilt`, `HeldArms`, `PoseGuard`, `FinisherPose`)
- **Hanging from a ledge or a bar, running up a wall, climbing onto a mount, or carrying someone**: a weapon lies across the back for as long and comes
  back into the hand after; it stuck through the wall, the ground or the head. It stays the held item all the while. Knives, daggers and other small flat things stay in the hand, turned back along the outside of the forearm. Shields and thick things stay as they are. (`StowedHold`, `SwingItemInHandLayerMixin`)
- **Hanging arms** go up beside the head, not into it. (`LedgePose`)
- **Knees while walking up to a finisher** unfold evenly; a nearly straight leg folded 60 degrees in a frame for a lift of a pixel. (`KneelWalk`)
- **A fall** leaves the feet where it throws them: after getting up they were pulled back to where they stood before. (`PoseGuard`, `PoseTakeover`)
- **Boots and leg armour set a little to the side** fold with the knee. (`KneeBend`)
- **Crawling and getting up**: no frame is left between the two in which the arms lay straight and came back, 100 degrees and more. (`ProneTransition`)
- **Crawling in a cape**: the head is tipped back a little less and raised off the collar. (`CrawlPose`, `DownedPose`)
- **Setting off and stopping**, the body sinks until the lower foot is nearly on the ground; it hung in the air for a third of a second. At a steady run nothing changes. (`BodyWeight`)
- These last ones were worked out and checked by numbers outside the game, or by reading; they weren't seen in the game yet.
- **A lunge from a stand, as in a grab**: the foot left behind no longer snaps its shin up and back. Its knee bends only as far as it has to and opens again no faster than a knee can. (`FootHold`)
- **Glaives, greatswords, hammers and staffs in both hands**: the arms give way to each other and to the shaft, with the shoulders, the elbows and a little of where the hands are; they went
  up to 5 pixels into each other. A glaive is drawn out through the hands in a blow, so its butt stays out of the trunk: its blade is seen up to 6 pixels further ahead than the blow
  reaches. What a blow or a guard does is as before. (`TwoHands`, `ShaftClear`, `HeldArms`)
- **A great weapon in one hand** is in the fist; it was drawn 2 to 4 pixels beside it. Skeletons' weapons as well, whose arms are thinner. (`HeldArms`)
- **A spear, a staff or a glaive with a shield or anything else in the other hand** is held at the side; the shaft and the arm were in the belly the whole time. (`HeldArms`)
- Those three were checked by numbers outside the game only; they weren't seen in the game yet.
- **A spear, a glaive or a greatsword as a finisher begins** turns over in the hand in a few ticks; it turned up to 86 degrees at once. The same as it ends. (`PoseGuard`)
- **A symbiote's execution that's over or broken off** (they died of the first blow): the body stands up and walks back to where it is; it glided back over a block and more at once. The big body eases back as before. (`WebExecutionPose`)
- **A finisher broken off**: a foot that was just in the air stays where it was for the first moment; it dropped or jumped by up to 3.5 pixels. A knee that is up already no longer throws its foot higher. (`KneelWalk`, `KneelLegs`, `FinisherPose`)
- **The guard of a greatsword and the head of a hammer** pass the head too when raised over it in a finisher, and nearly pass a helmet. (`SharedHilt`, `FinisherPose`)
- **Arms and a blade held in both hands in a finisher** keep out of the legs of a body on one knee: the hands go a little aside. They were up to 3 pixels in them for half a second; the moment
  of the blow itself still touches. (`SharedHilt`, `KneelWalk`, `FinisherPose`)
- These five were checked by numbers outside the game, or by reading; they weren't seen in the game yet.
- **A greatsword's guard raised over the head in a finisher** is now measured as wide as it is, so it stays further out of the head and a helmet. Elbows and head also give way more evenly: forearms that snapped by up to 48 degrees in seven moves no longer do in four of them, and by 29 at most in the other three. Checked by numbers outside the game only. (`SharedHilt`)
- **Knees** no longer snap as a runner stops, as a finishing move ends or is broken off: a leg that stands again unfolds from how it's drawn, not from an angle left over from before.
