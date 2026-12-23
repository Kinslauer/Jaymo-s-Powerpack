# Traveller's journal map page shows Ember's Atlas's map
- **Journal**: with Ember's Atlas installed, the journal's map page draws its map (in your chosen style, Antique by default, with its markers and what's about) in the page's map box, the way it showed Xaero's minimap before, with where you stand beside it. The +/- buttons and the mouse wheel zoom it through Ember's Atlas's four steps, and "World map" opens Ember's Atlas's world map. It's everyone's, like the world map: only the Cast Out road (no world map allowed) leaves the page bare. Your HUD minimap settings aren't changed by it.
- HudZones gets reserveRail (same in all three copies), so the top-left rail can sit under Ember's Atlas's minimap.
- `client/{EmbersJournalMap,JournalScreen}`, `client/hud/HudZones`; compiled against Ember's Atlas 1.2.1 (compileOnly).
- Built; not played.
