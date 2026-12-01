# drag bodies by the nearest part
- **Drag grip**: holding use on a body to drag it now takes it by whichever part is nearest your hand, not always the
  right leg. A person by an ankle, a wrist, a shoulder or the head (hair); an animal by a leg or the scruff; a snake by
  the tail or the head; anything else by a corner. A part you can't reach clearly past a block (a wall, the ground)
  counts 2 blocks further off, so a body with its legs in a corner is taken by the shoulders or the head instead. Parts
  the body has lost are never picked (a headless body isn't dragged by the hair, a legless one not by the ankle).
- The hold bar names the part ("Taking hold of the head", "a shoulder", "an arm", "a leg", "the scruff", "the tail").
- The chosen point is synced to clients (`CorpseEntity.GRIP`), so the client drag sim (`DragSim`) and the dragger's arm
  pose (`DragPose`) hold the same part. `CorpseEntity.gripPoints`, `nearestGrip`, `gripName`; the old fixed grip is
  `defaultGrip` (used until the grip arrives).
- Downed (living) people are unchanged: Jaymo's Powers already drags them by the shoulder.
- Built in the cloud; not played.
