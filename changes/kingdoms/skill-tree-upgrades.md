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
- **Paladins & Priests** (shipped by Powers): its twelve spells are learned on the trees, the paladin book's on the
  Paladin's (Flash Heal, Blessed Strikes, Divine Protection, Battle Banner and Judgement beside the gifts they are like,
  and Immolation), the priest book's on the Cleric's (Circle of Healing and Lightwell beside the Healer's prayers and
  Sanctify, and Holy Light, Levitate, Penance and Barrier); the holy wand's Heal and staff's Holy Shock any Paladin or
  Cleric casts. Upgrades ride their spells as Spell Engine data, and our own gifts in Java (`HolyUpgrades`): Lay on
  Hands (Improved, Divine Strength, Cleanse), the Smite (Seal of Wrath or Light), Shield of Faith (Improved, Pursuit of
  Justice or Blessed Protection), Justice's Judgment (Improved, Empowered), the Aura (Protective Banner), the Healer's
  prayers (Improved, Mass Dispel or Sheltering Light), Sanctify (Improved, Cleansing Light or Empowered Ground).
  Passives: Redoubt/Vengeance, Conviction/Blessing of Freedom, Ardent Defender; Healing Focus, Fade, Pain
  Suppression/Celestial Orbs. Incanters' Cadence went to the Mage. The holy staff's three rows sit on both trees.
- **Weapon skills** (anyone, Strength's Weapon Forms): 24 perks past the Weapon Forms, a pair for each RPG Series weapon
  skill every melee weapon carries (Swift Strikes, Flurry, Whirlwind, Ground Slam, Thrust, Impale, Swipe, Fan of Knives,
  Smash, Cleave) and for the bow and the crossbow; each pair is one or the other until a respec. Impale's Pin Down nails a
  foe to a wall behind it; Expanded Fan lets a fan take a fourth of your own knives; Evasive Swipe is only the swipe's
  first moment.
- New status effects (`SpellUpgradeEffects`): Phase Shift (no blow lands for 0.6 s after a dodge), arcane and blizzard
  slows, Arcane Exposure, scorched and Winter's Chill (Spell Power vulnerabilities), arcane and blazing speed, Nimble
  Shield, Presence of Mind and Arctic Reflex (next arcane or frost spell casts at once), and the three wards; Hunter's
  Rhythm and Supercharge (bow haste), Tactical Maneuver, Deflection, Fracture, Sidestep, Smoke Screen and Vitality (Spell
  Engine evasion), Opportunist, Shadow's Edge, Fleet Footed, Cloak of Shadows (Spell Engine protection), Killing Spree,
  Concussion Blow, Battle Shout, Recklessness, Juggernaut and Revenge. Other mods' attributes are looked up when the
  effect lands.
- **Party share**: class experience you earn is shared, at half, with party members within 200 blocks, in their own
  class.
- **Orb of Forgetting** (new item, 3% in dungeon, mineshaft, desert and jungle temple chests): use it to respec your
  skills and trees, as at a trainer. Taught perks stay.
- **Trainers teach upgrades**: once a court wizard's trial or a veteran guard's drill has no spell left to teach you,
  it teaches the next spell upgrade on your trees you could take but for points, free and kept through a respec. A
  drill no longer teaches the weapon perk whose twin you took.
- **Sorcerers of fire and ice** get the Mage's fire and frost passives on their own tree after the Imbue, three
  either/or pairs each, working off their own sorcery (sigils, wards, bursts and imbued blows), dodges and being hurt:
  Scorching Flames or Hot Impact, Flame Trap or Blazing Speed, Eruption or Flame Ward; Winter's Chill or Frostbite,
  Frost Trap or Arctic Reflex (the next ice sigil free), Cold Snap (sigil and Imbue waits end) or Frost Ward. Each is
  locked to its element. Scorch and chill stacks make a Sorcerer's own fire and ice bite harder.
- The class tab names what a node needs, and no longer draws a tie further than three rows.
- Built and checked against Spell Engine's fields; not played.
