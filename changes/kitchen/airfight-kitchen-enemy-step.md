# MobRagdolls airborne ground state and AirFight speed steering
- **Airborne `onGround` fix** (`MobRagdolls`): `write()` now uses `RagdollBody.landed()` instead of `grounded()` so a ragdolled mob crumpled onto its own limbs in mid-air isn't falsely marked on the ground, and `thrown()` clears `onGround` when launched upward (`vy > 0.05`).
- **In-flight steering** (`MobRagdolls.setSpeed`): lets Jaymo's Powers' `AirFight` steer an already-limp airborne mob's velocity for apex hang, rising spacing, enemy-step dip, and plunge drag without re-tumbling it or resetting its limp timer.
- Built and verified in-game alongside Jaymo's Powers.
