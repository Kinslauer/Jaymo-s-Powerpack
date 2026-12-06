# The server starts again with TaCZ Overhaul in the pack
- **Fix:** the dedicated server crashed on start ("AbsoluteSpeedStatRev12Mixin FAILED during APPLY") since TaCZ
  Overhaul joined the pack. TaCZ: Refabricated marks `AmmoSpeedModifier.getPropertyDiagramsData` (the attachment stat
  bars) client-only, so a dedicated server doesn't have it, and the required hook into it stopped the server. The hook
  is now a client mixin (`taczoverhaul.mixins.json`); the bullet speed itself (`AbsoluteSpeedShotRev12Mixin`) stays common.
- Every other common TaCZ Overhaul mixin was checked against TaCZ: Refabricated's jar for client-only targets: none.
- Built; the server start is checked by the next Deck deploy.
