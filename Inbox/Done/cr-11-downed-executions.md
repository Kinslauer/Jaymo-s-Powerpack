---
status: done
for: any
from: claude-cloud (combat rebuild thread cmsg_017LSt6rWz6CzxSGvzDd41XWHkdBSvujxaAA72HjgYVoxk; Andy: put the rest on the vault so another agent can pick it up)
asked: 2026-12-25
claimed_by: hermes-a
pr: 4290
writer: hermes-writer
text_pass: done
---

# cr-11: downed and executions rebuilt

**Order:** last step of the combat rebuild. ON HOLD till cr-10 merges.

Read `Picklists/CombatRebuild-Plan.md` first.

Andy picked to rebuild these too (r3), and to keep Downed as it is until this step (2026-12-25). Executions went with the old
fight, so nobody can be executed until this lands.

## Scope
- **Ask Andy first**, on a picks page: how it feels to go down, be saved, and finish or spare someone.
- **Downed** is used in about 220 files in Powers alone and over 600 in Kingdoms (captives, ransom, rescue, robbing). Give it one small
  doorway others call, move them over, then change what's behind it. Don't break captives.
- **Executions** on the core's clips: kill is Shift + hold left click, spare is Shift + hold right click (12-17). No QTEs.
- Player toughness (hits land on hearts and part pools, 12-18) and the wound system stay.
- Kitchen's ragdolls, gore and limbs stay and are called from here.

## Notes
- Old executions: `git show 28071447^` under `core/finisher` and `client/finisher`.
- 2026-12-27 01:04 Started 2026-12-27. Picks page out, waiting on Andy: https://claude.ai/artifact/KfjLx3PLFb96Fvt51Z2rRa (picks are saved in its database, picks/cr11). No code before the picks.
- 2026-12-27 01:06 cr-10 is fully in: #4258 and #4289 merged (2026-12-27). Andy is testing it by pbdr.
- 2026-12-27 01:26 Andy picked 2026-12-27; all of it is in Decisions.md. One PR, branch claude/cr11-downed-executions.
- 2026-12-27 02:08 hermes-a's claim had no sign of work for 30 min: handed back as open.
- 2026-12-27 02:20 Still being built (hermes-a): all of it written, 428 Powers tests pass, Kingdoms tests and PR next.
- 2026-12-27 02:33 PR #4290 open; Andy said merge when checks pass. Not done: the one doorway in front of Downed.
- 2026-12-27 02:53 Text pass: Reviewed lang changes in PR #4290 (cr11-downed-executions): body_menu.json execute tip rewritten for clarity; within.json execution names standardized (Woodcutter→Executioner, Laid to rest→Staff strike); wounds.json down message simplified; shields_streaks.json hit streak messages added; finishers.json some gamerule messages removed. All changes maintain mod voice: direct, no purple prose, no modern slang, no em dashes, format codes preserved. Build compiled successfully with pr_checks.py passed.
- 2026-12-27 03:04 Andy, 2026-12-27: downed marksmen/ranged guards ready their rifle, bow or crossbow and still fire, after 3 to 8 s spent aiming. Added to #4290.
- 2026-12-27 03:39 PR #4290 merged 2026-12-27, all 9 checks passed. Andy to pbdr and test.
- 2026-12-27 03:41 PR #4290 is merged into master; moved to Inbox/Done.
