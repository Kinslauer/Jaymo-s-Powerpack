---
status: in-review
task: Three Sovereign forms for Arsenal
branch: codex/arsenal-sovereigns
pr: 4590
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
Local 69edec7d29 supersedes the earlier unlock description. Infernal on the Nether route before ascension, Void after ascension, Convergence after ascension and final rank with both routes. Direct damage per weapon 3/4/5 respectively. End gateway shader on Void wings and chest, also Convergence limbs and armor. Low-end keeps the painted fallback. Build and JAR verified. 54 offline views used a diagnostic fill on captured Java panels. Isolated ability tests passed. No in-game shader or performance check.
Draft PR https://github.com/Kinslauer/Jaymo-s-Powerpack/pull/4590 against master, head 531ecfee6f. Merged Overdrive, Flourish upkeep, Luce and Demolition. Convergence now wears blue-black End plate with teal edges, paired pauldrons, chestplate, plated spine, leggings and greaves. Both wings use the End sky. All 18 final offline views have a connected silhouette. Shader motion and combat poses still need in-game review.
PR #4590 head 6d87635804. Wing count now 2/2/6, close fold at rest, larger Convergence spread, animated void crown. Powers build and packaged textures verified. Xanu named in Reef-Invasion-Plan.md. His projected wings use the player crown rig at the boss scale for comparison only.
PR #4590 head 295c200300 supersedes the earlier wing projection. Xanu now uses the Black Reef v2 body, white locks, ember and rally wing geometry adapted from king2.py. Chose the existing frenzy threshold to reveal wings. No combat changes. Offline masks measured 15/9/9 block Sovereign spans, unchanged folds. Check animation, shader and frenzy in game.

PR #4590 merged 2026-12-31. The follow-up on the wings and Xanu's hair (draft #4602, plus an unfinished rework) is in [[Wing and Xanu model handoff]].
