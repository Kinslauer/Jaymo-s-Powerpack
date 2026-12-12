# own parries for the newer stances; NPC grip and skilled downed fighters
- **Parries**: dagger, claw, axe, mace, hammer, staff, halberd, poleaxe, spear, one-handed polearm and pairs each have two parries of their own (fiery_<stance>_parry_1/2) instead of borrowing the sword's. A parry plays from the stance you hold. `FieryCombatClient`, tools/gen_weapon_stances.py.
- **NPC grip**: an NPC whose grip was switched (Kingdoms' master fighters) shows and swings the switched stance, like a player. `Grip.canOneHand`, `FieryCombatClient.weapon`.
- **Downed fighters**: with Kingdoms, a green fighter mostly crawls away when downed, and a skilled one rolls and kicks more. Without Kingdoms nothing changes. `DownedFight`.
- **Shield stances**: with a shield in the off hand and a dagger, sword, axe, mace or hammer, or a polearm in one hand, you (and NPCs) take a shield stance: the boss forward at the chest, drawn in while walking, and raised to the eyes with the hips turned behind it when you block, instead of vanilla's blocking arm. Clips fiery_<weapon>_shield_*. `FieryCombatClient.shield`.
- Built by the PR checks only; not played.
