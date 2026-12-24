# weather fronts only: rain falls only under moving storm cells
- **No more rain everywhere at once** (Andy's pick on the four-mods page, from BetterWeather Renewed's local weather): in the
  Overworld, rain, snow and thunder now fall only under the drifting storm cells. A clear sky overhead means no rain
  nearby, and the sky, rain sound and Particle Rain follow the cells alone. Vanilla's thunder no longer strikes at random
  across the loaded land; only the cells' bolts fall. Snow settles and cauldrons fill only under a cell.
- **Wet spells**: vanilla's weather clock still runs and the seasons still stretch it, but its rain now means a wet spell:
  while it lasts, cells form about sixteen times as often near players (one every couple of minutes until four are about),
  mostly thunderstorms while it thunders. Every cell now forms upwind and drifts in, so rain is seen coming, never out
  of a clear sky. `/weather rain` starts a wet spell.
- Game rule `jaymoskingdoms:weather_fronts` (on by default); off brings vanilla's world-wide rain back beside the cells.
- Code: `Storms#frontsOnly`, wet spells in `Storms#roll`, `StormNet.Sync` carries the rule to clients, `LevelWeatherMixin`,
  new `ServerLevelFrontsMixin` (vanilla lightning in `tickChunk`, snow and cauldrons in `tickPrecipitation`). Game tests:
  `WeatherFrontsTests`.
- Not changed: pack features that ask the world's weather flag (`isRaining`) rather than the rain where they stand, such as
  villagers heading in or some powers' rain bonuses, still follow the wet spell, not the cell overhead. Built by CI; not played.
