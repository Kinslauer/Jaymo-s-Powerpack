---
status: done
for: any
from: claude-cloud (combat rebuild thread cmsg_017LSt6rWz6CzxSGvzDd41XWHkdBSvujxaAA72HjgYVoxk; Andy: put the rest on the vault so another agent can pick it up)
asked: 2026-12-25
claimed_by: claude (cr-10-boxing-styles, branch claude/cr10-boxing-styles)
pr: https://github.com/Kinslauer/Jaymo-s-Powerpack/pull/4258
---

# cr-10: fists, boxing and the powers' melee

**Order:** step 10 of the combat rebuild. cr-9 merged (#4237); Andy said go 2026-12-26, fists first (claude/cr10-fists).

Read `Picklists/CombatRebuild-Plan.md` first.

## Scope (more than one PR)
- **Fists** as a `Style`: the fist and forearm swept as the blade is, both hands taking turns, quicker with Finesse (12-18).
- **Boxing:** its stances and guards on `GuardStance`. A bare guard's high, middle and low are the Arrow Slit, Long Guard
  and Bastion poses, learnt or not (12-18). Kit is in `boxing/BoxingKit`.
- **Powers that fight up close:** Darktide, Z Fighter, Arsenal, Xenoform and the rest use the core's strokes and guard
  instead of their own. Their guards, `ZFighterCombo` and `XenoDash` compile now but do nothing.
- Second weapons and grip switching (12-18), if they feel right.

## Done when
- Nothing outside `fight/` decides on its own when a melee blow lands. List what you found and moved in the PR.
- Punches show in first person: the First-person Model body sat too far back for that before (12-19).

## Notes
- 2026-12-26 15:30 claude's claim had no sign of work for 30 min: handed back as open.
- 2026-12-26 claude: fists merged (#4244), follow-up hits (#4247), timed links (#4250). Andy: "start now" on boxing. Order: bare guard, then styles, then kicks, one PR each. Then the powers' melee.
- 2026-12-26 claude: bare guard is PR #4254 (waiting for checks and Andy's merge OK). Next: styles with their evades, then kicks.
- 2026-12-26 claude: bare guard merged (#4254, Andy: "merge and continue"). Now the styles, lessons and evades on claude/cr10-boxing-styles.
- 2026-12-26 19:10 2026-12-26 claude: Andy: "finish all of it in one PR". Kicks, worn out, style menu, grips, pairs and the powers' melee are all in #4258. Not merged: waiting for his OK.
- 2026-12-27 00:37 PR #4258 is merged into master; moved to Inbox/Done.
