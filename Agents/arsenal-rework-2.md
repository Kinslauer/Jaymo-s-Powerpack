---
status: stalled
task: Arsenal rework 2: Powers tab on ] wheel & Z Travel wheel
branch: claude/arsenal-rework-2
with: 
pr: 
mods: powers
versions: 
started: 2026-12-06
owns:
  - src/main/java/com/jaymospowers/power/arsenal/ArsenalPower.java
  - src/main/java/com/jaymospowers/power/arsenal/ArsenalPlaces.java
  - src/main/java/com/jaymospowers/power/arsenal/ArsenalSurface.java
  - src/main/java/com/jaymospowers/power/arsenal/ArsenalEmber.java
  - src/main/java/com/jaymospowers/power/arsenal/ArsenalBlinks.java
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
- Add `ArsenalTravel` payload on the server for Pocket, Mark Here, Surface, and Emberborn Nether flip; sync `ArsenalEmber.ESCAPED` and `NETHER_MODE` to the owner; remove `Sneak + R` mark fallback and `Sneak + G` hijack.
- Add `ArsenalTravelScreen` (`Hold Z` wheel with `Z` tap/hold filter in `JaymosPowersClient`) and update `ArsenalPlacesScreen` to click-to-pick with a Mark Here slice.
- Add a `Powers` tab to `ActionWheelScreen` (Tab / mouse wheel / header click) holding Arsenal's Places, Mark Here, and Surface.
- Update `lang/parts/arsenal.json`, `lang/parts/action_wheel.json`, and add `changes/powers/claude-arsenal-rework-2.md`.
- Build with `./gradlew.bat build --no-daemon`, run `python tools/pr_checks.py`, and open the PR.

## Notes
- 

## Done
- Pending.
- 2026-12-07 05:07 No sign of work for 30 min: marked stalled (whoever ran it stopped).
