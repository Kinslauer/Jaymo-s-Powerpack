# Bayonet muskets and the musketoon on TaCZ

- Seven bayonet muskets, one per WeaponMod blade metal (wood, stone, copper, iron, gold, diamond, netherite), with
  their own model, thrust, butt-stroke and run-through clips. They aim and draw a tenth slower than the musket.
- The melee key thrusts with the blade for the metal's knife damage. With the musket empty, left click thrusts too
  instead of dry-firing; in combat mode with a lock-on it throws Combo Clash's string instead: thrust, butt-stroke
  (dazes), thrust, run-through (opens a bleeding wound, throws the foe back).
- Fix a WeaponMod knife (stone, copper, iron, gold, netherite) to our TaCZ musket in the crafting grid to make that
  metal's bayonet musket. WeaponMod's own bayonet muskets turn into ours.
- Kingdoms' musketoon is now a TaCZ gun (Firecannon shape rebuilt): R reloads in 7 s from TaCZ cannonballs (crafted
  1:1 from WeaponMod's cannonballs and back). Its shot is still Kingdoms' cannonball.
- Classes: armory/BayonetClash (Combo Clash set + Stab payload), armory/FixBayonetRecipe, armory/TaczFlintlocks,
  compat/BetterCombatClash.play, client/armory/BayonetClient, client/mixin/tacz/TaczShootKeyMixin; art and data from
  tools/gen_tacz_flintlocks.py.
- JEI shows each fix-bayonet recipe on the crafting page (client/jei/FixBayonetJei: display-only shapeless copies,
  since JEI can't draw the custom recipe type).
- Built; not played. Third-person Better Combat swings with a TaCZ gun in hand are untested.
