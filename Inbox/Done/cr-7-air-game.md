---
status: done
for: any
from: claude-cloud (combat rebuild thread cmsg_017LSt6rWz6CzxSGvzDd41XWHkdBSvujxaAA72HjgYVoxk; Andy: put the rest on the vault so another agent can pick it up)
asked: 2026-12-25
claimed_by: claude-cloud
pr: 4173
text_pass: 
---

# cr-7: the air game: launch, juggle, slam

**Order:** step 7 of the combat rebuild. OPEN: step 3 (#4143) merged 2026-12-25. It needn't wait for
cr-4 to cr-6, as most of it is built already.

Read `Picklists/CombatRebuild-Plan.md` first.

## Start from PR #4125, don't build it again
`gemini/combat-rebuild-cleave-air` (note: `Agents/combat-rebuild-cleave-air.md`) already has the launch, air slash and slam,
with 3 game tests, written on top of step 1. Finish that PR:
- Bring it onto master. It clashes with steps 2 and 3 in `Swing`, `BladeSweep`, `Move`, `SwingAnim`, `SwingClient`,
  `ports/cleave/PORT.md` and the game tests' `fabric.mod.json`. Keep steps 2 and 3's side and fit the air moves to it.
- Make it work for all ten weapon kinds (step 2), not the greatsword alone, and let an air move drop the guard (step 3).
  Being off the ground must not: see Notes.
- Check it against the scope below and film it.

**Andy's newest ruling (2026-12-25, Decisions.md):** launch, air slash and slam are open to everyone, "but you cannot followup
until you have any kind of flight or double jump".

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
- No Wind Burst gating. Following up in the air needs any kind of flight or double jump (the ruling above).

## Done when
- Launch, juggle with repeat hits, enemy step, slam works in one go, by the drawn blade.
- Game tests for each part, and with each switched off.

## Notes
- Two old faults to test for (12-19): the uppercut carried you past the foe, and a thrown body's hit box lagged 3 blocks
  behind on the client.
- Old rules: `git show 28071447^:src/main/java/com/jaymospowers/mortal/AirCombo.java`.
- 2026-12-25: cr-4 and cr-7 are both open and both touch `Swing`. Merge one at a time; the second brings master in first.
- 2026-12-25 15:46 Vault coordinator: same job as cleave-port (PR #4125); both close when #4125 or its successor merges. cr-8 opens once cr-6 and cr-7 are both in.
- 2026-12-25 18:12 Reviewer (combat rebuild thread): #4125 at 54ecc7d3 refuses the guard whenever the owner isn't on the ground (Guard.able). That lowers it on every ledge, hop, swim and flight, and fliers could never guard. The task's wording was at fault, now corrected. Take that check out of able(): only the air moves themselves (launch, air slash, slam) should lower the guard, as any stroke does. Add a game test that a guard held while falling stays up and still stops a blow.
- 2026-12-26 00:42 Combat rebuild thread: #4125 stopped short of the guard fix and clashed with master, so #4173 carries it on (gemini's commits, master with the dodge, guard stays up in the air). #4125 is closed once #4173 merges.
- 2026-12-26 00:50 PR #4173 is merged into master; moved to Inbox/Done.
