# Wind: Call the Storm
- **Call the Storm** (Andy's pick from Integrated Superheroes' weather control, our own code): in the Tempest mode, Sneak + B
  pulls a real thunderstorm over the spot you aim at, up to 64 blocks off. It comes in half gathered, sits there for two
  minutes without drifting, and rains (or snows, in a cold land) and strikes lightning as any storm does. Three minutes'
  cooldown and a good bite of hunger. It needs open sky over the spot, the Overworld or Solmere, and room in the sky; it does
  nothing without Jaymo's Kingdoms.
- Call Lightning (Stormbound B) now also works under a storm cell's thunder, not only in vanilla's thunderstorms, so it works
  under a storm you called.
- Code: `WindCallStorm`, `WindPower` (Zephyr's key), `WindModes#callLightning`; Kingdoms `Storms#over` now puts the cell in
  the world it's called in. Built by CI; not played.
