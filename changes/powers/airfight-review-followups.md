# air combo fixes - web pulls, shared foes, ragdolls
- **Web pulls in mid-air** (`WebLead.yankToAir`, `AirFight`): a foe pulled up to you now arrives and stops in front of you to hang, limp or not, instead of being braked part of the way or sailing past.
- **Whoever hit it last has it** (`AirFight`): a foe launched, juggled or shot by one player and then by another now belongs to the second's combo, and an earlier Rising launch no longer pushes it away from a web pull.
- **Limp mobs fly** (`WebLead.launch`, `WebRisingKick`, `AirFight.shotJuggle`): Sneak + B, B in mid-air, the web rising kick's throw and air shots now lift a mob that's already a Kitchen ragdoll. An ordinary Yank from the ground still only drags one.
- **A held mob stays with its holder** (`KitchenCompat.heldLimp`): Yank, leads, tied-off lines, swing webs, the web rising kick, launches, juggles and slams no longer tug a ragdoll somebody is gripping or lifting. A lead on one lets go; Yank on one misses, unless it's too heavy to pull, when it reels you in as always.
- With swings switched off, Enemy Step works off foes a power launched, and they no longer stay marked for it for good.
- Built, with game tests for the pull, for two throwers and for standing, limp and held mobs; not played.
