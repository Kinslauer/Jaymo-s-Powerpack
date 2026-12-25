---
status: blocked
for: any
from: claude-cloud (combat rebuild thread cmsg_017LSt6rWz6CzxSGvzDd41XWHkdBSvujxaAA72HjgYVoxk; Andy: put the rest on the vault so another agent can pick it up)
asked: 2026-12-25
claimed_by: 
pr: 
---

# cr-7: the air game: launch, juggle, slam

**Order:** step 7 of the combat rebuild. ON HOLD till cr-6 merges. Replaces the old `cleave-port` task.

Read `Picklists/CombatRebuild-Plan.md` first.

**Andy's words (2026-12-21):** "I want all of it, but our block stays on right click with the different stances, and our mid
air slam is activated the same way as the launcher, so you can juggle with repeat hits and enemy steps".

## Scope, each its own module and switch
- **Launch:** Shift + attack on the ground. From Cleave's `RisingMotion`: keeps the foe 2.4 to 3 blocks in front, tracking
  your height, and you rise with them when it hits.
- **Air slash:** Cleave's `AerialMotion`: gravity x0.1 while swinging, eased back over 6 ticks, 30% air control, x0.2
  knockback taken. It must not break repeat juggle hits, the hang, the tug or enemy steps.
- **Slam:** Shift + attack in the air within the slam window. Cleave's `PlungeMotion`: an 11-tick hang, a dive at -0.9 then
  -1.2, foes in front and everyone in the combo dragged down with you, +20% damage a block fallen (up to +100%), a 5.5 block
  shockwave, no fall damage when it hits, 32 ticks to recover. Keep the per-juggle bonus and the ragdoll throws.
- **Enemy step** as before (went with the old fight: `git show 28071447^:src/client/java/com/jaymospowers/client/jump/EnemyStepClient.java`).
- Cleave's rising, aerial and plunge clips for the greatsword; ours for the other kinds.
- No Wind Burst gating: launch and slam are for everyone.

## Done when
- Launch, juggle with repeat hits, enemy step, slam works in one go, by the drawn blade.
- Game tests for each part, and with each switched off.

## Notes
- Two old faults to test for (12-19): the uppercut carried you past the foe, and a thrown body's hit box lagged 3 blocks
  behind on the client.
- Old rules: `git show 28071447^:src/main/java/com/jaymospowers/mortal/AirCombo.java`.
