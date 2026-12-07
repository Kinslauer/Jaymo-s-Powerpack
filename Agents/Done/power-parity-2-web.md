---
status: done
task: power-parity-2-web
branch: claude/power-parity-2-web
with: t3-code
pr: 2885
mods: powers
versions: 
started: 2026-12-07
owns:
  - src/main/java/com/jaymospowers/power/web/WebPower.java
  - src/main/java/com/jaymospowers/power/web/WebShooters.java
  - src/main/java/com/jaymospowers/power/web/WebZipStrike.java
  - src/main/java/com/jaymospowers/power/web/WebAscension.java
  - src/main/java/com/jaymospowers/power/web/WebSymbiote.java
  - src/main/java/com/jaymospowers/power/web/WebLead.java
  - src/main/java/com/jaymospowers/power/web/WebMorph.java
  - src/client/java/com/jaymospowers/client/power/web/WebSymbioteClient.java
  - src/main/resources/assets/jaymospowers/lang/parts/web.json
  - changes/powers/claude-power-parity-2-web.md
---
# Power parity 2: Web Slinger

**Task:** Implement Web Slinger's 4 power-parity combat upgrades: Flourish cooldown haste and shooter fluid savings (`web-payout`), `C` entity zip-kick with stagger and airborne jump-cancel plus symbiote corruption for all strains except Anti (`web-zipkick`), `Sneak + B` upward yank juggle with hit air-hold and manual midair `B` upkeep (`web-juggle`), and tap-to-cycle symbiote weapon arms mid-string (`web-arms`).

## Plan
- `web-payout`: Implement `WebPower.flourish(player, tier)` to hasten Zip and Yank cooldowns each second, and add per-tier fluid-saving chance in `WebShooters.fire`.
- `web-zipkick`: Route `C` (`WebPower.onUltimate`) to `WebZipStrike` on any living target (lock-on or aimed) with stagger, airborne rebound, and jump-cancel readiness; wire `Fate.corrupt` for all non-Anti (`WHITE`) symbiote strains in `WebSymbiote` and `Fate.purify` on Anti purification.
- `web-juggle`: Route `Sneak + B` to `WebLead.yankUp` to launch foes upward into air-juggle, hold juggled foes up briefly on hit via `ServerLivingEntityEvents.AFTER_DAMAGE` (no automatic pull-back), and use manual midair `B` (`WebLead.yankToAir`) to yank them back up to you.
- `web-arms`: Add `WebMorph.CycleArm` packet and `SELECTED_ARM` attachment to cycle Blade (`SCYTHE`), Hammer (`HAMMER`), Whip (`WHIP`), and Claws (`HOOK`) on a quick tap of `X` in suit/Living Armor, calling `SwapString.modeChanged(player)` to keep the combo string.

## Notes
- Branched cleanly from `origin/master` (has `power-parity-0-shared`).
- Zero file overlap with `avatar-addon-2` or `power-parity-1-zfighter`.

## Done
- Opened PR #2885 (`https://github.com/Kinslauer/Jaymo-s-Powerpack/pull/2885`).
- Built Powers cleanly with `./gradlew.bat build --no-daemon` and passed `python tools/pr_checks.py`.
- Not yet played in-game.
- 2026-12-07 07:01 PR #2885 is merged into master; moved to Agents/Done.
