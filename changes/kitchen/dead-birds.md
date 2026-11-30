# dead birds look dead, and aren't pocketed
- **Alex's Mobs bodies** (a dead seagull sat up with its eyes open): Alex's Mobs draws its animals from its own boxes, so the
  ragdoll, loose parts and shut eyes never reached them. `AlexBodies` copies each model as the game's parts, poses the copy
  and puts the pose on Alex's boxes (`compat/alexsmobs/` mixins, skipped without the mod). All of its animals get it.
- **Birds lie on their side** (chickens and parrots too) instead of sitting upright (`RagdollPose`).
- **Birds are never picked up as an item**, chicks and hummingbirds included: new tag `jaymoskitchen:birds`. A small one is
  carried by the neck and can be butchered. A small bird's body from before becomes an animal's carcass.
- Built; not played.
