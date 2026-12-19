# Thrown bodies' boxes keep up; Vanilla+ air combo hangs and tugs
- **Limp mob boxes follow the drawn ragdoll**: each client tick a limp, moving mob's box is put where its body is drawn (under the torso, on its lowest point; on the ground the server's step lift is kept) and the game's easing toward its older position is dropped (`ClientRagdolls.followBodies`). Andy's clip had a thrown villager drawn 3.2 blocks from its box, so crosshair, lock-on and the follow-up aimed at empty air.
- **Vanilla+ air combo** gets the same as the main pack: half-second hang at the top of each throw with you held beside it, follow-up spring aimed at the top of the launch, and a juggle blow tugs you to within 1.5 blocks (`pw.mortal.AirCombo`, `pw.client.jump.EnemyStepClient`).
- Built; not played.
