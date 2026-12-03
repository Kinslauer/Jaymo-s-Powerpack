# Lithostitched's structure check no longer loads land on the server thread
- **Server freezes**: Lithostitched checks every 5 ticks which structure each player stands in (structure music, fog
  and such) and loaded the chunks holding those structures' starts on the server thread. With world gen busy that
  waited past the 60 s watchdog and crashed the Deck server (2026-12-02 22:42). It now reads only land already made
  and loaded; a structure whose start chunk isn't loaded counts as none until it loads.
- New `StructureAttributeTickMixin` (Lithostitched compat, @Pseudo) and `core/Loaded.structureWithPieceAt`.
- Built; not played. Lithostitched isn't in the dev game, so the mixin is checked on the server after deploy.
