---
status: in-review
task: Three Sovereign forms for Arsenal
branch: codex/arsenal-sovereigns
mods: powers
owns:
  - src/main/java/com/jaymospowers/power/arsenal/
  - src/client/java/com/jaymospowers/client/power/arsenal/
  - src/main/resources/assets/jaymospowers/lang/parts/arsenal.json
  - tools/arsenal_sovereign.py
---
# Rift Sovereigns
Built on #4582. Void, Infernal and Convergence.
Local 820c8ec26f on the Riftstrider base, master merged at f8c62b1cbe. Ascended Void Arsenal with Battery unlocked, look up + sneak + X. Emberborn selection controls the active road after escaping. Otherwise use Nether for Infernal, other realms for Void. Repeat high at final rank with a Nether link for 20s Convergence, 90s recharge. X casts Stillpoint, Furnace Fan or Twin Harvest on a shared 8s timer. Sneak + X level to exit.
Powers build, packaged resources and 54 offline views passed before master update. Mock Java tests checked eligibility, cooldowns, transitions and hit effects. No client launch. Live combat, network timing, armor and low-end frame costs still unverified.
