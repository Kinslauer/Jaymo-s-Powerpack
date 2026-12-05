---
type: picklist
source: Arsenal gameplay audit (second power in the power-by-power polish pass)
url:
licence: own code · verdict: rework
status: picked
created: 2026-12-05
tags: [inbox, picklist, arsenal, combat]
picked: 2026-12-05
---

# Arsenal rework pick-list

Everything Pocket Arsenal (and Void Arsenal) can currently do, plus the changes already requested during the Darktide pass. Like Darktide, Arsenal has accumulated overlapping modifier keys (`Sprint + R/G/V/B/Z/X/C` hijacking core moves mid-fight, `Sneak + R` shared between Pin Weapon and Mark Place, and arrow-key stances that are awkward mid-combat).

**How to use this list:** Tick everything you want to **fix, add, or keep**. Leave unticked anything you want **removed**, and use the Notes box on any row to say how you want it changed or rebound.

## Questions

### What should happen to Arsenal's Sprint + key moves? ^ar-q-sprint
**Andy's answer:** Keep Void Blinks on Sprint, only move Surface / Endless Fall ^ar-q-keep-blinks
Right now `Sprint + G` (Surface), `Sprint + V` (Endless Fall), and Void Arsenal's `Sprint + R/B/Z/X` (Blink, Blink Strike, Vanish, Sky Drop) intercept your core moves whenever you're sprinting—the exact same misfire issue Darktide had.
- (*) **Take them off Sprint + key (rebind kept ones, cut what you untick)** ^ar-q-nosprint
  Core R, G, V, B, Z, X always fire reliably while sprinting. Kept blinks/utility moves go to deliberate binds or wheels.
- ( ) **Keep Void Blinks on Sprint, only move Surface / Endless Fall** ^ar-q-keep-blinks
  Keep Sprint + R/B/Z/X for Void Blinks (since blinks are movement) and rebind Surface / Endless Fall.
- ( ) **Keep all Sprint + key binds as-is** ^ar-q-keep-all
  Leave Sprint modifiers untouched.

### How should Void Arsenal (corrupted kit) work going forward? ^ar-q-void
**Andy's answer:** Keep Void Arsenal as the corrupted variant, just clean up its keys ^ar-q-void-clean
Void Arsenal currently replaces V (Barrage → Void Gates) and B (Rift Chains → Sword of Damocles), adds 5 Blinks, Void Flintlocks, Endless Fall, and Void Crown.
- (*) **Keep Void Arsenal as the corrupted variant, just clean up its keys** ^ar-q-void-clean
  Keep the distinct Void identity and moves you tick, fixing key overlaps and gating ultimates behind >90% Flourish.
- ( ) **Let Void Arsenal keep Barrage & Chains alongside Gates/Damocles** ^ar-q-void-both
  Don't lock out Barrage/Chains when corrupted—expose both sets cleanly.
- ( ) **Simplify Void Arsenal (cut extra blinks/overlap)** ^ar-q-void-trim
  Keep the iconic Void moves (Damocles, Gates, Flintlocks) and cut the extra blink sprawl.

### How should Pocket Dimension & Standing Portals share keys? ^ar-q-travel
**Andy's answer:** Put Pocket + Places + Surface together on one Travel wheel (hold Z) ^ar-q-zwheel
Currently `Z` toggles the Pocket Dimension, `Sneak + Z` flips Emberborn Nether rifts, `Sneak + R` both pins a weapon (Armory) and marks a place, and `Sneak + G` opens the Places radial.
- (*) **Put Pocket + Places + Surface together on one Travel wheel (hold Z)** ^ar-q-zwheel
  Tap Z = Pocket Dimension; Hold Z = radial with Marked Places, Mark Here, Surface, and (Emberborn) Nether flip—freeing `Sneak + R` and `Sneak + G`.
- ( ) **Keep separate keys, just resolve Sneak + R conflict** ^ar-q-keep-travel
  Keep `Z` Pocket and `Sneak + G` Places radial, and move Mark Place off `Sneak + R`.

## Already requested fixes & changes (from Darktide pass)

- [x] **Tab toolbelt wheel for Arsenal's 4 stances** `M` ^ar-wheel-stances
  Replace awkward arrow-key stance switching with the Tab wheel: up = Footwork, down = Guard, left = Far, right = Close. One tap enters a stance with portal/void aura, playing that stance's pose until you cancel with an action or let it finish.
  For us: Extend `Toolbelt` / `ToolbeltScreen` and `ArsenalLeaning` / `ArsenalStanceShow`.
  Notes:
