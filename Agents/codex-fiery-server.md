---
status: stalled
task: fiery-combat-port (server track only)
branch: t3-36212397-96228950d459356a
mods: powers, kingdoms
started: 2026-12-08
owns:
  - Powers server combat classes, server mixins, registrations, wounds and finisher hooks
  - Kingdoms PowersCompat, MobCombat, MobParry, MobShields, MobBlocks, FighterPosture
  - changes/powers/fiery-combat-server-mechanics.md
  - changes/kingdoms/fiery-combat-server-mechanics.md
---
# Fiery Combat server implementation
Dependency fast-forwarded to 4332aa61cf. No client ownership. No Inbox status changes.

## Shared API contract (implementation in progress)
- combat.Vulnerable.STATE synced attachment: record State(long until, String by); empty by means everyone, otherwise attacker UUID string. active(LivingEntity), mark(LivingEntity,int,LivingEntity nullable), down(LivingEntity,int).
- combat.FieryCombat.STATE synced attachment: record State(long at, int ticks, String action); actions parry, perfect_parry, clash_win, clash_draw, recoil, stunned, finisher. event(LivingEntity,String,int) publishes. Client may read State for poses/impact frame; no text.
- combat.Grounded.active(LivingEntity) and exempt(LivingEntity) usable on both sides for client jump suppression. begin(LivingEntity,int) starts a swing, end(LivingEntity) releases. Server owns speed modifier and authoritative timing.
- combat.Poise.remaining(LivingEntity), maximum(LivingEntity), hit(LivingEntity,LivingEntity,boolean parry) shared existing-posture replacement, no HUD.
- Beast hooks: FieryCombat.event + Grounded.begin are generic LivingEntity APIs; generic melee damage path covers beast clashes and poise. Dedicated beast animation track can read events without humanoid PAL.
- Kingdoms calls these via PowersCompat reflection; no hard Powers dependency.

Will update this note if verified APIs require contract changes. Existing Guard.PARRIED remains intact. Client track owns timing bar removal client-side; server showPower will publish no timing bar state.

## Notes
- 2026-12-08 05:46 No sign of work for 30 min: marked stalled (whoever ran it stopped).
