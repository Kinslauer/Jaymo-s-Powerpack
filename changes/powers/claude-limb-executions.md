# a raging Brute's or an orc's head tear and split by hand; a mob's tear of the head off, held up
- **Torn Off and Torn in Two** (Andy, on Limb by Limb's spine: "it should also be an execution for a raging brute or
  Orc"; on its split: "as a raging brute or orc execution"): two new bare-handed executions on a downed person
  (`core/finisher/Tears`, `Finishers.Kind#TEAR_HEAD` and `#TEAR_SPLIT`), for one of orc blood at any time and a Brute
  while the rage burns (Kingdoms' `BruteTears`, by reflection; nobody without Kingdoms). Done at the head, as the neck snap
  is (attack on someone downed, bare hands). **Torn Off** (72 ticks): down on a knee, the hands under the jaw and round
  the skull, up off the knee with a foot on the shoulder, two hauls back on it as they fight it, and the head wrenched
  off with the whole spine (`Dismember#tearHeadWithSpine`, always a spine). **Torn in Two** (80 ticks): stooped over the
  head, both hands together on the skull, prised apart till it cracks, the grip taken lower and hauled wider at the ribs
  and the belly, and the body comes apart head to groin in the split's own look (`Dismember#tearInTwo`: one half goes as
  a part and topples away from the other, the guts out, torn edges). Both kill and credit the executioner
  (`Downed.execute`), get the execution camera's shots on their beats as every finisher does, and the one under them
  fights the grip (`ExecutionReact`): the neck drawn out of the shoulders toward the hands at each wrench, or the arms and
  legs splayed and drawn out from the middle as the tear runs down (`DownedPose` moves the parts). A boss takes a share
  of its health, as from any finisher.
- **Choosing**: both are on the Within's Executions page (Downed, bare hands) for an orc or a Brute, as picks or part of
  a mix, like every other execution; a Brute's only play in a rage (picked out of it, the neck snap plays). With nothing
  picked, `Tears#SHARE` (half) of an orc's or a raging Brute's bare-handed kills on a person are one of the two at random,
  the rest the neck snap as before (a zombie's stamp and head on the stone too).
- **A mob tears the head off** (`MobExecutions`, `Move#TEAR_HEAD`, `MobExecutions#TEARS`, `#tearFrom`): one Kingdoms names
  (a mutant zombie, an orc; its chances are Kingdoms') takes the person it executes up in its fists, off the ground in
  front of it (`MobExecutions#HOIST_HEIGHT`), wrenches at the head twice and tears it off with the spine; or (`tearFrom`)
  takes one its own blow has just killed on their feet up there and then. The one held up is drawn struggling in the
  grip with the neck drawn out at each wrench (`Dismember#HOISTED`, synced; `VictimPose`, `DownedPose`); a downed player
  gets the usual letterboxed film. A blow on it, a taunt or a player's struggle still breaks it off as before.
- Our own code and keys; nothing of Limb by Limb's is copied (its split's mesh, the halves opening as the tear runs down,
  isn't ported: the halves come apart only at the end, in our split's look).
- Not built here (no access to Fabric's server) or played: compile checked by the PR's CI only. Cost: nothing per tick
  outside a scene; a held-up body is placed once a tick while held; the stretch moves a few parts, nothing made.
