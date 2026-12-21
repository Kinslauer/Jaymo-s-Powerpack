# torn-off heads pull out the spine (Limb by Limb)
- **The head comes off with the whole spine** (drawn by Jaymo's Kitchen, ported from sh4de0's Limb by Limb): a head torn
  or blown off, never a blade's clean chop (`Dismember#CLEAN_CUTS`), pulls the spine out after it at
  `Dismember#SPINE_CHANCE` (0.2), player or mob, a body of flesh or bare bone (not a machine). It whips out of the hole in
  the neck vertebra by vertebra, cracking, hangs and swings from the head, lies on what it falls on and drips with blood
  on; with blood off it's in the skin's colours. A crushed skull leaves no head, so no spine. A beheading that tears the
  spine out kills on the spot (no headless stagger), but headless undead still fight on blind (`BlindHead`).
- **For later**: `Dismember#tearHeadWithSpine(target, by)` tears a head off with its spine every time, torn whatever `by`
  holds, `by` credited with the kill: for a later wave's executions (a raging brute's or orc's head tear, a mutant
  zombie's).
- **A bone from the spine** (Andy: "right clicking the spine should give you a bone, and remove it so you can use it as a
  trophy"): the first right-click (or Shift + right-click, or the interact key, "Pull out the spine") on a head with its
  spine gives a vanilla bone, cracks, and takes the spine off for everyone (`SeveredPart#pullSpine`, synced). The same
  hold takes nothing more; the next right-click picks the head up, Shift + a tap takes it into the pack, and it goes on a
  wall, as any head. Animals still eat it, birds still carry it off, a captain still takes the real one.
- **The view from your own fallen head** is as it was (`HeadCamMixin`): your head, and its spine, aren't drawn for you.
- `SeveredPart`: a synced spine byte (none, hanging, still coming out for its first second), saved as `Spine`;
  `SeveredPartRenderer` culls a head with a spine by the spine's reach; `Dismembered#markSevered` tells the Kitchen through
  `TornLink#spine` (nothing with an older Kitchen).
- Not built here (no access to Fabric's server) or played: compile checked by the PR's CI only. Not looked at in game:
  how it whips out and hangs from players' and mobs' heads, MCA villagers' heads, the crack and the pull.
