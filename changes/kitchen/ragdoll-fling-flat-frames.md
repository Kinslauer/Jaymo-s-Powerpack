# Bodies no longer fly off when swung and let go, lie their own way, and butchered frames lie on their ragdoll
- **Flying bodies** (Andy's clips 2026-12-26: a wolf held out in front and let go landed on a roof, a dragged villager flew
  across the yard): a hand holding a body (dragging it, or holding it out with the scroll wheel) now moves its point no
  faster than a hard arm swing (`RagdollBody#swing`, `HAND_SPEED` 0.45 b/t). Before, turning on the spot swept a body held
  out two blocks ahead round at several blocks a tick. Let go of, no part keeps more than 0.15 b/t of the swing it hung
  in against the whole body (`RagdollBody#release` -> `calmSwing`). The body still moves on as it was moving, or as it's
  heaved or thrown. Blast throws are unchanged. In an offline probe the worst case went from 8.7 b up and 11.6 b away to
  0.3 b up and 3.6 b away (`tools/ragdoll_sim` has a new section for it).
- **Flat corpses**: someone downed and finished, or a body that died lying, used to start in the one stiff laid-out pose
  and stay in it. Now `RagdollBody#slump` lifts each limb and the head off the ground its own way and lets them fall
  (`Corpses#deathBody`, a person's charred skeleton). Each body lies differently, in the same spot (moves under 0.1 b).
- **Animals drawn as the physics lays them**: a dead four-legged animal whose own physics lies on its side now has its legs
  and head drawn where the physics has them. Before, every one used the same laid-out pose (`ClientRagdolls.Track#loose`,
  `RagdollPose.of(... loose)`). If the physics has it propped belly down on its legs, it still gets the old laid-out side
  pose. Roll over from the body menu works as before.
- **Butchered frames have a ragdoll**: an animal's bare frame now starts from the body's own points (or slumps where it
  lies, let down off a hook) (`CorpseEntity#layBones`). It is drawn on that ragdoll: the skeleton model stands as the
  mob's model does, is moved onto the ragdoll, and its legs and neck each turn the way the body's are drawn
  (`AnimalFrame#submitPosed`, `RagdollPose#drawnDirection`). Held, slung, in a cart or nailed up, it's drawn as before.
- Built; `RagdollSimCheck` and `RagdollRealismCheck` all good. Not played: how the posed skeletons look in game is unchecked.
