# Lock-on lets go when you look away, and only pulls your view inside a small deadzone
- Andy (Vanilla+, 2026-12-12): "No more view dragging outside a small deadzone from your target ... looking away should break the lock, while it stays magnetic within the deadzone". An old lock kept dragging the camera back and, in combat mode, kept every swing on the locked one, so he couldn't hit who he was looking at.
- The lock now only pulls the camera while the crosshair is within 10 degrees of where it aims (the body part picked with the wheel) or on the target's body. Inside that it stays magnetic as before.
- Turn the camera out of it with the mouse and a combat lock lets go at once: no pull back, and your swings hit whoever you look at again. The social lock (out of combat mode) also stops pulling, and lets go after 1.5 s looking away, as before.
- A target that moves out of the deadzone by itself while your mouse is still (a mob dodging or running) is still followed; only your own turning breaks the lock. Turning the mouse during the short ease right after you press lock on a target far off the crosshair breaks it too.
- `pw.client.LockOnClient` (`DEADZONE_DEGREES`, `HAND_STILL_DEGREES`, `inDeadzone`; `AWAY_DEGREES` and `offCrosshair` replaced). Client only.
- Built in CI only (this machine can't reach Fabric's maven); not played.
