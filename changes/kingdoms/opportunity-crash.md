# Opportunity attacks require a melee damage attribute

- Mobs with a target but no attack-damage attribute no longer attempt opportunity attacks and crash the server. `Opportunity.melee` checks eligibility before tracking a combat pair or taking a free swing.
- Checked against Minecraft sources and built with JDK 25; not reproduced in game.
