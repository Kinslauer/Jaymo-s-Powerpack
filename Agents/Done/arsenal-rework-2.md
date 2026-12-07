---
status: done
task: Arsenal rework 2: Powers tab on ] wheel & Z Travel wheel
branch: t3/arsenal-rework-2-travel-wheel
with: 
pr: 2884
mods: powers
versions: 
started: 2026-12-07
owns:
  - src/main/java/com/jaymospowers/power/arsenal/ArsenalPower.java
  - src/main/java/com/jaymospowers/power/arsenal/ArsenalPlaces.java
  - src/main/java/com/jaymospowers/power/arsenal/ArsenalSurface.java
  - src/main/java/com/jaymospowers/power/arsenal/ArsenalEmber.java
  - src/main/java/com/jaymospowers/power/arsenal/ArsenalStanding.java
  - src/main/java/com/jaymospowers/power/arsenal/ArsenalTravel.java
  - src/client/java/com/jaymospowers/client/ActionWheelScreen.java
  - src/client/java/com/jaymospowers/client/JaymosPowersClient.java
  - src/client/java/com/jaymospowers/client/power/arsenal/ArsenalPowerClient.java
  - src/client/java/com/jaymospowers/client/power/arsenal/ArsenalPlacesScreen.java
  - src/client/java/com/jaymospowers/client/power/arsenal/ArsenalTravelScreen.java
  - src/main/resources/assets/jaymospowers/lang/parts/action_wheel.json
  - src/main/resources/assets/jaymospowers/lang/parts/arsenal.json
  - changes/powers/claude-arsenal-rework-2.md
---
# Arsenal rework 2: Powers tab on ] wheel & Z Travel wheel

**Task:** Add a Powers tab to the `]` wheel (`ActionWheelScreen`) holding Arsenal's Standing Portals / Places menu and Surface (freeing `Sneak + G`, keeping `Sneak + R` as Pin Weapon only, with `Sprint + G` removed), and keep `Tap Z` = Pocket Dimension (with Emberborn Nether flip) while `Hold Z` opens the Arsenal Travel wheel (Pocket, Places, Mark Here, Surface, and Emberborn Nether flip).

## Plan
- Add `ArsenalTravel` serverbound payload for Pocket, Mark Here, Surface, and Emberborn Nether flip; sync `ArsenalEmber.ESCAPED` and `NETHER_MODE` to the owner; remove `Sneak + R` mark fallback and `Sneak + G` hijack in `ArsenalPower` / `ArsenalPlaces` / `ArsenalPowerClient`.
- Add `ArsenalTravelScreen` (`Hold Z` Travel wheel with `Z` tap/hold filter in `JaymosPowersClient`, letting `Sneak + Z` and Void Footwork `Z` pass straight through) and convert `ArsenalPlacesScreen` to click-to-pick with a Mark Here slice.
- Add a `Powers` tab to `ActionWheelScreen` (Tab / mouse wheel / header click) holding Arsenal's Places, Mark Here, and Surface.
- Update `lang/parts/arsenal.json`, `lang/parts/action_wheel.json`, and add `changes/powers/claude-arsenal-rework-2.md`.
- Build with `./gradlew.bat build --no-daemon`, run `python tools/pr_checks.py`, and open the PR.

## Notes
- Started cleanly from `origin/master` (8de674c181, which includes `arsenal-rework-1` #2852).

## Done
- PR #2884 opened (`https://github.com/Kinslauer/Jaymo-s-Powerpack/pull/2884`).
- Players get a **Powers** tab on the `]` wheel (`ActionWheelScreen`) with Arsenal's **Places**, **Mark here**, and **Surface**; `Sneak + R` stays Pin Weapon only, `Sneak + G` is freed, and `Sprint + G` stays removed.
- `Tap Z` toggles Pocket Dimension (`Sneak + Z` flips Emberborn Nether rifts, Void Footwork `Z` Vanish passes straight through) and `Hold Z` opens the Arsenal Travel wheel (`ArsenalTravelScreen`) with Pocket, Places, Mark here, Surface, and Emberborn flip.
- Built with `./gradlew.bat build --no-daemon` and verified with `python tools/pr_checks.py`; not played in-game.
- 2026-12-07 07:01 PR #2884 is merged into master; moved to Agents/Done.
