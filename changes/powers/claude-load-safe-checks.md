# Chapel and ancient city checks no longer wait on land being made
The Z-Fighter chapel's check of whether you're inside one, and the web symbiote's memory of reaching an ancient city,
now read only land that's already made and loaded, so they never make the server wait on chunks still being generated.
- Classes: `power.zfighter.ZFighterChapel`, `power.web.WebSymbioteMemory` (both through `core.Loaded.structureWithPieceAt`).
- Built; not played.
