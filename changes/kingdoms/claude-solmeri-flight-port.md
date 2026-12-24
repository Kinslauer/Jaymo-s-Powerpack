# Solmeri flight: Viltrumite Flight's throttle, sonic speed and flying through walls
- **Flying by Gravitas now flies like Viltrumite Flight** (ported from baranhan's mod with their written leave; Andy's pick on
  the four-mods page): in the air, Sprint opens a throttle and you cruise where you look, faster and faster; let go and it eases
  back to a hover (WASD where you look, Jump climbs, Sneak sinks). Top speed grows with the plates, from 1.5 blocks a tick at the
  hands to Viltrumite's 9 at the shoulder.
- **Sonic speed**: the air cracks with a boom as you pass 60% throttle, everyone near hears it, and a wind roar rises with speed.
- **Speed lock**: Sneak while cruising holds the throttle; Sneak again lets it go.
- **Take-off**: Sneak and double-tap Jump on the ground to shoot up; the ground round you breaks up and flies (debris drops
  nothing).
- **Through walls**: from 60% throttle on, what's ahead of you is smashed out of the way and you fly on through it, throwing aside
  and hurting anyone in the way. Obsidian-hard blocks, bedrock and storm-proof blocks stop you, as the ground does at any speed:
  you drop to a hover. Breaking shares the disasters' block budget (at most 160 blocks a tick per flyer).
- The short flights before the plates reach the forearm, the double-tapped Jump in the air, and everything else about Gravitas
  are as before. Cruising skips the server's "moved too quickly" check.
- Code: `SolmeriFlight` (throttle sync, take-off, the drill, the boom), `GravitasClient` (rewritten), `SolmeriSteering` (turning at
  speed), `PlayerFlightGhostMixin`, `ValorFlightMixin#solmeriCruise`, `GravitasPlayers#takeoff`, `BlockBudget.Of.FLIGHT`; three sounds
  under `sounds/solmeri_flight/`. Permission and credit: `licenses/viltrumite/PERMISSION.md`.
- Not yet: Viltrumite Flight's poses, the sonic boom's ring, camera shake and speed blur (next PR). Built by CI; not played.
