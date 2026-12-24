# Solmeri flight: Viltrumite Flight's poses, sonic boom rings and the view at speed
- **Flying poses** (ported from baranhan's Viltrumite Flight with their written leave): hovering, a Solmeri drifts through its
  three idle loops, fading from one to the next every loop or two, leaning a little into where they drift with the arms and legs
  trailing; using a hand brings back the first loop. Cruising, the body eases into the flying loop and lies along where they look,
  banking into turns. At sonic speed both fists go out ahead; sinking slowly with Sneak in a hover, the arms spread. Every player
  sees these on every flier.
- **Sonic boom rings**: passing 60% throttle leaves three rings of pale light behind the flier, a few blocks apart, swelling out
  to 25 blocks and fading in a little over a second (everyone near sees them).
- **Your view**: it widens with the throttle (halved with every other speed widening), rolls a little into a bank at speed, and
  shakes at the boom and the take-off, with a faint buffet held at sonic speed. Reduced motion drops the roll and the shake.
- Code: `SolmeriPose` (hover idles, cruise lean, bank, sonic fists), `SolmeriRig` (the loops and the bones), `SolmeriRings`,
  `SolmeriView`; mixins `SolmeriPoseRendererMixin`, `SolmeriPoseModelMixin`, `SolmeriViewMixin`, `SolmeriFovMixin`. The loops are
  Viltrumite Flight's own, in `solmeri_flight/poses.json`.
- Not ported: its chase camera, cape physics, take-off ground fissures and speed-blur shader. Built by CI; not played.
