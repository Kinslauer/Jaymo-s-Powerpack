# Arsenal rework 2: Powers tab on ] wheel and Z Travel wheel

- **Powers tab on the `]` wheel:** `ActionWheelScreen` now has **Actions** and **Powers** tabs (switchable with Tab, mouse wheel, or clicking the headers). For Arsenal users, the Powers tab holds **Places** (Standing Portals menu), **Mark here**, and **Surface** (`ArsenalSurface`), taking travel and portal utilities completely off combat keys (`Sneak + R` stays Pin Weapon only, `Sneak + G` is freed, `Sprint + G` stays removed).
- **Hold `Z` Travel wheel:** `Tap Z` still toggles the Pocket Dimension (with `Sneak + Z` flipping Emberborn Nether rifts as before, and Void Arsenal's Footwork `Z` Vanish passing straight through), while `Hold Z` opens `ArsenalTravelScreen` with Pocket Dimension, Places, Mark here, Surface, and the Emberborn Nether/Pocket flip when escaped.
- **Click-to-pick Places menu:** `ArsenalPlacesScreen` now opens as a click-to-pick radial with a **Mark here** slice on the Marks tab and clickable Marks / Recent headers.
- **Networking & sync:** Added `ArsenalTravel` serverbound payload for Pocket, Mark here, Surface, and Emberborn flip, and synced `ArsenalEmber.ESCAPED` and `NETHER_MODE` to the owner.
- **Not tested in-game:** Built with `./gradlew.bat build --no-daemon` and verified with `python tools/pr_checks.py`; not played in-game.
