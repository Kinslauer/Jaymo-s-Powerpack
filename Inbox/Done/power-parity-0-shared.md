---
status: done
for: any
from: t3-code (power parity picks)
asked: 2026-12-06
claimed_by: power-parity-0-shared
pr: 2845
---

# Power parity 0: Shared hooks (Flourish payouts, mode-keeps-string, taunt poses, pair finishers)

**Pick-list:** `Picklists/Power parity pick-list.md` (37/38 ticked; `sh-looks` unticked — do NOT build weapon-look overlays).
**Order:** Track Power Parity, patch 0 (foundation before per-power PRs, `order-melee`). Needs: nothing.

## Scope
- `sh-payouts`: Replace the Darktide/Arsenal branch in `Flourish.tick` with a per-power hook (`Power.flourish(player, tier)`) so every power can receive its own Flourish payout.
- `sh-modes-keep-string`: Fire the `SwapString` combo-continuity rule when a power changes mode (alien swap, Z Fighter form, Vapour Form, Snow mode, Weightless, symbiote form) so the string never breaks and the next blow is fast.
- `sh-taunts`: Add per-power `EmotePose` taunt poses on `]` (keeping shared quips).
- `sh-teamups`: Generalise the Darktide + Arsenal twin strike (#2682) into a pair table for any two power users hitting the same foe within a few seconds, with a shared fallback finisher for pairs without a custom one.

## Notes
- 2026-12-06 20:59 PR #2845 is merged into master; moved to Inbox/Done.
