# Broad bodies get up low, corpses lie flat, no crash from a pose
- **Broad bodies** (iron, copper, mud and sentry golems, the warden) that lie on their back sit up, turn on their seat and rise, where they rolled over one shoulder high off the ground.
- **Modded people with GeckoLib models** (titans, giants, kings, imps) move their arms and legs as they get up and fold their knees, where the whole body was turned stiff.
- **The dead** don't stay balanced on a shoulder with their limbs held out: one that comes down on its side goes on over onto its belly or back. This is the server's physics and changes where a corpse lies, nothing else. `RigidParts.layOver`
- **How long a beast lies** is nearer to what it was before the new balance: narrow beasts, llamas and the ravager are up sooner, low wide ones later. `LyingTime`
- **If a pose of ours fails** on a model it wasn't made for, that body is drawn as the game has it, with one line in the log, and the game goes on. `PoseGuard`
