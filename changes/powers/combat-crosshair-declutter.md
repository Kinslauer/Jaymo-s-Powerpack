# Combat mode crosshair cleared: lock dot and arrows only
- **Combat mode, not locked**: nothing in the middle of the screen. The plus crosshair and vanilla's attack bar under it are gone with melee weapons and bare hands (`AimCrosshair.cleared`); a bow, crossbow, trident or gun in hand keeps its aiming crosshair.
- **Combat mode, locked**: only the red lock dot, its four flick arrows (`FlickStanceClient.star`) and the blow warnings (`IncomingBlowsClient`). The region name no longer flashes on a new lock; it shows only when you change region on the same foe with the scroll wheel (`LockOnClient.marker`).
- **Power reticles hidden in combat mode**: Web Slinger's corners, gold diamond and grab mark (`WebPowerClient.renderHud`/`hostHud`), Gravity's lift mark and Resonance's heartbeat ring round the crosshair.
- **Action list**: in combat mode the list beside the crosshair (`ContextHints`) shows only over a downed, tied or knocked-out body, never on a standing foe.
- Kept: the small meters (evasion, dash) and the hold-to-kill/spare fills.
- Known gap: holding a TaCZ gun, or scoping, still draws vanilla's crosshair with its attack bar.
- Built; not played.
