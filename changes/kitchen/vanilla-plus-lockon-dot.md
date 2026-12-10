# Lock-on dot and a crash fix for Vanilla+

- Every lock-on is now the one small dot on the part you're aiming at. The bracket and the region name under it ("Torso") are gone, since Vanilla+ has no hails to tell the two locks apart. Scrolling still moves the aim between head, torso, arms and legs, and the dot follows it.
- Fixed a crash that threw players off the server: a magic glint had no particle art in Kitchen. Kitchen now ships its own mote, murk, spark and rune particles, and an effect that can't be drawn is skipped instead of dropping the connection.
