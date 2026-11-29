# Backflip off a back dash, unlocked by Agility; dashes no longer break a combo
- **Backflip**: dodge backwards (Back and Left Alt while locked on, or Alt alone while locked on), then press Jump
  within 6 ticks: you flip over backwards instead of finishing the dash. It's a dodge chained on the dash (the evasion
  window opens again) and costs its own 5 feathers on top of the dash's. Back alone + Alt no longer backflips. It's
  yours at 20 Agility (Kingdoms' attribute); the Backflip perk and having a power still give it.
  `freerun/moves/Acrobatics` (`BACKFLIP_AGILITY`, `BACKFLIP_WINDOW`), `stamina/Dodge.chainOnBackDash`,
  `core/Agility.points`, `client/stamina/DodgeClient`, `client/freerun/moves/AcrobaticsClient`.
- **Dashing mid-combo**: the upright dash no longer takes over the whole body for its 10 ticks. The weapon's stance,
  a parry, Better Combat's swing and Fresh Animations carry on through it; the dash only sets the legs and the lean,
  and the guard arms come up only with empty hands and no swing. The legs ease in from where they were over the first
  ticks. `client/stamina/DodgeRollPose` (`takesOver`, `DASH_LEGS_IN`), `client/PoseTakeover`.
- Built; not played.
