# Armed people
- Replaced the names-only `BetterCombatBridge` with cached calls to Powers' shared combat core for both melee orders and weapon queries (style, heavy, two-handed, reach), falling back cleanly without Powers or on an older Powers.
- Routed Kingdoms' people (MCA guards, Folk soldiers, bandits, ronin, patrols, monks, duellists, Hollow Captains, and scripted bouts) through the one shared `ArmedHumanoids` path when `armed_people` is enabled in Powers, keeping shields, dodges, on-hit hooks, and every Kingdoms sparing rule (friendly fire, hiring and employer parties, captives, chains, ransom, downed, turn-taking, holding back, chivalry, duels, and friendly bouts) enforced through contact.
- Not played in a client.
