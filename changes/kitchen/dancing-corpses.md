# Corpses lie still: no more spinning, dancing or creeping bodies
- **A dead horse no longer turns round on the spot for ever**, and other bodies no longer shiver without end. The stop at a hip, a
  shoulder or a neck pushed a limb along its rim as well as back, more the further it was swung, and that kept the whole body
  moving (`ragdoll.physics.PhysicsWorld`).
- **A body missing a limb no longer creeps along the ground.** The lost limb was still jointed on as a speck the physics couldn't
  hold; now it's only carried along.
- **Whatever is left is laid to rest.** A body that has gone nowhere for 5 seconds is slowed and put to sleep until something moves
  it, which also spares the server from stepping it.
- Checked in the ragdoll simulator (`tools/ragdoll_sim`, a new check drops 810 bodies) and game tests; not played.
