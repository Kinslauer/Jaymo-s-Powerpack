# Cleave for Powers

Adapted from [DH1120 / zinkaive, Cleave](https://github.com/zinkaive/Cleave) at 38acb7a. Upstream declares MIT in
gradle.properties. See licenses/cleave/LICENSE.

The first weapon of the rebuilt fight (Andy, 2026-12-25). No NeoForge dependency.

- `assets/jaymospowers/fight/clips/greatsword.json` is Cleave's `third_person.json`, unchanged: fourteen channels a clip
  (the body's twist and lean, the hands' reach, the blade's yaw, lift and roll, the stride...). `fight/anim/BodyClips`
  reads it, `fight/anim/BodyRig` is `GreatswordPlayerRenderer`'s maths on plain parts, so that the server can use it too.
- `fight/Move` and `fight/Swing` keep GreatswordCombatController's first and second strokes: their length, peak,
  recovery, damage, knockback, the press buffer, the chain window and the slowed walk.
- `fight/Style` strings each weapon kind's strokes. Only the greatsword's are Cleave's; the other nine kinds' clips are ours in
  the same format, written by `tools/gen_fight_clips.py`, and each weapon's length is measured off its model by
  `tools/weapon_lengths.py`.
- `fight/BladeSweep` isn't Cleave's: the server lays the same clip on the fighter's body and sweeps the drawn edge
  through body-part boxes, walls and other blades. Cleave's hit box is what's left with `blade_hits` off.
- `client/fight/SwingAnim` and `SwingPose` draw the clips on the player's body, `SwingTrails` the blade's trail; the camera
  kick goes through our ScreenShake.
- `gear/Greatsword`: the item, its models, textures, recipe (heavy core, breeze rod), and its drop and pick-up.

- `fight/Guard` and `fight/GuardStance`: the guard bash (its clip, played as the change it makes from Cleave's own guard so
  that it works from all five of ours; 90 degree cone, 2.5 reach, 0.8 push with a 0.35 floor, lands at tick 9 of 15, 40
  ticks between two) and, for the greatsword's middle guard, Cleave's guard pose. The five stances, and blocking only where
  a blow meets the guarding weapon, are ours.

Not taken yet: the first-person arms (the First-person Model body plays the third-person clips instead), the rising, aerial and plunge strokes, and the enchantments that open them. They come with their own steps.
