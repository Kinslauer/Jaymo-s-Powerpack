# Five new civic town buildings (Schoolhouse, Archery Range, Town Library, Mage Tower, Ranch)

Settlements now raise five new original town buildings through Kingdoms' builder crews, Mason's Table and staked plots (`Buildings`, `JobHalls`, `CivicHalls`):

- **Village Schoolhouse** (`schoolhouse`, distinct from Weapon Forms' `training_hall`): regional hall with front bell, student desks and chairs, bookshelves, slate blackboard and teacher's lectern; staffed by a new **Teacher** profession (`Professions.TEACHER`, `TownTrades`) who gathers village children for daytime lessons. (Checked shipped structure mods and `.nbt` templates first; none shipped a village schoolhouse.)
- **Archery Range** (`archery_range`): outdoor shooting yard beside the barracks with covered shooting pavilion, fletching table, weapon racks and three hay-backed target lanes where off-duty town archers practise shooting arrows.
- **Town Library** (`town_library`, distinct from `Library`, the masons' pattern-book catalogue): dedicated reading hall with bookshelves, tables and lecterns; staffs a Librarian, attracts idle villagers to read, and grants faster, cheaper study in `Research`.
- **Mage Tower** (`mage_tower`): three-storey stone-and-timber tower with reagent store, amethyst-lit enchanting study and top casting chamber; anchors idle `CourtWizards` during work hours and grants bonus caster XP on passed `WizardTrials`.
- **Ranch & Livestock Yard** (`ranch`): upgrades the starter `pen` with divided fenced paddocks, double entrance gates, water troughs, a gabled feed-and-tack barn, initial livestock stocking (`Gatherers`, `Farmers`), and a new **Rancher** profession (`Professions.RANCHER`) who tends injured livestock, shears sheep, milks cows into town storage and breeds herds in turns alongside `Slaughter` and `Farmers`.

Built with `./gradlew.bat build --no-daemon`; not tested in-game.
