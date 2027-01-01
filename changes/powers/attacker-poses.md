# fighters change pose without a jump, and keep their arms out of their chests
- **Raising and lowering a shield**, or changing stance: the arm and the shield turn over in a fifth of a second. They
  changed from one frame to the next. What the shield stops still starts when it did.
- **The weapon behind a shield** no longer goes through it: it's turned in the fist, the shortest way past the shield, the head
  and the chest, and stays on the hand's side of the shield through a bash.
- **A lowered shield's handle** no longer sticks in the chest: the shield is carried a little further out.
- **Every change of pose** of a player or an armed mob (walk to stance, guard to blow, blow to walk, a pillager's crossed arms coming
  undone) is eased over a fifth of a second, the weapon staying in the fists. Poses with a hand at one spot (grabs, finishers, ledges,
  webs, carrying) are left as they were.
- **Arms stay out of the chest and the head** in most fighting poses, and go in less deep in the rest (long weapons above all). With a weapon, the arms and the weapon are drawn a little further
  ahead of the chest (at most 0.28 blocks, the blade still pointing the same way); what it hits is still the server's own sum.
- **Mobs with a shield** now hold it up in their guard, in the same stance as a player.
- **Legs stay out of a stair or block** beside the body: a wide stance's foot is drawn in under its hip.
- Only the drawing changed: `Shields`, `Guard` and `BodyRig` are as they were.
- `PoseGuard`, `PoseEase`, `ArmClear`, `HeldArms`, `StepClear`, `TurnedBox`, `MobSwingPose`, `ShieldDraw`, `SwingPose`, `SwingItemInHandLayerMixin`, `ItemLayerAccessor`.
- The blade and the handle are measured against the game's own shield shape only; other shields just get the smooth turn.
- Compiled and checked by numbers on filmed poses; not built as a mod, and not played.
