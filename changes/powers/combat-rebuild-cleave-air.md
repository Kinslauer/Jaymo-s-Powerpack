# combat rebuild, step 7 - the air game: launch, air slash, enemy step and plunge slam
- Brings Cleave's air moves (`fight/AirFight`, `client/fight/AirFightClient`, `client/fight/EnemyStepClient`) onto the
  rebuilt fight core across all ten weapon kinds (`Style`), with Cleave's own clips for the greatsword and generated
  clips (`tools/gen_fight_clips.py`) for the other nine styles.
- **Separate switches** in `config/jaymospowers/fight.properties`: `launch`, `air_slash`, `plunge`, `enemy_step`.
- **Launch (`launch`):** Shift + attack on the ground launches struck foes upward (with Kitchen ragdoll throws when
  present). Open to everyone (no Wind Burst gating); with any kind of flight or double jump (`AirFight.canFollow`), you
  rise alongside the foe without overshooting past it and keep launched foes spaced 2.4–3.0 blocks in front.
- **Air slash (`air_slash`):** Mid-air click (requires flight or double jump) chains two aerial strokes with 0.1×
  gravity (easing back over 6 ticks), 0.2× incoming knockback, repeat juggle lifts, and an apex hang.
- **Enemy step (`enemy_step`):** Mid-air Jump (requires flight or double jump) near a launched/juggled foe kicks off it
  without spending your double jump or steam jet, dipping the foe and resetting its juggle count.
- **Plunge (`plunge`):** Shift + attack in mid-air (requires flight or double jump) hangs 11 ticks, dives at −0.9 to
  −1.2 dragging foes in front and everyone in the combo down, lands in a 5.5-block shockwave (+20% damage per block
  fallen up to +100%, plus per-juggle bonus and ragdoll throws), spares fall damage when it lands a hit, and recovers
  over 32 ticks.
- **Guards in the air:** holding guard drops automatically when airborne and cannot be raised mid-air (`Guard`).
- Game tests: `fight/AirFightTests` (5 tests covering all parts, non-greatsword styles, guard drop, and each switch off).