- [x] **Never render conjured/summoned Arsenal weapons holstered** `S` ^ar-no-holster
  Summoned Arsenal weapons should never show holstered on the body; if stashed, you pull them out of a rift when ready.
  For us: Filter `Summoned.is(stack)` out of `BodyWeapons` / hip-belt rendering.
  Notes:
- [x] **Lock Arsenal ultimates behind >90% Flourish** `S` ^ar-ult-flourish
  Gate Hundred Blades (and Rift Seal) until the Flourish meter passes 90%, matching Darktide's Maelstrom.
  For us: Check `Flourish` threshold in `ArsenalPower.onUltimate` / `HundredBlades` / `ArsenalSeal`.
  Notes:
- [x] **Stop Sprint + R/G/V/B from hijacking core moves** `S` ^ar-fix-sprint
  Ensure sprinting into a fight never misfires Surface, Endless Fall, or Void Blinks instead of Reach, Return, Barrage, or Chains.
  Notes:

## Core Arsenal abilities (tick to keep, untick to cut)

### Main keys (R, G, V, B, X, C, Double-Jump)
- [x] **R: Reach Through (and Starter Rummage)** `S` ^ar-r-reach
  Opens a rift and pulls a random Balkon WeaponMod or vanilla weapon (+ ammo) into your hand (up to 3 held, dissolves after 75s); starter rank only rummages.
  Notes: Rummaging sticks and rocks should be craftable
- [x] **Hold R (Player Grab) & Wild Pulls (Future Guns, Hazards, Quest Items)** `S` ^ar-r-anywhere
  Mastered: hold R aimed at a player to pull an item from their pack (`ArsenalAnywhere`); rare chance on Reach to pull a future handgun (1 mag), hazardous material, or missing quest item.
  Notes:
- [x] **Sneak + R (Ascended Armory): Pin Weapon & 4-Slot Rift Rack** `S` ^ar-r-pin
  Pin a weapon so Reach pulls it reliably; Rift Rack holds up to 4 weapons (2 close, 2 ranged) ready for free mid-combo swaps.
  Notes:
- [x] **G: Return, Recall & Ally Hand-Off** `S` ^ar-g-return
  Sends held summoned weapon back through the rift (refunding up to 90% of Reach CD); recalls a standing Sword of Damocles first; aimed at an ally tosses a rift weapon to them (`ArsenalHandOff`).
  Notes:
- [x] **V (Tap): Barrage & (Hold): Blade Storm** `S` ^ar-v-barrage
  Tap opens 3–5 rifts that hover and fire weapons at your crosshair; holding V channels a continuous Blade Storm (`ArsenalStorm`).
  Notes:
- [x] **B (Uncorrupted): Rift Chains** `S` ^ar-b-chains
  Opens three rifts around the aimed target and binds them with chains; pressing B again yanks them straight to you.
  Notes: Holding generates the chains, tap should pull then to you, or you to a location
- [x] **X (Hold): Cannon Battery** `M` ^ar-x-cannons
  Hold X to grow a fan of rift cannons behind you aimed at your crosshair; release to fire explosive cannonballs.
  Notes:
- [x] **Double-Tap Jump: Blade Riding** `S` ^ar-jump-ride
  Summons a great flat blade under your feet to fly/ride; double-tap Jump again to step off and launch the blade forward.
  Notes:
- [x] **C (Ascended): Hundred Blades** `M` ^ar-c-hundred
  Tears open a ring of sky rifts overhead that hang and rain down summoned weapons on the aimed point.
  Notes:
- [x] **C / Sprint + C (Top Rank): Rift Seal** `M` ^ar-c-seal
  High-rank sealing ultimate (`ArsenalSeal`).
  Notes:

## The four stances & weapon moves (`F` key)

- [x] **Close Stance (Sword Master)** `S` ^ar-stance-close
  Only stance where Relic weapon arts work on `F` (`Sneak + F` spinning Sunfang throw, `F` Grand Shield throwback); imbues close weapons with portal energy.
  Notes:
- [x] **Far Stance & Air Guns** `S` ^ar-stance-far
  Hold `F` with a bow, crossbow, trident, or gun to overcharge shots (full charge explodes like TNT); firing pistols/flintlocks/bows mid air-combo suspends you and juggles foes (`ArsenalAirGuns`).
  Notes:
