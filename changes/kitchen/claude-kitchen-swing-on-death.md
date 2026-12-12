# No string_swing warnings in the client log when a player dies mid-swing
- Seen in a Reason client log (2026-12-11 23:40:11, two seconds after a player was slain by a husk): "Received attachment change for unknown target! Attachment identifier: jaymoskitchen:string_swing".
- The likely cause: a player who died during or just after a combat swing kept that swing shown to everyone until it timed out, about 1.5 s on. By then the other clients had already taken the dead body away, so the swing's removal reached them for an entity they no longer had. Fabric drops such a change, so nothing broke; it only left the warning.
- Now a player's death cuts a swing under way and takes the shown swing and the heavy hold off at once, while every client still has the body.
- `pw.combat.CombatMode` (`died`, on `ServerLivingEntityEvents.AFTER_DEATH`). Server side.
- Not built locally (no JDK 25 here); built in CI. Not played: the cause is read from the code and the log's timing, not reproduced.
