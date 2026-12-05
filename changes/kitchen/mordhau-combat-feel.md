# Reliable ragdoll grabs and get-up grip handling

- **Ragdoll grip reliability** (`ragdoll/MobRagdolls`): allow `MobRagdolls.grip` to seize a mob immediately even during its post-get-up cooldown (`READY_AT`), wake and dampen an already-ragdolling mob's residual slide while pulling it cleanly into the grappler's hands, and keep gripped ragdolls from expiring or detaching mid-hold.
