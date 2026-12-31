# air combo fixes - web pulls, shared foes, ragdolls
- **Web pulls in mid-air** (`WebLead.yankToAir`, `AirFight.markLaunched`): a foe pulled up to you now arrives before it hangs, instead of being braked part of the way.
- **Whoever threw it last has it** (`AirFight`): a foe thrown by one player and then by another now belongs to the second's combo, and an earlier Rising launch no longer pushes it away from a web pull.
- **Limp mobs fly** (`WebLead.launch`, `WebRisingKick`, `AirFight.shotJuggle`): web yanks, the web rising kick and air shots now lift a mob that's already a Kitchen ragdoll.
- **A held mob stays with its holder** (`KitchenCompat.heldLimp`): Yank, the air yanks, the web rising kick's pull and throw, and hits on a web-juggled foe no longer tug a ragdoll somebody is gripping or lifting. Yank on one misses.
- With swings switched off, launched foes no longer stay marked for Enemy Step for good.
- Built, with game tests for the pull and for two throwers; not played.
