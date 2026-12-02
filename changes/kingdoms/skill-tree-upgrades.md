# class trees: spell upgrades and passives (Andy's Skill Tree picks)
- **Upgrades on the class trees**: below each class's own nodes, every spell it casts gets an "Improved" node (needs the
  spell) and two upgrades that need the Improved node and shut each other until a respec. Each tier of passives is a
  pair the same way, one or the other. Our own Spell Engine data (`data/jaymoskingdoms/spell/up_*.json`, written by
  `tools/gen_spell_upgrades.py`); the ideas came from Skill Tree (All Rights Reserved), nothing of it is copied.
- **Mage** (81 nodes): Arcane, Fire and Frost, nine rows a school (two passive pairs at class levels 3 and 8, a third
  pair at 14 costing 2, and an upgrade row for each of the school's six spells), then the three staffs' bolts (Arcane
  Blast, Pyroblast, Frostbolt). Traps, Phase Shift, Blazing Speed and Arctic Reflex fire on a dodge (Left Alt). The
  wards are golden hearts (absorption), never food hearts.
- **Ranger** (Archers' six spells, two passive pairs), **Thief** (Rogues' six), **Warlord** and **Brute** (Warriors'
  spells, Mortal Strike on both): the same Improved node and forked pair per spell. Bear Trap's row is shared by Thief
  and Ranger, Throw Net's by Warlord and Ranger. Extensive Barrage needs a fourth arrow; Torrential Arrows still spends
  one of your arrows per falling arrow (no free projectiles). Serrated Traps leave an open leg wound (Powers' bleeding).
  Enrage (Brute) is in the rage itself: blows taken fill it half again as fast, and a rage swells you a little.
- New status effects (`SpellUpgradeEffects`): Phase Shift (no blow lands for 0.6 s after a dodge), arcane and blizzard
  slows, Arcane Exposure, scorched and Winter's Chill (Spell Power vulnerabilities), arcane and blazing speed, Nimble
  Shield, Presence of Mind and Arctic Reflex (next arcane or frost spell casts at once), and the three wards; Hunter's
  Rhythm and Supercharge (bow haste), Tactical Maneuver, Deflection, Fracture, Sidestep, Smoke Screen and Vitality (Spell
  Engine evasion), Opportunist, Shadow's Edge, Fleet Footed, Cloak of Shadows (Spell Engine protection), Killing Spree,
  Concussion Blow, Battle Shout, Recklessness, Juggernaut and Revenge. Other mods' attributes are looked up when the
  effect lands.
- The class tab names what a node needs, and no longer draws a tie further than three rows.
- Built and checked against Spell Engine's fields; not played.
