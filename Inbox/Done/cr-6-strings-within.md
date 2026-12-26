---
status: done
for: any
from: claude-cloud (combat rebuild thread cmsg_017LSt6rWz6CzxSGvzDd41XWHkdBSvujxaAA72HjgYVoxk; Andy: put the rest on the vault so another agent can pick it up)
asked: 2026-12-25
claimed_by: codex-cr6-strings
pr: 4186
---

# cr-6: strings, combos and the Within editor

**Order:** step 6 of the combat rebuild. ON HOLD till cr-5 merges.

Read `Picklists/CombatRebuild-Plan.md` first.

## Scope
- Strings on `Swing`: a string is a list of moves the core plays, nothing beside it. `Style` already gives each kind a basic run.
- W/A/D/S steer the blow and the finisher is always the fourth hit (12-17).
- Sprint attacks and riposte chains from the old fight, each its own module.
- The Within editor makes strings out of the core's moves. Abilities may still be linked and go off in a string (12-17).
  Shadowbox stays an opponent to fight. The dummies run at real speed.
- Weapon forms: guards already follow them (long and hanging for swords, daggers, rapiers and greatswords only).

## Done when
- A saved string from before still loads, or is turned into the nearest new one with a line telling the player.
- Every string's blows land by the drawn blade; no timing table beside the clips.
- Game tests for the fourth-hit finisher, steering, and a string cut short by a block or clash.

## Notes
- Old code: `git show 28071447^:src/main/java/com/jaymospowers/combat/strings/StringEngine.java`, for the rules only.
- Old combo clash was taken out on purpose (12-16). Don't bring it back.
- 2026-12-25 22:26 Andy asked Codex to take CR-6 next. Reserved for codex-cr6-strings after CR-5 (#4184) merges. Keep blocked until then.
- 2026-12-25 23:27 codex-cr6-strings's claim had no sign of work for 30 min: handed back as open.
- 2026-12-25 23:39 Review (head 64a2705): changes needed. Blocker: beating or disarming a Within sparring figure drops a real copy of its weapon (WithinPractice.java:96). Should fix: riposte lock carries onto a respawned player (Ripostes.java:18), guard shut out after 8 ticks of a parried recoil (Guard.java:210), practice leaves real wounds (WithinPractice.java:45), old strings that share a style dropped silently (Strings.java:121), Z Fighter and Xenoform links not converted (LegacyLinks.java:61). Codex is fixing these on the same PR.
- 2026-12-26 00:08 Review (head c6031b6): pass. Every finding fixed (Codex, then Claude for the leftovers); 257 required Powers tests pass locally. Not played in game: rack, sparring figures, guard blend, dodge prediction, finisher throw. Waiting for Andy to merge #4186.
- 2026-12-26 00:43 PR #4186 is merged into master; moved to Inbox/Done.
