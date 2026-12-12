---
status: done
task: power-parity-3-cryo
branch: claude/project-thread-6syksk
with: claude-cloud-thread
pr: 2959
mods: powers
versions: 
started: 2026-12-07
owns:
  - src/main/java/com/jaymospowers/power/cryo/CryoPower.java
  - src/main/java/com/jaymospowers/power/cryo/CryoBlade.java
  - src/main/java/com/jaymospowers/power/cryo/CryoSlideKick.java
  - src/main/java/com/jaymospowers/power/cryo/CryoShatter.java
  - src/main/java/com/jaymospowers/power/cryo/CryoFlashFreeze.java
  - src/main/java/com/jaymospowers/power/cryo/CryoBreath.java
  - src/main/java/com/jaymospowers/power/cryo/CryoShards.java
  - src/main/java/com/jaymospowers/power/cryo/CryoFrostbite.java
  - src/main/java/com/jaymospowers/power/cryo/CryoMoves.java
  - src/main/java/com/jaymospowers/power/cryo/CryoNet.java
  - src/client/java/com/jaymospowers/client/power/cryo/CryoPowerClient.java
  - src/client/java/com/jaymospowers/client/power/cryo/CryoSlideClient.java
  - src/main/resources/assets/jaymospowers/items/cryo_ice_blade.json
  - src/main/resources/assets/jaymospowers/items/cryo_ice_dagger.json
  - src/main/resources/assets/jaymospowers/models/item/cryo_ice_blade.json
  - src/main/resources/assets/jaymospowers/models/item/cryo_ice_dagger.json
  - src/main/resources/assets/jaymospowers/textures/item/cryo_ice_blade.png
  - src/main/resources/assets/jaymospowers/textures/item/cryo_ice_dagger.png
  - src/main/resources/data/jaymospowers/weapon_attributes/cryo_ice_blade.json
  - src/main/resources/data/jaymospowers/weapon_attributes/cryo_ice_dagger.json
  - src/main/resources/assets/jaymospowers/lang/parts/cryo.json
  - changes/powers/claude-power-parity-3-cryo.md
---
# Power parity 3: Cryokinesis

**Task:** Implement Cryokinesis' 4 power-parity combat upgrades: Flourish payout for longer freezes and faster Ice Slide (`cryo-payout`), empty-hand guard Ice Blade scaling with Mastery that melts 15s after last use and melts into an Ice Dagger 8–10s after being dropped then vanishes 3s later (`cryo-blade`), `V` at lock-on target laying a `CryoSlide` ice lane for a knockdown sliding kick (`cryo-slidekick`), and combo finisher AoE ice shatter on Flash-Frozen foes that staggers bosses (`cryo-shatter`).

## Plan
- `cryo-payout`: Override `CryoPower.flourish(player, tier)` to drive `freezeScale` (Flash Freeze, Frost Breath, Ice Shards, Frostbite) and `slideSpeedScale` (used by `CryoSlideClient` and `CryoSlideKick`).
- `cryo-blade`: Add `CryoBlade` (`cryo_ice_blade` + `cryo_ice_dagger`), drawn on empty-hand guard (`F` via `CryoNet.DrawBlade` and `GuardKey` fallback), scaling with `Mastery.unlocked`/`Mastery.rank`, melting 15s after last use, and when dropped as an `ItemEntity` melting into an Ice Dagger after 8–10s then vanishing after 3s.
- `cryo-slidekick`: Add `CryoSlideKick` triggered on `V` when locked onto a foe (`LockOn.target`), laying a `CryoSlide` lane and skating into a knockdown sliding kick (`Tripped.knockDown` / `Stagger.stagger`).
- `cryo-shatter`: Add `CryoShatter` listening for combo finishers (`ComboClashCompat.blowNumber` 4th hit or `ComboClashCompat.held`) on `CryoFlashFreeze.jailed` foes to shatter the shell in an AoE shard burst and stagger bosses.

## Notes
- Branched cleanly from `origin/master` (`claude/power-parity-3-cryo`).
- Zero file overlap with `avatar-addon-2`, `power-parity-2-web`, or `arsenal-rework-2`.

## Done
In progress.
- 2026-12-07 07:01 No sign of work for 30 min: marked stalled (whoever ran it stopped).
- 2026-12-09 Taken over by a Claude cloud thread (fresh build to Andy's card answers, see Decisions 2026-12-09); PR #2959 opened, gradlew build + pr_checks pass, not played.
- 2026-12-09 04:25 PR #2959 is merged into master; moved to Agents/Done.
