# Solid progress bars, give-up warning, /reincarnate
- **Bars**: every hold bar (giving up, bled dry, reviving, getting up, lifting) and every gauge over the hotbar is one
  solid bar that fills smoothly, not three or five pieces filling in turn (Andy: "these segmented bars need to be
  continuous"). Counted squares (chops, tugs) and contests are unchanged. `client.hud.HudBars`.
- **/reincarnate [player]** (ops, and the single-player owner, as /unlockall): ends the character for good whatever the
  rolls: the black, the death screen's Reincarnate, then the wipe and a new life. Works down, carried or left for dead;
  not on one already being made anew or in Limbo. /deadcharacters shows it as "ended by /reincarnate". `Reincarnate`.
- A giving-up or bleed-out death that something refuses outright is now logged with who it was credited to. `Downed.finish`.
- Built; not played.
