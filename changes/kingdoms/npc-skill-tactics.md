# NPC fighters by skill: stances, binds, grip, parries and feints grow with each fighter's step
- **Skill steps**: each person in a fight is green, trained, veteran or master, from their rank (militia green, soldier trained, knight and veteran veteran, leader master), their dual-blade schooling, their veteran grade, their wins with MCA, and their kind (illagers and grunts trained). `FightSkill`.
- **Green fighters** only carry their weapon: no stance, no breather, combos cut to two blows, few parries and no feints.
- **Trained and up** take the stances for all 15 weapons, with a windup before the first blow of a string and a recovery after it, and about half the blows that meet a guard turn into a bind technique (Powers' binds, with their bonus). Parries, feints and combo length grow by step. `MobCombat`, `MobParry`, `NpcStances`, `WeaponForms.basic`.
- **Masters** switch grip mid-fight (two hands on a one-hander with a free off hand, one hand on a greatsword), with the same pace and damage as a player's grip. `NpcGrip`.
- **Realm masters** can fight with a pair: some realm knights and leaders of master skill carry a second blade, and realm masters may dual-wield. `Ranks`, `DualBlades.dual`.
- NPC stance clips (npc_<weapon>_stance_0..3, npc_<weapon>_breather) for all 15 weapons, from tools/gen_npc_stances.py, and the new parry clips below.
- **Shield stances**: trained and better fighters with a shield and a one-handed weapon hold the shield stance near a foe and raise it to block; green fighters carry it loose. `NpcStances`.
- High and low guard clips for every stance (player animations, from tools/gen_weapon_stances.py); NPCs hold the middle guard.
- Built by the PR checks only; not played.
