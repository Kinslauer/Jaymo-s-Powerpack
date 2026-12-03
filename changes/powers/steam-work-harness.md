# Steam work harness: a lesser two-arm harness from the steam towns that only digs and builds, on steam
- Andy's pick E2 from Adventurer's Harness (patch 8 of docs/OctoHarness-Plan.md; our own code), with his note "only steam, not sold by the tinkerer". It's a new item, the Steam Work Harness: two brass arms and a little boiler, strapped on the back. It has no recipe, and the Mad Tinkerer doesn't sell it. Only the steam towns' engineers sell it (Kingdoms), one a day.
- **Wear it** in the back slot (the worn panel, or the back-slot swap key), so it goes over any armour.
- **Controls with no Rig on:** J puts the arms out to work or folds them away. Sneak + J opens its hold: a tool slot, twelve block slots and four fuel slots. A row of tiles under the blocks works the switch and picks the five build shapes (plane, hollow plane, circle, ring, stairs), because it has no Rig menu of its own. If you also wear Rig pieces, the Rig menu's Octo groups show for it (Work Arms, Core Hold, the shapes). Any entry it can't use is greyed out.
- **What the arms do:** they dig and build exactly as the Octo Core's Work Arms do (left click or drag a box to dig it with the hold's tool; right click two corners to lay a shape from the hold's blocks), with less:
  - two arms;
  - 5 blocks of dig reach and 6 of build reach;
  - a box of at most 3 a side and 27 blocks;
  - 30% slower digging;
  - no torch-setter.
  
  They never fight, walk, climb or throw cables.
- **Runs on steam, never Rig charge.** Right click the harness with fuel on the cursor to load it. While it's worn, its firebox burns the fuel into steam (600 at most). A coal gives 160 steam; each block costs 3 steam to dig and 2 to lay. The item bar and the hold show the steam. With none left, the arms stop. As the steam runs low, they move slower.
- **Look:** the Octo arms' model with only the upper pair, in boiler brass with no lights, round the pressure tank's body slung on the spine as the boiler. It sits out over a chestplate. It puffs steam off its valve while the arms are out, more while they dig, with a hiss now and then. It's drawn the same on anyone who wears one, so the steam towns' workers show theirs (Kingdoms puts it in their body slot), and their claws strike at the work with each swing of the hand.
- If an Octo Core is worn as well, the Core's arms are the ones that work.
- `rig/SteamHarness` (new); RigOctoWork (works from the harness: `rig`, `active`, harness reach and box, steam paid, two arms, its firebox), RigOctoHoldMenu (the harness's hold), RigOcto (harness picks, tick), Baubles (back slot takes it); client: `rig/SteamHarnessLayer` (new), RigOctoClient (harness and worker poses, brass draw), RigOctoHoldScreen (harness panel and tiles), RigClient (J and Sneak + J), RigMenuScreen (harness entries), DismemberLivingEntityRendererMixin; item model, icon (tools/gen_rig_octo.py), lang.
- Built; not played.