- [x] **Footwork Stance** `S` ^ar-stance-footwork
  Pressing `F` performs a quick directional Rift Step dash/dodge.
  Notes:
- [x] **Guard Stance** `S` ^ar-stance-guard
  Pressing `F` raises defensive Rift Arms to block and counter incoming attacks.
  Notes:
- [x] **Thrown Axe Grip (`ArsenalAxeThrow`)** `S` ^ar-axe-throw
  Toggleable throwing grip for axes, with draw time and damage scaled to the axe's swing speed.
  Notes:

## Attendant Blades (`Sneak + V` / Void `Sneak + X` & `Sneak + B`)

- [x] **Attendant Blades (`ArsenalWing` & Midair Gun/Bow Firing)** `M` ^ar-wing
  Summons floating blades that hover around you, strike alongside your attacks, fire guns/bows from midair (`ArsenalWingKit`), and accept held weapons via `G`.
  Notes: Only accessed during far stance with a shift f tap
- [x] **Attendant Blade Orders & Closing Ring (`Sneak + B` / Order Wheel)** `S` ^ar-wing-orders
  Tap `Sneak + B` to send blades at your target, hold to fly them manually, or trigger Closing Ring to surround and converge on a foe.
  Notes: No manual flying, it should be on a single key tap, maybe an f tap

## Pocket Dimension & Standing Portals

- [x] **Z: Pocket Dimension, 27-Slot Rift Hoard & Emberborn Nether Flip** `S` ^ar-z-pocket
  Opens a standing rift into your personal pocket room with a 27-slot Rift Hoard; Emberborn who escaped the Nether can `Sneak + Z` to flip rifts to the Nether (`ArsenalEmber`).
  Notes:
- [x] **Standing Portals & Places Radial (`Sneak + R` mark, `Sneak + G` menu)** `M` ^ar-places
  Mark locations across dimensions and open walk-through standing portals between them; allied Darktide users can Undertow through your open rifts (`ArsenalDoors`).
  Notes: Add a powers tab to the ] wheel, with this menu inside, so it is off the keys completely
- [x] **Sprint + G: Surface** `S` ^ar-sprint-g-surface
  Opens a quick rift straight up to the surface from underground. Prime candidate to move onto a Travel wheel or cut.
  Notes: Into the arsenal wheel

## Void Arsenal (corrupted kit)

- [x] **V (Void): Void Gates & Gate Ricochet** `M` ^ar-void-gates
  Replaces Barrage with placeable Void Gates; your own arrows, tridents, javelins, and cannonballs ricochet through gates (`ArsenalRicochet`).
  Notes:
- [x] **B (Void): Sword of Damocles** `M` ^ar-void-damocles
  Replaces Rift Chains: hold B to aim a ground ring, release to drop a giant void sword from a sky rift (`G` recalls it).
  Notes:
- [x] **Void Blinks (`Sprint + R` Blink, `Sprint + B` Blink Strike, `Sprint + Z` Vanish, `Sprint + X` Sky Drop, `Sneak + C` Flicker)** `M` ^ar-void-blinks
  Enderman-style rift teleports with entry/exit portal slits. Prime candidate to trim or rebind off Sprint.
  Notes: These are now accessed from footwork stance, on the default buttons instead of the sprint
- [x] **Sprint + V (Void): Endless Fall** `S` ^ar-void-fall
  Traps a target falling endlessly between a floor and ceiling void gate.
  Notes: This should be when tap v targets an enemy
- [x] **Void Passives, Twin Void Flintlocks & Void Crown** `S` ^ar-void-gear
  Summoned weapons cut deeper when corrupted; Endermen react to you; Ascended + Void pulls twin reloading Flintlocks; rare Void Crown helmet with Ender Step.
  Notes:

## World relics & special pulls

- [x] **Relic Weapons & Swords in the Stone** `S` ^ar-relics
  One-of-a-kind relic weapons in world chests and Sword-in-the-Stone pedestals (`StoneSwords`, Hrunting's `FrostLance`), each with a passive and Close-stance active art.
  Notes:
- [x] **Echo Bow & Volcanic Glass Gauntlet** `S` ^ar-special-pulls
  Rare rift pulls: Echo Bow (echoing shots) and Glass Gauntlet (every-tool + clawed weapon, favoured pull).
  Notes:
