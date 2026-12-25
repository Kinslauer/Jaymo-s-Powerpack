# our own long loose 3D hair: straight 7-8, wavy 6-8, afro 6-8

- **Long hair is hair now, not a slab**: Andy: "what is this hairstyle? it clips through the body and looks bad", and his
  pick: "separate locks that get longer with each length, no slabs". Immersive Hair Growth only had stand-ins for the
  longest loose lengths (one flat board from the neck to the feet and two boards in front). These eight are our own
  models: separate locks in two layers with ragged ends, two locks brought forward over each shoulder, and the same fringe
  and fit on the head as the length before. Straight 7 ends just past the belt and 8 at the hips; wavy 6 at the small of the
  back, 7 past the belt, 8 at the hips; an afro keeps its round crown and grows springy locks down the back to the same
  places. Players and villagers both wear them.
- **They sway**: every lock swings as you walk, turn and look up or down. Immersive Hair Growth never sways an afro, so the
  three long ones get it here (`IhgLongAfroMixin`); shorter afros are as they were.
- **No more spikes of hair off raised arms**: with the arms held out in front (a guard, a grab), hair before the shoulders was
  pushed part of the way along the arm and stood out in a spike before the face, on the mod's own lengths too. It hangs
  behind the arm now (`HairFit.pastArm`).
- `tools/gen_long_hair.py` makes the models, in `assets/immersivehairgrowth/models/entity/hair/` under the mod's own names.
  Ours are taken over the mod's: Fabric's resource loader puts Kingdoms after it (`fabric:resource_load_order`).
- Built; not played. Drawn in every length by running the mod's own model code and `HairFit` on posed bodies (standing,
  walking, running, a fight stance, looking up and down).
