# Hold Drop to Throw KKP & Thrower skill gating
- Added **Hold Drop to Throw KKP** (`0.2.8`) and **MC Hub KKP** (`0.22.2`) to the pack (`build.gradle`) for hold-Q weapon throwing, thrown block placement, and ranged leads.
- Removed our own hold-Q `ChargedThrow` and `InteracticThrowMixin`, and bumped `PickupPreset` (`v2`) to switch Interactic Renewed's `itemThrowing` off so Q-throws belong cleanly to Hold Drop to Throw KKP.
- Added `WeaponThrowGate`, `HoldDropThrowMixin`, and `HoldDropClientThrowMixin`: general melee weapons require Kingdoms' `Thrower` skill to throw (falling back to a normal drop without it), while spears, knives, daggers, and weapons with their own throw mechanics remain throwable without the skill, and Twin Batons keep their ricochet throw.
- Built (`compileJava`, `compileClientJava`); not played in-game.
