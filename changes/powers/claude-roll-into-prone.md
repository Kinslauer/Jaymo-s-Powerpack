# A held roll slides straight onto the belly, MGSV-style
- **Andy: "Fix the easing from roll into prone"**, with Metal Gear Solid V's prone animations as the reference. He picked
  "A": hold Left Alt through the whole long roll and the roll carries straight on into prone as it ends. There's no stop
  in a crouch any more (it used to come up into a crouch and go down only at a 26-tick hold). Let go during the roll and
  it finishes and you stand, as before. The same goes for a landing roll held long, and for Combo Clash's dash held into
  our long roll.
- **The slide** (`ProneTransition`, used whenever someone goes prone within 3 ticks of a dodge's roll, so other players
  see it too). It takes 10 ticks. Coming out of the roll there's a short dip, then the body pitches forward over the
  roll's way in one go, fastest at first, and lies flat by 70% of the way. The arms are thrown forward over the head to
  catch it and only then come in to plant under the shoulders. The legs trail a little lifted behind and settle last. The
  roll's momentum carries on: you're pushed along the roll's way as you go down (`Dodge.PRONE_SLIDE_SPEED`, 0.2
  blocks/tick), and the ground's friction slows it.
- **First person:** the view follows the head down the slide from the roll's low eye height (`ProneCameraMixin`, through
  `ProneTransition.eyeHeight`), instead of standing up into a crouch first.
- The roll still opens out of its tuck over its last part before the slide starts. A leap's dive is unchanged: it's
  already flat in the air, so it lands flat.
- The held crouch between the roll and prone is gone (`DodgeClient.crouchHeld`, the Sneak bit it sent through
  `StanceInputMixin`, and `Dodge.PRONE_HOLD_TICKS`). `docs/dodge.md` is updated.
- Built in CI; not played.
