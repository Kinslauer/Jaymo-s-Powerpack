---
status: done
for: any
from: claude-cloud (combat rebuild thread cmsg_017LSt6rWz6CzxSGvzDd41XWHkdBSvujxaAA72HjgYVoxk; Andy: put the rest on the vault so another agent can pick it up)
asked: 2026-12-25
claimed_by: codex-cr5-posture
pr: 4184
---

# cr-5: hit feel, stagger and posture

**Order:** step 5 of the combat rebuild. ON HOLD till cr-4 merges.

Read `Picklists/CombatRebuild-Plan.md` first.

## Scope, each its own module and switch
- **Hit feel:** a short freeze on contact, sparks where the edges met (the contact point is already known in `BladeSweep`),
  sounds by weapon and by what was struck, and Cleave's camera kicks. Respect the Flashes setting.
- **Stagger:** the part that was struck decides the reaction, the blow's weight decides how much.
- **Posture:** blocks and lost clashes wear it down. Empty means the guard breaks. Pick h6: a full stagger is a 2 s knockdown.
- Guards don't cost feathers and can't be broken yet. Both belong here.
- Heavy and unblockable blows: `fight/Unparryable` is there; the violet mark for unblockables was picked on 12-19.
- Attack buffering: a press just before a stroke ends starts the next one.
- Heavies ragdoll a posture-broken foe or player (12-17), hooked into Kitchen's ragdolls.

## Done when
- Turning any one off changes only that one.
- Game tests: block till broken; a parry costs you nothing; a heavy breaks a guard sooner than a light.

## Notes
- The freeze must not stop the server's sweep, or the drawn blade and the real one drift apart. That was the old fault.
- 2026-12-26 00:45 Opened by the vault coordinator: cr-4 merged (#4163).
- 2026-12-25 22:54 PR #4184 is merged into master; moved to Inbox/Done.
