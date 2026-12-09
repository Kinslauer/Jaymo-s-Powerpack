# The levy's scythes and the scythe's forms
- **The levy carries scythes** (Andy's scythe answers, 2026-12-09): about 1 in 4 militia of a village, or of a realm that isn't iron-rich, carries an iron war scythe (paid for like a spear); when the purse runs short it's a stone war scythe. Soldiers, knights, veterans and iron-rich realms' guards are unchanged (`GuardKit.levyScythe`).
- **NPCs mow too**: a mob's Better Combat swing with any scythe (`MobCombat.strike`) gets the same bonus as a player's (+20% a foe past the first, up to +60% at 4, 0.85x on one alone) and the same draw cut (flat cuts slide foes the way the blade goes, the whirl throws them out) (`ScytheMowing`, mirroring Powers' `combat/Mowing`).
- **The scythe's own forms family** (`forms/ScytheForms`, `form_scythes` tag; scythes are no longer blades for the forms):
  - Leg Reap: a wide cut at shin height; everyone caught goes down on their back (a person always; a player only as often as any sweep fells one, 1 in 5), what isn't built like a person is slowed. Mows.
  - Mower's Walk: three flat cuts, left, right, left, 7 ticks apart, a step forward with each; each cut mows and slides its foes.
  - Neck Hook: one foe ahead is hooked by the neck and pulled to you, poise worn and slowed.
  - The Last Sheaf (masterstroke): with a fallen foe ahead, one circle cuts every fallen foe around you.
  Each wind-up is told and can be parried or dashed out of, as the axe and blunt forms are. A schooled guard holding a scythe sweeps with it, and is watched as Leg Reap.
- **Taught by the levy's sergeants**: a veteran guard of a village, or of a realm that isn't iron-rich, drilling a player who holds a scythe teaches one scythe art per drill (Leg Reap, Mower's Walk, Neck Hook), then The Last Sheaf once all three are rank 2.
- Swathe stays a 2% scroll from pillagers and vindicators (Powers).
- Built (compileJava, compileClientJava, processResources); not played. Cooldowns 6/8/5/20 s and the damage numbers are a first guess.
