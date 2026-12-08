# Fiery Combat: what it does, and what we take (2026-12-08)

Fiery Combat is a Bedrock add-on by fieryabyss (CurseForge, version 26.50, "All Rights Reserved" on its page). Andy:
"We have been asked by the creator to port the mod, so we have permission." Andy also said: "Combat is slower and so is
movement and it makes the game feel much more grounded." Video: "Mob Combat | Fiery Combat",
https://youtube.com/watch?v=EZkXmbAkJwM (not watched: no way to play video here).

Everything below was read from the add-on Andy uploaded: the behaviour pack's `scripts/main.js` (minified, so the names
are mangled but the numbers and strings are real), its animation, particle and sound files, and its in-game handbook
text. Anything we port carries a credit to fieryabyss (`licenses/`).

## How it works

### Guard
- **Input:** hold Sneak with a weapon in hand. There's no separate block key.
- **Facing:** the attacker (or projectile) must be within **70°** of where you look.
- **What it takes:** damage × (1 − the weapon's guard reduction). Status effect durations from the blow are cut by the
  same share.

  | Weapon | Guard reduction | Impact (poise damage) | Can parry |
  |---|---|---|---|
  | rapier | 40% | 3 | yes |
  | sword | 50% | 2 | yes |
  | gauntlet | 50% | 2 | yes |
  | longsword | 55% | 3 | yes |
  | mace | 55% | 8 | yes |
  | greatsword | 65% | 6 | yes |

- **Cost:** each guarded hit takes **0.25 hunger**, wears the weapon by **half the blow's damage**, and still takes
  poise ("blocking every attack is therefore not always the safest option").
- **Feel:** a lower-pitched metal clash (pitch 0.8–1.1) and a small "weak metal clash spark" at the hand.

### Parry
- **Input:** press Sneak just before the blow. The parry window counts from the Sneak press: **5 ticks (250 ms)**
  by default, with world settings for 7 (forgiving) or 3 (strict). An optional cooldown (0 by default).
- **On the defender:** the blow is cancelled and you're immune to melee for the parry's **0.5 s**. You play one of two
  parry animations, picked in turn, at **2.5× speed** with a 0.2 s blend out. You get full metal-clash pitch
  (1.0–1.3), a parry ring particle and spark, your fire put out, and your poise regen restarted.
- **On the attacker** (world setting, default "Knockback & Vulnerable"): knocked back (strength 3, lift 0.1), its
  poise hit harder than a normal blow, and marked **Vulnerable for 60 ticks (3 s)**. While Vulnerable, only the one who
  parried lands **critical** hits on it. Other settings: knockback only, or knockback plus a free hit.
- **Projectiles:** a parried projectile is shot back along your view at speed 2.5, and it becomes yours.
- **Wear:** a parry wears the weapon by a quarter of the blow's damage.
- The handbook's words: "A successful Parry knocks the attacker back and reduces their Poise based on the Impact of
  your weapon. The Poise damage is higher than a normal hit, making Parry an effective way to punish committed
  attacks."

### Poise
- Base **10**, **+0.75 per armour point**. Each hit takes the attacker's weapon Impact.
- At 0: a **stun** (the full-body `stunned` animation), an opening for the other side.
- Regen starts after you stop taking pressure and is **faster when poise is low**: rate × (1 − current/max), at least
  a floor. The world setting is 1–8, default 2.

### Clash
- Two attacks meeting within the **clash window** (1 tick by default; 3 or 5 in settings) interrupt each other.
  Impact and remaining poise decide who wins. If the difference is small it's a **draw**: both attacks are cancelled
  and both fighters are knocked back. With draws off, the defender wins. There's a 2 s clash cooldown, a "CLASH" or
  "CLASH DRAW" text and a clash particle. Projectiles can clash too.

### Why it feels slow and grounded (Andy's point)
- **You almost stop while you swing.** Every attack sets your walk speed to a fraction of vanilla's 0.1 until its
  recovery ends. Jump and Sneak are locked meanwhile.

  | Weapon | Move speed in a swing | Active (hits) | Recovery |
  |---|---|---|---|
  | greatsword | 0.01 | 0.75 s | 0.85 s |
  | sword | 0.02 | 0.4 s | 0.7 s |
  | rapier | 0.03 | 0.45 s | 0.65 s |
  | gauntlet | 0.04 | 0.4 s | 0.6 s |

- **Long, committed swings:** each attack animation runs about 1–1.9 s (sword 1.29 s, greatsword 1.63–1.88 s).
- **Hits are boxes in front of you** (sword: 2 wide, 2 high, 3 deep, up to 3 targets), timed to the animation, with a
  swing sound at a set point (sword at 33%).
- **Stances:** with a weapon out you stand in a weapon stance (`base_pose` still, `move_pose` walking). Guarding swaps
  in `base_guard` or `move_guard`.

### The animations (third person only: every bone is zeroed in first person)
- **Sword guard** (`base_guard`): the waist turned 30° toward the sword side; the sword arm raised high across the body
  (−137° pitch, 77° roll) with the blade angled across (−34°); the off arm braced in front; the legs step into a
  staggered stance over 0.25 s (right foot back 2.3 px).
- **Sword parry** (`parry_1`): the waist winds 50° to one side (0.25 s), then whips to −32° (0.5 s) as the off arm
  swings through, with a 1.5 px dip. It holds, then returns over 1.29 s (played at 2.5×, so about 0.5 s).
- Each of sword, rapier, greatsword and gauntlet has: attacks 1–3 (or 4), a sprint attack, a slam (sword,
  greatsword), parry 1 and 2, base and move pose, base and move guard. Shared ones: roll, roll backward and stunned.
- **Sounds:** metal clash, metal guard, slam impact, blunt and slash hits (soft, medium, hard), weapon whooshes.
- **Particles:** parry ring, parry, clash, metal clash spark (and a weak one), smash ground, hit lines, damage numbers.

## Next to ours

| | Fiery Combat | Ours now |
|---|---|---|
| Guard input | hold Sneak | right click with a weapon (vanilla blocking), or F |
| Parry input | Sneak press, 5 ticks before the hit | the first ticks of a raise: perfect 2–5, parry 6–12 by Keen Timing |
| Guard angle | 70° | 90° (parry 75°) |
| Guard takes | 35–60% of damage by weapon | 60% (`GUARD_SHARE`) |
| Guard cost | 0.25 hunger + durability + poise | feathers × damage × weapon weight |
| Parry result | knockback + 3 s Vulnerable (crits) | shove, stun, riposte 1.25–1.5× |
| Poise | 10 + 0.75/armour, impact by weapon | Combo Clash stun, our posture (`Stagger`), hyper armour from armour |
| Clash | attacks meeting in 1 tick | none for melee (beam clash only) |
| Moving while swinging | almost stopped, no jump | normal speed |
| Guard pose | full body: turned waist, crossed blade, staggered feet | the arm up (vanilla blocking) |
| Parry pose | full-body sweep, 2 variants | `ParryPose` (arms) |

## What we'd take

Andy, pick any of these. Numbers are first guesses to tune.
1. **Slow, grounded swings:** walk speed drops to about a quarter while a Combo Clash or Better Combat blow plays
   (greatswords to a tenth, fists to 40%), and no jumping mid-swing. This is the "grounded" feel. Air combos keep
   their own rules.
2. **Fiery's guard and parry poses, ported:** convert the four weapons' `base_guard`, `move_guard`, `parry_1` and
   `parry_2` (and `stunned`) into our player-animation files. Player Animation Library is already in the pack and reads
   GeckoLib/Bedrock-style files. A small converter strips the Molang (`v.is_first_person ? 0 : x`) and renames the
   bones. Swords and axes use the sword set, daggers the rapier set, great weapons the greatsword set, fists the
   gauntlet set. Third person only, as theirs; our first-person arm stays.
3. **Per-weapon guard share:** use their reduction table in place of our flat 60%, by our `WeaponKind`.
4. **Vulnerable after a parry:** for 3 s the parried foe takes crits from you. This would replace or join our
   riposte.
5. **Parry sends projectiles back** along your view (ours parries arrows but drops them).
6. **Melee clash:** two blows landing within a tick or two of each other cancel; weapon impact decides the winner, and
   a near tie knocks both back.
7. **Their sounds and particles:** metal clash (two pitches for guard and parry), the parry ring, the sparks.
8. **Poise from armour** (10 + 0.75 per point) with faster regen when low, if Andy wants it in place of, or beside,
   Combo Clash's stun and our hyper armour.

**Not taken unless Andy asks:** Sneak as the guard key (ours is right click and F, and Sneak is busy: stealth, stances,
crawl) and hunger as the guard cost (ours is feathers).
