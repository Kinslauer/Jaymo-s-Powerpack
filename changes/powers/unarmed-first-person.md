# Punches show in first person (First-person Model body)
- **Fix**: with First-person Model drawing your body, bare-fisted punches in combat mode couldn't be seen: only the swing
  trail showed. Two causes. First-person Model draws the body a quarter block behind the camera, so the boxer's
  shoulders sat under and behind your eyes and every punch, thrown level as everyone else sees it, passed under the bottom
  of the screen (the guard was a sliver in one corner). `client/boxing/BoxingFirstPerson` now frames your own
  first-person body only (`FirstPersonCompat.isCameraBody`), after `BoxingPoses`: both shoulders come up and forward so
  the guard's fists sit at the bottom corners, and the punching arm turns onto the line from its shoulder to where you
  look as it goes out (straights fully, hooks and rising punches partly, kicks and turning blows untouched), so the fist
  travels into the view toward what you hit. The finishing push (`HitWeightClient.push`) carries the fists with the view.
  Second, every committed blow slows you (`Grounded`, -60% for fists) and the game's speed zoom closed the view by about
  30% on each punch, pushing the fists off screen again: `SpeedFovMixin` now leaves a blow's slow-down out of the field
  of view (`Grounded.swingSlow`). Third person and other players see the punches as before.
- **MCA villager look**: MCA's layer models load the body's captured pose, boxing stance included, and `BoxingPoses`
  then laid its relative moves on them a second time (lean, lift and arm turns doubled). It now leaves those copies
  as they are (`PosedCopy`), as `PoseBlend` already did.
- Built. Shots taken with a client gametest (`FirstPersonPunchShots`, FIRST_PERSON_SHOTS=1, First-person Model and Better
  Combat added to gametestMods for the run only) at FOV 70 and 110, all three boxing styles and none. Not played; the
  MCA look wasn't in the shots (MCA doesn't load in the test client), its fix is from reading MCA's `SkinLayer` and
  `PlayerEntityExtendedModel`.
