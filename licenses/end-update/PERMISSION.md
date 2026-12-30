# The End Update (Vis)

The End Update 1.0.0 (Fabric 26.3), in two versions, from the packs "The-End-Update-Opus-5.6" and "The-End-Update-Fable-5.2". The
jars' own licence field says All-Rights-Reserved, and they name nobody but Vis; the sound files carry no other credit.

Andy (Kinslauer) said on 2026-12-29 of The End Update, after Vis's leave to use Halfblade (`licenses/halfblade/PERMISSION.md`): "we
have the same permissions from vis". He asked for its mechanics and framing for our living planet, and for "the effects and soundtrack"
of the Fable version.

What is taken from it:

- Four pieces of its music, from the Fable version, unchanged but for their names, in
  `kingdoms/src/main/resources/assets/jaymoskingdoms/sounds/music/`: `graveyard` (far_longbone), `city` (far_lastlight), `fight`
  (far_fight) and `final` (far_wakes).
- Twenty-three of its recorded sounds, from the Fable version, unchanged but for their names, in
  `src/main/resources/assets/jaymospowers/sounds/longbone/`: breaths, a stirring, bone groans, knocks and creaks, thuds, rubble and wind.
- Three more, from the Opus version, in the same place: its hand shutting (`close_1`), opening (`open_1`) and flicking (`flick_1`).
- Its screen warp (`warp.fsh`), rewritten as our own post effect `longbone_ripple`.
- The idea of the ground giving by one short drop with a click, and its way of filming something huge (starting and ending in the
  player's own eyes, small people in front of it), and a giant's hand that shelters you and lends a finger in the fight, rewritten on our own cutscene engine as the scene `longbone_wakes`.

None of its models, textures, voices, words or story are used. Vis is credited in
`src/main/resources/assets/jaymospowers/texts/credits.json` and `docs/PackPage-Credits.md`.
