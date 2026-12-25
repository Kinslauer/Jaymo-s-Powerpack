# Cleave for Powers

Adapted from [DH1120 / zinkaive, Cleave](https://github.com/zinkaive/Cleave) at 38acb7a. Upstream declares MIT in
gradle.properties. See licenses/cleave/LICENSE.

The first weapon of the rebuilt fight (Andy, 2026-12-25). No NeoForge dependency.

- `assets/jaymospowers/fight/clips/greatsword.json` is Cleave's `third_person.json`, unchanged: fourteen channels a clip
  (the body's twist and lean, the hands' reach, the blade's yaw, lift and roll, the stride...). `fight/anim/BodyClips`
  reads it, `fight/anim/BodyRig` is `GreatswordPlayerRenderer`'s maths on plain parts, so that the server can use it too.
- `fight/Move` and `fight/Swing` keep GreatswordCombatController's first and second strokes: their length, peak,
  recovery, damage, knockback, the press buffer, the chain window and the slowed walk.
- `fight/BladeSweep` isn't Cleave's: the server lays the same clip on the fighter's body and sweeps the drawn edge
  through body-part boxes, walls and other blades. Cleave's hit box is what's left with `blade_hits` off.
- `client/fight/SwingAnim` and `SwingPose` draw the clips on the player's body, `SwingTrails` the blade's trail; the camera
  kick goes through our ScreenShake.
- `gear/Greatsword`: the item, its models, textures, recipe (heavy core, breeze rod), and its drop and pick-up.

- `fight/AirFight` and `client/fight/AirFightClient` adapt `RisingMotion`, `AerialMotion` and `PlungeMotion` onto the
  new core (`air_combat` in `fight.properties`), using the `rising_attack`, `aerial_attack`, `aerial_attack_combo`,
  `plunge` and `plunge_recovery` clips already in `greatsword.json`. Rising is open to everyone (no Wind Burst gating),
  while air follow-ups (rising with the launch, aerial slashes and plunge slam) require any kind of flight or double
  jump (Andy, 2026-12-25).

Not taken yet: the first-person arms (the First-person Model body plays the third-person clips instead), and the guard
and guard bash (handled in step 3).
