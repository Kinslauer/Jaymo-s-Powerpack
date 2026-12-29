---
status: done
pr: 4396
task: Wreaths step 9, Xeno-Band as a wearable wrist bauble (put on and take off, half charge and no Ultimates beside a power)
branch: gemini/xeno-band-bauble
mods: powers
started: 2026-12-29
owns:
  - src/main/java/com/jaymospowers/power/xenoform/XenoBandItem.java
  - src/main/java/com/jaymospowers/power/xenoform/XenoBands.java
  - src/main/java/com/jaymospowers/power/xenoform/XenoformPower.java
  - src/gametest/java/com/jaymospowers/power/xenoform/XenoBandBaubleTests.java
---
# Xeno-Band as a wearable wrist bauble (step 9)
- Built off `origin/master` on `gemini/xeno-band-bauble` (`C:/Users/toopo/wt/xeno-band-bauble`) while PRs #4387, #4389 and #4392 stay open.
- Turns the Xeno-Band and Rival Band into `Baubles.Kind.WRIST` baubles you can put on and take off freely, keeping aliens/upgrades/style on the band stack, letting powered players wear one at half charge without Ultimates and returning their own power intact when taken off, while powerless players get full Xenoform.

## Notes
- 2026-12-29 13:38 PR #4396 is merged into master; moved to Agents/Done.
