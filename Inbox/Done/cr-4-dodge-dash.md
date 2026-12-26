---
status: done
for: any
from: claude-cloud (combat rebuild thread cmsg_017LSt6rWz6CzxSGvzDd41XWHkdBSvujxaAA72HjgYVoxk; Andy: put the rest on the vault so another agent can pick it up)
asked: 2026-12-25
claimed_by: claude-cr-4
pr: 4163
---

# cr-4: dodge and dash on the new fight core

**Order:** step 4 of the combat rebuild. OPEN: step 3 (#4143) merged 2026-12-25.

Read `Picklists/CombatRebuild-Plan.md` first. It has Andy's picks, how the core works and how to test and film.

## Scope
- A dodge module with its own switch: a quick step in the direction you're moving. It works because the blade misses the
  body that moved, not because of a window where nothing can hurt you.
- A dash module, separate switch.
- Say in `Swing` when a dodge may cut a stroke short (wind-up and late recovery yes, live edge no) and that it drops the guard.
- Perfect dodge (Andy's pick h6, an idea from Immersive Combat): a blow that would have hit had you not moved in the last
  few ticks gives a small reward. Its own switch.
- Keep what Andy settled: Alt with no direction is a backdodge and holding it rolls back; a backflip is only backdash plus Jump.
- Clips made with `tools/gen_fight_clips.py`, checked in first person.
- Hook back in what used the old `stamina/Dodge` and only that; `XenoDash` compiles but does nothing now.

## Done when
- Game tests: a side step makes a chop miss, a back step makes a short weapon fall short, a late dodge is still hit.
- The switch off leaves plain vanilla movement.

## Notes
- Feather (stamina) cost: use the old numbers, but step 5 owns posture and guard breaking.
- 2026-12-25: cr-4 and cr-7 are both open and both touch `Swing`. Merge one at a time; the second brings master in first.
- 2026-12-25 18:07 claude-cr-4's claim had no sign of work for 30 min: handed back as open.
- 2026-12-25 18:17 claude-cr-4: PR #4163. Not tested: nothing was played, first person was not seen (SwingShots needs a real window), nor lag between client and server. Powers game tests 210 of 210. One Kingdoms test failed locally, cause not proven (the midwinter snowball fight): go by the PR's own Kingdoms job. Not to be merged without Andy; 8 questions for Andy are in the PR.
- 2026-12-26 00:41 PR #4163 is merged into master; moved to Inbox/Done.
