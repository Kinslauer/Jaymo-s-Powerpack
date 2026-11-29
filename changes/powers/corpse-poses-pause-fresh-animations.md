# Fresh Animations steps aside for Kitchen's corpses and drags
- Andy's clip: a dead sheep's legs hung in the air apart from its trunk while he carried and then dragged it, and no arm
  reached back to the body he was dragging. Cause: Fresh Animations (through Entity Model Features) animates the sheep
  and the player itself, moving the limbs' pivots as well as turning them, so Kitchen's poses (which only turn the
  limbs) left the legs off the body and the arm where Fresh Animations had put it. PR #2360's leg fix changed only the
  carried pose's angles, which for a vanilla sheep (legs resting at 0) changes nothing, and never the dragged one.
- `PoseTakeover.kitchenPosed`: Kitchen's poses, by class and key name, are now on the list Fresh Animations pauses for,
  like our own: a corpse carried (`Limp`), lying or dragged (its ragdoll and flop), sprawled or pinned to a wall, and
  a player carrying or dragging one (`CarryPose`, `DragPose`). The body then keeps the pose Kitchen gives it, legs on
  their hips, and the dragging arm reaches back to the leg in hand in third person (and in first person under
  First-person Model, which draws your own body).
- Built in CI; not played. Not checked: what Fresh Animations' own sheep model looks like with its animations paused.
