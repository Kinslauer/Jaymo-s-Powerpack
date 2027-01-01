# shields go up and down without a jump, and swords stay behind them
- **Raising and lowering a shield**, or changing stance: the arm and the shield turn over in a fifth of a second. They
  changed from one frame to the next. What the shield stops still starts when it did.
- **The weapon behind a shield** no longer goes through it: it's turned in the fist, the shortest way past the shield, the head
  and the chest, and stays on the hand's side of the shield through a bash.
- **A lowered shield's handle** no longer sticks in the chest: the shield is carried a little further out.
- Only the drawing changed: `Shields`, `Guard` and `BodyRig` are as they were.
- `ShieldDraw`, `SwingPose`, `SwingItemInHandLayerMixin`, `ItemLayerAccessor`.
- The blade and the handle are measured against the game's own shield shape only; other shields just get the smooth turn.
- Compiled and checked by numbers on filmed poses; not built as a mod, and not played.
