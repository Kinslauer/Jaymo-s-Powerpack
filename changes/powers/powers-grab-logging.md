# grab logging in the grapple - [grab] powers: lines for a mob that vanishes from your hands
- **Nothing changes in play.** Kitchen's grab logging never ran with Powers installed (the pack uses Powers' grapple),
  so last night's vanishes left no grab lines. The grapple now writes `[grab] powers:` lines (logger
  `jaymospowers-grab`).
- `Seize.take` logs who grabs what, both positions and whether it was already limp, then whether it ended up held limp
  or upright and how far it moved; `Seize.tick` logs a miss (and why), a wriggle free, a hold that can't go on (holder or
  mob gone, dead, downed, elsewhere) and a mob pulled out of the hands; `Seize.hang` logs a limp mob slipping out, one
  that stops being limp, and an upright mob put more than 1.5 blocks in one tick; `Seize.end` logs where it was let go.
- `KitchenCompat.gripLimp` logs when Kitchen's grip can't be found or throws, instead of failing silently.
- New `GrabLog` holds the logger and the formatting.
- Built by the PR checks; not played.
