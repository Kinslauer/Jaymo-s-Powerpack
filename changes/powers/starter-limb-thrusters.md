# limb thrusters - a new host's scout swarm can fly on its hands and feet
- **Limb thrusters**: until the real Thrusters open, a host who has the scout swarm (a new nanite host, or a Swarm-heritage player born with it) can fly anyway. Double-jump in the air (or pick Limb thrusters on the power wheel) and the forearms, hands, shins and feet come apart into streams of nanite cubes that push you along. No jets of light; the swarm's buzz plays instead.
- **Speeds**: the same as flying as a swarm: cruise about 6.5 blocks a second, boost about 10, climb like the swarm. Let go of everything and you sink slowly (0.04 blocks a tick) instead of hovering.
- **More vulnerable**: you take 1.5x damage while flying on your limbs, mobs can still target you (unlike the swarm), and any single hit of 2 hearts or more (after armor) scatters the streams and drops you.
- **Energy**: 1 to start, 1.5 a second cruising, 3 a second boosting.
- Once the Thrusters open (tenth), the real jets take over and Limb thrusters leaves the wheel.
- Classes: `ThrustRules` (limbs, usable, allowed, limb speeds), `EnergyRules`, `NanoServer` (gate, hit scatter, sounds), nanite `LivingEntityMixin` (1.5x damage), `NanoInput`, `PowerWheel`, `ControlHints`, `ThrustLook`, `ThrustJets`, `LoopSounds`, `VoxelRenderer`/`VoxelSubmit` (the loose limb cubes), `PowerGuide`, lang `nanite.json`.
- Not built locally (no Gradle download here) and not played: the look of the cube streams and their speed are untested.
