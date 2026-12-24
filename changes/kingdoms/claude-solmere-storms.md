# Weather: storms on Solmere
- **Solmere has its own storms** (Andy's pick on the four-mods page): rain cells and thunderstorms form upwind of whoever is on
  Solmere about as often as in the Overworld, drift on the same wind, rain only under themselves and strike lightning there.
  The rain veils under far storms and the fog inside a storm's cloud work there too. No supercells, tornadoes or dust devils on
  Solmere.
- Solmere no longer rains whenever the Overworld does: its storm cells are all its weather.
- Code: `Storms` (`SOLMERE_SERVER`, `stormy`, `cells`, `tickSolmere`), `LevelWeatherMixin`, `StormsClient` (the cells held
  are dropped on a change of world), `RainVeils`, `CloudFog`. Built by CI; not played.
