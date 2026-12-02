# Bronze and Sellswords: port plan

Sources: Mythos & Mortals (Darkblade2017, CurseForge 1671327, MIT per CurseForge; the jar's mods.toml says "All Rights Reserved", the Forge template default) and Mercenaries & Artificers (cleannrooster, CurseForge 1153070, MIT on CurseForge, CC0 in the jar). Pick page: https://claude.ai/artifact/GjsVMwkpFjs8uUgd72UUkj (db picks/andy).

Andy saved 34 of 36 rows on 2026-12-02 01:04Z. Not picked: A6 (full-set bonuses), D9 (bags of plenty).

Jars used for the port (download again if gone): mediafilez.forgecdn.net/files/9926/220/mythosmortals-1.0.4-1.20.1.jar and mediafilez.forgecdn.net/files/8781/490/artificers-fabric-1.20.0%2B1.21.1.jar. Keep both licence notices and credits in licenses/.

Mythos' creature models are Java code (LayerDefinition), not Blockbench files. A javap listing of the model class is enough to rebuild the cubes: /tmp scripts in the pick thread read MinotaurModel this way (91 cubes, 256x256 texture). Never run the downloaded jars.

## Andy's notes, and how this plan reads them

- A1 light crested panoply: "it should go to a realm or the last consul members". The Pillared consul is the Pillared folk's old ruler (OldRuler, People.PILLARED, tomb guard in TombGuard). So the Pillared tomb guards wear the light set, and the living realms of the plains that came after them can field it (k2).
- A2 heavy panoply: "rival warm weather realm gear or consul high ranks". Read as both: the consul himself and the guard he rallies at half health wear the heavy set, and living savanna and desert realms field it as their shield-wall (k2). Claude's call; Andy can pick one.
- B2 shield tactics: "i like the tactics, more and different ones per realm". Each realm creed gets its own shield-wall habit (k2).
- B7 the minotaur's small hall: "show me both minotaur models, ill pick or add both". Waiting on Andy (decision card in the thread). Comparison: previews/minotaurs-compared.png.
- C5 wine courage: "all these things should be used and found in those realms". Olives, oil, amphorae, marble and wine-courage belong to the Pillared folk's old cities and the plains and warm realms after them: grown, cooked, sold and found there first (k7).
- D8 salvage bag: "give this functionality to smiths". No bag: a town smith takes gear apart for a fee and gives back repair material (k8).

## Patches (one task each; tracks run in parallel, a track's next task opens when its last merges)

Track K (Kingdoms):
- k1 Bronze panoplies: A1, A2, A7. Armory sets "crested bronze" (light) and "heavy bronze" on the vanilla layers plus their own 3D helm models from Mythos (helm item JSON + helmet entity textures). Crest and skirt take dye. Bronze repair, 30% durability, armour-wear rules. Light set counts as light armour, heavy as heavy. Heavy set: too heavy to be lifted by snatchers (hook for k3). Three banner patterns (owl, horse-man, chevron), our own drawings, found as loot in Pillared ruins. Pillared TombGuard wears light; OldRuler (consul) and his rallied guard wear heavy.
- k2 Bronze shield-walls and realm tactics: B1, B2. GuardKit rows: bronze costs copper + tin from stores, under iron. Plains realms field the light set, savanna and desert realms the heavy one. ShieldSense gets a guard cycle (shield up, circle, commit) and a guard break (sound + short opening). Tactics differ by creed: Crown holds a line and advances on the call; Chivalry steps out to meet one foe at a time; Conquest presses forward and pins with the pike (p3); Faith locks shields round its priest or banner; Coin lets the crossbows (p2) shoot from behind the shields; Old Blood ambushes, shields down until the charge. Claude's list, Andy may change it.
- k3 Peak harpies: B3. A second harpy kind on jagged and stony peaks and windswept hills, nests with armoured guards, dive-grab-lift-drop, takes livestock and villagers; heavy armour can't be lifted. Herders near peaks roof their pens. Our cliff singer stays as it is.
- k4 Winged horse taming: B4. WonderHorses winged horses: crouch-feed apples (golden apple at once), a bridle (minotaur drop) put on while it bucks, saddle + horse armour, Wind Surge ram charge on a key, may pass portals.
- k5 Minotaur: B6, B7. Roar opener, charge that rams walls and stuns itself, combo sweeps, shove, overhead that breaks or knocks away a raised shield (a "don't block" tell). B7 lone hall under plains, savanna and dripstone caves. Model per Andy's pick (keep ours / theirs / both). Drops the bronze core (k6) and the bridle (k4).
- k6 Bronze owls and the old builders' temples: B5, B8. Small marble temples on the plains with owl statues; a core wakes one as a companion (follow/guard, fold into an item, heal with bronze, fireproof), upgrades: fly it and see through it, screech that staggers. Tinkerer studies and upgrades it. Needs C4 marble (k7) first, or ships marble itself.
- k7 Olives, oil, amphora, marble, wine courage: C1-C5 (Kitchen + Kingdoms placement). Olive tree and wood set; olives sealed in an amphora and fired to oil; oil marinates up to 8 of one food (+2 hunger, +50% saturation) and fuels lamps; amphora (fill one at a time, seal, fire, 4 servings, keeps contents when picked up); marble family (marble, bricks, pillar, smooth, gold-veined smooth); wine gives a short boldness against being overcome. Per Andy's C5 note: olive groves, amphorae and marble show up in Pillared ruins and in plains/warm realms' towns, markets and trades first.
- k8 Smiths salvage: D8. A town smith takes broken or unwanted tools, weapons and armour apart for a fee; a chance of one repair material back per piece.
- k9 Commissioned officer's armour: D1. A 3D set through FrontierArmour / tools/gen_frontier_arms.py (iron, steel, netherite), plume and gem in realm colours; worn by gunners' officers, caravan captains, Marksman players.

Track P (Powers):
- p1 Bronze arms: A3, A4, A5. The Pillared folk's old-age arms (OldAgeArms: leaf spear, old round shield, legion blade) get bronze versions with Mythos' 3D models: round dished shields painted with the bearer's realm sigil (loot only, repair with bronze), long bronze-headed spear (thrown, picked back up), leaf-bladed short sword. Pattern-forged like the other old-age arms.
- p2 Repeating crossbow + steadied shot: D2, D3. Box-fed crossbow (real bolts, Tinkers bench). Muskets and arquebuses get hold-to-steady; a heavy ball sunders armour for a few seconds.
- p3 Pike: D4. Tinkers pike head; brace (Impale) holds the first foe that enters the space in front; works on cavalry, elephants, the minotaur's charge.
- p4 Explosives: D5, D6, D7. Trap (unseen past 8 blocks), mine + remote detonator (reverse order), thrown bomb, all from real powder; blueprints inscribed by a Mage with a spell (frost ring, fire blast, launch, arcane rain, sky bursts) using our elements; pocket mortar (16 s, real shells).

Track C (classes, Kingdoms class trees):
- c1 Ranged nodes: E1, E3, E4, E7. Archer/Marksman: draw-speed stacks; doubled next hit refunded on a kill; dash-in (roll movement) with instant reload (real round) and 8 s armour pierce; blunderbuss cone blast; frost and searing shots.
- c2 Thief and Tinkerer nodes: E2, E5, E6. Smoke bomb cloud (allies hidden, enemies inside glow; GuardWatch loses you); mark a cone for mortar fire (needs a placed mortar, real shells); Sorcerer fire volleys that turn on the caster with no foe near, and a chance for a flame shot after a hit. c2 needs p4 for the mortar.

Order: k1 before k2 and p1; k7 before k6 (marble); p4 before c2; k5 waits on Andy's B7 pick for its model only.

## Lore (new), for Andy to approve before building

- The Pillared folk fought in bronze: a crested, light panoply for the line and a heavier one, crested side to side, for the consul's own. Their heirs on the plains still forge it where iron is dear, and the warm realms took the heavy kind for their shield-walls. Bronze is the poor realm's plate.
- On the high peaks nest harpies of another kind than the singers of the sea cliffs: they do not sing, they stoop. They take lambs and, when hungry, people, and drop what fights them from a height. A man in heavy plate is too much for them.
- The builders of the labyrinths, still unnamed, also raised small marble temples above ground and set bronze owls to watch them. The owls sleep. The bronze heart a minotaur carries wakes one, and it serves whoever woke it.
- The olive grows where the Pillared folk lived. Their heirs press it, seal it in painted jars and fire it to oil; the same jars carry their wine, which is drunk before a fight for nerve.
- Some realms commission officers for their guns and caravans: a plated coat, a brimmed helm with the realm's plume, a stone set in the breast as the commission's seal.

## Row check (34 picked)

A1 k1, A2 k1, A3 p1, A4 p1, A5 p1, A7 k1, B1 k2, B2 k2, B3 k3, B4 k4, B5 k6, B6 k5, B7 k5, B8 k6, C1-C5 k7, D1 k9, D2 p2, D3 p2, D4 p3, D5 p4, D6 p4, D7 p4, D8 k8, E1 c1, E2 c2, E3 c1, E4 c1, E5 c2, E6 c2, E7 c1. A6 and D9 not picked.
