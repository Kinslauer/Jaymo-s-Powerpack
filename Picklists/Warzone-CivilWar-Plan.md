# Warzone (divided-land civil war): build plan

Status: **picks saved 2026-12-29** (all 21 rows ticked, 3 answers recorded in `Decisions.md`). Awaits Andy's go-ahead to start building.
Answers:
- **Where:** Both — a new Other Overworld (`Others`) and a split Pangaea piece (`PangaeaHolds`) with two rival lords.
- **Silencer bomb effect:** Reversible — long silence (`Powers.addSilencer`) that can be undone (healer/quest), sparing gear, tinkering, and nanite tech.
- **Shapeshifters:** A cabal of Sylvan changelings extending `BorrowedFaces` / `ChangelingVoices`.

No Marvel names, characters, places, or looks go in; all names and lore are our own (new lore marked `(new)` in `Lore.md` for Andy's approval).

## Steps (each its own PR)

### Step 1: The Divided Land (`wz-split-land`) `L`
- New Other Overworld beside the Hush (`Others`), plus a split Pangaea piece (`PangaeaPlan` / `PangaeaHolds`) with two rival lords staring across a cratered neutral Divide, a parley clearing in the middle, and an underground bunker beneath it.

### Step 2: Two Laws, Enforcers & Embargoes (`wz-two-laws`, `wz-enforcers`, `wz-embargo`, `wz-highwayman`) `L`
- Realm stances toward the gifted (`Factions`, `Wardens`, `GiftedCostume`): strict registration halls vs. two-law realms ("hurt no one, help when you can").
- Escalating paramilitary enforcer squads on free-law realms hunting gifted killers of innocents.
- Cross-border trade bans and resource pressure between recognized vs. rogue lords on `PangaeaHolds` / `Wars` / `Envoys`.
- Rare gifted highwaymen stalking border / Divide roads with live-capture bounties (`Bounties`, `Breakouts`).

### Step 3: Borders, Checkpoints & Spy Missions (`wz-checkpoints`, `wz-spy-missions`, `wz-mind-wards`) `M`
- Wartime border checkpoints (`WarAlert`, `BorderClashes`), forged travel papers from underworld contacts, and curfew screening by a seer (`CortexMind` / `Wariness`) whose slipping focus is a clue.
- Paired war contracts (`WarParties`, `CaptainSchemes`): undercover mole hunt vs. small foundry raid.
- Craftable/wearable Mental Ward bauble or helm ward blocking `CortexMind` reads and seer probes, droppable on purpose for shared visions.

### Step 4: Tech Defences, Drones & Combat Tricks (`wz-sentries`, `wz-scout-drones`, `wz-ally-throw`, `wz-hidden-charge`) `M`
- Perimeter border automatons that stand down inside city gates, with counterplay (webbing/binding turns their blast back on themselves).
- Tracking scout drones (`SentryDrone` / `ClockworkHornet`) downed by lightning/storms, dropping readable sender logs and throwable back as a warning.
- Ally throw ("fastball special") on top of body-carry for heavy/high-rank fighters with landing fall-damage grace.
- Single-use concealable Tinkerer/Nanite panic-charge usable even when stripped of gear in a cell (`Breakouts`).

### Step 5: Foundry Boss, Feral Brute & Banishment Prison (`wz-puppet-boss`, `wz-feral-brute`, `wz-rift-prison`) `L`
- Puppeted foundry boss using `BackLegs` whose rogue mechanical arms keep piloting the body until broken.
- Rare dual-trait feral brute war-champion (heavy slam + rapid regen and claw strikes) in late-war battles.
- High-security pocket banishment prison reachable via a warden's gate (`Breakouts` companion), where sabotaging the gate during a breakout triggers a rift blast at the exit.

### Step 6: The Silencer Bomb (`wz-silencer-bomb`) `L`
- Quest/craftable power-silencing device on `Dampening` + `Powers.addSilencer`: silences innate non-tech powers over a wide radius for several days (undoable via healer/restoration quest) while sparing gear, tinkering, and nanite tech.

### Step 7: Sabotaged Parley, Sniper Trail & Anomaly Board (`wz-parley-shot`, `wz-sniper-trail`, `wz-anomaly-board`) `L`
- Neutral-ground peace talks scene (`Staging` / `TaleCutscenes`, `Council`) blown up by a distant shot killing the mediator.
- Long-range sniper trail (`Assassins` + sightline/ridge tracks) to subdue and question the hired shooter.
- War-table anomaly board (`RulersDesk` / `Journal`): bring back 3–4 impossible reports from both sides to prove a hidden third hand.

### Step 8: The Changeling Cabal & Shared-Vision Climax (`wz-cabal`, `wz-climax`) `L`
- Coordinated Sylvan changeling impostors (`BorrowedFaces`, `CaptainSchemes`) embedded in both warring courts, issuing false orders and slipping with out-of-character lines.
- Finale on `Staging` + `Wars`: feigned battle masking a bunker raid, persuading a rival commander to drop mental wards for a shared vision, setting off the damaged silencer by hand, and a mediator uniting the land if named leaders fall.
