# Overworld wakeups: who else finds you
- **Found** (Andy: "We need more wakeup variety in overworld too"): `Mortality.FOUND`, asked after the village shelter for one left for dead (not a boss's spared, not turned), and after captors/cells for one out cold (`TakenOut`). Kingdoms fills it (its wakeups). `Mortality.wakeCause` lets Kingdoms see what left them for dead (drowning, sea...).
- **Straps** (`core.wounds.Straps`): the Frostborn lab's straps made shared, so a necromancer's slab or a vampire's chain can use them too; `FutureWakeups` and the client's `StrapStruggle` moved onto it. Lang `hud.jaymospowers.straps` / `.free` (was `hud.jaymospowers.future.straps`).
- **Kind folk dress you**: `TakenCare.tendTaken` now tends any wake line whose keeper Kingdoms named (`keptBy`), to the village standard unless jailed or captured.
- 15 new wake lines (`message.jaymospowers.mortality.wake.<home|witch|grove|temple|inn|fishers|campfire|cart|den|troll|cellar|slab|looted|buried|bounty>`).
- Built; not played.
