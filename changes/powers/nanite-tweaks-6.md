# nanite body, part 6 - what still holds a nanite body, the downed swarm, the H menu page and the ] wheel

- **Jails and locks still hold you (E9, G5, Q4).**
  - Streaming through bars and doors as a body no longer gets you out of a jail cell, or through a locked door, gate or hatch.
  - The scout swarm, once you are one, still gets through both.
  - A captive's collar or rope keeps your nanites from coming apart into the swarm until it's broken. You hear the chain.
- **A downed nanite body (F7)** still goes down like everyone:
  - Its cubes pour it along the ground faster than any downed crawl.
  - While it lies there it slowly closes its hurts (a point every 3 seconds) and grows back a lost limb every 30 seconds.
  - Getting up takes twice as long.
- **Nanites are a page of the H menu (I4)**, in the Powers group. It's open to whoever has nanites in them. The nanites' own menu key still opens it too, and stays unbound (Q11).
- **Nanites on the ] wheel (Q11).** The Powers ring (Tab) has a Nanites slot that opens the nanites' wheel. The key guide lists every power your nanites have opened, in amethyst, the way the Rig's keys show.
- **No giant (Q5).** The size power is now Tiny only: the swarm makes no more of itself than the body's own mass.
- **Flowing up steps costs stamina (E8),** a half-feather a step, as sprinting does. With none left you take ordinary steps.
- **Lifting with Seed Nanites in a settlement is theft (H1).** If lifting a block out would be a crime to break (crops, a chest, a bed, a locked door), it's that crime.
- **Medical Nanites leave curses and wounds alone (H7).** They leave the pack's own effects (the werewolf's, the vampire's, the Hollow blight, the living nightmare, wounds and bleeding) and anything in the `jaymosnanites:medical_keeps` effect tag.
- **No mending in a fight (H6, F6).** This covers Mending Nanites and the suit's hands' Mending, as with armour.
- **Soaking books into the suit needs Knowledge level 3 (F6),** as the enchanting table does.
- **The chameleon is stealth cover (G4).** Blended in, you're seen at a third of a mob's range, with Senses' light, sneaking and view cone on top.
- **Copied people show their play name (G3),** the one over their head, not their account name. This goes for your own name tag and your decoy's.
- **Removed:**
  - Skin Deep compat.
  - The `/nanoworld starter` and `skindeep` switches (`/nanoworld` keeps power switches and costs, ops only).
  - The Glow Nanites item and Recall Tonic and Vial from the creative tab (H8, H12; the glow panels are only built into places).
- The energy line on the page says it refills from the minerals you eat.
- Classes: HeldRules (new), SwarmDown (new), ChameleonVisibilityMixin (new), SlipRules, NanoServer.setForm, Downed, FlowRules, SeedServer, SuitEnchanting, MendingNanitesItem, MedicalNanitesItem, Gadgets, SizePower, PowerWheel, PowerGuide, NanoScreen (tab), ActionWheelScreen (NANITES), KeyGuide (nanite lines), AvatarRendererMixin, DecoyPower, WorldRules/WorldPowers; SkinDeep and SkinDeepLook deleted.
- Cut, named: the nanite suit has no durability of its own to wear down (F5's 30% and broken-protects-nothing are for armour items). It's remade from the body each time, and protects as before.

Built. Not played.
