---
status: running
task: fiery-combat-port (client track)
branch: t3/fiery-combat-feedback
mods: powers, kingdoms
started: 2026-12-08
owns:
  - Powers and Kingdoms client animation/feedback Java and client mixin configs
  - ports/fiery-combat/convert_animations.py and animation/audio/particle assets
  - licenses/fiery-combat client credits and client change notes
---
# Fiery Combat client implementation
Dependency fast-forwarded to 4332aa61cf. Preserving prior converter/assets from t3-62965fd7-dfc149c8b1e38025, originals untouched.

## Integration
Consume FieryCombat.STATE (at,ticks,action) for parry/perfect_parry/clash_win/clash_draw/recoil/stunned/finisher. Need guard-hit and unguarded damage events with damage strength for red edge flash, plus hit material/strength and swing/slam events for ported audio. Guard state via existing Guard.raised / mob shield state; fighting stance via combat mode/NPC fighting state. Client owns timing bar removal.
Will expose a client bridge for Kingdoms through reflection so it stays independent of Powers at compile time. First-person preserved. No combat text. No Inbox status changes.
