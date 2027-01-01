# a weapon in each hand - left click the left one, right click the right one, sneak to steady; real gun smoke
- **Left click is the left weapon, right click the right one** (Andy, 2026-12-31: "make left click fire the left weapon, and right
  click fire the right, across all dual wield including melee"). It was turns, whichever was next.
  - **Pistols** (`TwinGunsClient.triggers`): each button fires its own, both at once if you like. A tap that comes a moment too soon
    is kept. An empty one clicks; the other doesn't fire for it.
  - **Blades, and a fist weapon on each hand** (`Wield.eachHand`), in combat mode: each button swings or punches with its own hand,
    in the air and out of a sprint too. A pair's last stroke of the string is still both blades'. With both buttons yours to pick
    from, the third no longer crosses both. Right click with a pair out swings, so doors and chests wait until combat mode is off.
  - F is still the guard, and F + right click the kick; F + left click is further down. One weapon alone is as it was too.
  - Twin batons are one item, and right click stays their trip, cable and wheel.
- **Sneaking is a pair of pistols' aim, and there's no other** (Andy: "when you sneak the aim tightens, but thats all you get"): both
  come in toward the middle of the view, side by side, neither looked down. No zoom, and the crosshair stays. Their shots go half
  way between one aimed gun's spread and the hip's, never as tight as one gun (`TwinGuns.loosened`,
  `mixin/tacz/TaczTwinSpreadMixin`). A pair of Void Flintlocks now spreads by the same rule (`TwinGuns.scatter`); one by itself still
  shoots dead straight. In the Far stance sneaking is also what charges a pair of them, as aiming did.
- **Crouching with two pistols** rolls both in toward each other. In your own view TaCZ drops its crouch when aimed, so
  ours keeps them canted. Seen from outside, both arms roll too.
- One rule for any pair: whatever `TwinGuns.brace` counts as a gun in each hand aims, cants, spreads and kicks this way.
- **The left hand's pistol kicks**: its shots moved neither your view nor the gun. Each gun now jumps in its own hand. Old pistols
  jump like pistols, not rifles.
- **Your body's own arms** no longer show in front of you beside the ones holding a gun, standing, crouched or prone.
- **Arms that spun round** while prone (and in other eased poses): `PoseBlend` straightens out limbs another mod leaves turned half
  way round on two axes before it works from them.
- **From outside, both pistols show**: TaCZ draws nothing for a gun in a left hand, so the second pistol was never seen, on players
  or anyone else (`TaczTwinLeftGunMixin`).
- **One pistol is held in one hand on players too**: TaCZ's rifle animation was posing players whatever hold a gun asked for, so
  only villagers and mobs had the one-handed hold (`TaczOneHandAnimMixin`). Each shot jumps the arm that fired.
- **Each hand works by itself** (Andy, 2026-12-31: "each hand needs to be operable separately to do the new honeycomb fire"): each has
  its own shot mark (`GunBlast.Shot`), its own reload in the Far stance (two quick shots used to leave one pistol spent), and its own
  kick and arm. Honeycomb's and Twosome Time's shots now kick the pistol that fired; before, neither moved.
- **Honeycomb crosses the pistols** in your own view, and from outside the arms cross where they used to spread.
- **Four pistols** (Andy: "fire the four shots all at different targets with the twosome time like ability, or let them all into
  one target"): locked on, each shot turns you on a foe that hasn't had one yet; it used to go back and forth between two. Sneak
  (with one pistol, hold aim) to put them all into the one you're locked onto. With one in each hand, each hand draws its own next
  one, so the other can fire meanwhile. Anyone can, Arsenal or not.
- **Gun smoke is our own volumetric smoke** (Andy: "can we use our volumetric smoke instead of vanilla particles?"): it rises, spreads,
  drifts on the wind, pools under a ceiling and parts as you walk through it (`SmokeField.powder`). Every old gun, by its powder: a
  flintlock leaves a wisp, a musketoon a bank. Enough of it hides you from mobs, as any smoke does. The flame, flash and sparks are
  as they were. Far fewer particles a shot: a musket's went from 54 smoke particles, and more every tick after, to 5.
- **Honeycomb Fire can be reached**: it wanted five hits no more than 0.7 seconds apart, but a flintlock fires once a second in each
  hand. It's now five hits on one foe within 3.5 seconds, which two hands can do and one can't.
- **Lying down with a gun, the arms point it where you look**, seen from outside (Andy: "when prone, the arms should face front in
  third person too"): past your head on the belly, over your feet on the back, both hands on a long gun, and a shot jumps the arm
  (`CrawlPose.aimGuns`). They used to rest under your face, as empty hands do.
- **Lying on your belly, you're propped up with your head raised** (Andy: "keeping the user's head elevated so they can look at and
  see their target"): the chest lifts at the hips, up on the elbows, the face goes where you look, and the body rests on the ground
  where it floated a little over it (`CrawlPose.prop`).
- **A long gun lying down is held in both hands**, the body turned a little side on to reach (Andy: "a more bladed stance so both hands
  can touch the weapon"): the arms bend to the grip and the barrel, and the gun goes where you look (`LongGunHold`,
  `LongGunItemInHandLayerMixin`). The standing hold is as it was.
- **On your back your own view shows your body's own arms and guns**, the size everyone else sees them (Andy: "the flintlocks are drawn
  much smaller above the torso. They should be consistent with the third person player model"; `armory/GunOnBack`). Aiming a single
  gun or reloading still shows the close-up.
- **Arms that swam about while prone**: another mod starts the arms from other angles on some frames than on others, and the
  springs settled between the two, or chased a whole turn. Lying down, the head and arms are now sprung to where they should be,
  wherever they started (`PoseBlend.Track.hold`).
- **On your back, your chest starts right under your chin** in your own view (Andy: "your head looks detached from the torso"). The
  drawn body lay a third of a block too far ahead, and its top was cut off as it is standing up. The view is also at the head's own
  height now, a tenth of a block lower.
- **F + left click with a weapon in each hand is a special cut, not the grab** (Andy: "f + left click shouldnt grab with two weapons, as
  both hands are occupied, it should do some kind of special attack"): both blades cross on the foe ahead as you go right past them, and
  you come out behind (`fight/PairBlow`). Each blade does 1.4 times its usual stroke, for one feather; with nobody ahead it's a
  short step in. It can be guarded and parried; F + right click's kick still knocks a guard aside. After a parry the click is still the
  riposte.
  - **Two pistols** go off together with F + left click.
  - A fist weapon on each hand still grabs (the hands are free inside them), and so does one weapon alone. The Arsenal's F is its own.
- **The support hand shows on a long gun in your own view** (Andy: "the support hand was not visible when holding the musket and standing
  in first person"): its arm ran straight back from the barrel, right behind the stock. It now comes in from the lower left. Every
  two-handed old gun, standing, aiming and through the reload (`LEFT_ARM_HIP` in `tools/gen_tacz_flintlocks.py`).
- **Reloading shows from outside**: our one-handed hold stopped TaCZ's reload animation as it began, so a pistol was loaded standing still.
  TaCZ's lasts 2.4 seconds; our longer ones now play it again until they're done.
- **Two pistols are loaded by hand, one at a time** (Andy: "the other hand should sheathe the weapon, and then be used on the ramrod and
  frizzen, same for the other pistol, so reloads take longer, but you have a lot of firepower"; "the right hand reloads the left weapon,
  and the left reloads the right as now"): R puts the left one in the belt, and that hand cocks, primes, shuts the frizzen and rams the
  right one. Then the right one goes in the belt and the right hand loads the left one the same way. 3.4 seconds each, where one pistol
  alone takes 2.45 (`reload_twin`, `TaczReloadPace.TWIN`). The ramrod used to move with no hand on it, and the second pistol sat still
  while it loaded. From outside it's the same, the spare one at the belt. Each pistol ends in the hand it began in. Two modern pistols
  are sheathed and slowed too.
  - TaCZ only loads the main hand, so the two do trade places for it, and are drawn mirrored meanwhile, for everybody (`TwinGuns.traded`).
  - A flintlock in one hand no longer loads itself while the other is loaded. A Void Flintlock still does, by its power.
  - A pistol is held further out to be loaded, so the hand at work doesn't hide it.
- **Lying down, a long gun is passed back hand over hand to be loaded** (Andy: "hand over hand passed so you can reach the ramrod, tip it
  over and reload all while prone. taking the most time, so you should probably stand to reload"): primed, pulled back along your side
  in three grips, clear of your legs, tipped over with the ramrod on top, charged, rammed, righted and passed out again (`reload_prone`). It takes 2.4 times
  as long as standing: a musket 7.6 seconds, an arquebus 9.5, a handgonne 14.3, a musketoon 16.7. Seen from outside too
  (`LongGunHold`). Getting up half way through doesn't hurry it.
