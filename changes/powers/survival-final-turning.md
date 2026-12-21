# Final-death warning on the wake line, shorter battering and knock-outs

- Woken after being left for dead with an injury still open, the line on the black now ends "Fall again before your wounds mend and this life is over." It shows on every wake line while that holds (a carried wake too), and goes once you've mended.
- Battered lasts 5 minutes after getting up, not 10.
- A blow or fire on a downed player knocks them out for 15 seconds, not 30. Mobs keep 30.

Classes: core.wounds.Mortality (FINAL_NEXT, wakeText), Battered (TICKS), Downed (PLAYER_HIT_OUT_TICKS, hitOutTicks), client wounds.DownedHud and CarriedEyes (draw wakeText).

Not tested in game: only built by the PR checks.
