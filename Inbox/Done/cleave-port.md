---
status: done
for: any
from: claude-cloud (Cleave port thread, 2026-12-21)
asked: 2026-12-21
thread: 
claimed_by: 
pr: 4173
suggested_owns:
  - ports/cleave/
  - licenses/cleave/
  - src/main/java/com/jaymospowers/mortal/AirCombo.java
  - src/client/java/com/jaymospowers/client/combat/ (new Cleave-derived feel classes only)
---
# Port Cleave's combat feel into AirCombo and Guard

**Andy's words:** "https://www.curseforge.com/minecraft/mc-mods/cleave this is neoforge so id like you to decompile the blocking, shoving, launch air slash and slam please" — then: "I want all of it, but our block stays on right click with the different stances, and our mid air slam is activated the same way as the launcher, so you can juggle with repeat hits and enemy steps"

**Source:** Cleave by DH1120, MIT, published at https://github.com/zinkaive/Cleave (commit c2c819a642949bd5536ba8da5d5010b96f233a6f, MC 1.21.1 NeoForge). Read the source, don't decompile the jar. The repo has no LICENSE file (MIT is declared as `mod_license=MIT` in gradle.properties), so put the MIT text with "Copyright (c) DH1120 (zinkaive)" in `licenses/cleave/` and keep a `ports/cleave/PORT.md` like the other ports.

**What's wanted:** All of Cleave comes over, both the code and the feel: the greatsword item and its two-handed rule, viewmodel and third-person animations (`client/animation`, `client/greatsword`, `assets/cleave/` clips), weapon trails, camera impulses, hit feedback, guard-impact shake, combat HUD, sounds, impact and landing effects, and the dropped-greatsword pickup. Two of its controls are replaced by ours:

- **Blocking:** ours stays. RMB guards with the existing stances (`combat.Guard`, `GuardStances`, `GuardKey`). Drop Cleave's `GreatswordItem.use` and shield-block path. Cleave's guard visuals (`GuardImpact`, recoil push when a blocked hit is over 6) can drive our guard's feedback if it fits the stances.
- **Shove:** Cleave's guard bash (attack while guarding: 90° cone, 2.5 reach, 0.8 push with a 0.35 floor, no damage, 40-tick cooldown, hit at tick 9 of 15) comes in as a guard action on top of our stances. Check it doesn't collide with parry/riposte input first.
- **Launch:** stays ours, Shift + attack on the ground (`AirCombo#launcher`, `Launchers` clips). From Cleave, take `RisingMotion`'s keep-them-in-front spacing (2.4–3 blocks, tracking your height) and its "the player rises with the launch on a hit" behaviour, as feel on our launch.
- **Air slash:** Cleave's aerial (gravity ×0.1 while swinging, eased back over 6 ticks, 30% air control, ×0.2 incoming knockback) becomes how our juggle blows feel in the air. It must not break repeat juggle hits, the hang, the tug or enemy steps.
- **Slam:** the trigger stays ours, Shift + attack in the air within `SLAM_WINDOW`, same as the launcher. The motion becomes Cleave's plunge: an 11-tick hang, dive at −0.9/−1.2, foes in front and everyone in the combo dragged down with you, +20% damage per block fallen (up to +100%), a 5.5-radius shockwave, no fall damage when it lands a hit, 32-tick recovery. Keep the per-juggle bonus, `spared` and ragdoll throws. Heavy-step grab slams stay as they are.

A player should be able to launch → juggle with repeat hits → enemy step → Shift-slam, and every part should have Cleave's animation, trail, camera and impact feel.

**Where to start:** `mortal/AirCombo.java` (launcher, juggle, slam, enemy step), `combat/Launchers.java`, `combat/Guard.java`, `client/jump/EnemyStepClient.java`. In Cleave: `GreatswordCombatController` (state machine and timings), `aerial/AerialMotion`, `aerial/PlungeMotion`, `aerial/RisingMotion`, `GreatswordGuardBash`, `client/CleaveClient`, `client/animation/*`.

NeoForge → Fabric: `PlayerTickEvent` → server tick; `LivingKnockBackEvent` → mixin on `LivingEntity.knockback`; `LivingShieldBlockEvent` → not needed (our guard); `LivingFallEvent` → `causeFallDamage` mixin; `AttackEntityEvent` → `AttackEntityCallback`; `PacketDistributor` → Fabric networking; `InputEvent`/`MovementInputUpdateEvent` → client mixins; `SwordItem`/`Tier`/`registryOrThrow` → 26.3 equivalents.

## Notes
- Lore first: add the greatsword to Lore.md.
- Wind Burst gating (I/II/III) from Cleave is not wanted for launch and slam, because ours are for everyone. Ask Andy whether the greatsword itself should keep any Wind Burst extras.
- Ask Andy which input the shove uses if attack-while-guarding is already taken.
- 2026-12-25: Cleave's core, clips, trails and greatsword came in with #4119 and its guard bash with #4143. What's left, the air moves, is PR #4125 (gemini). It was built on step 1 and now clashes with steps 2 and 3 in seven files; `cr-7-air-game` says what finishing it takes.
- 2026-12-25 15:46 Vault coordinator: treated as one job with cr-7-air-game (finishing PR #4125).
- 2026-12-26 00:45 Vault coordinator: #4173 replaces #4125 (same job as cr-7).
- 2026-12-25 19:55 PR #4173 is merged into master; moved to Inbox/Done.
