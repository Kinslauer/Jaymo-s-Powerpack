# grab debug logging - [grab] log lines for a mob that vanishes from your hands
- **Nothing changes in play.** A grabbed mob that went missing in the hands (Dec 11 clip) left nothing in the log, so the
  grab now writes `[grab]` lines (logger `jaymoskitchen-grab`) to find where it goes next time.
- **Server**: `Seize.take` logs who grabs what, both positions and the distance; `MobRagdolls.grip` logs where the limp
  body starts against your hands; `MobRagdolls.write` logs a held mob moving more than 1.5 blocks in one tick;
  `MobRagdolls.tick` and `Seize` log why a hold or limp ends (slipped out, downed, water, lava, riding, body broke,
  holder or mob gone); an unload of a limp mob logs its removal reason.
- **Client**: `ClientRagdolls.put` logs the first pose it gets for a mob's ragdoll (and where its middle is against the
  mob), a pose dropped for a rig size mismatch, and once per ragdoll a body drawn more than 3 blocks from its mob; an
  unload of a limp mob logs on the client too.
- New `GrabDebug` holds the logger and the formatting.
- Built; not played.
