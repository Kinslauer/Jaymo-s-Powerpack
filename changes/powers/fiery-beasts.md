# Fiery Combat beasts - wind-up, flinch, stun, knockdown and real-animal answers
- **Every beast that fights** (anything not built like a person, from any mod) now shows its end of the Fiery Combat
  port, from code (Andy picked code poses on every beast; no new models, no hand clips):
  - **Wind-up:** through its existing attack tell a small beast crouches low and draws back, a big four-legged one
    (1.2+ wide or 1.6+ tall) rears, a bug lifts its front, a flier pulls up, a slime squashes; in the last 3 ticks it
    snaps forward into the blow. Red tells go deeper. Attack timing is unchanged.
  - **Hard hits** (15% of its health, at least 4) rock the whole body back; parts still flinch as before. No new beast block.
  - **Parried:** head thrown back, a step back. **Stunned:** head low, swaying and shaking, legs unsteady.
  - **After a parry or stun, a real animal's answer** (then it comes again, and throws no blow meanwhile): smaller
    beasts flatten and back off facing you (24 ticks), big ones rear and hold their ground (18), bugs skitter back
    with a hop (12), fliers veer up and away (16).
  - **Knocked down** (open to everyone: air-combo slams, wall bangs, sprawls): lies in one of its own downed poses,
    kicking and pushing to rise the whole time, gets up as the opening ends; it holds still and can't attack.
- Whole-body moves work on any model (vanilla, Mo' Creatures ports, Blockbench, GeckoLib); vanilla-rigged models also
  move head and legs. Scaled by Reduced motion. No text on screen.
- Classes: `combat/BeastMoments` (synced TELL/REACT, reactions, knocked rule), `client/combat/BeastMomentsClient`,
  `DownedPose`/`DownedBodies` (knocked flag), hooks in `AttackTells`, `FieryCombat`, `FieryFeedback`.
- Built (compileJava + compileClientJava); not played. Kingdoms' own move-animated creatures that attack without an
  attack tell get the reactions and knockdown but no wind-up body tell.
