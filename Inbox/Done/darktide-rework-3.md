---
status: done
for: any
from: t3-code (power refine thread)
asked: 2026-12-05
pr: 2824
---

# Darktide rework 3: Control remap, strong attacks, cuts & passives

**Plan:** `Picklists/PowerRefine-Plan.md` (section `darktide-rework-3`) and `Picklists/Darktide-rework pick-list.md`.
**Order:** Track 1 (Darktide), patch 3 of 4. Needs: `darktide-rework-2`.

## Scope
- `dt-fix-sprint-misfire`: Remove `isSprinting()` hijack on `R/G/V/B` in `DarktidePower.onKey`.
- Strong attacks: `dt-r-strike` Dark Strike (Katana), `dt-r-pounce` Pounce (Knives), `dt-sneak-g-beam` Water Beam (Fists).
- Main keys: `R` Undertow (`dt-v-undertow`), `G` Crescent (directional blockable, `dt-g-crescent`) / Ink Cross / Fang Barrage, `V` Black Tide (`dt-b-blacktide`), `B` Gedan: Stillwater (`dt-x-gedan`) / Riptide Dash, `X` Water Needles (`dt-sneak-x-needles`, no sneak).
- Guard (`F`): `F + LMB` detonates Ink Marks (`dt-marks`), `F + RMB` stays kick.
- Movement & Shadow/Water: `Sprint + Hold Space` = Surf (`dt-sprint-g-surf`); `Shift + R/V/B` = Geyser / Strangling Lift / Devouring Pit; `Z` tap = Shadow Orders & Guard Bond, `Z` hold = Harvest, `Sneak + Z` = Soul Menu.
- Cuts & Passives: Cut Veil (nameplate hidden passively), cut Whirlpool and Water Dome; make Shoal, drowned ally, and trident lightning passive; move Trident Jab to 4th hit of trident combo.

## Notes
- 2026-12-06 12:30 PR #2824 is merged into master; moved to Inbox/Done.
