# ragdolls bend at the knees and elbows
- **Knees and elbows** (Ragdoll Deaths' limb splitter, MIT): every arm and leg of a person-shaped body (players, villagers, zombies, skeletons, piglins and the like) is now two parts joined at the middle. Knees only bend forward and elbows only back, up to just short of a right angle, so a body folds onto its knees, sprawls with bent arms and slumps down steps instead of lying like a plank.
- The drawn body follows: the model's arm or leg is cut in two at the joint and each half drawn on its own, with any sleeve, trouser leg or armour piece on it cut the same way. A limb a model can't cut is drawn straight as before.
- Knees give a little under the body's weight rather than locking straight, so a corpse doesn't stay propped up on stiff legs.
- Four-legged mobs, snakes and small bodies keep their straight legs. Bodies being carried, dragged or pinned are drawn straight. GeckoLib mobs' limbs stay straight for now, and an item held in the hand follows the whole arm.
- Code: `ragdoll/RigidParts` (limb halves, hinges, `bends`), `RagdollBody.bends`, `RagdollSnapshot` (carries each limb's bend), `client/ragdoll/LimbSplitter` (new), `RagdollPose.bend`, `ClientRagdolls` (bends smoothed between ticks). New checks in `tools/ragdoll_sim/RagdollSimCheck` ("Knees and elbows").
- Built; checked in the ragdoll sims, not played.
