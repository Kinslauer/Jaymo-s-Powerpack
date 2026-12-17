# body-plan animal skeleton models
- Added three generic GeckoLib body-plan skeleton models and pose animations for animals without a dedicated skeleton model (`skeleton_quadruped`, `skeleton_bird`, `skeleton_plain`), reusing `textures/block/skeleton.png` and matching the 7 existing skeletons' Bedrock geometry and animation format (`tools/gen_skeleton_models.py`).
- `skeleton_quadruped`: generic four-legged beast (spine, articulated rib cage, skull with jaw, four pawed legs, tail; poses: `standing`, `grazing`, `sitting`, `alert`).
- `skeleton_bird`: generic bird (skull with tapered beak and jaw, wishbone and keel/breastbone, folded Z-wing bones, two perching legs, short tail; poses: `standing`, `perched`, `pecking`, `spreading`).
- `skeleton_plain`: compact generic vertebrate (skull with jaw, spine, four rib pairs, four simple limbs, short tail; poses: `standing`, `crouching`, `alert`).
- Art and models only (no Java changes; wiring the fallback is left to a follow-up PR). Built Kitchen locally and verified JSON structure and side-view renders; not seen in-game.
