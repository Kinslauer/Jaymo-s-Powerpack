# Perfect dodges pay back stamina, and an optional health bar for the locked foe

From the INFERNO devlogs Andy shared (melee, magic casting, dual wielding), ideas only.
- **The foe you're locked on to** can show their name and health (off by default; Settings page, HUD, "Locked foe's
  health") at the top of the screen, over their posture bar
  (`PostureBar`). What a blow just took stays pale for a moment, then drains; a killing blow empties the bar before it
  goes. A foe with a boss bar keeps to that one. The posture bar is now
  in the HUD's top zone, so it no longer lies over boss bars or the awareness eye, and `/hudmove` can move it.
- **A perfect dodge gives back the stamina it cost** (`Dodge.payBack`), as well as readying the dodge counter. What came
  back glows gold on the stamina bar.
- **The stamina bar** leaves a pale trail for what a dodge or a blow just took (`FeathersHud`).

Not tested in game.
