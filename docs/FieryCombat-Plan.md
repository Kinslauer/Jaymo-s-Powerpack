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

## Andy's picks (2026-12-08): the build

Andy picked all four groups, every humanoid **and beast** NPC, and three of the four feedback items. He chose our
stun and riposte plus Fiery's Vulnerable, and widened Vulnerable to anyone knocked down. His words:
- Fiery pieces: grounded swings, ported animations, parry and guard rework, clash and poise. "Arrow parry and grab
  remains a skill, and still no text on screen, (no visible parry, poise etc)".
- NPCs: "Humanoids + beasts".
- Feedback: impact frame, red flash when hit, Fiery's sounds and sparks. (Not the PARRY!! / CRITICAL!! text.)
- Parry result: "Use no. 1 and add that vulnerability when anyone is knocked down, so they are open to special attacks
  and finishers. Put the plan on the vault so someone else can build it."

Vault tasks: `Inbox/fiery-combat-port.md` (code, players and humanoid NPCs) and `Inbox/fiery-combat-beasts.md` (the
beasts' own animations). The add-on and an unpacker are in `ports/fiery-combat/`; the credit is in
`licenses/fiery-combat/`. Anything ported names its Fiery source in its javadoc.

### Hard rules
- **No combat text or readouts on screen:** no PARRY!! or CRITICAL!!, no parry ms or guard %, no poise bar. Feedback is
  only bodies, sound, sparks, the impact frame and the red flash. (Ask Andy whether our existing parry timing bar,
  `Guard#showPower`, stays: his "still no text" may mean it goes.)
- **Arrow parry and arrow grab stay skills:** sending arrows back stays Bat It Back (Strength, Will page, `Guard` near
  line 570) and shield shots (`ShieldCraft`); grabbing stays the Monk's Catch an Arrow (`trees/MonkTree`). Fiery's
  "every parry sends a projectile back" is **not** given to everyone.
- **Guard input stays ours:** right click and F. Sneak stays stealth, stances and crawl.
- **Guard cost stays feathers,** not hunger.

### 1. Grounded swings (Powers)
- While a blow plays (a Combo Clash blow, from `ComboClashCompat#swingStarted` until its set's blow is done, see
  `OWNED_TICKS`/`owner`; and a plain Better Combat swing), walk speed drops to the weapon's share of normal:
  greatsword or great weapon 10%, sword, axe or longsword 20%, rapier, dagger or spear 30%, fists or claws 40%
  (Fiery: 0.01/0.02/0.03/0.04 of vanilla's 0.1). Use a transient MOVEMENT_SPEED attribute modifier, not effects. No
  jumping while it plays. `Grip` changes the weapon's class (two hands on a sword swings as a great weapon).
- Air combos, Time Flow and the powers' own movement moves are untouched.
- Andy said "so is movement": Fiery only slows you mid-swing (and its stances). Ask Andy before slowing plain walking.

### 2. Ported animations, players and humanoid NPCs (Powers + Kingdoms)
- Convert Fiery's `humanoid.<weapon>.tpp` clips (sword, rapier, greatsword, gauntlet: base_pose, move_pose,
  base_guard, move_guard, parry_1, parry_2, and the shared stunned, roll and roll_backward) to Player Animation
  Library files under `player_animations/fiery_*.json`.
  - Each value is Molang `v.is_first_person ? 0 : (x)`: keep x.
  - Map the bones: waist and body to the torso, leftArm/rightArm/leftLeg/rightLeg, root, rightItem. Check PAL's own
    bone names and its Bedrock/GeckoLib import in its jar before writing the converter; don't guess them.
  - Write the converter as a script in `ports/fiery-combat/`.
- Which set for which weapon: swords, axes and maces use the sword set; daggers, rapiers and knives the rapier set;
  great weapons and polearms the greatsword set; fists, claws and gauntlets the gauntlet set (`WeaponKind`).
- **Players** (third person only, as Fiery; our first-person arm stays):
  - Stance while combat mode is on with a weapon (base_pose standing, move_pose walking).
  - Guard pose while the guard is up, in place of vanilla's raised arm (`GuardClient`, `ParryPose`).
  - parry_1 and parry_2 in turn on each parry, at 2.5x, blending out over 0.2 s.
  - stunned while stunned (Combo Clash stun, guard break, poise break).
- **Humanoid NPCs**: Kingdoms already plays Better Combat swings on mobs through PAL (`MobCombat`,
  `client/MobAnimations`, `PalMobAnimator`). Add on the same path:
  - the stance while it fights with a weapon;
  - the guard pose while its guard or shield is up (`MobShields`, `MobBlocks` wards);
  - the parry clips when it parries (`MobParry`);
  - stunned when it's parried, staggered or poise-broken;
  - a recoil when its blow is parried.
  - This covers Folk, MCA fighters, guards, bandits, armed zombies, skeletons, piglins and illagers (illagers have
    their own model parts: `IllagerParts`).

### 3. Parry and guard rework (Powers, and Kingdoms' `MobParry`)
- **Guard share by weapon**, replacing the flat `Guard#GUARD_SHARE` 0.6 (share taken):
  - rapier or dagger 0.6
  - sword, axe or fists 0.5
  - longsword or mace 0.45
  - great weapons 0.35 (Fiery's reduction 40/50/55/65%)
  - A shield keeps its full block. Keep the weight-scaled feather cost.
- **Parry result: ours plus Vulnerable.** Keep the shove, stun and riposte (`PERFECT_*`, `PARRY_*`). Also mark the
  attacker **Vulnerable for 60 ticks**, to the one who parried: their blows on it are critical (a damage multiplier
  plus the crit sparks and sound). NPC parries (`MobParry`) mark the player the same way.
- **Vulnerable when knocked down** (Andy): anyone knocked off their feet (Combo Clash knockdown, `Tripped`, a
  stagger's fall, a wall bang's daze, `Knockout`, the guard break) is Vulnerable while down and for a moment after,
  to everyone. Vulnerable means:
  - **Special attacks** land as crits: the Combat Arts, weapon forms on the skill bar, the powers' takedowns
    (`Takedowns`), heavy and held blows.
  - **Finishers** take them: `Finishers#finishable` / `helpless` count a Vulnerable body, so holding attack executes
    it.
  - Put it in one place (`combat/Vulnerable`: an attachment synced to all, with `until` and an optional `by`), asked by
    `Guard`, `Finishers`, `ComboClashCompat#damage` and Kingdoms through `PowersCompat`.
- Arrow parries stay as they are (skills; see the hard rules).

### 4. Clash and poise (Powers)
- **Clash:** two melee blows (ours, Combo Clash's or an NPC's) landing on each other within **2 ticks** cancel. The
  heavier weapon (`WeaponKind#weight`) plus remaining poise wins: the loser is staggered, and a near tie knocks both
  back (Fiery: strength 3, lift 0.1). 2 s cooldown each. Sparks and the metal clash. No text.
- **Poise:** 10 + 0.75 per armour point. Each blow takes the attacker's weapon impact:

  | Weapon | Impact |
  |---|---|
  | sword or fists | 2 |
  | rapier or longsword | 3 |
  | great weapon | 6 |
  | mace or hammer | 8 |

  A parry takes double. At 0: stunned (the ported clip), and Vulnerable (above). Regen starts 2 s after the last hit,
  at rate × (1 − current/max), so faster when low.
  - Fold it into what exists rather than adding a third meter: our posture (`combat/Stagger`, `HitStreak`), Combo
    Clash's stun and `HyperArmor`. Look at them first.
  - **Never shown on screen.**

### 5. Feedback (Powers, client)
- **Impact frame:** on a perfect parry, a clash win or a finisher's blow, 2–3 frames of the world drawn
  black-and-white and high contrast, with an orange ring burst at the crosshair (as the video's). A post effect, our
  own art, and an option to turn it off (photosensitivity). Fiery's is an entity with a model and animation
  (`impact_frame`): look, but ours is a screen effect.
- **Red flash when hit:** a quick red tint at the screen's edges, stronger for bigger hits. Off when the hit was
  guarded.
- **Fiery's sounds and sparks:**
  - Port `metal_clash`, `metal_guard`, `slam_impact`, the blunt and slash hits (soft, medium, hard) and the weapon
    whooshes into our sounds, credited.
  - Guard plays metal_clash at pitch 0.8–1.1 with the weak spark; a parry at 1.0–1.3 with the ring and spark.
  - The particles (parry ring, metal clash spark) are textured particles. They aren't magic, so `MagicFx` doesn't
    apply.

### Questions for Andy before or while building
- Does our parry timing bar (`Guard#showPower`) stay, given "no visible parry"?
- Should plain walking be slower in combat, or only mid-swing?
- The numbers: the guard shares, the swing slowdowns, Vulnerable's 3 s and its crit multiplier, poise and impact.

## The beasts' side (built 2026-12-08, `fiery-combat-beasts`)

Andy's answers: code poses on every beast (no new models or hand clips); every beast that fights, from any mod, with a
whole-body fallback; keep attack timing and add a body tell; short real-animal reactions after a parry or stun; flinch
only (no new beast block or shell tuck); knocked-down beasts reuse their downed poses and struggle to rise.
- Server, `combat/BeastMoments`: synced `TELL` (set by `AttackTells` when a beast's wind-up or owned glint starts,
  cleared by `cancel`) and `REACT` (set from `FieryCombat.event` on `recoil`/`stunned`, starting when the recoil or stun
  ends). Kinds by build: smaller quadrupeds back off facing the foe, big ones (1.2+ wide or 1.6+ tall) rear, arthropods
  skitter back, fliers veer. `knocked` = open to everyone, not downed, tripped, carried, ragdolled or simply stunned.
  `holdsOff` stops new wind-ups while reacting or knocked.
- Client, `client/combat/BeastMomentsClient`: pose-stack moves for any model, head and leg turns for vanilla rigs;
  hard hits (15% of health, at least 4) rock the body (via Fiery's `hurt` cue). Knocked down: `DownedPose` with
  `knocked`, kicking and pushing up on a fast beat, rising over the last 8 ticks of the opening.
