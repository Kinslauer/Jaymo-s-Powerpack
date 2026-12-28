# civilian combat safety, crouch-only stealth HUD, and combat-safe area intros
- **Civilians pause work and flee fights**: villagers witnessing nearby fights (including fights involving players or other villagers) put work aside, drop work scenes, suppress closing-time warnings during combat, and flee while guards and fighters stand firm (`Frights`, `Panics`, `Bloodshed`, `Frontierfolk`, `Jobs`, `WorkScenes`, `Workers`).
- **Top stealth HUD only while crouching**: the awareness eye and stealth meter at the top of the screen now only show in the ring's low stances, matching the stealth ring (`SensesClient`).
- **Combat-safe, deduplicated area cutscenes**: area and boss intros now wait while you are in combat (`PlaceIntros.inCombat`, `BossIntros`), and area intros only play once per 500-block horizontal area, clearing queued discoveries in that area when the intro starts (`PlaceIntros`).
- Built; not played.
