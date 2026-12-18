# NPC weapon reach counted once - spears no longer hit from 6 blocks
- Andy: "it felt like i was getting hit from far outside the visible hitbox" (an NPC's spear). A person fighting with a Better Combat weapon had its reach bonus added twice (Better Combat's helper already adds it, then `BetterCombatBridge.convert` added it again), and then the two-handed 1.25 times on top: an NPC's spear reached 6.25 blocks while yours reached 5. Every weapon with a reach bonus was off the same way (daggers came out shorter).
- Now an NPC's reach is the weapon's own: 3 plus its bonus, once, and (Andy's pick) no two-handed stretch for NPCs. A spear in their hands reaches 4. `MobCombat.TWO_HANDED_REACH` removed; the two-handed arc is kept.
- Built; not played.
