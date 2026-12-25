# combat rebuild, step 0 - the old fight out, Better Combat dropped
- Andy (2026-12-25): "COMBAT IS ALL DISJOINTED ... can we rebuild it ground up? do every feature works standalone?" The
  old fight comes out whole so the new one can be built from nothing on one core, each feature a module with its own
  on/off. Until the new core lands (step 1: real blade hits and clashes, Cleave's animations, the greatsword), **fighting
  is vanilla's**: a click is vanilla's swing and hit.
- **Out**: the strings, steering and the Within editor; guards, guard lines, blocks, parries, ripostes and the guard key's
  weapon guard; clashes, binds, feints, master strikes; dodges, rolls, dashes and the backdash; hit stop, hit weight,
  stagger, posture and poise pips; flourish; boxing styles and their moves (the fist gear and Crushing stay); grapples;
  executions, takedowns, finishers and the execution camera (downed stays till its own step); the air combo, falling
  attacks and the enemy step; the swing arcs; the Within's dummies, rack, shadow and foes (the Within itself stays);
  the powers' takedowns, executions and string move sets (Web, Chrono, Z Fighter, Ape, bayonet clashes).
- **Better Combat** leaves the pack (Andy: "Drop it, keep the animation library"); the profile removes it on update.
  Player Animation Library stays. Its 285 weapon files went with it; the warhammer's smash is WeaponMod's own again.
- **Kept**: combat mode, now the first module of the new fight (`fight/FightMode`, client `fight/FightModeClient`: Caps
  Lock, a hit, the wheel's slot, Tab to end it), switched off in `config/jaymospowers/fight.properties` (`combat_mode`);
  the items the old code registered (netherite shield and its renderer, the bronze round shield's renderer, the fist
  gear and the Crushing enchantment: `boxing/BoxingKit`, `gear/shield/NetheriteShield`); how armour meets a cut, thrust or
  blunt blow (`gear/ArmourCover`, `gear/ArmourDeflect`); weapon kinds and how each is carried (`gear/WeaponKind.carry`);
  the wound sounds (`core/wounds/WoundSounds`) and practice wasters (`core/wounds/Wasters`); the skill bar's power keys
  (`core/BarKeys`); and F for the powers' own guards and counters (`client/fight/GuardKeyClient`, combat mode only).
- **Not the fight, so kept (moved out of the old package)**: silver burning what silver burns and the steel edge, hot
  blades searing wounds, which hits are cold (`core/damage/SilverSear`, `FireSear`, `ColdHits`; Kingdoms' hunters and
  damage kinds point at the new names), who you're fighting for the swarm, back legs and octo arms (`core/damage/Foes`),
  husks buried in desert sand and mobs slowed by what they carry (`core/mobs/HuskBurrow`, `HeavyLoad`). The zombie lunge
  waits for the NPC step.
- The powers' guards (Darktide, Z Fighter, Arsenal) and string-driven moves are inert until the guard (step 3) and powers
  (step 10) steps hook them into the new core. Wheel slots for the grip switch, strings, saved stances, weapon inspect
  and execution camera are hidden; the Strings tab, crit punch, boxing blur, cue size and foe health settings are gone.
- Built: Powers and Kingdoms build, all 187 required game tests pass; not played.
