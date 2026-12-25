# combat rebuild: Cleave air moves - rising launch, aerial slash and plunge slam
- Builds on step 1's fight core (`fight/Swing`, `fight/BladeSweep`, `fight/AirFight`) with its own `air_combat` switch
  in `config/jaymospowers/fight.properties`.
- **Rising (launch):** Shift + attack on the ground launches struck foes upward. Open to everyone (no Wind Burst
  enchantment gating); if you have any kind of flight or double jump, you rise with the launch on contact and keep
  launched foes spaced in front of you.
- **Aerial slash & juggle:** click in mid-air (with flight or double jump) chains Cleave's two aerial strokes with
  reduced gravity (easing back over 6 ticks) and reduced incoming knockback, bumping airborne foes back up.
- **Plunge (slam):** Shift + attack in mid-air (with flight or double jump) hangs for 11 ticks, then dives down dragging
  foes in front and launched foes with you, landing in a 5.5-block shockwave (+20% damage per block fallen, up to +100%)
  that spares fall damage when it lands a hit.
- Game tests: `fight/AirFightTests`.
