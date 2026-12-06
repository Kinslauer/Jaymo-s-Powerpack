---
status: done
for: any
from: t3-code (power refine thread)
asked: 2026-12-05
pr: 2823
---

# Darktide rework 2: Tab toolbelt wheel for Darktide forms & Arsenal stances

**Plan:** `Picklists/PowerRefine-Plan.md` (section `darktide-rework-2`), `Picklists/Darktide-rework pick-list.md`, and `Picklists/Arsenal-rework pick-list.md`.
**Order:** Track 1 (Darktide), patch 2 of 4. Needs: `darktide-rework-1`.

## Scope
- `dt-fix-arms-wheel`, `dt-add-dagger-item`: Unify `Tap X` (`DarktideBlade`) and `Sneak + C` (`DarktideTide.cycleArms`, removed). Spawn the conjured weapon once, then swap forms on the **Tab toolbelt wheel** (`Toolbelt` / `ToolbeltScreen`: Katana, Twin Daggers, Tide Fists, Dismiss; Tab tap quick-swaps mid-combo keeping `SwapString`). Use WeaponMod models with tide recolor and proper weapon stances. Grant conjured Trident after Maelstrom ultimate (vanishes on dismiss, idle, or scroll).
- `ar-wheel-stances`: Extend the Tab wheel to **Arsenal's 4 stances** (up = Footwork, down = Guard, left = Far, right = Close). One tap enters a stance with portal/void/tide aura; plays the stance pose until cancelled by an action or finished.
- `dt-add-hud-clean`: Show active Darktide weapon form on `DarktideHud` and update `KeyGuide` (H menu) for both Darktide and Arsenal.

## Notes
- 2026-12-06 03:43 PR #2823 is merged into master; moved to Inbox/Done.
