---
status: done
for: any
from: t3-code (power parity picks)
asked: 2026-12-06
claimed_by: claude-cryo-thread
pr: 2959
---

# Power parity 3: Cryokinesis (cold payout, melting ice blade, slide kick, shatter)

**Pick-list:** `Picklists/Power parity pick-list.md` (`cryo-payout`, `cryo-blade`, `cryo-slidekick`, `cryo-shatter`).
**Order:** Track Power Parity, patch 3 of 9 (`order-melee`). Needs: `power-parity-0-shared`.

## Scope
- `cryo-payout`: Each Flourish tier makes freezes last longer and Ice Slide faster.
- `cryo-blade`: Guarding with empty hands draws a sword of ice that scales with Mastery and melts 15s after last use. **Andy's note:** when dropped, it melts into an ice dagger after 8–10s, then vanishes after another 3s.
- `cryo-slidekick`: `V` at lock-on target lays an ice lane (`CryoSlide`) and skates in with a sliding kick that knocks the foe off its feet.
- `cryo-shatter`: A combo finisher on a Flash-Frozen foe shatters the ice in an AoE burst of shards (staggers bosses).

## Notes
- 2026-12-07 06:37 power-parity-3-cryo's claim had no sign of work for 30 min: handed back as open.
- 2026-12-09 04:04 2026-12-09 Claude cloud thread took it over (branch claude/project-thread-6syksk). Andy's answers: payout +10%/tier (freezes longer, slide faster, up to +50%); blade art = CC0 Ice/Water sword from Mikiz's ELEMENTS Sword Pack; blade iron to netherite (6 to 8) by Mastery; F with empty hands draws the blade and raises its guard in one press; V while locked on always slide kick (shards otherwise); combo finisher shatters any shell, Ice Cuffs shards only stagger, never kill; shatter damage 4 + 1 per blow in the string, up to 10, bosses staggered.
- 2026-12-09 04:18 2026-12-09 PR #2959 opened (built, pr_checks pass, not played).
- 2026-12-09 04:25 PR #2959 is merged into master; moved to Inbox/Done.
