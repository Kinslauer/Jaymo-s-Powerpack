# Kingdoms on Ember's Atlas's map, as on Xaero's
- **Map**: the realms show on Ember's Atlas as they did on Xaero's (Andy: "make the existing few kingdoms show on map like xaero's did"). Each realm's seat is a waypoint named for the realm (with its holder in brackets when another holds it), in the holder's colour, in its own "Realms" group; they're cleared and put back when the realms or the world change. Each realm's border is drawn in the holder's colour on the minimap (into its terrain, so it turns with it) and on the world map. Overworld only; the Cast Out road hides them with the maps.
- `client/EmbersRealms` (fed by `XaeroRealms`), `client/mixin/embersatlas/{EmbersMinimapRealmsMixin,EmbersWorldMapRealmsMixin}` (optional mixin config, hooked where Ember's Atlas draws slime chunks).
- Cost: borders are worked out once per realm change; a few quads per visible border edge when the minimap terrain redraws and each world map frame.
- Built; not played.
