# Jaymo's Kitchen: MODLOG

A cooking minigame for Minecraft Java 26.3 (Fabric).

## Design
- **Where:** sneak + right-click a lit Campfire, Soul Campfire or Smoker with an empty hand. Normal use of
  those blocks is unchanged.
- **The minigame (recipe sequence):**
  - Pick a dish. The card shows its steps.
  - Ingredients are taken from your inventory when you start.
  - Press the buttons in the right order: the ingredients, a few decoys, and the Stir / Flip / Bake actions.
  - A timer runs.
- **Quality:**
  - **Perfect:** no mistakes, finished within par time. Extra hunger and saturation, plus a buff.
  - **Good:** 1-2 mistakes, or slower than par. Normal stats.
  - **Burnt:** 3 mistakes, or time ran out. Weak food, and it may give Hunger.
- **Dishes:** Hearty Stew, Mushroom Risotto, Sweet Berry Pie, Grilled Salmon, Honey-Glazed Chicken.
  - Each is one item.
  - Quality is stored on the stack (a custom component), and it sets the food stats and the name.
- **Authority:** the server runs each cooking session. The client sends only button presses, so it works on
  servers too.

## Environment
- Windows 10, i5-6600K, 16 GB, GTX 960.
- JDK: Temurin 25.0.4.
- `GRADLE_USER_HOME=E:\gradle-home`, because C: has little free space.
- Versions are copied from `universal-modder/examples/minecraft-gta5-passthrough/mc`: Loom 1.18-SNAPSHOT,
  loader 0.19.5, Fabric API 0.161.0+26.3, Gradle 9.7.1.

## Log
- **Setup:**
  - Installed JDK 25 and Python 3.12 with winget. Minecraft 26.3's version JSON asks for Java 25.
  - `genSources` took about 4 minutes on the first run. I unzipped the sources jars to search them.
  - The Fabric API jars ship without sources, so I read their signatures with `javap`.
- **26.3 API facts this mod relies on:**
  - `ResourceLocation` is now `Identifier`.
  - Screens draw through `extractRenderState(GuiGraphicsExtractor, ...)`, with `graphics.text`,
    `centeredText`, `fill` and `item`.
  - A screen is opened with `minecraft.gui.setScreen(...)` and read back with `gui.screen()`.
  - `ServerPlayer.drop(stack, throwRandomly, Prediction)` takes a third argument.
  - `Items.registerItem` is private, so items register with `Registry.register(BuiltInRegistries.ITEM, key,
    new Item(props.setId(key)))`.
- **Quality:** each tier is stamped onto the stack as FOOD, CONSUMABLE, ITEM_NAME and LORE components. No
  custom component type is needed, and different qualities don't stack together.
- **Art:** 16x16 pixel grids drawn with Pillow (`tools/gen_assets.py`). No vanilla textures are copied.
- **Stations (user request):**
  - The campfire offers only grill dishes, meaning dishes whose actions are all Flips (`Dish.grillOnly()`).
  - The Furnace (newly added) and the Smoker offer the multi-step dishes.
  - Honey-Glazed Chicken lost its Simmer step so it counts as a grill dish.
  - The server also refuses a dish started at the wrong station.
- **Campfire grill minigame (user request):**
  - The campfire replaces the button sequence with an animated grill (`Grill` on the server, `GrillView` on the
    client).
  - The server tracks how long each side has been face-down; doneness = ticks / `grillTicks` (salmon 100,
    chicken 140).
  - The client predicts the cooking between updates.
  - The top side's colour shows its doneness: raw → golden → brown → black.
  - The bottom side shows as an edge strip and as smoke: light wisps from 0.7, thick dark smoke above 1.0.
  - Results: Perfect is both sides in 0.8–1.0. Undercooked is a side below 0.6. Burnt is one side above 1.0
    (Hunger). Charred is both sides above 1.0 (Hunger II and Nausea).
  - A side reaching 1.6 ends the cook automatically.
  - Burnt now always gives Hunger (it was a 50% chance), at every station.
  - 26.x key codes are SDL-style: `InputConstants.KEY_SPACE` is 44, not GLFW's 32.
  - I previewed the colour ramp with a Python mock of the draw code before playing.
- **Creative mode:** `player.hasInfiniteMaterials()` skips both the ingredient check and the ingredient
  cost.
- **Dough and pizza (user request):**
  - New items: Cooking Oil and Dough.
  - Cooking Oil is a shapeless recipe: a glass bottle plus 3 × `#c:seeds` (Fabric convention tag).
  - Dough is made on a **prep board**: sneak + empty hand on the top face of any block that has a sturdy UP
    face and no block entity.
  - Prep uses a bowl (handed back), a water bottle, oil, and 3 wheat. The wheat is my addition, for flour.
  - Prep minigame: hold-to-pour water and oil into bands, then alternate A/D to knead.
  - Pours and the knead run client-side. The client reports the levels and `Prep.score` (shared code) judges
    them. The server enforces a minimum time.
  - Pizza: `Dish.Method.OVEN`, furnace only. It reuses the grill clock with a single side and no flip
    (`judgeOven`: CHARRED above 1.3). `OvenView` draws a stone oven, a rack, a pizza that slides in, and
    smoke.
  - Dishes now declare their own `Method` and stations; this replaced the `grillOnly()` rule.
  - `Step` uses suppliers, since mod items register after the enum loads. `matches()` accepts a potion only
    if it holds `Potions.WATER`.
  - All mod items are in the Food & Drinks creative tab (`CreativeModeTabEvents.modifyOutputEvent`; this
    Fabric module was renamed in 26.x).
- **Prep surfaces narrowed (user request; a campfire was being used as a prep board):**
  - Prep surfaces now come from the block tag `jaymoskitchen:prep_surfaces`: planks, logs, all slabs,
    overworld stone, cobblestones, stone bricks, and polished stone variants.
  - Only the top face counts.
  - The sturdy-face check is gone, because a bottom slab's top face isn't "sturdy".
- **Content drop 2:**
  - **New Smoke minigame (`Dish.Method.SMOKE`, Smoker only):**
    - The heat cools on its own; holding the fan raises it.
    - Random gusts push the heat either way for 10–20 ticks.
    - Ticks with the heat in the band [0.45, 0.65] cure the meat (200 needed). Ticks above 0.8 scorch it.
    - Judging (`Smoke.judge`, shared): Perfect is ≤5 scorch ticks and ≤30 cold ticks; Burnt is ≥25 scorch;
      Charred is ≥60 (it ends early). Running out of time (900 ticks) is Undercooked.
    - As with prep, the simulation runs on the client and the server checks a minimum time.
    - `SmokerView` draws the heat gauge, the progress bars, a smokehouse with the meat hanging (it darkens as
      it cures and chars), coals that glow with the heat, and a bellows.
  - **8 new dishes:**
    - Smoke: Smoked Ham, Beef Jerky.
    - Grill: Mutton Kebab, Glazed Pork Chop (with new grill sprites).
    - Oven: Rustic Bread, Apple Tart (with new oven sprites).
    - Sequence: Fish Stew, Pumpkin Soup.
  - The cooking panel is now 240 tall, with a 23px dish-list pitch to fit 8 Furnace dishes.
- **Difficulty pass (user request: harder, randomised):**
  - **Sequence:**
    - 3 decoy buttons instead of 2.
    - Base par is now 34/step (was 40); the burn limit is 70/step + 80 (was 80/step + 100).
    - Each session scales par ×0.85–1.15 and the limit ×0.9–1.1.
  - **Grill:**
    - Doneness is now accumulated as floats, at heat / grillTicks per tick.
    - The heat is re-rolled (×0.8–1.3) on every flip. A soul campfire is ×1.3.
    - The client gets `heat` and draws the flames that much taller.
    - The golden threshold is now 0.85 (was 0.8).
  - **Oven:** the heat re-rolls (×0.7–1.4) every 30–80 ticks on the server, which pushes an update; the
    flames scale with heat².
  - **Smoke:**
    - Cooling is random per session (0.0035–0.0065).
    - Gusts are 0.008–0.017 strong, last 8–22 ticks, and come every 20–70 ticks.
    - The band is now 0.46–0.62, scorching starts at 0.78, and curing needs 220 ticks.
  - **Prep:**
    - The server slides each mix's bands (water ±0.12, oil −0.08/+0.12) and sends the shifts with STARTED.
      `Prep.score` uses the session's shifts.
    - Each pour starts at 1.0–1.4× the base rate and accelerates.
    - Kneading needs 20 presses in 110 ticks.
- **Content drop 3, "Nether Kitchen":**
  - **New station:** the Blast Furnace.
  - **New Sear minigame (`Dish.Method.SEAR`):** 5 rounds. Each round puts a target at a random spot and
    sweeps the marker faster. Pressing in the core is perfect, in the zone is good, anywhere else misses.
    Judging (`Sear.judge`, shared): 3 misses is Charred, 2 is Burnt, 0 misses with ≥4 perfects is Perfect.
    The simulation runs on the client; the server checks that the rounds add up and a minimum time passed.
    `SearView` adds a sear stripe per hit and a charred blotch per miss.
  - **New dishes:** Blazing Steak and Magma Rabbit (Sear), Crimson Skewer (Grill, kebab sprite), Nether
    Wart Stew (Sequence).
  - **Soul campfire:** grills hotter and draws blue flames.
  - `SmokeUpdate` was generalised to `SimUpdate` for both client-simulated minigames.
- **Quiver (user request; not cooking):**
  - Vanilla Java 26.3 has no quiver asset, so I drew an original Bedrock-style sprite.
  - **Storage:** a `jaymoskitchen:quiver_contents` component holds a list of `ItemStackTemplate`s, up to 32
    arrows of any type in `#minecraft:arrows`. Vanilla `BundleContents` couldn't be used: its capacity is
    hard-coded to a weight of 1, which means 64 arrows.
  - **Loading:** bundle-style clicks load and unload it; it has a fullness bar and a tooltip.
  - **Ammo:** `PlayerMixin` injects into `getProjectile` before the inventory scan and returns a stand-in copy
    of the quiver's top stack (tracked in a weak-key map). `ProjectileWeaponItemMixin` runs at the RETURN of
    `useAmmo`, works out how many arrows the bow split off the stand-in, and removes that many from the quiver.
    This covers both bows and crossbows.
  - **Worn = carried:** the off-hand quiver, else the first one in the inventory. Each server tick, the quiver's
    contents are mirrored into a Fabric attachment (`worn_quiver`, synced to all tracking clients), because
    other players' inventories aren't synced to clients.
  - **Rendering:**
    - `AvatarRendererMixin` (TAIL of `extractRenderState`) puts a `QuiverRenderData` into the render state:
      one shaft per 2 arrows, 16 at most, each with the fletching colour of the arrow it stands for.
    - `QuiverLayer` (registered via `LivingEntityRenderLayerRegistrationCallback`) submits `QuiverModel`, which
      is built on the PlayerModel skeleton like the cape: a diagonal tube, rim, end cap, a strap across the
      chest, and 16 shafts whose visibility is set in `setupAnim` from the state.
    - Each fletching is its own `QuiverModel.Fletching` instance, submitted with that arrow's tint. Submission is
      deferred, so part visibility can't change between submits.
  - **Recipe:** 5 leather + 2 string.
- **Leg shots (user request):**
  - `AbstractArrowMixin` injects at the `doPostHurtEffects` call inside `AbstractArrow.onHitEntity`, so it
    only fires after real damage. It covers arrows, tipped arrows and spectral arrows; tridents have their
    own `onHitEntity`, so they're excluded.
  - The `EntityHitResult` location is where the arrow's path clips the target's (slightly inflated)
    bounding box. Height = (hitY − feetY) / bbHeight, and ≤ 0.375 counts as legs.
  - Only player-fired arrows count, so skeletons don't hobble you.
  - A leg shot gives Slowness I for 3 s, or Slowness II for 5 s on a crit (full-draw) shot. Further leg shots
    stack +1 level up to III and keep the longer duration; stronger existing slowness is left alone.
  - Feedback: crit particles and an attack-crit sound at the impact point.
  - Legless mobs are listed in `jaymoskitchen:no_legs` (entity type tag).
- **Corpses (user request):**
  - **No poof:** `LivingEntityMixin` swaps a dying Mob (not players, not `#jaymoskitchen:no_corpse`) for a
    `CorpseEntity` at the `broadcastEntityEvent(60)` point of `tickDeath`.
  - **Loot capture:** while `dropAllDeathLoot` runs, `EntityMixin` catches every
    `spawnAtLocation(ServerLevel, ItemStack, Vec3)` into the mob (via the `CorpseCapture` duck interface).
    XP still drops normally.
  - **The corpse's look:** the mob's `saveWithoutId` NBT, with heavy keys stripped, plus its `id`, synced as
    an SNBT string. There's no compound-tag entity data serializer in 26.3.
  - **Client rendering:** the client rebuilds the mob from that look (not added to the world) and draws it
    with its own renderer, deathTime forced to 20 (keeled over) and the red overlay cleared. Sheep colours,
    armour and variants come through.
  - **Kinds** (`CorpseKind`), from tags plus `instanceof Animal`:
    - ANIMAL: pick up with an empty hand into a `CorpseItem` (Slowness I while carried; named "Cow Corpse").
      Use it on a Butcher Block to lay it on top, then chop 3× with an axe for the loot plus one bonus food.
    - ZOMBIE: right-click to search (drops loot), burn to ash (80 burning ticks); reanimates at 6000 ticks,
      gear stripped.
    - SKELETON: fire-immune; each right-click gives 1 bone (1–3 rolled; loot-table bones removed), and the
      last bone drops the rest of the loot and removes the corpse.
    - OTHER: search, then burn or let it rot (12000 ticks).
  - **Fire:** flint and steel or a fire charge ignites a corpse; fire and lava work through vanilla's entity
    fire handling. A corpse that died burning keeps burning.
  - **Butcher Block:** crafted from 2 stacked logs; cube_bottom_top with two log end-grains on top; axe-
    mineable; drops itself.
  - **Verified headless** (`runServer` + RCON, EULA accepted by the user): 4 corpses with no loose items, and
    the slime was excluded. Kinds and loot were correct (zombie: rotten flesh; skeleton: Bones 3; cow:
    leather + 3 beef). The creeper corpse burned away, the skeleton corpse ignored fire, and the zombie corpse
    with Age 5990 got back up.
- **Gotcha (crash on the first in-game corpse, a chicken):**
  - *Symptom:* "Tried to access entity ID before ID assignment", thrown from
    `ItemModelResolver.updateForLiving`.
  - *Cause:* in 26.3, entities created but never added to a level have no ID, and living-entity renderers call
    `getId()`.
  - *Fix:* give the client-side body a negative ID (`-1000 - corpseId`).
- **Pmeh and joints (user request):**
  - **Pmeh:** an extra pool in `data/minecraft/loot_table/blocks/tall_grass.json` (copied from vanilla 26.3)
    drops 1–2 Pmeh when either half is broken with shears (`minecraft:tool/can_shear`). Verified with
    `loot spawn … mine … shears` over RCON: Pmeh with shears, none without.
  - **Prep board recipes:** `Prep.Recipe` is DOUGH or JOINT (1 Pmeh + 1 Paper). Right-clicking a prep surface
    with Pmeh in hand opens rolling directly; `OpenPrep` carries a recipe hint, and `StartPrep` carries the
    recipe.
  - **`RollingScreen` (client-simulated; `Rolling.score` is shared):**
    - Grind: hold and circle the mouse around the grinder. The angle delta accumulates per frame; 5–8 turns
      within 200 ticks.
    - Sprinkle: hold over the paper. Herb falls at the cursor ± jitter into 8 stretches, at a per-roll random
      rate. Evenness = 1 − Σ|stretch − share| / 2; below 0.6 is ruined, ≥ 0.82 can be Perfect.
    - Roll: hold and drag up and down. Per-tick |dy| between 1.5 and a random 7–10 rolls it; faster adds tear
      damage, and 30 tears it. A Perfect needs ≤ 5 tears and must finish within 240 ticks.
  - **Joint:** 4 durability = 4 puffs, used with the TOOT_HORN animation; ember particles while drawing, a
    smoke puff and a soft sound on finishing. No effect yet (waiting on the user).
  - **Gotcha:** `gen_assets.py`'s palette is one shared dict, so new single-character keys silently recoloured
    older sprites. The new sprites use punctuation keys.
- **Carrying big corpses (user request):**
  - Animals whose rebuilt body is ≤ 0.5 wide and ≤ 0.8 tall (chicken, rabbit, babies) still pocket as an item,
    which no longer slows you.
  - Bigger animals are carried. Players can't be vehicles: `startRiding` refuses targets whose type
    `!canSerialize()`, which includes the player. So the corpse stores a synced `CARRIER` entity id instead
    (never saved).
  - Each tick it sets its position 0.85 in front of the carrier at +0.65 height, with no physics, and gives the
    carrier Slowness I. It drops if the carrier dies, leaves, or ends up more than 4 blocks away. One corpse
    per player.
  - `CorpseRenderer` overrides `state.x/y/z` from the carrier's lerped position and yaw, so it's smooth every
    frame.
  - While carried it isn't pickable, so the crosshair passes through; right-clicking any block sets it down
    (onto the top of a Butcher Block). This check runs first in the `UseBlockCallback`.
- **Joint effects (user request):**
  - Every puff gives Hunger (15 s) plus one random effect for 20–45 s.
  - Rolled joints get a `joint_quality` component: Perfect rolls are PERFECT (good effects only), tears ≥ 0.5
    make it TORN (bad only), and otherwise it's CLEAN (either). Joints without the component count as CLEAN.
  - Names: "Perfect Joint" / "Joint" / "Torn Joint".
- **Corpse fixes (user feedback):**
  - **Fire:** the full-body vanilla fire overlay is off for corpses (`state.displayFireAnimation = false` after
    `super.extractRenderState`). Burning corpses instead smoulder on the client: small flames and lava embers
    from inside the body, and smoke from the top.
  - **Spiders / silverfish / endermites:** their death flip is 180°, pivoting at the feet, so the model ended up
    under the block. The renderer lifts those bodies by their height. The entity itself already rested on top
    (RCON: the spider corpse sat at y = −59.0 on a block at −60).
  - **Creepers:** burning plays the primed hiss, then after 30 ticks the corpse explodes (power 3, or 6 if
    charged, using MOB griefing rules). Verified over RCON: the corpse was gone and the block under it was air.
  - **Butcher block:** an axe chops; an empty hand now takes the corpse back off the block.
  - **Carrying:** sneak + empty hand picks up any non-animal corpse (skeleton, spider, creeper, zombie…), always
    carried, one at a time. A plain click still does the kind's own action. Only animals can be pocketed.
- **Tuning (user feedback):**
  - Smoulder: now every tick, with two small flames, an occasional full flame, lava embers half the time, and
    smoke (sometimes large).
  - Creeper fuse: 120 ticks (was 30). It hisses when it catches and again 30 ticks before going off.
  - **Carry pose:** carried bodies are no longer in the fallen-over death pose (`deathTime` 0) and are laid on
    their backs across the arms, using world-space rotations about the carry point in `layAcrossArms`:
    - Tall bodies (height > 1.1 × width) face away, tip back 90° about the carrier's right axis (face up, head
      toward the carrier), then swing 90° about Y so they lie across, centred by h/2.
    - Long bodies already face sideways, so they roll 180° about the right axis (legs up), lifted by h/2.
  - 26.3's `PoseStack` uses `rotate(Quaternionfc)`, not `mulPose(Quaternionf)`.
- **Burn timing fix (user: "the creeper did not explode"):**
  - *Cause:* the fuse (120) was longer than the burn-out (80), so creeper corpses turned to ash first.
  - Burn-out is now 300 ticks (15 s) and the creeper fuse 160 ticks (8 s).
  - Once a corpse has started burning, it's kept alight (`setRemainingFireTicks(20)`) until it's consumed;
    only water or rain puts it out.
  - Verified over RCON with just 1 s of initial fire: both corpses were still burning at 4 s, the creeper
    exploded by 9 s, and the zombie burned away between 9 s and 17 s.
- **First build:** a single compile error, the `drop` signature above. `runClient` reached the title screen
  with `jaymoskitchen 0.1.0` loaded and no model or texture errors.

## Butcher table tweaks
- Ground corpses are drawn shifted back by half their height along the direction they keel over (yaw's (cos, sin)), so the body's middle sits over the corpse position (the middle of the butcher block) instead of its feet. Spiders, silverfish and endermites keep their upside-down lift.
- New tag `jaymoskitchen:big_carcasses` (cow, mooshroom): these need a 2x2 square of butcher blocks. They're set down on the shared corner nearest the click (`CorpseEntity.tableSpot`); a single block is refused with `message.jaymoskitchen.corpse.big_table`.
- Carrying a big carcass gives Slowness III (other carried corpses: Slowness I).

## Versioning
- Each release bumps `version` in `gradle.properties` (fabric.mod.json reads it). 0.1.0 = first multiplayer build; 0.1.1 = butcher table tweaks (centering, 2x2 cow table, Slowness III). Next: 0.1.2. Bump the middle number for a content drop (0.2.0).

## 0.2.0: Horse drop (saddlebags, wagon, carriage)
- **Saddlebags** (`horse/Saddlebags`, `SaddlebagItem`, `SaddlebagContainer`, `mixin/AbstractHorseMixin`). Recipe: leather, string, leather over two bundles (any colour). Equippable in the BODY slot for `#can_wear_horse_armor` (horse, plus any vanilla undead horses in that tag). The contents live on the bag stack (`minecraft:container`, 15 slots), so taking the bags off, shearing, or the horse dying keeps the goods in the bags. Burning the item drops them.
  - The mixin makes `getInventoryColumns` return 5 while bags are worn, so the vanilla horse screen shows a donkey-style 5x3 grid. `openCustomInventoryScreen` opens it on a `SaddlebagContainer`, a shared view onto the bag's component (keyed by stack identity) that is written back on every change. `hasInventoryChanged` closes the screen if the bags come off. Equipping bags while the screen is open needs a reopen to show the slots.
  - Client: `SaddlebagModel` (built on the horse skeleton) with a pouch on each flank and a strap over the back. The pouches bounce out and sway with the gait, and get bigger as they fill. Drawn by `SaddlebagLayer` on armour-wearing horse renderers.
- **Wagon** (27 slots plus a bench seat for one passenger) and **Carriage** (54 slots, canvas cover) share one entity class, `CartEntity`.
  - Placing: the item places it facing your way. Recipes: wagon = chest, stick, 2 planks and 2 logs; carriage = 3 wool, 2 chests, a plank and 2 logs.
  - Hitching: right-click it while riding a tamed adult horse (any `AbstractHorse`), or while leading one on a lead. Right-click again from the saddle to unhitch.
  - Moving: it follows on a rigid pole (2.1 or 2.7 blocks from the horse's centre), facing the horse, with step height 1. It comes unhitched if it ends up more than about 6 blocks from where it should be.
  - Speed: hitching adds a transient `jaymoskitchen:towing` speed modifier to the horse (-15% wagon, -25% carriage), removed on unhitch.
  - Interacting: right-click to sit on the wagon (sneak to open its chest). The carriage opens its chest on right-click. Three hits break it and drop the contents and the item; in creative it breaks in one hit.
  - Syncing: the hitched horse is saved as `Hitch` (UUID) and found again after a reload. While hitched, the client swallows position packets (a custom `InterpolationHandler`) and computes the cart's position itself from the horse, which keeps it smooth.
  - Client: `CartModel` (wheels spin with distance travelled) and `CartRenderer`, which draws real chest items in the back. Generated textures are `entity/cart.png` (oak, dark wood and canvas regions) and `entity/saddlebag.png`.
- Verified over RCON: the cart settles on the ground; hitching through the saved `Hitch` UUID follows at exactly 2.1 blocks and faces the horse; the towing modifier is -0.15 and is removed on unhitch; the cart climbs a 1-block step; saddlebag contents persist on the horse's body item.

### 0.2.0 fixes after first playtest
- Fixed a black screen on launch: `CartRenderer` built an `ItemStack` in a static initializer before components were bound, so the resource reload failed.
- Fixed saddlebags not drawing: the layer was registered on a tag check, but tags aren't bound while renderers are made. It is now registered by type (horse, zombie horse, skeleton horse).
- Remodelled the wagon and carriage in vanilla style. `tools/gen_carts.py` holds the box list and generates both `CartShapes.java` and the textures `entity/wagon.png` and `entity/carriage.png`. Each box gets its own UV patch, painted per material and face: planks; dark wood; canvas; a chest with an outline and band; iron; round spoked wheels with see-through gaps, built from 3 overlapping boxes. The chests are modelled boxes, not items. All parts touch: the wheels meet the sides, the bed rests on the axles, and the shafts meet the floor. The old `cart.png` was removed.
- Riderless hitched horses stand still: `getNavigation().stop()` runs every tick.
- Pulling by hand: right-clicking the front of a cart (the forward component of the click is more than 0.3 of the hitbox width) makes the player the puller. Pole length is 1.6 (wagon) or 1.9 (carriage); drag is -25% or -35%. Right-click again to let go. A carriage can only be pulled while empty and is dropped if items go in. Hitch state is now "puller" (any LivingEntity); only horses persist through a reload.
- The chests on the carts are now vanilla's own: `ChestModel` (`ModelLayers.CHEST`, or `DOUBLE_CHEST_LEFT`/`RIGHT`) with the `Sheets.CHEST_REGULAR` sprites, so they follow resource packs. The wagon has a single chest in the back with its lock facing the tailboard. The carriage has a double chest lengthwise down the middle, since a double chest is too wide to fit across it. The modelled chest boxes were removed from `gen_carts.py`.
- Horses keep their native speed while pulling: the towing slowdown now only applies to a player pulling a cart by hand.

## 0.2.1
- **Build output moved to `E:\jaymos-kitchen-build`** (`layout.buildDirectory` in build.gradle). The project now lives in OneDrive, and its syncing locked files in `build/` so rebuilds failed. Jars are in `E:\jaymos-kitchen-build\libs`.
- **Corpse heads no longer shake.** `clientBody` reset `xRot` to 0 but left `xRotO` at the saved pitch, so every frame blended the two. `xRotO` is now reset too.
- **Carried bodies hang limp:** the arms and legs swing with the carrier's stride (their walk animation), and the head lolls and sways.
- **Fish leave no corpse:** cod, salmon, tropical fish and pufferfish are in `no_corpse`, so they drop their fish as usual.
- **Hostile corpses never rot away:** if the source type's category is MONSTER, the corpse skips the 10-minute rot, so it has to be burned. Zombies still get back up; skeletons still crumble once their bones are pulled. Searching shows a "burn it: it won't rot away" message.
- **Butchering rework.** An axe now butchers an animal anywhere (3 chops).
  - On a butcher block: all its loot, plus 1-2 extra of its meat, plus `ButcheringBonus` extras. These are per animal: hides and leather (70%), bones (40%), feathers, eggs, string, and rabbit foot (20%). Other animals: bones at 40%.
  - On the ground, a "rough job": each loot stack is halved (a stack of 1 has a 50% chance to drop), with no extras.
- **Quiver item sprite:** vanilla's unused quiver sprite, supplied by the user (downscaled 160 to 16 px exactly). `gen_assets.py` lists it in `HAND_MADE_SPRITES`, so only its model JSON is written.
- **Horse Hoe**, a new cart after Jethro Tull's 1701 horse-hoe.
  - Model: small front wheel in a fork, a hooked beam, shafts, three iron tines with blades, and two splayed handles with grips and a brace. `gen_carts.py` gained part rotations (`offsetAndRotation`) for the handles.
  - `CartKind` (WAGON / CARRIAGE / HORSE_HOE) now holds each cart's slots, wheel radius, pole lengths and hand drag.
  - Hoe rack: 5 slots, hoes only. The server uses `HoeRackMenu`, a hopper menu whose slots are swapped for hoe-only ones; the client shows the plain hopper screen.
  - Tilling: while pulled and moving, it tills a rough 3x3 centred 1 block behind it. Each block has a 15%/tick chance; grass, dirt and paths become farmland, and coarse or rooted dirt becomes dirt. Every block tilled takes 1 durability from a random racked hoe, and with no hoes it does nothing. A creative puller (or creative rider of the horse) needs no hoes.
  - Recipe: stick, gap, stick / 3 planks / iron, log, iron.
  - Verified headless: 23 blocks tilled over a pull, and the wooden hoe lost exactly 23 durability.

## 0.2.2
- **Carried corpses hang limp.** The walk animation is replaced by a hanging pose. `Limp` is a render-state data key set by `CorpseRenderer` with a sway value: a slow drift plus a little from the carrier's stride. `ModelFeatureRendererMixin` applies it right after a model's `setupAnim` (so after subclass overrides like zombie arms) by part name.
  - Humanoids: `right_arm`/`left_arm` hang back (toward the ground, the body lying on its back) at about 1.35 rad, and the legs droop 0.45.
  - Quadrupeds: the `*_hind_leg`/`*_front_leg` parts flop out to the sides.
  - Other models just stir with a tiny walk cycle.
- **Butcher blocks for every wood:** oak (keeps the id `butcher_block`), spruce, birch, jungle, acacia, dark oak, mangrove, cherry, pale oak, crimson and warped.
  - Textures: sides and bottom use the log's own vanilla textures (referenced, not copied); the end-grain top is generated in each wood's colours.
  - Recipe: 2 of that wood's logs (tag `#minecraft:<wood>_logs` / `_stems`).
  - Checks go through the `jaymoskitchen:butcher_blocks` tag via `Corpses.isButcherBlock`. `gen_assets.py`'s `write_butcher_blocks()` writes everything per wood, including tags, loot tables and recipes.
  - Fixed a startup crash from building `ItemStack`s at registration; they're made in the creative-tab event.
- **Horse Hoe renamed to Plow** (ids `plow`) and remodelled after the AstikorCarts plow: two big spoked wheels (r = 10) on an axle, long shafts, an A-frame, and five arms behind on a cross bar.
  - Arms: right-click (from the saddle, the back of the plow) lowers or raises them. The front from the saddle unhitches; on foot, sneak + right-click opens the hoe rack. The arms swing between 0.7 and -0.46 rad at 0.12 rad/tick on clients (synced `LOWERED`, saved as `Lowered`).
  - Hoes: each arm carries the hoe racked in its slot, drawn as the real item at the arm's end (the stacks are synced in 5 `ITEM_STACK` entity-data slots).
  - Tilling only happens while lowered. The chance per block per tick is `1 - 0.85^strength`, with strength summed over the racked hoes: wood 1, stone 1.5, copper 1.75, iron and gold 2, diamond 3, netherite 4, other hoes 1.5, creative 10. One wooden hoe gives 15%; five netherite give 96%.
  - Wear is spread evenly across the racked hoes.
  - Verified headless: raised, no tilling; lowered with 1 wooden hoe, 24 blocks over a pull; lowered with 2 netherite, 31 blocks over 9 blocks of travel.

## 0.3.0: Carts and mills drop
Third-party work included, with licences in the jar root:
- **NiftyCarts** (MIT; MennoMax, paul101, jmb19905): the supply cart, animal cart and plow models, their runtime wood-texture layouts, item sprites, the wheel, and the plow GUI. See `LICENSE_niftycarts`.
- **Horse Power** (LGPL-3.0; Gory_Moon): the machine block models, the flour textures, and the default recipes. See `LICENSE_horsepower`.
- `fabric.mod.json` credits both.

### Carts (NiftyCarts port)
- **Line-up:** our wagon stays. The covered carriage is removed (saved ones vanish), as are the 0.2.x single plow and horse hoe.
- **New carts, in 12 woods:** oak, spruce, birch, acacia, cherry, jungle, dark oak, pale oak, crimson, warped, mangrove and bamboo. Each kind is one entity type, with the wood a synced string (`Wood`). Items are `<wood>_supply_cart`, `<wood>_animal_cart` and `<wood>_plow`, plus a `wheel` (8 sticks around a plank).
- **Recipes:** NiftyCarts' — supply cart: plank, chest, plank / plank, chest, plank / wheel, plank, wheel. Animal cart: 6 planks / wheel, plank, wheel. Plow: 3 sticks / plank, stick, plank / wheel, plank, wheel.
- **Behaviour:** `CartKind` holds slots, wheel radius, spacing (pole = spacing + half the puller's width), hand drag, and whether it's a NiftyCarts cart. NiftyCarts' carts pitch toward the puller and rest tipped 25° forward on their shafts when unhitched.
- **Supply cart:** 54 slots. Pulled by hand only while empty. Its top 4 cargo kinds are synced (`SHOWN`) and drawn in the bed: blocks as small blocks, items as flat piles (NiftyCarts' generic supplies only; no paintings, armour or flower basket).
- **Animal cart:** small non-water, non-player mobs that bump into it climb in, up to 2 (NiftyCarts' rule). Sneak + right-click unloads them; plain right-click lets you ride if there's room.
- **Plow:** NiftyCarts' model with 3 arms. The real racked hoes are drawn on the arm ends. Right-click raises or lowers it (arms 72° to 45°, following the pitch when down). Sneak + right-click opens `PlowMenu`, a registered menu type with NiftyCarts' 3-slot screen. Tilling chance is `1 - 0.85^(strength^1.3)`, where strength is the sum of the hoe strengths: 1 wooden hoe gives 15%, 3 netherite give 98%.
- **Client:** `NiftyCartModels` (geometry ported via `NiftyMesh`), `NiftyCartModel` (pitch, wheels, plow arms, attach points), and `CartTextures`, which builds each 64x64 texture the first time it's used. It reads the vanilla block PNGs from the resource manager and applies NiftyCarts' fill layouts. `CartClient` registers everything.

### Mill machines (Horse Power)
- **Blocks:** `hand_grindstone` (Hand Grindstone), `grindstone` (Horse Mill), `chopping_block`, `chopper` (Horse Chopper, 2 tall), `press` (2 tall) and `horse_press` (2 tall). Tall machines place an invisible `machine_filler` above, which forwards clicks and breaks the machine. `machine_part` is never placed; its states hold the moving-part models.
- **Models and recipes:** Horse Power's models updated to current texture names. Recipes are Horse Power's for the hand grindstone, horse mill and horse press; ours for the hand press, chopping block (3 logs) and horse chopper (leads, stick, iron axe, planks).
- **Block entity:** `MachineEntity` has an input slot, an output slot, the press tank (water or oil, 4000 mB), and progress.
  - **By hand:** the grindstone takes 6 turns per item; the chopping block takes 3 axe chops per log; the press takes 4 pulls per load.
  - **By horse:** one lap per item or load. Right-click while leading a horse to tie it on; sneak + empty hand unties it and gives the lead back.
  - **The horse's walk:** it walks circles at radius 3. It's sent 1.3 rad ahead, falling back to 2.0 and 2.6 when the path fails, because a horse can't path to a spot 2 blocks ahead. Laps are counted from the change in its angle.
  - **Hoppers:** they feed the input from the top and sides and pull the output from the bottom (`WorldlyContainer`).
- **Recipes (`MachineRecipes`):** grinding turns wheat into flour, sugar cane into sugar, bone into 3 bone meal (a bone block into 9), and flowers, beetroot and cocoa into dyes. Chopping turns a log into planks, crafting count + 1 by hand or + 2 by horse. Pressing turns 12 wheat seeds into dirt, 8 leaves into 1000 mB of water, and 4 pumpkin, melon, beetroot or torchflower seeds or a pitcher pod (or 1 sunflower) into 250 mB of oil. Draw water off with a bucket or bottle; draw oil off with a bottle as Cooking Oil.
- **Flour:** 3 flour + a water bucket make 2 Dough.
- **Rendering (`MachineRenderer`):** the hand grindstone's stone turns a quarter turn per crank, eased in; the chopper blade and press plate lower with progress; the horse mill shows flour; the log, load or input items are drawn; and a vanilla leash (via `submitLeash`) runs from the post to the horse.
- **Verified headless:** horse mill 3 wheat to 3 flour in about 30 s; horse press 16 leaves to 2000 mB of water. (The test server needs `pause-when-empty-seconds=-1` in `run/server.properties`, or it stops ticking entities when no players are on.)

### Crafting tables keep their grid
- **Storage:** `CraftingTableBlockMixin` makes the vanilla crafting table an `EntityBlock` (`CraftingTableEntity`, 9 slots, synced to clients).
- **Menu:** `CraftingMenuMixin` lays out the stored grid when the table is opened, stores every change (`slotsChanged`), and on close stores the grid and empties the screen's copy, so nothing is handed back. `AbstractCraftingMenuAccessor` provides `craftSlots`.
- **One user at a time:** a second player gets "Someone else is using this table." The lock clears on close, or if the user is offline or no longer has a crafting menu open.
- **Breaking:** a broken table drops the grid only if nobody has it open; otherwise closing hands it back, so nothing duplicates.
- **Rendering:** `CraftingTableRenderer` draws the 3x3 items lying on the top.
- Not testable headless (needs a player).

## 0.3.1
- **Carried corpses move only with the carrier:** the time-driven drift is gone. Limb sway, head bob and head turn come only from the carrier's walk animation, and everything hangs still when they stand still.
- **Crafting table items now draw:** a client table brought to life by a data packet wasn't in its chunk section's draw list. `CraftingTableEntity.loadAdditional` now marks the section for redraw on the client.
- **Cooking oil** is vanilla's potion item model with a constant golden tint (`0xFFE0B82C`) on the liquid. It follows resource packs, and the old drawn sprite is removed.
- **Flour instead of wheat:**
  - The cooking step `WHEAT` is now `FLOUR` (dough prep, risotto, berry pie, decoys).
  - Vanilla bread, cake and cookie are overridden in `data/minecraft/recipe` to use flour.
  - Hay bale, wheat from hay, and packed mud are left alone.
- **Prep boards:** only the top of a half (not double) slab that a player placed. `BlockMixin` records player-placed slabs in a persistent per-chunk attachment (`PlacedSlabs`). The client checks only for a half slab; the server also checks the record, and prunes entries whose slab is gone. The `prep_surfaces` tag is removed.
- **Sowing (`farm/Sowing`):**
  - Right-click with `#jaymoskitchen:sowable_seeds` (wheat, beetroot, melon, pumpkin, torchflower, pitcher pod) to scatter 3 seeds 1.5–4 blocks ahead in a fan, with item particles arcing out.
  - Seeds landing on open farmland take root; the rest become seed item entities on the ground.
  - A 6-tick cooldown applies. Sneak + right-click plants as vanilla does.
  - Animals that eat wheat seeds (chickens, parrots) get `EatGroundSeedsGoal` on load (via `MobAccessor`): they walk to seed items within 8 blocks and eat them (heal 1, a 1-in-4 chance to fall in love).
  - Verified headless: a chicken ate 2 seeds off the ground.
- **Player corpses:**
  - **On death:** `PlayerMixin.dropEquipment` sets the hotbar aside (unless keepInventory; vanishing-curse items are dropped from it) along with the selected slot; the rest drops as usual. When the death animation ends, `LivingEntityMixin` spawns a `CorpseEntity` of kind `PLAYER` (owner UUID and name synced; hotbar and selected slot saved).
  - **Right-click:** the hotbar goes back to the same slots where they're free, otherwise into the inventory; leftovers stay on the body. The owner also gets their selected slot back.
  - **Never rots:** after 5 minutes it rises as a `ZombiePlayer` unless burned. Like other corpses, it can be carried (sneak + empty hand) and burned.
  - **Rendering:** `CorpseRenderer` draws player corpses as a `PlayerModel` in the owner's skin (from the player list, or the default skin for their UUID). On the ground it lies face up or down in a seeded `Ragdoll` pose: arms and legs splayed outward along the ground, lifted slightly off it, head turned. Carried, it hangs `Limp`. Ragdoll is applied by part name in `ModelFeatureRendererMixin`, like Limp.
- **Zombie players (`ZombiePlayer`, extends Zombie):**
  - Holds the dead player's selected-slot item (always dropped) and carries the rest of the unclaimed hotbar, which it drops on death. It doesn't turn into a drowned.
  - The owner is saved and synced, and is part of its corpse's look, so its corpse in turn reanimates as the same zombie player. It's in `zombie_corpses`.
  - **Rendering (`ZombiePlayerRenderer`):** the owner's skin, slim or wide, tinted `0xFF93A8AE`, with zombie arms (`ZombiePlayerModel`) and a held item. A tatters layer on an inflated model uses `entity/zombie_player_tatters.png` (generated by `gen_assets.py`: rips with grey-blue flesh showing through, and grime).
  - Verified headless: it summons, and its corpse keeps the owner. Player death itself needs a real player.

## 0.3.2
- **Hanging limbs with physics:**
  - **The simulation:** each carried corpse runs a damped pendulum on the client (`CorpseEntity.swingLimbs`). It has two axes: toward the carrier's back, and toward their left (along the body). It's driven by the corpse's own acceleration, so speeding up, stopping and the swing of turning all count, plus a small jog from each step. Constants: stiffness 0.16, damping 0.9, shove 9, clamp 1.3 rad.
  - **Humanoids:** in `Limp`, limbs hang straight down from the shoulder or hip (xRot π/2, since the body lies on its back) plus the swing, each limb with slightly different give. The head is thrown back (-1 rad) and rolls with the swing.
  - **Four-legged animals:** legs flop out past level (±1.9 rad) and swing.
  - Nothing moves when the carrier is still.
- **Humanoid mob corpses ragdoll:** if the body's renderer uses a `HumanoidModel` (zombies, piglins, skeletons...), the ground corpse lies flat, face up or down, in a `Ragdoll` sprawl instead of keeling over sideways. It's tipped about its side axis and centred on the corpse.
- **New pose each landing:** a synced `POSE` seed is rolled when the corpse is made and on every `putDown`. Player corpses use it too.
- **Rotting:** rotting corpses leave 1–2 rotten flesh. Hostile mobs now rot too, after 20 minutes instead of 10, with a 10% chance of their original loot instead. Exceptions: zombie kinds still get up, creepers never break down, and skeletons still crumble when their bones are pulled.
- **Press:** wheat seeds press to oil (4 per 250 mB) like the other seeds; no more dirt.
- **Verified headless:** a cow and a spider rotted to rotten flesh, and 8 wheat seeds pressed to 500 mB of oil.

## 0.3.3
- **Wagon in AstikorCarts style:** it's NiftyCarts' supply-cart frame (wheels, bed, boards, shafts) plus a plank bench, drawn 1.2x (`NiftyCarts.WAGON_SCALE`). It comes in every wood (`<wood>_wagon`; oak keeps the id `wagon`), with NiftyCarts' wagon item sprites.
  - **Recipe:** stick, gap, chest / 3 planks / wheel, gap, wheel.
  - **Parked:** it rests tipped 25° when unhitched, and the seat point follows the pitch about the axle.
  - **Chest:** a vanilla `ChestModel` at the back whose lid opens while anyone has the wagon open. Viewers are counted in `startOpen`/`stopOpen` (synced `CHEST_OPEN`, with the chest open and close sounds); the client eases the lid as vanilla does.
  - **Removed:** our generated wagon model (`CartModel`, `CartShapes`, `gen_carts.py`, `entity/wagon.png`).
- **Limb physics, stronger:** limbs now trail behind in proportion to the body's speed (3.2 rad per block/tick, clamped to 1, so most at a sprint). Every change of pace or turn shoves them (×14), and each footfall jolts them (0.09 × stride, twice a stride). Stiffness 0.2, damping 0.86.
- **Animals carried belly down across the arms** (no longer rolled onto their backs): legs hang straight down and swing, and the head hangs.
- **Undead corpses burn in daylight:** zombie and skeleton kinds, when not carried and where monsters burn, with enough light, no water or rain, and open sky. Skeleton corpses can now burn (also with flint and steel); burning away leaves their remaining bones.
- **Corpses fall when set down off a ledge or against a block's side:** gravity always applies, and `putDown` clears the on-ground flag.
- **Zombie players:** the owner is re-sent 5 ticks after spawning, and the client falls back to looking up the skin by name.
- **Verified headless:** zombie and skeleton corpses caught fire at noon and burned away; the skeleton left 3 bones.

## 0.3.4
- Fixed zombie players drawn as plain players when they first rise: the game sends any `AvatarRenderState` to its player renderer, so `ZombiePlayerRenderer` now uses its own `HumanoidRenderState` subclass and `ZombiePlayerModel` is a `HumanoidModel` built from the player mesh. Corpses looked right because `CorpseRenderer` calls the renderer directly.

## 0.3.5
- **Corpses always reach the ground:** the corpse's box is now narrow (0.9 x its smaller standing dimension, clamped to 0.4–0.9) instead of a square as wide as the body is long. The wide box rested on a neighbouring block's edge and hung over the air. Gravity applies every tick, so it also falls when the block under it goes.
- **Jolts:** entity events 70 (hard) and 71 (light) start a 10-tick jolt on the client. The body hops and rocks (up to 14 degrees, dying away) about a point just off the ground. Axe chops jolt hard; looting (searching, pulling a bone, taking gear, taking back a player's hotbar) jolts lightly.
- **Carry message:** carrying anything but an animal says only "Carrying it. Right-click a block to set it down."
- **Gear off corpses:** once a body has been searched (a skeleton: before its bones), right-clicking takes off its armour and held items one at a time (head, chest, legs, feet, body, main hand, off hand). Each piece is removed from the look's `equipment`, so it's gone from the drawn body too.
- **Four-legged animals are carried belly down:** carried bodies are classed by model (`right_front_leg` means four-legged, carried belly down; `right_arm` means humanoid, carried on its back), not by hitbox; a cow is taller than it is wide.
- **Verified headless:** a corpse fell when the block under it was removed.

## 0.3.6
- **Carry arms:** a player carrying a corpse holds both arms out forward and down (xRot -0.8, angled in 0.3) in third person (`CarryPose`, set in `AvatarRendererMixin`, applied to body and armour after `setupAnim`). In first person both arms show as with a two-handed map (`FirstPersonHandsMixin`). The carry point moved to forward 0.55, height 0.9 to sit on the hands.
- **No nametags:** zombie players are no longer named after the player (existing ones lose the name), and corpses and their bodies never show a name tag.
- **Zombie player face:** removed the grime round the mouth from the tatters texture; it read as a grin.
- **Skeleton corpses stay:** skeletons no longer catch fire in the sun (they already never rotted). They only go if you burn them.
- **Per-limb jolts:** the whole-body hop and rock is replaced by `Jolt`: head and limbs (on the root or the body part) each flop on their own beat, up to 0.9 rad for an axe blow and about 0.27 rad for looting, dying away over 10 ticks. The body stays put.

## 0.3.7
- **No "Zombie Player" nametag:** `ZombiePlayerRenderer` extends `LivingEntityRenderer`, whose name rule shows every entity's name (as for players). It now uses the mob rule: only a name-tagged one, when looked at.
- **Higher voice for slim skins:** a player's slim-arm skin (from their profile's skin metadata, or the default skin picked from their UUID) is saved on their corpse (`Slim`) and on their zombie. Twitch groans, the rising sound and the zombie's own sounds are pitched up x1.35, and so is the corpse of a killed slim zombie player.
- **Pam's HarvestCraft 2:** not ported. Its licence reserves all rights and forbids using its textures or redistributing it.

## 0.4.0: Kitchen drop
All art is original (`tools/gen_kitchen.py`). The idea of cookware staying in the crafting grid comes from Pam's HarvestCraft 2, but none of its code or textures are used: its licence forbids using its textures and allows only add-ons, JSON and config changes on top of the original mod, which doesn't run on 26.3.
- **Kitchen Cabinet (every wood):** 27 slots, barrel-style. The door shows open while someone is inside, and the stone counter top works as a prep board. Recipe: 3 smooth stone slabs over planks/chest/planks over 3 planks.
- **Fridge:** 2 tall, 54 slots held by the lower half, iron door sounds, opens on both halves. Only the lower half drops it, and breaking the top in creative doesn't drop it. Recipe: iron ring around a chest, redstone at the bottom.
- **Stove:** `FACING`, `LIT`, `UTENSIL` (none/pot/pan) blockstate, drawn as a multipart with the pot or pan on the burners. Right-click the front to turn it on or off. Right-click with a Cooking Pot or Frying Pan to set it down; right-click any other face to take it back. Light 13 while lit, with flame, bubble and smoke particles. Sneak + empty hand on a lit stove cooks: new stations `STOVE` (oven dishes), `STOVE_POT` (sequence dishes) and `STOVE_PAN` (grill and sear dishes). Recipe: 8 iron around a furnace.
- **Ingredients from storage:** cooking and prep take ingredients from the pockets first, then from cabinets and fridges within 4 blocks (2 up or down). `OpenKitchen` and `OpenPrep` now carry a `stocked` bitmask so the screens can enable dishes the client can't see the ingredients for.
- **Cookware (crafting tools):** Cooking Pot, Frying Pan, Saucepan, Baking Tray and Rolling Pin. Each is its own crafting remainder (set through the `ItemAccessor` mixin), so it stays in the grid. Cooking Oil now leaves its glass bottle when used in crafting.
- **Foods:** Fried Egg, Bacon (x3), Fries (x2), Vegetable Soup, Berry Jam, Hot Chocolate, Flatbread (x2, from dough), Pasta (x2, an ingredient), Mushroom Pasta, Brownie (x4).
- **Verified headless:** the stove's states; fridge loot (lower half only) and the lower half breaking with the upper; the cabinet storing items; the stove dropping itself; no data or recipe errors on load.

## 0.4.1
- **Zombie players have sharp senses:** follow range 64 (a zombie's is 35). A player sprinting within 24 blocks gets noticed even out of sight.
- **Zombie player speed:** a mob's ground speed goes with the square of its speed attribute (`Mob.setSpeed` also sets its forward input). Base 0.305 (0.093 squared, against a walking player's 0.098) is barely slower than a walking player. While its target is sprinting, it gets +19% speed (about 5.8 blocks a second, just faster than a sprinting player) and sprints; the boost goes as soon as the player stops sprinting. Existing zombie players are brought up to these values.
- **Verified headless:** a summoned zombie player had speed 0.305 and follow range 64.
- **Cooking for Blockheads:** its licence (All Rights Reserved) allows use in modpacks but not re-uploading its files publicly, so its models can't be bundled in this jar. It has a 26.3 build of its own to install alongside.

## 0.4.2: Cooking for Blockheads kitchens
- **Cooking for Blockheads (by BlayTheNinth) is now required, with Balm.** It isn't bundled: its licence allows modpacks but not re-uploading. Both are declared in `depends` and built against from Modrinth's maven (`implementation`, not included in the jar).
- **Removed our stove, fridge and kitchen cabinets** (blocks, block entity, assets and recipes). Its ovens, fridges, counters and cabinets replace them. Our cookware and foods stay.
- **Ovens (any colour) are the stove stations:** sneak + empty hand cooks oven dishes. Sneak with a Cooking Pot in hand cooks pot dishes, and with a Frying Pan grill and sear dishes; the pot or pan has to be in your inventory or the kitchen. `StartCooking` now carries the station, and the server checks it with `Station.at(state)`, since the stove stations all work at the oven.
- **Ingredients come from the whole kitchen** (`KitchenPool`): Cooking for Blockheads' own `KitchenMultiblockScanner` finds the connected kitchen from the spot, and its item providers (your inventory first, then fridges, counters, cabinets, milk jars...) supply ingredients one token at a time. This also applies to campfires, furnaces and so on that touch a kitchen.
- **Prep:** Cooking for Blockheads cutting boards and counter tops are prep boards.
- **Verified headless:** the server starts with balm 26.3.0.3 and cookingforblockheads 26.3.0.2, and its blocks place.

## 0.4.3
- **Zombie player undertones:** 60% of its sounds (groans, hurt cries, death) get a second sound mixed underneath. It's picked at random from ghast ambient, scream and hurt, enderman scream, phantom, zoglin, vex, warden, wither skeleton, husk, zombie villager, ravager roar and cave ambience. It plays at 35–65% volume and at 0.65–0.95 of the zombie's own pitch, so slim-skinned zombies' undertones are higher too. Hooked on `makeSound`, server side.

## 0.4.4: Leg hits knock creatures down
- **Leg hits** now also come from melee: a full-strength blow (attack cooldown above 0.9) whose line of sight meets the target's box in the bottom 3/8, via `AttackEntityCallback` and a clip of the eye ray against the box. Arrows work as before.
- **Crawl:** a leg hit puts the target down for 5 s with Slowness IV. The limp (I, II on a crit, stacking to III) is added first, so the effect system keeps it underneath and it takes over afterwards. The end time is a synced attachment (`leg_crawl`). The hit also plays a crit and a heavy-fall thud.
- **Drawn crawling** (`CrawlPose`, `LivingEntityRendererMixin`), easing down and back up over 5 ticks:
  - Humanoids lie face down like a crawling player (rotate -90° and translate by the unscaled height x0.555), and mobs paddle their arms (`swimAmount`).
  - Other creatures sink their hindquarters (14°) and drag their back legs out behind.

## 0.4.5
- **Hostile humanoids stay down for 30 s** (`#jaymoskitchen:downed_long`: zombies, skeletons, illagers, witches, piglins and zombie players); everything else stays down for 5 s. The crawl attachment now packs the end time (shifted up 12 bits) with the duration (low 12 bits), so the client can ease in and out over any length.
- **No shooting while downed:** a downed mob lets go of whatever it's drawing (`stopUsingItem`, from the `LivingEntityMixin` tick), and `RangedAttackMobMixin` cancels `performRangedAttack` for skeletons, witches, drowned, pillagers, piglins and illusioners.
- **Humanoid crawl animation:**
  - The arms alternately reach ahead and pull back under the chest, faster while it's actually moving and a weak struggle otherwise. The legs drag behind, twitching.
  - The head is tipped back to look along the ground, then turned (about the body's front-to-back axis, since it's lying down) and tilted toward where the mob is looking, i.e. at its target.
  - This replaces vanilla's swim-stroke arms. Zombies' raised arms and skeletons' aim are overridden while they crawl.
- **Verified headless:** skeletons, witches, pillagers, drowned, piglins and illusioners load with the mixin applied and no errors.

## 0.4.6: The oven works like the old stove
- **On/off:** right-click the knob strip (top quarter of the front) of a Cooking for Blockheads oven with an empty hand to turn it on or off, with flint-and-steel and button-click sounds. The rest of the front still opens the oven's own screen. The lit state is a persistent, synced block-entity attachment (`OvenHob.LIT`). Sneak-clicking an unlit oven says how to turn it on and falls through to the oven's own door toggle.
- **Cookware on the hob:** our Cooking Pot, Frying Pan, Saucepan, Baking Tray and Rolling Pin are added to Cooking for Blockheads' `utensils` item tag (a JSON add-on), so they go in its tool spots on top and are drawn there. Only one pot or pan at a time ("One pot or pan on the hob at a time.").
- **Stations from the oven's state** (`Station.of(level, pos)`): a lit oven with nothing on the hob is the Oven (oven dishes), with a pot it's the pot hob (stews and soups), with a pan it's the pan hob (grill and sear). Sessions check `station.at(level, pos)`, so turning it off or swapping the pot ends the cook. Holding the cookware is no longer needed.
- **Visuals (client mixins):** `OvenRendererMixin` lights the oven window while it's on, using the oven's own burning look. `OvenBlockMixin.animateTick` adds a crackle and burner flickers, bubbles and steam for a pot, smoke for a pan.

## 0.4.7
- **No burner flames:** a lit oven with an empty hob only crackles; a pot still bubbles and steams, a pan smokes.
- **Dishes finish on the hob:** when a minigame ends at an oven, the screen closes straight away (`CookingScreen.closeAtOven`, on all three result paths) instead of showing the result card. The dish keeps cooking for 4 s (80 ticks; `Kitchen.FINISHING`, ticked from `Kitchen.tick`), with server-sent bubbles and steam (or smoke for a pan) every 3 ticks and a bubbling or sizzling sound every second. Then it's handed over with the quality sound and "<dish> is ready!". If the cook has logged out, it pops out on top of the oven.

## 0.4.8
- **Text fixes:**
  - Flour's button name (`step.jaymoskitchen.flour`) was missing.
  - "Air is ready!": the dish's name was read after the stack had gone into the inventory and was empty; it's now read first.
  - The cooking window's bottom hint is only drawn when a translation exists, so ovens show none.
- **See-through cooking window:** panel alpha 0x90 (was 0xE0), and no blurred or dimmed background (`extractBackground` overridden), so the hob stays in view.
- **Oven heat** (`OvenHob.HEAT`, a persistent, server-only block-entity attachment, up to 3200):
  - The knobs only light it if it has something to heat with: fuel in its fuel slots, or, with a heating unit fitted, a redstone signal (otherwise there's a message and a dull click).
  - Lit, it burns the next fuel item whenever heat drops below max(400, half full), using the oven's own burn-time lookup (`OvenBlockEntityMixin` shadows `getBurnTime` and hooks the end of `serverTick`). Lava buckets leave their bucket. With a heating unit and a redstone signal, it gains 10 a tick instead.
  - It uses 1 a tick while lit; a dish takes 400 and a reheat 100 (creative is free).
  - With no heat and nothing to refill from, it goes out with a fizz.
- **Reheating:** right-click any lit station (campfire, furnace, smoker, blast furnace or oven) holding an undercooked dish. It goes back on and comes back at Good quality 4 s later, with smoke, or bubbles and steam for a pot on the hob (`Kitchen.reheat`, `Quality.of`, `ModItems.dishOf`).
- **Verified headless:** an oven places and ticks with the mixin applied, with no errors.

## 0.4.9
- **See-through cooking window:** the frame was one solid rectangle drawn under the whole panel, so the translucent panel just showed the frame colour through it. Only its four edges are drawn now, and the panel is at alpha 0x80.
- **Minigame dishes in Cooking for Blockheads' cooking table:**
  - New recipe type `jaymoskitchen:minigame` (`MinigameRecipe`, a crafting recipe that never matches a grid). There's one JSON per dish in `data/jaymoskitchen/recipe/minigame/`; ingredients and result come from the `Dish`.
  - It uses a real placement: unplaceable recipes get no display id and are dropped from displays.
  - A `KitchenRecipeHandler` registered through `CookingForBlockheadsAPI` lists them with their ingredients.
  - Picking one is caught at the head of `KitchenMenu.craft` (`KitchenMenuMixin`). The cooking table closes and the minigame starts at the nearest station within 6 blocks that can make that dish (`Kitchen.startAt`), or the player is told none is nearby. Ingredients come from the kitchen as usual.
- **Kitchen floors:** checked headless with a temporary scan command. A fridge standing on kitchen floor that runs to the cooking table is found (0 item providers without the floor, 1 with it), so the floor itself connects.

## 0.4.10: 3D cookware (four agents)
- **Renderer scout:** Cooking for Blockheads' `OvenRenderer` draws the 4 tool slots in the FIXED context, at 0.4 scale, tilted +45° about X, with slot offsets ±0.55/±0.5.
- **Models** (two modellers): `models/item/{cooking_pot,saucepan,frying_pan,baking_tray,rolling_pin}_3d.json`, built from `elements` with original textures in `textures/block/cookware_*.png`. Generators: `scratchpad/cookware.py` and `cookware3d.py`.
- **Integration:**
  - Item definitions `select` on `display_context`: the GUI keeps the flat sprite, everything else uses the 3D model.
  - `OvenRendererToolsMixin` (MixinExtras `@WrapOperation` on the four tool-slot `updateForTopItem` calls) gives our cookware the HEAD context on the oven, whose display entry undoes the 45° tilt and stands the model on the hob at about 6.5 px wide. Item frames (FIXED) and shelves (ON_SHELF) get their own normal poses.
  - Hand and ground poses were re-centred.
  - Trade-off: cookware worn on a head (commands only) shows the oven pose.

## 0.4.11: Hob spots, timed cooking, specific messages (four agents)
- **Specific "nowhere to cook" messages** (`CookingTableBridge.noStationKey`, by dish method), e.g. "Hearty Stew: put a Cooking Pot on a lit oven." Other long overlay messages were shortened to about 55 characters or less.
- **Up to 4 utensils on the hob, one per spot.**
  - `BaseKitchenBlockMixin` adds an aimable outline box per occupied slot, matching the renderer's slot centres and turned with facing. `OvenBlockCollisionMixin` keeps the collision shape the plain oven.
  - Right-click on a spot (`OvenHob.aimedSlot`): with an empty hand it takes the item there; holding a utensil it places one in that spot, or swaps with what's there. Changes sync at once.
  - The one-pot-or-pan rule is gone.
- **Stations from the whole hob:** a lit oven always offers its baked dishes; a pot anywhere adds pot dishes, a pan adds pan dishes (`STOVE_FULL` for both). Sessions check `Station.cooks(level, pos, dish)`, so adding or removing other cookware mid-cook doesn't cancel. The cooking screen's dish list shows 8 rows and scrolls (wheel or arrow buttons).
- **Timed cooking** (`HobQueue`, a persistent oven block-entity attachment `oven_pending`, ticked from the oven's server tick):
  - After the minigame, oven-baked and pot dishes take 1:00–5:00 and pan dishes 0:15–0:45. The time is ranked by `Dish.reward()` (pizza 5:00, hearty stew 4:05, grilled salmon 0:15). Reheating at an oven takes 0:10.
  - Particles show while it cooks.
  - When ready, it goes to the cook if they're online within 16 blocks; otherwise it pops out above the oven.
  - Pending dishes survive save and reload, and drop if the oven is broken.
- **Verified headless:** builds cleanly; collision stays plain with utensils in the slots; pending dishes save, reload, get served when due and drop on break; the client starts with no errors.

## 0.4.12 (four agents)
- **All our recipes show in the cooking table:** Cooking for Blockheads hides any recipe the kitchen can't fully make unless a No Filter book is in the table (`KitchenMenu.shouldShowRecipe`). `KitchenMenuMixin` now always shows recipes in our namespace (via `CraftingOperationAccessor`), greyed out with the missing ingredients marked. A refused start now rebuilds the cooking screen's dish list (it used to come back with no buttons).
- **Dishes on the oven rack:** `HobQueue`'s pending list syncs to clients, and `OvenRendererMixin` puts pending dishes into empty spots on Cooking for Blockheads' interior rack (FIXED context, as it does for its own items). The window lights while dishes are pending. As with its own items, the rack only shows with the door open.
- **In-use cookware is locked** (`HobLocks`): a pot per pot dish and a pan per pan dish, counting both running minigame sessions at that oven and dishes waiting in `HobQueue`.
  - Taking one off the hob, or swapping it out, is refused with "That pot's in use: <dish> is cooking."
  - The oven screen's tool slots are locked through a synced `hob_locked` mask (`OvenMenuMixin`, `SlotOvenToolMixin.mayPickup`).
  - Hoppers or pipes may still reach the tools (unchecked).
- **Corpse gear:**
  - Vanilla equipment drops are no longer captured into corpse loot (`LivingEntityMixin` restores the slot), so each piece comes off only by hand (`takeGear`), with no duplicates.
  - Handed over, a skeleton's main-hand weapon keeps 10–49% durability (always below half), and any other damageable gear keeps 15–90%. Gear a mob picked up itself is unchanged.
- **Verified headless:** builds cleanly; an oven with a pot, a pan and a pending stew ticks and breaks cleanly; a killed skeleton's loot no longer holds its bow, and its look keeps bow and helmet. Not verified: wear rolls, the lock, rack drawing, recipe listing (all need a player).

## 0.4.13: Performance fix (corpses)
- **Cause of the lag:** profiled with Java Flight Recorder on a loaded test server (~100 mobs and corpses). About 62% of server-thread time was `CorpseEntity.sourceType()`. It re-parsed the corpse's whole look (the mob's saved data as SNBT) every tick, called from `isCreeper()` and `isHostile()` in the rot check. Looks got bigger in 0.4.12 because bodies keep all their gear, which made it worse.
- **Fix:** the mob type is cached per look and cleared when `LOOK` changes (`onSyncedDataUpdated`); `getDimensions` uses the cache too. Corpses resting on something solid now skip the gravity/collision step each tick, and fall at once if the block under them goes (verified: one fell from -57 to -60 when its support was removed).
- **Result** (same load test, steady state): about 16.8 ms per tick average with 197 ms spikes before, about 1.1 ms with 7 ms spikes after.

## 0.4.14: corpses meet explosions, flames and gravity (asked for from the Jaymo's Powers pack)
- **Explosions:**
  - Any explosion (`#is_explosion`) blows a corpse apart in a puff of smoke. It drops whatever loot it still had,
    plus 1-2 rotten flesh, or a skeleton's remaining bones.
  - A creeper corpse caught in a blast goes off itself, so creeper corpses chain.
  - Carried corpses are spared.
- **Flames:** every 10 ticks, a corpse that can burn checks its box (and just under it) for fire, lava or a lit
  campfire, and catches (8 s). Vanilla campfires only burn living things, so this check is needed.
- **Weightless:**
  - A corpse with `NoGravity` set skips the fall and settle. It moves by its velocity with 0.85 drag and still
    collides. This is how Jaymo's Powers' Gravity lifts and throws corpses.
  - `NoGravity` is cleared when a corpse loads, so nothing stays floating after a restart.

## 0.4.15: bag small corpses, carry anything (asked for from the Jaymo's Powers pack)
- **Empty hand, no sneak, on any corpse small enough to pocket** (≤ 0.5 wide and ≤ 0.8 tall: chickens, rabbits,
  babies, silverfish...): it goes into a corpse bag, whatever its kind. Players' corpses never do.
- **Sneak with an empty hand, on any corpse:** carried in your arms (small animals included).
- **A bagged corpse comes back as what it was:** `restore` rebuilds the body from its look and takes `CorpseKind.of`
  of it. Before, everything came back as ANIMAL.

## 0.4.16: ghast corpses, quieter burning, lava (asked for from the Jaymo's Powers pack)
- **Huge bodies get a real hitbox:** anything at least 1.9 blocks on its smaller side standing (a ghast is 4) now lies
  at 0.85 x 0.7 of that size instead of the 0.9-wide sliver every corpse was clamped to. The user couldn't carry a
  ghast corpse because every click missed the sliver inside the drawn body.
- **Carrying big ones:** `carryPosition` takes the corpse's width; wide bodies are held further out (width / 2 - 0.45
  more) and low (0.3 instead of 0.9), so they sit in front of the carrier instead of around them.
- **Burning was noisy:** a burning corpse was relit only after its fire went out, so vanilla played the fire-out fizz
  every second for the whole 15 s burn. It's now topped up (40 ticks) whenever under 10 ticks remain. Corpses are
  also `setSilent(true)`, so no entity sounds of their own play (catching fire, going out, lava burn, splashing);
  everything they say goes through `play`, which uses the level directly.
- **Lava makes short work of them:** a corpse in lava jumps to its last 30 ticks of burning (with a lava sizzle).

## 0.4.17: burning ghasts scream
- A burning ghast corpse plays the ghast's hurt sound every 25 ticks at volume 4 (pitch 0.8-1.2), for the whole burn
  (the user asked for it "louder and repeatedly"). Corpses are otherwise still silent.

## 0.4.18: corpses can be taken by a power
- `CorpseEntity.takeBy(Player)`: public. Pockets the corpse if it fits (never a player's), otherwise carries it, as a
  click would. Jaymo's Powers' Gravity uses it: right click on a corpse held by Lift draws it in to you.

## 0.4.19: water puts corpses out
- A burning corpse that is in or under water is put out at once (with the extinguish hiss), and its burn starts over:
  it no longer keeps relighting itself once it leaves the water. Only a new flame lights it again.
- **Fish and squid lie properly:** a fish corpse lies on its side the way a stranded fish does (its renderer's own flop, without
  the death roll on top that sank it into the ground), still; a squid corpse slumps flat on its side, centred.
- `CorpseEntity.sourceType()` is public (Jaymo's Powers' symbiote checks what a corpse was before eating it).

## 0.4.20: drop corpses, tumbling
- **Right-click drops a carried corpse:** any right-click while carrying (at a block or at the air) lets go.
  - The client intercepts `Minecraft.startUseItem` (`MinecraftUseMixin`) and sends `DropCarried`, because an empty-handed click at the air normally sends nothing.
  - Right-clicking a butcher block still lays an animal on it; clicking another block drops the corpse too.
  - The "carrying it" prompt is gone.
- **Tumbling:** `CorpseEntity.drop(player)` lets go where it was held, with the carrier's momentum plus a little forward and upward push, and rerolls the pose. A synced `TUMBLING` flag stays set until it lands, then it plays a small thud and the flag clears. Airborne drag is 0.91; on the ground it's 0.5.
- **While tumbling** the client draws it limp, as if carried: its limbs flail from a time-based swing, and the whole body turns over (spinning and rolling about its middle). Once it lands it takes the mob's normal corpse pose (keeled over, or the sprawled ragdoll for humanoids and players).

## 0.4.21: throwing corpses, corpses in carts, real tumbling
- **Shift + right-click while carrying throws the corpse** (`DropCarried(toss)`, `CorpseEntity.toss`): a short lob ahead (0.42 forward, 0.28 up, plus the thrower's motion) with a sweep sound. A plain right-click still drops it.
- **Into carts:** a tumbling (dropped or thrown) body that touches an animal or supply cart lands in it as a passenger, if there's room (`CartEntity.takesCorpse`).
  - Room is counted in small-animal units (`CorpseEntity.cartRoom`): 3 for anything standing at least 1.2 blocks tall or wide (cows, sheep, people, zombies), 1 for small ones (chickens, fish, pigs, rabbits), and nothing bigger than 2.2.
  - The animal cart holds 6 (two cows or six small); the supply cart holds 9 (three cows or nine small). Live animals in an animal cart count as 3 each.
  - Sneak + right-click (empty hand) tips the bodies out of a supply cart. The animal cart's existing sneak-click lets them out too. Picking a body up (carry) lifts it out.
- **How the load lies** (`corpseSlot`, re-laid out as bodies come and go):
  - Big bodies lie lengthwise side by side on the floor, head to tail (one alone lies in the middle); a third lies across the top of them.
  - Small bodies fill the floor cells beside the big ones (2 across x 3 along), then pile on top, each at its own angle from its pose seed.
  - Everything follows the bed's tilt and the cart's turn (verified with markers; a passenger's saved Pos always shows its vehicle's x/z).
- **Tumbling is physical** (client, `CorpseEntity.tumble`): a dropped body starts turning over end over end and side to side (seeded spin). The spin builds with fall speed and is slowed slightly by air, so long falls turn it over and over. Its limbs are dragged up behind it as it speeds up, flailing. The renderer turns the body about its own crosswise and lengthwise axes by the simulated angles.

## 0.4.22: tipping carts, re-grab cooldown, corpses settle flat
- **Shift + right-click tips a cart** (the animal cart, or a supply cart with bodies in it). A synced `TIP` timer (36 ticks) rolls the cart over onto its right side, pivoting on that wheel (up to 70°, eased), holds a moment and rocks it back (`CartEntity.tipAngle`, drawn in `CartRenderer`).
  - Six ticks in, the load spills out (`spillLoad`): each body is put down clear of the cart on the side it tips to (half the cart's width + 0.6–0.9 out, 0.7 up) and flung onward tumbling (`CorpseEntity.tipOut`), so nothing lands underneath. Live animals are set down there too.
  - A supply cart's stored goods stay put.
- **Re-grab cooldown:** a corpse that's just been dropped, thrown or tipped out can't be grabbed for 20 ticks, nor while it's still tumbling, so holding the click no longer catches it straight back.
- **Corpses settle only when lying flat on blocks:**
  - A grounded body checks the block under its middle and under both ends along its length (the mob's standing height, less 0.15 at each end; `overhang`).
  - With an end over nothing, it slides off that way, still tumbling. With its middle over nothing but its hitbox caught on a block's rim, it's pushed away from that block (`awayFromRim`).
  - It stops (and stops tumbling) only when its whole length lies on blocks. Bodies laid on butcher blocks are exempt.
  - Verified: a cow corpse on a 1-block pillar slid off to the ground; one lying along a 3-block platform stayed put; a chicken on a pillar stayed put.

## 0.4.25: grinding stone down to sand
- **Grindstones grind rock** (`MachineRecipes.GRIND`, hand grindstone and horse mill alike): stone or cobblestone makes 1 gravel, and gravel makes 1 sand.

## 0.4.27: iron golem corpses are heavy
- **New tag `jaymoskitchen:heavy_corpses`** (iron golems; `CorpseEntity.isHeavy`). A heavy corpse can't be carried or pocketed by hand ("Solid iron: far too heavy to lift.") and can't be butchered: an axe gets "Solid iron: there's nothing to butcher.", and `butcher` does nothing for it. It can still be searched.
- A power can still take one through `takeBy`; Jaymo's Powers lets only Gravity's Lift do that.
- **It doesn't burn and doesn't rot** (`CorpseEntity.burns()` is false for heavy corpses, so fire, lava and flint and steel don't take it). Searched, it drops its loot and **falls apart** (`CRUMBLING`, synced; `CRUMBLE_TICKS` 50): iron-block chips crack off with clanks every 8 ticks while it shudders, slumps flatter and sinks into the ground (`CorpseRenderer`), then a last burst, the golem's death sound and an anvil thud, and it's gone. Left unsearched for 10 minutes, it falls apart the same way with its loot.

## 0.4.28: skeletons get back up, burning corpses spread fire, guards can carry corpses
- **Skeletons rise like zombies:** a skeleton corpse (skeleton, stray, bogged, wither skeleton, parched, skeleton horse)
  left 5 minutes gets back up empty-handed, rattling for its last 10 s, unless it's burned or all its bones are pulled.
  Searching one says "Burn it before it gets back up!" (`CorpseEntity.rises`).
- **Burning corpses spread fire:** once a second while alight (not while carried) a burning body tries two random empty
  spots in or around it (a block out, a block up); one beside something that catches (wood, wool, leaves: anything
  lava would light) takes fire. Follows the fire-spread game rules (`spreadFire`, `SPREAD_EVERY`).
- **For Jaymo's Kingdoms' guards:** `carryBy(Entity)` lets a mob carry a corpse (never a heavy one), `throwAt(Vec3)` throws it at a spot,
  and `isHostile()` is public.
- **Sheep give leather too:** butchered on a butcher block, a sheep now drops 1 leather 15% of the time, as a pig already did.

## 0.4.29: fish are looted in one click
- **New corpse kind `FISH`** (anything built on vanilla's fish class, plus the new tag `jaymoskitchen:fish_corpses`:
  cod, salmon, tropical fish, pufferfish and Alex's Mobs' flying fish, blobfish, catfish, cosmic cod, Devil's Hole
  pupfish and mudskipper). Clicking a fish corpse, with anything in hand, drops its loot and the body vanishes with a
  splash (`CorpseEntity.lootFish`). Before, a fish too big to pocket (a beached flying fish) was searched like any other
  corpse: its fish dropped and the body stayed behind.
- Fish corpses saved before 0.4.29 (as `OTHER`) count by their type too (`CorpseEntity.isFish`).

## 0.4.31: iron golems carry corpses in their arms
- For Jaymo's Kingdoms 0.5.68, where iron golems take corpses to the fire: a carrier bigger than a villager holds a
  carried corpse out past its own bulk and up at its arms (`carryPosition` scales with the carrier's size). Before, a
  golem's corpse sat at its knees, half inside it. Players and villagers carry exactly as before.
## 0.4.32: butcher villagers
- **Butcher villagers butcher for you** (`corpse/Butchers`; vanilla's butchers and MCA's, by profession). Right-click
  one with a passive animal's corpse in your arms or a bagged one in your hand: a screen (`ButcherScreen`) shows the
  price, and their skill (Clumsy, Fair, Able, Skilled, Master) and yield only if you know them. Monsters and heavy
  (iron) corpses are refused.
- **Skill** is born with each butcher (from their UUID), spread evenly from 1x to 3x what a proper job on a butcher
  block gets (`CorpseEntity.butcheredDrops`: the loot, extra meat and the block-only extras); a fifth of butchers in
  each tier. Every count is multiplied, the fraction a chance at one more. It has nothing to do with their trade level.
- **Price** is their own asking (1x to 3x, also from their UUID, unrelated to skill) times 1 emerald for a small body,
  2 for a big carcass: 1-3 or 2-6. A pricey butcher can be a hack. Creative pays nothing.
- **Knowing a butcher** (`jaymoskitchen:known_butchers` on the player, kept on death): you learn how good one is from
  gossip, or, if you're experienced with butchering, from the cuts they hand you (the hand-over says the x). Who's
  experienced is set by `Butchers.setExperienced(Predicate<Player>)` (Jaymo's Kingdoms' first Survival perk, by
  reflection); nobody without it.
  `Butchers.gossip(ServerPlayer, Entity)` (public; Jaymo's Kingdoms 0.5.67's townsfolk call it) returns a line: trash
  talk or praise for one of the speaker's own village's butchers (within 64 blocks), or word of a far-off master or a
  botcher to avoid (only the top two and bottom two tiers travel; up to 3000 blocks, with distance and direction), ones
  you haven't heard of first. Far-off butchers come from a per-dimension ledger (`jaymoskitchen:butcher_ledger`) of
  every butcher that has been loaded.
- **The errand:** paid, they take the body in their arms and walk out back: to the nearest butcher block within 14
  blocks they can reach, else a reachable spot 5-12 blocks past their smoker (job site) on the side away from you.
  They chop for 5 s (swings, cleaver sounds, the body jolting), the body is gone, and they walk back to you and put
  the cuts in your pockets (overflow at your feet). If you've wandered off they wait with the cuts and come over when
  you're within 20 blocks, or right-click them to collect. The job (cuts worked out at the deal) is saved on the
  villager (`jaymoskitchen:butcher_job`); if they die mid-job the cuts drop where they fall.
- Tuning: the constants at the top of `Butchers`.

## 0.4.34: Naturalist's animals
- Tags take Naturalist's mobs (optional entries): its big animals (bears, rhinos, hippos, elephants, mammoths,
  giraffes, alligators, lions, tigers, komodo dragons, zebras, deer, sharks, whales) are `big_carcasses`; its insects
  and lizard tails leave no corpse; its snakes, fish, sea creatures, snails and insects are `no_legs`. Its fish are
  vanilla fish underneath, so they loot in one click already. Kingdoms' moose is a big carcass too.
- Kingdoms' monsters of legend (0.5.56, optional entries): ogres are `big_carcasses`, the silver skeleton is a
  `skeleton_corpses` mob, and wraiths, mud golems and mimics leave no corpse.

## 0.4.35: predators eat their kills
- Mobs in the new `scavengers` tag (wolves, foxes, polar bears, ocelots, zombies and their kin, zoglins; optional
  entries for Kingdoms' feral wolves, coyotes, werewolves and ogres and Naturalist's bears, lions, tigers, hyenas,
  alligators, komodo dragons and vultures) go to a body when they have nothing to fight and tear into it: they lunge in,
  worry it with the head down shaking side to side, yank back and drag it, the body jerking hard, blood flying, wet
  bites and growls. After 4 bites plus 4 per block of its width it's torn open: its loot spills (leather and the like
  stay for whoever comes by) with a bone or two, plus rotten flesh if it carried no meat. Scavengers nearby then eat
  the torn-off meat off the ground a piece at a time (healing 3 each) until full (3 pieces, then 4 minutes).
- Corpses remember their killer (`Killer`, `KilledByPlayer`). Players' kills (and their tame pets' kills) are left
  alone unless the scavenger made the kill itself; tame animals never scavenge. Monster bodies, the risen dead, iron,
  players' bodies and anything burning, carried or carted are never eaten. Wild scavengers eat only meat torn from a
  body, never what a player drops.
- Tamed wolves eat meat dropped on the ground near them (anything they'd eat from your hand), unless sitting or
  fighting; while hurt they're never too full to.
- Tuning: the constants at the top of `Scavengers`.

## 0.4.36: catching falling bodies
- A body in the air (dropped, thrown, falling off something) can be caught: an empty hand's right-click takes it into
  your arms, and the crosshair takes it from up to 2 blocks off it (`CATCH_RADIUS`), so a near miss still catches it.
  Powers' tendril grabs and whips find it the same way. Iron golems are still too heavy.
- A falling body wedged in a block is eased out the nearest open way (as a dropped item is), and one that stops getting
  anywhere for 2 seconds (`STUCK_TICKS`) lies where it is instead of tumbling forever.

## 0.4.37: tagged bodies leave no corpse
- An entity with the `jaymoskitchen.no_corpse` scoreboard tag leaves no corpse, player or mob
  (`Corpses.NO_CORPSE_TAG`); a tagged player's hotbar drops with the rest of their things. Jaymo's Powers tags Darktide shades as they die and risen shadows as they rise.
- Bodies keep their lost parts: a mob or player tagged `jaymoskitchen.missing.<head|right_arm|left_arm|right_leg|left_leg>`
  (Jaymo's Powers dismemberment) leaves a corpse drawn without those parts (`CorpseEntity#missing`, saved as `Missing`;
  `client/corpse/Severed` hides them by model part name after the pose and shows them again once drawn).

## 0.4.38: plain larder dishes and three new minigames
- Nine dishes from basic ingredients: Borscht, Beetroot Hash, Carrot Soup, Glazed Carrots, Carrot Cake, Roast Chicken,
  Chicken Soup, Roast Mutton and Shepherd's Pie (`Dish`, sprites in `tools/gen_assets.py`, cooking table recipes in
  `recipe/minigame/`).
- Three new minigames (`cooking/Minigames` for the shared rules and judging, `client/LarderGames` for play):
  - **Chop** (hashes, glazed carrots): the veg slides under the knife, faster after each cut; press Space or click
    when a mark is under the blade. 8 cuts; a missed mark is ragged.
  - **Roast** (roast chicken and mutton): a spit over the fire with four sides; only the side facing down cooks, and
    the fire surges and dies back. Turn it a quarter at a time and take it off when every side is golden.
  - **Stir** (soups): circle the mouse round the pot. Too slow and it sticks, too fast and it slops over; when it
    boils up it wants stirring faster.
  - Like the sear, the client plays and reports (`MinigameFinish`); the server judges with the same code and checks
    enough time passed. Walking away chars a pot or spit, and leaves half-chopped veg a mess.
- Each game has its own station: Chop on a Cutting Board (a "Chop vegetables" button on the board's prep screen; new
  `Station.BOARD`, which never reheats), Roast on a spit over a Campfire only, Stir in a pot (Furnace, Smoker, or a
  Cooking Pot on a lit oven).
- The dish list is restyled like the Powers H screen: striped rows with the dish, its method and ingredient icons, and
  a hover box with how it's cooked, what Perfect gives and what you're missing. Click a row to cook it.

### 0.4.39: ragdoll physics
- Andy asked to work Physics Mod into our ragdolls. It can't be: it's closed source, All Rights Reserved, client-only
  and has no API, so it can't drive our server-side corpses. `client/corpse/Flop` is our own take instead, run on each
  client per corpse:
  - Every limb and the head sit on a damped spring around the rest pose (Ragdoll sprawl, Limp hang, or the keeled-over
    pose), so blows, rummaging, landing from a drop or throw, being shoved (explosions, carts) and people walking over
    the body fling them about. Limbs of a sprawled body slap down onto the ground and bounce. Replaces `Jolt`.
  - The whole body swings from where it was drawn into each new pose (dying, picked up, dropped, landing) instead of
    snapping: lying down it falls under gravity and bounces, held up it's a quick spring. A fresh body (synced
    `BORN`, `CorpseEntity.markJustDied`) falls from the dying mob's keeled-over pose, limbs swinging out from straight.
  - Lying still it tips to the ground under it (slopes, steps, slabs; up to 35 degrees; walls aren't climbed) and
    bounces a little when it lands hard.
- **0.4.41, the mill in JEI:** JEI has a page for each machine (Grinding, Chopping Block, Press), read off
  `MachineRecipes`: wheat to flour, flowers to dye, logs to planks (by hand and with a horse), seeds to oil and leaves
  to water, with the machines as their stations (`client/jei/MillJei`, the `jei_mod_plugin` entrypoint).
- **0.4.46, heartier meals:** Andy: "buff the heart and hunger saturation increase from better meals, with a slight
  bump up across the board". `Stomach`: every meal's health is 1.15x its nutrition plus 0.4 per point past 5
  (`HEALTH_SCALE`, `RICH_HEALTH`, `RICH_FROM`); dishes 1.35x (was 1.25), Perfect 1.25x on top (was 1.2); the food
  health cap is 40 (was 34). On eating (`feed`), saturation +15% for anything, +35% more for a dish, +25% more for a
  Perfect one, plus 0.3 per rich point; dishes fill 1 more hunger, Perfect ones 2.
- **0.4.50:** a corpse keeps its mob's size: the scale attribute stays in the saved look (Kingdoms' half-size spiders,
  grown apes), the rest of the attributes are still left out (`Corpses.look`).

## 0.5.0: brewing
Andy, for the Wounds plan's medieval medicine: "add a brewing system and block to kitchen". Strong spirits (aqua vitae)
are what Jaymo's Powers' future Wounds system drinks to dull pain and pours on a wound. Everything is in-world
(right-click), no GUI, like the mill machines. New packages `brewing` and `client/brewing`; `Brewing.register()` runs
after `Mill.register()`.
- **Cask** (`CaskBlock`, `CaskEntity`, `jaymoskitchen:cask`): a wooden barrel on its side with a tap; axe-mineable, drops
  itself. Right-click with a water bucket (fills it) or water bottles (+1, glass bottle back) up to `CAPACITY` = 3, and
  add `BASE_PER_BATCH` = 3 of one base: wheat for Ale, apples for Cider, honey bottles for Mead (bottle back), sweet or
  glow berries for Berry Wine. Mixing bases is refused; sneaking with an empty hand takes the last base back. Full of
  both, it seals and ferments for `FERMENT_TICKS` = 12000 (half a day; bubbles now and then), then holds
  `DRINKS_PER_BATCH` = 3 drinks, each drawn off with a glass bottle. An empty hand shows the status as an overlay.
- **Still** (`StillBlock`, `StillEntity`, `jaymoskitchen:still`): a copper pot still; pickaxe-mineable. Pour in
  `POT` = 3 fermented drinks (any mix; glass bottles back). With a heat source directly below (lit campfire or soul
  campfire, fire, soul fire, lava, magma block, or a lit furnace, smoker or blast furnace) it distils for
  `DISTIL_TICKS` = 2400 into one Strong Spirits, taken with a glass bottle; unheated, progress pauses.
- **Drinks** (stack 16, drinking animation, leave a glass bottle, in Food & Drinks): `ale` (+1 drunk), `cider` (+1),
  `mead` (+2), `berry_wine` (+2) are food drinks and land in the drink slot of the Stomach; `strong_spirits` has no
  food (drinkable always, like a potion), gives +4 drunk and Strength I for `SPIRIT_COURAGE_TICKS` = 600. Drunkenness
  is applied at the top of `Stomach.eat`, which both the food and the no-food drink mixins already call, so it fires for
  every drink whether or not the stomach has room.
- **Drunkenness** (`Drunk`, attachment `jaymoskitchen:drunk`, saved, synced to its owner, lost on death): up to
  `MAX_DRUNK` = 16 points, one wearing off every `DECAY_TICKS` = 600. Tipsy (1-3) only sways the screen; from
  `DRUNK_FROM` = 4, Slowness I; from `VERY_DRUNK_FROM` = 8, Nausea, Mining Fatigue I and a random stagger now and then.
  Sobering up from a peak of `HANGOVER_FROM` = 6 or more gives Weakness I and Hunger I for `HANGOVER_TICKS` = 2400.
  `Drunk.level(player)` and `Drunk.drink(player, points)` are public for Jaymo's Powers.
- **Client sway** (`client/brewing/DrunkSway`): the local player's view sways by a slow sine in yaw and pitch, more the
  drunker they are; not in menus.
- Recipes: cask (planks, stick tap, iron hoops), still (a cauldron ringed by four copper ingots). Art by
  `tools/vanilla_style/brewing.py` (textures and block models).
- Tuning: the constants at the top of `CaskEntity`, `StillEntity`, `Drunk`.
- **0.5.1, ragdolls:** Andy: "I need these implemented in place of our corpses" (Sable: Ragdolls, Sable: Ragdoll Corpse,
  Ragdoll Reactions; all three All Rights Reserved and built on NeoForge's Sable engine, so this is our own physics from
  how they behave, nothing taken from them), and living players too. See `docs/ragdolls.md`.
  - Engine (`ragdoll/`): Verlet point-mass skeletons (`RagdollRig`: humanoid, four-legged or a rigid box, by the
    `ragdoll_humanoid` / `_quadruped` / `_box` entity tags or guessed from size), rigid torso, limbs held in cones,
    pushed out of block collision boxes with friction and a little bounce, sub-stepped so nothing tunnels, floating in
    water, kicked by walkers and vehicles, asleep once still (`RagdollBody`). `tools/ragdoll_sim` checks it without the
    game (falls, walls, ledges, stairs, water, giants, kicks).
  - Corpses: a mob crumples on its first tick of dying (no keel-over); the server simulates the body
    (`corpse/CorpseRagdoll`), saves it, and sends its points to watchers every tick it moves. Hits, blasts (weaker than
    12 damage now fling instead of shredding), rummaging, chopping, bites, Lift and tendrils all move it. Carried,
    slung and carted bodies hang limp as before and become ragdolls again when let go. A dead player's own model is
    hidden while their corpse is by.
  - Living players go limp on a crash at speed, a hard landing, a big blast or shove, or being run over by a cart, boat
    or charging rider; their own client simulates the ragdoll (`client/ragdoll/LimpController`), the server relays it
    (`LivingRagdolls`); third-person camera, no moving or using, back up once still (1.5 to 7 s). Dying limp leaves
    that exact body. Jaymo's Powers keeps you from going limp while a power holds you.
- **0.5.2, Better With Mods batch 1:** `stomach/RawFood`: raw meat and fish (`raw_meats`) give Hunger II for 30 s
  30% of the time, an Undercooked dish half as often (replaces the old 60% Hunger I and raw chicken's own chance);
  you can still eat while sick. Llamas and trader llamas drop 1-2 mutton. `EatGroundSeedsGoal` became
  `farm/EatGroundFoodGoal`: every farm animal eats its own food off the ground (tame pets don't). `farm/LayingHens`:
  a hen that pecks a seed lays at the next dawn; unfed hens lay at half speed (`ChickenMixin`).
- **0.5.3, ragdolls less touchy:** Andy (2026-10-21): "using web z and other movement abilities ragdolls the user, it
  should only be after a large hit on players, or impact with the ground", and no ragdoll on landing for Smoke, anyone
  whose fall damage was negated, or with slow falling. A sudden change in speed no longer knocks anyone limp (that was
  every dash, zip and launch). `LivingRagdolls` now judges hits on the server by the damage they really did: a blow
  or blast of 8+ before armour flings you away from where it came from, and a landing knocks you down only if it
  actually hurt for 6+ and you weren't slow falling (Smoke and every power cushion cancel the damage, so they never
  count). Wall crashes count only on an elytra. Being run over by a cart, boat or charging rider is unchanged.
- **0.5.5, zombies eat villagers:** Andy (2026-10-21): "zombies should also eat villagers, preventing a burial". A
  zombie (husk, drowned, zombie villager) now stops to feed even mid-chase: `Scavengers`' gnaw goal sits ahead of its
  attack for zombies, and chasing a villager no longer counts as busy (a player or anything else it's fighting still
  pulls it off). Zombies go for villagers' bodies first (`villagers` entity tag). A villager eaten by anything isn't
  buried: with MCA, which lays a villager in a tombstone the tick it dies, `corpse/McaGraves` empties that tombstone
  again, so there's no grave to mourn at and nothing for the Staff of Life to raise. Corpses keep the dead mob's UUID
  even when their look is cut down (`CorpseEntity.deadId`).
- **0.5.6, seasons:** Andy (2026-10-21) asked whether seasons could work in, and picked our own over Ecliptic Seasons
  (its Fabric port is All Rights Reserved with no 26.3 build). Spec and differences in `docs/Seasons-Plan.md`.
  `season/Seasons`: an 84-day year (spring, summer, autumn, winter; early, mid and late parts of 7 days) from the
  overworld clock plus a saved shift (`/season set <season> [early|mid|late]` for ops, `/season` for anyone); each new
  part is announced, and holding a clock shows the date. Only temperate lands (biome base temperature 0.55-0.9) feel
  it. `BiomeSeasonMixin` chills them (winter -0.8, so it snows and ponds freeze); `SeasonalWeather` melts open snow
  and ice there out of winter. `SeasonalCrops`: crops in `tags/block/seasons/<season>` grow only then, others all but
  winter; out of season they wait; under glass (`greenhouse_roof`) or a solid roof they grow all year. Andy wants winter
  "very harsh": in winter the frost kills crops left in the open (25% a random tick; berry bushes and cocoa lose their
  fruit instead), and `WinterCold` drains 0.025 exhaustion a second from anyone out under the sky in a temperate land
  who isn't by a fire or lava (`setColdProof` lets Kingdoms spare Frostborn).
  Client `SeasonTints`: leaves and grass shift colour each part. `Seasons.seasonName/dayOfYear` for other mods.

### 0.5.7: slower healing
Andy: "healing is too quick". Meals heal a point every 280 ticks at a regeneration of 1 (was 80), and only after 20 s
unhurt (was 10 s). A player lying downed (Powers' `jaymospowers_downed` tag) heals nothing from their stomach.
Meals heal you only up to 60% of your most health (`SELF_HEAL_CAP`): the rest needs treatment or other help.

- **0.5.8, tanning and hemp (Better With Mods batch 2, Powers 0.15.36, Kingdoms 0.7.128):** `tanning/Tanning`: fatty
  animals butchered on a block or by a butcher give Animal Fat (`ButcheringBonus`), melted into Tallow on a campfire,
  in a furnace or in the cooking pot; tallow + string = candle. Stripping a log drops Bark 35% of the time. Leather +
  bark in a water cauldron (one bark a hide, up to 8; adding a hide restarts the timer) tans in 5 minutes; empty hand
  takes out Tanned Leather, which crafts into 3 Leather Straps (`c:leather_straps`, `jaymoskitchen:straps`).
  `farm/Hemp`: seeds 3% from grass, a two-tall crop on farmland (Sowing takes it); fibre -> string (3 for 2) or Hemp
  Cloth (2x2), which Powers' linen bandage accepts. Breaking grown hemp's bottom drops no fibre from the top.
  `WinterCold`: each worn piece tagged `warm_clothing` (Kingdoms' wool clothes) takes 20% off the winter hunger.
  Art: `tools/vanilla_style/tanning.py`.
- **0.5.9:** for Kingdoms' bearers and looters: `CorpseEntity.robBy(Entity)` (pockets and all gear, worn as by hand;
  never an animal, fish, player or iron body), `hasValuables()`, `lookTag()`, and `setOnRobbed(BiConsumer)`, called
  when a player takes anything off a body by hand.
### 0.5.10: smoother carrying and crawling
Andy, on Powers' animation preview: "do all this, add a better crawling and downed animation too". Carrying a corpse
eases in and out (`PoseEase`, a small spring of Kitchen's own): the arms go down to take it and lift it, dip under the
weight on each step, and the body leans back against it. A creature crawling on shot legs does an army crawl like a
downed player's in Powers: arms sweeping ahead along the ground and pulling back in turn, the opposite knee driving,
the body rocking, the head lifting to look ahead. The ragdoll is untouched.

### 0.5.11: mills (Better With Mods batch 3, pack 0.15.45)
Batch 3 of the BWM port (MIT, our own code).
- `mill/power`: a wooden Shaft (runs of up to `SHAFT_MAX` 8) and one plain Shaft Corner, no gearboxes. A Windmill
  (sail cloth: wool or hemp cloth, tag `sail_cloth`) or Waterwheel set on a shaft's end turns it; the machine at the
  far end works as if a horse walked it (`ShaftDriven.turnFromShaft`). Windmills turn faster in rain and faster again
  in thunder; waterwheels need flowing water at their lower half. Works the horse mill, horse chopper and press.
- Village windmills (`VillageWindmills`, data `village_windmills/*.json`): with Epic Structures: Villages, its three
  windmill towers (plains_big_house_1, plains_meeting_point_4, desert_fisher_1) lose their stone sails at worldgen and
  get a turning windmill whose shaft runs inside to a working horse mill. Only touches the chunk being generated;
  rotation only (jigsaw pieces never mirror). Not seen in a generated world yet; a short stub of the old axle log stays
  past the corner in two towers, and the meeting-point tower's shaft runs level into its mill.
- `mill/machines`: Potter's Wheel (shaft from below, or right-click by hand for 3 turns, a little hunger) throws a clay
  block on top into Powers' Unfired Pot over 8 turns (a Flower Pot without Powers; sneak-click switches; table in
  `potters_wheel/*.json`). Bloody Chopper (`bloody_chopper`, shaft-driven only): saws the log ahead into 6 planks and
  bark, and hurts anything against the blade (4 every 10 ticks, bleeding, own death message).
- `farm/Manure`: fed or bred farm animals (`manure_makers`) leave manure now and then near a player, at most once a
  day each; it composts and tans like bark (tag `tanning_agents`). Fertilizer (bone meal + manure, 2) makes Fertile
  Farmland: crops grow faster, 1 in 150 growth steps turns it back. Sowing now plants on any `minecraft:supports_crops`
  block.
- Art: `tools/vanilla_style/power.py`, `power_machines.py`, `farm.py`. javac clean; nothing played yet.

### 0.5.12: bait and the exploding pot (Better With Mods batch 5, pack 0.15.57, Kingdoms 0.7.144)
- Fish Bait (`fishing/Bait`, `mixin/FishingHookMixin`): rotten flesh or raw meat/fish + wheat or bread makes 4. Held in
  the hand without the rod, fish bite 100 ticks sooner (like Lure I) with +1 luck; one bait per fish landed. Water
  under 2 deep, or with no sky above the bobber, bites 1.5x slower (bait or not).
- Exploding pot (`cooking/ExplodingPot`): right-click a lit station with gunpowder, TNT or WeaponMod dynamite to slip
  one into the next dish cooked there (the cook isn't told). If that dish comes out burnt or charred, it blows up: no
  block damage or fire, knockback, at most 2 hearts, dish and ingredients lost.

### 0.5.13: crippling only from a broken leg (pack 0.15.88)
- Andy: "crippling should only activate if the legs are broken, not just on any hit". A leg hit (`archery/LegShots`)
  only knocks a creature down to crawl and leaves it limping when one of its legs is broken (the
  `jaymoskitchen.broken.<leg>` tags Jaymo's Powers' Wounds puts on). The check runs at the end of the tick, so a blow
  that breaks the leg cripples at once. Without Powers, nothing is crippled.

### 0.5.14: held ragdolls (pack 0.15.89)
- `LivingRagdolls.addHold`: another mod can keep a player limp for as long as it says so. The player goes limp at once
  (cooldown or not) and doesn't get up on time, settling or water, only when the hold lets go (or the server does).
  Jaymo's Powers holds a downed player in water, so they float limp instead of swimming (Andy: "you should just
  ragdoll, and float").

### 0.5.15: slow meals while wounded (pack 0.15.94)
- A player tagged `jaymospowers_unpatched` (Jaymo's Powers: a wound past bruising left undressed, a cut, festering or
  an unset break) heals from meals at `Stomach.UNPATCHED_REGEN` (a quarter) of the speed. Andy: "regeneration should
  only kick in at full speed when you are fully patched up". Without Powers, nothing changes.

### 0.5.16: dead animals lie on their side, eyes shut
- Andy: "all these animals are actually corpses, they should close their eyes, and fall on their side instead of
  biasing toward sitting up". The quadruped ragdoll's leg cones prop the physics belly down (or sitting up on the
  rump, like a dog); tuning the physics alone didn't fix it (checked in a headless sim: torques and wider cones
  still settled belly down). So a four-legged corpse is drawn eased onto its side as it slows down
  (`ClientRagdolls.Track#settle`, `RagdollPose.of(..., side, sideUp)`): level along the way its head points, the
  side that was higher stays up, its middle a torso's thickness off the ground, legs as a dead animal's lie (front
  forward, hind back). Moving again (kicked, blown up), it goes back to the physics. Already-still corpses coming
  into view start on their side. The physics itself (server) is unchanged.
- Every corpse drawn by its mob's renderer has its eyes shut (`ClosedEyes`): the texture is copied once per model and
  texture, and on the top half of the front and side faces of the head's first box (`head`, a horse's
  `head_parts/head`, a wolf's `real_head`) a small white-and-black eye or a lone dark speck is filled with the face's
  middle colour, the lowest row a shade darker as the lid. Bigger patches (a cow's spots, a blaze) are left alone.
  Checked on vanilla horses, donkey, mule, cow, pig, sheep, wolf and chicken. Swapped in by
  `LivingEntityRendererMixin` (`getRenderType`'s texture).

### 0.5.17: hit bodies bleed (pack 0.15.111)
- A blow or arrow on a corpse with flesh on it (not a skeleton's, an iron one or one on fire) is passed to hooks added
  with `CorpseEntity.addOnHit` (plain Java types, for reflection), after the knock it already gave. Jaymo's Powers
  splatters the body's blood with it, most with a blade (Andy: "attacking corpses when they are on the ground should
  splatter blood especially with blades"). Without Powers, nothing changes.

### 0.5.18: crushed spiders (pack 0.15.117)
- Andy: "large blunt impacts or slams on spiders should crush them, leaving no corpse to grab, but only a random amount
  of legs that disappear after a time". A creature in `jaymoskitchen:crushable` (spiders, cave spiders) that dies
  crushed leaves no corpse (`corpse/SpiderCrush`, from `LivingEntityMixin`'s corpse swap): 2-6 loose legs
  (`SpiderLeg`) fly out, tumble, lie flat and sink away after 30-60 s. They can't be picked up, grabbed or hit. Its
  loot drops loose, except its spider eyes (squashed).
- Crushed means the killing damage is in `jaymoskitchen:crushes` (a fall, flying into a wall, a falling anvil, block
  or stalactite, a mace's smash) or another mod tagged it `jaymoskitchen.crushed` (Jaymo's Powers: heavy blunt kills,
  blunt and greatsword finishers, its slams).
- A leg keeps its spider's look, so the client draws it in that spider's own skin through its renderer (a cave
  spider's, Kingdoms' spider kinds'), at its size: a two-piece leg broken at the knee, the same shape as Kingdoms'
  kneed spider legs (`client/corpse/SpiderLegRenderer`). Tuning at the top of `SpiderCrush` and `SpiderLeg`.

### 0.5.19: dead spiders on their backs
- Andy: "dead spiders should flip upside down, eyes close or ragdoll, or all three. as is they still look alive after
  being killed." A spider's ragdoll is a box, which lands on its feet. Now, like the dead animals of 0.5.16, a corpse
  whose model has spider legs (`right_middle_front_leg`: spiders, cave spiders, modded spiders built the same way) is
  drawn eased onto its back as it comes to rest (`RagdollPose.of(..., onBack)`), its back on the ground, its eight
  legs curled up over its belly (`RagdollPose#curl`). Box bodies now get the eased rest too (`ClientRagdolls`).
- Eyes: glowing eye layers (`EyesLayer`: a spider's, an enderman's) aren't drawn on a corpse (`EyesLayerMixin`), and
  `ClosedEyes` also paints out brightly coloured eyes on a dull face (a spider's red eyes, with the dark pixels
  around them).

### 0.5.20: smashing dead spiders (pack 0.15.121)
- Andy: "you should still be able to smash them when they are corpses". A spider's corpse (anything in
  `jaymoskitchen:crushable`) hit by a crushing blow bursts like a live one crushed (0.5.18): the body is gone, 2-6 loose
  legs fly out in its skin and at its size, and its loot drops loose, less its spider eyes (`SpiderCrush#crushCorpse`,
  from `CorpseEntity#hurtServer`). Crushing here is the same as for a kill: damage in `jaymoskitchen:crushes` (a
  falling anvil or block, a mace's smash), or an `addOnHit` hook tagging the corpse `jaymoskitchen.crushed` (Jaymo's
  Powers: a heavy blunt blow). Other blows still only knock it about.

### 0.5.21: blown apart (pack 0.15.128)
- Andy: "creepers should not leave corpses when they explode, and other explosions should blast other corpses apart
  into a mess." A corpse caught in a blast of 12 damage or more (`Gibs.SHRED_DAMAGE`, as before) is blown apart now
  instead of just vanishing: 5-8 chunks of it (more for a big body, fewer for a small one, at most 14) fly out away
  from the blast, tumble, lie about for 20-45 s and sink away (`Gib`, built on `SpiderLeg`). Its loot drops loose and
  1-2 rotten flesh with it, as before. A bare skeleton's bones still just scatter.
- A creature killed outright by a blast that strong is blown apart the same way instead of leaving a corpse, its gear
  and loot loose (`Gibs.blownApart`, from `LivingEntityMixin#leaveCorpse`).
- Creepers: one that goes off is tagged `jaymoskitchen.no_corpse` and throws 1-4 chunks of itself (`CreeperMixin`, at
  the end of `explodeCreeper`); one killed by another blast, however weak, is blown apart too. No creeper leaves a body
  to a blast.
- A chunk is one box of the creature's own model, cut loose and drawn alone in the skin its renderer picks (a head, a
  leg, a slab of torso; boxes over 9 px are drawn shrunk), chosen by the chunk's id (`client/corpse/GibRenderer`). A
  body the client can't rebuild (a player's) throws lumps of meat (`textures/entity/gib.png`, painted new).
- Blood: `Gibs.addOnBurst` tells Jaymo's Powers of each body blown apart (it bursts its blood); without Powers a spray
  of red block particles. Tuning at the top of `Gibs` and `GibRenderer`.

### 0.5.23: nailed to the wall (pack 0.16.0)
- Jaymo's Kingdoms' Archer: a fully drawn killing shot with a wall close behind tags the body
  `jaymoskitchen.pinned.<yaw>` (`Corpses.PINNED_TAG`). Its corpse (mob or player) then hangs upright on the wall,
  facing out, instead of falling (`CorpseEntity.pin`: no ragdoll, no gravity, saved as `Pinned`), until someone picks it
  up or the wall behind it goes. Drawn standing, slumped 8 degrees forward, arms and legs hanging, head on its chest
  (`client/corpse/Pinned`, applied with `Limp`).
- An arrow tagged `jaymoskingdoms.leg_pin` (an Archer's leg shot, which pins the legs instead) doesn't cripple
  (`LegShots.LEG_PIN_TAG`).
- Pincushions (Andy: "make mobs pin cushion like players"): every arrow that sticks in a creature stays in it until it
  dies (`archery/StuckArrows`, attachment `stuck_arrows`, synced and saved; at most 24; a piercing arrow passes through,
  tridents don't stick), drawn where it went in like a player's (`client/archery/StuckArrowsLayer`, on every living
  renderer but the player's, walking any model's parts). Its corpse keeps them (`CorpseEntity.arrows`, saved) and draws
  them too. An empty hand (not sneaking) pulls one out a click before anything else; one that could have been picked up
  off the ground comes out whole 60% of the time (`StuckArrows.SALVAGE_CHANCE`), the rest snap.
- Stronger shafts (Andy: "Tinker arrows can be made with stronger shafts that refund you more of the time"): whether an
  arrow will come out whole is rolled when it goes in. Jaymo's Powers tags a Tinkering arrow `jaymoskitchen.salvage.<%>`
  from its shaft (`TinkerMaterial.shaftStrength`: wood 60, crimson/warped 65, bone 80, blaze rod 90); other arrows use
  `SALVAGE_CHANCE`. The ones that will come out whole are kept as themselves (`StuckArrows.ITEMS`, corpse `ArrowItems`),
  so a Tinkering or tipped arrow comes back as the arrow it was.

### 0.5.25: thirst, and heat and cold (pack 0.16.13)
Andy's immersion pass (2026-10-25): Dehydration, Scorchful and Frostiful have no 26.3 builds (Dehydration is GPL, the
other two LGPL and on Thermoo), so this is our own take on them, nothing copied. Package `climate`; game rules
`jaymoskitchen:thirst` and `jaymoskitchen:body_heat` (both on) switch them off.
- **Thirst** (`Thirst`, attachment `thirst`, synced to its player, full again after death): 20 points beside the hunger
  bar, a point every 75 s at rest, more sprinting, swimming, in the Nether and much more when hot. At 6 or less you
  can't sprint (`ThirstSprintMixin`, both sides), at 3 you're parched (weakness), at 0 it hurts every 6 s like starving
  (easy keeps half your health, normal half a heart, hard kills; death message "died of thirst").
- **Water**: a vanilla water bottle is river water, 5 points, 35% chance of a turned stomach (nausea + hunger). Use it on
  a lit campfire to boil it: Clean Water (7 points, cools you). Sneak + empty hand at water sips 1 (dirty); sneak +
  empty hand looking up in the rain sips clean. The Waterskin (3 leather + string) fills from water (5 drinks, dirty),
  boils on a campfire like a bottle, 4/6 points a drink. Milk 6, potions 3, Kitchen brews 4, honey 1, stews 3, melon
  2, berries/apples 1; strong spirits take 2.
- **Body heat** (`BodyHeat`, attachment `body_heat`): -100 frozen to 100 heatstroke. The body drifts toward the air
  (`ambient`): the biome's base warmth with the season's chill (cold lands down to -40 at snowy plains and lower on
  frozen peaks; a desert about 52 in the shade), sun +15 (+5 on cold land), night -15 (-35 on dry land), half under a
  roof, caves near 5, colder high up, rain -15, snow -20, in water -25 (wet -10 for a minute after), fires within 5
  blocks (lava 45, fire/campfire 30, lit furnace 18, magma 12), wool and leather (+9 a piece in the cold, +4 stuffy in
  heat, `warm_clothing` now has leather armour), `cool_clothing` (-8, empty for now), metal armour in the sun, a stew
  in the last 3 minutes +12, and other mods' weather (`addWeather`: Kingdoms' blizzards -45, sandstorms +25).
  Frostborn (cold) and Emberborn or Fire Resistance (heat) can't be pushed past 30.
- Cold: -35 shivering burns food (this replaces winter's cold: `WinterCold` keeps only its tag and `setColdProof`),
  -60 freezing (the game's own frost on the screen and slowed steps, held short of fully frozen), -85 frostbite hurts.
  Heat: 35 sweating (thirst x1.6), 60 overheating (thirst x2.5, sweat drips, red screen edges), 85 heatstroke (nausea
  spells, weakness, thirst x3.5, hurts near 100). The downed aren't hurt by either. One action-bar line when you cross
  into something worse.
- HUD (`client/climate/ClimateHud`): ten drops above the hunger bar (above Powers' feathers and the air bubbles),
  murky while hunger's on you; a thermometer between hearts and hunger with an arrow while it moves. Art from
  `tools/gen_climate.py` (hand-drawn grids; Clean Water reuses the potion model tinted, like cooking oil).
- Compile-checked; a dev server boots (see PR). Not playtested in a client yet.

### 0.5.26: the orchard and the garden (pack 0.16.19)
Andy had a lemon he couldn't cook with (2026-10-25). Pantry for Blockheads' lemons, peaches and grapes had no recipe
anywhere, and none of its vegetables went into our minigames. New dishes, all through the existing minigames:
- **Lemon Chicken** (spit roast, campfire: chicken + 2 lemons; Perfect: Speed 2 min, Regeneration 20 s).
- **Lemon Grilled Cod** (grill: cod + lemon; Dolphin's Grace 2 min). **Lemon Tart** (oven: dough, lemon, sugar, egg;
  Haste 2 min, Luck). **Peach Cobbler** (oven: dough, 2 peaches, sugar; Absorption 90 s, Regeneration).
- **Fruit Salad** (cutting board: peach, grapes, apple; Jump Boost 2 min).
- **Ratatouille** (pot: eggplant, tomato, onion; Health Boost, Resistance) and **Chili con Carne** (pot: beef, chili
  pepper, tomato; Fire Resistance, Strength). Both are stews: they give the bowl back, quench like stews and warm you.
- **Lemonade** (crafting: 2 lemons, sugar, a water bottle): a drink, 6 thirst points, bottle back.
- **Grape Wine**: the cask takes grapes as a base, like berries.
- Second batch, the rest of the food no dish used (Andy: "all of it, except chorus fruit"):
  - Naturalist: **Venison Stew**, **Roast Duck** (with an apple), **Bushmeat Skewer**, **Mammoth Roast**, **Honey
    Drumsticks**, **Meat Pasty** (morsels), **Fish Chowder** (bass, catfish), **Piranha Skewer**, **Deep Sea Stew**
    (anglerfish, blobfish, kelp), **Seafood Boil** (crab, clam), **Crab Cakes**, **Lizard Jerky** (smoker).
  - Pantry: **Strawberry Tart**, **Peanut Brittle** (pot, no bowl), **Turnip Mash**.
  - Aether (Powers): **Orange-Glazed Taegore**, **Sky Fruit Salad** (orange, wyndberry, blue berry), **White Apple
    Tart**, **Kirrid Roast** (with a satival bulb), **Prismallard Omelette**, **Burrukai Ribs** (smoker), **Prismallard
    Stew**.
  - Vanilla: **Fish Pie** (cooked cod and salmon), **Ploughman's Lunch** (cooked porkchop, cooked mutton, bread).
- `OptionalItems` looks Pantry's, Naturalist's and Powers' items up by id; without the mod those `Step`s are air, their
  dishes are left off every station (`Dish.available`), the decoy pool skips them, grape wine isn't a cask base, and the
  recipes don't load (`fabric:registry_contains`). The items are still registered either way so worlds keep them.
- A full stove now lists 43 dishes, so the "can make it" mask sent to the screen is a long (63 dishes).
- Icons in the vanilla style pack: chicken, cod and pies from vanilla's own (`tools/vanilla_style/kitchen.py`), soups in
  vanilla's stew bowl, lemonade and grape wine in the brewing bottle (`brewing.py`). Compile-checked; not playtested.

### 0.5.27: hides need tanning, after SevTech Ages (pack 0.16.24)
- Andy: "Leather needs tanning", SevTech's route with our items (the work blade is our primitive knife). New
  `tanning/Hides`: animals drop a **Hide** instead of leather (entity loot tables via `LootTableEvents.MODIFY_DROPS`, and
  `ButcheringBonus`). Hide + work blade = 4 **Raw Hide** (rabbit hide + blade = 1); 2 raw hide + **Salt** + water (a
  waterskin with a sip, or a water bucket) = **Salted Hide**; on a **Drying Rack** it dries (4 min, paused in rain) to
  **Dried Hide**; 2 dried hide + **Resin** + water = 2 **Wet Tanned Hide**; on the rack again, leather. Vanilla's
  rabbit hide to leather recipe is off.
- `BladeRecipe` (`jaymoskitchen:blade_crafting`, written like crafting_shapeless): work blades
  (`#jaymoskitchen:work_blades`: Powers' knives, `#c:tools/knife`) come back one durability down, a waterskin comes back
  a sip lighter (an empty one doesn't match). Wool + blade = 2 string (fleece cut up).
- Resin: bark ground on the hand grindstone. Bark: a work blade on the side of a log peels it (log becomes stripped),
  besides the axe's 35% chance. Salt comes from Powers' salt crystals (rocks lying in water).
- Drying rack: 6 sticks as two legs and a top bar, with a cord (string or plant string) in the middle of the top.
  Holds up to 4 of one thing, drawn hanging under the pole; empty hand takes it down, sneak with an empty hand says how long is left. JEI shows a
  Drying Rack category.
- A waterskin can also be sewn from 3 raw hide and a cord, so the first leather doesn't need leather.
- Assets: `tools/gen_hides.py` (own pixel art; the rack uses vanilla spruce log textures). Recipes, the rack and the
  hide drops checked on a Powers dev server with a fake player; not seen in a client.

## 0.5.29: Pmeh is rare, grown from seed and dried, and graded (Kingdoms 0.7.211, pack 0.16.33)
Andy (2026-10-25), for Kingdoms' speakeasies: Pmeh should be a rare commodity, not free from tall grass; "it does have
seeds actually, you just have to be good at growing and drying the plant to have quality enough to sell like the
dealers do."
- Shearing tall grass no longer gives Pmeh (`loot_table/blocks/tall_grass.json`).
- `herb/PmehFarming`: Wild Pmeh grows in jungles and savannas only, in scattered patches (rarity 1 in 32 chunks, up to
  5 plants). Picking one gives 1-2 fair Fresh Pmeh and a Pmeh seed half the time.
- Pmeh seeds grow on farmland like wheat (`pmeh_crop`, 4 looks). A grown crop picked by hand gives 2-4 Fresh Pmeh graded
  by how it was grown: a point each for fertile (manured) farmland, fully wet farmland, and a warm biome (jungle,
  savanna, desert, badlands). 0 Scraggly, 1 Fair, 2 Fine, 3 Prime. The crop's loot table gives back 1-3 seeds.
- Fresh Pmeh dries into Pmeh on a drying rack, keeping its grade. Dry Pmeh left hanging goes brittle: a grade lost every
  half day (`PmehFarming.OVERDRY_TICKS`), so take it down once it's dry. Rain still holds it back.
- The grade is the `jaymoskitchen:pmeh_grade` component (none counts as Fair); the tooltip shows it. Kingdoms' dealers
  buy only Fine and Prime and sell Prime. Joints don't carry a grade.
- Art: `tools/gen_wild_pmeh.py`, `tools/gen_pmeh_crop.py`. The roll screen's hint says where Pmeh comes from.

## 0.5.33: the rest of Farmer's Delight (pack 0.17.71)
Andy (2026-10-27), after a comparison with Farmer's Delight: add its crops, soil and village features, its skillet in
place of ours, the stove, its storage and decor, and all its food, with "the recipes [working] into our minigames".
Ported from Farmer's Delight Refabricated's 26.3 branch (MIT, by vectorwing; LICENSE_farmersdelight), with its art, in
three tracks. Not taken: the other knives and Backstabbing (Andy wanted only the skillet from the tools).

### Farm, soil and villages
- Farmer's Delight's farm (MIT, with its art; `com.jaymoskitchen.delight.DelightFarm` registers it, `DelightVillages` and `TreeBark` hang off it): tomatoes (tomato seeds plant a budding bush that grows into a vine you pick by hand, and the vine climbs a rope tied above it to three blocks, giving tomatoes on rope), onions (the onion plants itself), and the rotten tomato, which you throw like a snowball (it does no harm, splatters). Wild onions, tomatoes, carrots, potatoes and beetroots grow in the world (onions and carrots everywhere but the mushroom islands, potatoes above ground, tomatoes in the hot lands, beetroots and sandy shrubs on beaches; bone meal on a sandy shrub sows more). Seasons: tomatoes in summer and autumn, onions in spring and autumn.
- Rope (straw, two high, makes four), rope fences and gates (the fences keep to their own kind: `RopeFenceConnectionMixin`). Organic compost rots into rich soil (quicker with sun, water and mushrooms beside it); a hoe turns rich soil into rich soil farmland, and rich soil now and then bone-meals the plant above it. Mushroom colonies (brown and red) grow on rich soil, and are set down fully grown. Stripping a log with an axe sometimes drops tree bark (kindling, and an ingredient for compost; it is rolled apart from the Kitchen's own bark for tanning).
- Villages get compost heaps (five biome styles) among their houses and plant cabbages, tomatoes and onions in their farms; farmers plant tomato seeds and onions, tend any farmland (`SecondaryPoiSensorMixin`), and trade for tomatoes and onions (farmers also buy cabbages and rice, and the wandering trader sells cabbage seeds, rice, onions and tomato seeds).
- 26.3 API facts learned: `BlockTransformerHelper.registerTilling(Block, Block)` (fabric item api) is the hoe hook, with no `HoeItem.TILLABLES` any more; `BlockItem.registerBlocks(Map, Item)` is how a seed item stands for two blocks (and `Registry.register` does not call it, so call it yourself to fill `Item.BY_BLOCK`); `Item.Properties.villagerFood(int)` and `.cookingFuel(ResourceKey)` replace the old data components; `ItemParticleOption` takes an `Item` or `ItemStackTemplate`, not an `ItemStack`; `Blocks.CARPET.brown()` (a `ColorCollection`), no `BROWN_CARPET`; `StructureTemplatePool.templates`/`rawTemplates` and `StructureProcessorList.list` are private final, reached by `@Accessor`/`@Mutable` mixin accessors; a village house is added by editing the pools when the server starts (`SERVER_STARTING`); worldgen `simple_block` takes a `minecraft:weighted` state provider (`entries` of `data` and `weight`), so one feature places a wild crop beside its companion plant.

### Skillet, stove, storage and canvas
- **The Frying Pan is the Skillet (Track B).** Same id (`jaymoskitchen:frying_pan`), so pans in old worlds, the hob, `HobLocks`,
  `Station` and the crafting-grid remainder all work unchanged; it is renamed "Skillet" (`lang-b.json` replaces the two old
  `frying_pan` names). New class `delight/SkilletItem` (a `BlockItem`, Farmer's Delight's skillet, MIT): iron stats (5 damage,
  -3.1 speed, +1 knockback, iron durability), rings when it hits (a soft ring for a swing under 80%), and cooks in the hand:
  stand within a block of a lit fire, hold something a campfire could cook in the other hand and hold use; a fifth of the
  campfire's time (less with Fire Aspect, never under 3 seconds), and the cooked food lands in your pockets. Let go early and the
  raw food goes back. Click while it cooks to flip it (`SkilletItem.Flip` payload). It is set down as the hearth block only when
  you sneak (the click is otherwise the cooking). The model flips the food with the pan
  (`client/delight/SkilletFlipItemRenderer`, item model type `jaymoskitchen:skillet_flip`, test `jaymoskitchen:skillet/is_cooking`,
  see `items/frying_pan.json`); the arm tips with it in third person (render-state and humanoid-model mixins). Components:
  `skillet_cooking_time`, `skillet_ingredient`, `skillet_flip_timestamp`, `skillet_flipped`. Sounds: `block.skillet.sizzle`,
  `block.skillet.add_food`, `item.skillet.attack.strong/weak` (new `sounds.json`).
- **Stove** (`delight/StoveBlock`, `StoveBlockEntity`): six grill spots, lit when placed, a shovel puts it out, an empty hand
  (or the campfire's own dish list when you sneak) opens the kitchen as a campfire (`Station.of`: a lit stove is a CAMPFIRE).
  Food cooks on it as on a campfire; stepping on a lit one burns (`stove_burn` damage type, tagged is_fire,
  burn_from_stepping, no_knockback, panic_environmental_causes). In `jaymoskitchen:heat_sources`, so cookware sits on it.
  Drawn by `client/delight/StoveRenderer`.
- **Storage and decor** (new class `delight/DelightHome`): 13 cabinets (every wood, poplar is vanilla in 26.3; a barrel's 27
  slots, opens with the barrel's sounds), the wooden and bamboo baskets (a basket pulls loose items in above it), six crates
  (carrot, potato, beetroot, cabbage, tomato, onion; a 3x3 of the crop, and back to 9), rice bale (fire-prone, softens falls)
  and bag of rice, safety net (bounces), canvas (from straw), canvas rug, tatami block, full and half tatami mats.
  Baskets, cabinets and the net burn as fuel (`COOKING_FUEL` component), nether-wood cabinets don't.
- **Canvas signs:** plain and sixteen dyes, each as a standing, wall, ceiling-hanging and wall-hanging sign (68 blocks, 34
  items; dyed by crafting with a dye). They are spruce signs in every way but their look; a new one on a dark canvas
  starts with white text (`SignBlockEntityMixin`). Item tags `canvas_signs`, `hanging_canvas_signs`.
- 26.3 facts learned: sign blocks draw from block models now (`minecraft:block/template_sign_rot_0..3`,
  `template_hanging_sign_rot_*`, `template_attached_hanging_sign_rot_*`, `template_wall_sign`, `template_wall_hanging_sign`) and
  need a blockstate each; their entity type takes new blocks with `BlockEntityTypes.SIGN.addValidBlock` (Fabric), not a
  mixin. `ColorCollection` (`Blocks.WOOL.white()`, `Blocks.CARPET.brown()`) replaces the per-colour fields. Custom item
  model types register in `ItemModels.ID_MAPPER` and conditions in `ConditionalItemModelProperties.ID_MAPPER`; the pan's
  wrapper needs an accessor mixin on `CuboidItemModelWrapper`. Fuel is the `COOKING_FUEL` data component. `LevelEvent` lives in
  `world.level.block`. Held-cooking progress (the bar) reads the client player through `SkilletItem.viewer`, which the client
  sets, since common code can't name the client.
- Shared files touched: `heat_sources` and the `minecraft:mineable/*` and `damage_type/no_knockback` tags (my entries added at
  the top of each list so other tracks' additions at the bottom merge cleanly), `Station.of` (one branch),
  `KitchenBlocks` (the pan is a `SkilletItem`), the two mixin config lists, one line each in `JaymosKitchen` and
  `JaymosKitchenClient`.

### Food
- **Farmer's Delight's larder, cooked through our minigames (Track C).** 35 new `Dish` entries, appended after
  `STUFFED_PUMPKIN_FEAST`; their art, pie and platter models are FD's (MIT).
  - Pot (STIR; furnace, smoker, pot on the hob or over a fire): melon juice, tomato sauce, bone broth, noodle soup, onion
    soup, pasta with meatballs, pasta with mutton chop, mushroom rice, vegetable noodles, squid ink pasta, dumplings (2 a
    batch), glow berry custard, dog food; baked cod stew (SEQUENCE).
  - Oven: stuffed potato, pie crust, sweet berry and honey cookies (6 a batch), and three pies (apple pie, sweet berry
    cheesecake, chocolate pie).
  - Spit: roasted mutton chops, steak and potatoes. Pan: barbecue stick, egg, chicken and bacon sandwiches, mutton wrap.
  - Board (CHOP): nether salad, melon popsicle, salmon roll and cod roll (2 a batch), kelp roll, and two feasts: the
    gleaming salad (4 servings, glows, `Feast.GLEAMING_SALAD`) and the rice roll medley (8 servings, `MedleyBlock`).
  - Not dishes: milk bottle (4 from a bucket, clears effects), ham, pumpkin slice, cake slice, pie slices, kelp roll
    slice, gleaming salad (the serving), horse feed (crafted). New class `delight/DelightDishes`.
- **Pies are blocks.** `delight/PieBlock`: four slices; right-click eats one where you stand, a knife cuts one off. The
  pie keeps the quality it was baked to (`FeastBlock.QUALITY` is shared), and so do its slices.
- **Cuts** (`delight/Chopping`): cake into 7 slices, pumpkin pie into 4, pumpkin into 4, melon into 9, kelp roll into 3,
  ham into 2 porkchops and a bone, smoked ham into 2 cooked ones, and any of our pies into 4 slices.
- **Ham:** a pig (half the time) or hoglin killed with a knife drops a ham, a burning one a smoked ham
  (`LootTableEvents.MODIFY_DROPS`, as FD does: tags aren't loaded when loot tables are).
- **Dog food and horse feed:** dog food (a dish) on a tamed wolf heals it fully and gives speed, strength and resistance for
  5 minutes (twice as long if Perfect, nothing but the heal if burnt, charred or undercooked); horse feed on a tamed horse,
  donkey, mule or llama gives speed II and jump boost.
- **Steps:** 26 new ingredients (before `STIR`, so only the actions' ordinals moved). A `Step` can now name an
  alternative item: `TOMATO` and `ONION` are the Kitchen's own (looked up by id, no link to the crops track) with
  Pantry's as well; `Step.items()` lists what counts, `Kitchen` counts and takes any of them, and `MinigameRecipe`
  shows them all. Dishes and `Step`s share static-import names, so a step named like a dish gets a different name
  (`CRUST`, `SAUCE`, `RICE_COOKED`, `ROLL_SALMON`, `ROLL_COD`).
- **More than 63 dishes at a station:** `Payloads.OpenKitchen.stocked` is a `BitSet` (`writeBitSet`/`readBitSet`)
  instead of a `long`. Every other dish and step number on the wire was already a VarInt.
- **Dish batches and remainders:** `Dish.batch()` (cookies, dumplings and rolls come out several at a time),
  `Dish.remainder()` (bowl or bottle), `Dish.pie()` and `Dish.placeable()` (feast or pie).
  `Quality.apply` makes a bottled dish a drink.
- 26.3 notes: `FriendlyByteBuf.writeBitSet`; `Player.drop(stack, bool, Prediction)`; `LivingEntity.getLootTable()` is an
  `Optional<ResourceKey>`; block loot pools use the singular `"condition"`.

## 0.5.33.1: the server starts again (pack 0.17.80)
- The friends' server wouldn't start on 0.5.33: five crafting recipes (apple, chocolate and pumpkin pie and sweet
  berry cheesecake from slices, pumpkin pie from crust) had `"category": "food"`, which 26.3 only takes on cooking
  recipes, and one bad recipe stops the whole server ("Failed to load datapacks"). They're `misc` now.
- The pack's `libs/jaymos-kitchen-0.5.33.1.jar` is the 0.5.33 jar with only those five files and the version changed
  (cloud builds can't reach Fabric's Maven). 0.5.34's UI text scrolling is in the source but not in that jar yet:
  the next Kitchen build on the home PC (0.5.34) carries both.

## 0.5.35: the coach, and carts that take mobs aboard
- **The coach** (`CartKind.COACH`, entity `coach`, items `<wood>_coach` in all twelve woods): a long bed with three benches
  facing forward, six passengers, four wheels, in the wagon's NiftyCarts style at the wagon's 1.2 scale.
  - **Model** (`NiftyCartModels.coach`): the wagon's frame stretched from 29 to 44 px of bed (1.5x), laid end to end from two
    boxes (and two lengths of side board) where the wagon has one, so the same per-wood runtime texture (`CartTextures`,
    the supply cart's layout) serves. Four wheels (`leftWheel_0/1`, `rightWheel_0/1`; `NiftyCartModel` turns both pairs);
    the shafts pivot at the bed's front, so `CartKind.COACH` spaces its puller 2.5 from the middle. It never tilts:
    new `CartKind.tilts` (true for the two-wheelers) controls the resting tip on the shafts and pitching toward the puller.
  - **Seats:** right-click climbs in; the passenger's index in `getPassengers()` is the seat, two to a bench from the front
    (`COACH_BENCH_AHEAD`, `COACH_SEAT_SIDE` in model px; the benches in the model match). So someone getting out moves the
    ones behind them up a seat. Players can look about up to 105 degrees off forward; mobs face forward.
  - **No inventory** (0 slots, no menu). **Never pulled by hand**: `tooHeavyByHand()` is true for it, with its own message
    (`message.jaymoskitchen.cart.too_heavy_coach`).
  - **Draft horses only:** `mayPull(horse)` in `tryHitch`: if `FabricLoader.isModLoaded("jaymoskingdoms")`, the horse must have
    the entity tag `jaymoskingdoms.draft` (`Entity.entityTags()`; Kingdoms sets it with `addTag`), else the player gets the
    overlay `message.jaymoskitchen.cart.draft_only` ("Only a draft horse can pull a coach."). Without Kingdoms, any tamed
    adult horse may. Kitchen has no dependency on Kingdoms: only the mod id and the tag string.
  - **Recipe:** four planks, a log and four wheels (`ppp / wlw / wpw`). Item sprites, item definitions, models and recipes
    come from `kitchen/tools/gen_coach.py` (run from the repository root; it takes each wood's colours from its animal cart
    sprite). The `vanilla_style` resource pack (under the root `src/`) has no coach sprites yet.
- **Carts that take mobs aboard, like boats** (`CartEntity.loadMobs`, run for the wagon and the coach): a living `Mob` that
  bumps into the wagon's bench or one of the coach's free seats climbs on. Not players, `Enemy` monsters, water creatures,
  horses, anything with a target, on a lead, already riding or carrying a rider, nor anything over the animal cart's size
  limit (narrower than the cart, width times height under 1.5). Villagers, MCA villagers, animals and tamed pets (sat down
  while aboard) qualify. They stay until a player sneak-right-clicks the cart, which tips it (the existing `tip`/`spillLoad`)
  and lets every non-player passenger out beside it; pets get up again, and for 100 ticks (`RELOAD_DELAY`) the cart takes
  none in, so they can walk off. On the wagon, sneak-clicking without mobs aboard still opens the chest; a plain click on a
  wagon whose bench has a mob on it opens the chest too.
  - The animal cart's behaviour is unchanged (`loadAnimals`); the supply cart and plow take no mobs.
- 26.3 notes: `Entity.entityTags()` is the read side of `addTag`; `Leashable.isLeashed()` is a default method on `Mob`.
- Not run in game (cloud session, no Gradle): the compile check shows no errors in the changed files.

## 0.5.37: a dead player's body keeps the look they died in (pack 0.18.10)
Andy (on a Bio-built's corpse that lay there in human clothes): "it should always look the way it did when the player
died". A player's corpse keeps the dead player's look-bearing tags (`CorpseEntity.LOOK_TAGS`: Kingdoms'
`jaymoskingdoms_heritage_` and `jaymoskingdoms_bio_` ones, saved and synced), and `CorpseRenderer.lookState` puts them on
MCA's villager look of the player only while its render state is taken, then takes them off again (MCA draws the living
player from the same villager). Kingdoms 0.7.363 reads them to draw a Bio-built's form, as it was at death. Kitchen only
carries the tags; it knows nothing of Kingdoms.
- Compile-checked against 26.3 with javac (changed files); not seen in game.

## 0.5.38: the far-world pantry (SevTech picks) (pack 0.18.56)
Four dishes from Jaymo's Powers' Verdant fruit and Glacia salt, for a trip to another world. `Step.VERDANT_FRUIT` and
`Step.GLACIA_SALT` (in the decoy pool; absent without Powers) feed: **Verdant Fruit Salad** (board; Perfect gives `far_breath`,
a minute more breath), **Glacia Salt Broth** (pot; `far_ward`, 10 minutes safe from Cinder heat and Glacia cold), **Frosted Fruit
Cup** (board; `far_ward` and Fire Resistance) and **Salt Trail Bread** (oven; `far_thrift`, the next launch costs 1 less, once). The
buffs are Powers' own effects, found by id when first needed: `Dish.Buff` now takes a supplier (`Buff.far(id, ticks)`; the old
constructor with a Holder is kept), and falls back to Luck if Powers is missing. Each recipe loads only when its items exist
(`fabric:load_conditions`). Art, models, recipes and lang come from Powers' `tools/gen_back_home.py`. Compile-checked; not seen in game.

## 0.5.43: faint veins when you need water (pack 0.19.44)
Andy, after the vampire's blood-thirst veins (Kingdoms 0.7.471): water thirst too, "smaller less emphasized, just to show the
user they need water". New client `DryVeins`: at `FROM` (8) water or less, thin dusky veins show at the screen's edges and
corners, reaching a little further in and showing a little more as the water runs out (opacity 0.35 to 0.65, three short
layers, no heartbeat), and fade back once you drink. Hidden in creative and spectator. Art: `textures/gui/dry_veins_1..3.png`,
drawn by Kingdoms' `tools/gen_thirst_veins.py water`. Compile-checked; not seen in game.

## 0.5.44: small spiders always smash, any spider sometimes (pack 0.19.46)
Andy: "smaller spiders should be smashed on every kill, and a chance for any spider to smash from any weapon, not just
blunt." `SpiderCrush.crushed`: a crushable mob no wider than `SMALL_WIDTH` (1 block: cave spiders, shrunken or young
spiders) bursts into legs on any kill, whatever the weapon; any other spider killed by someone (blade, arrow, power) is
smashed `ANY_KILL_CHANCE` (25%) of the time. Deaths with no killer (poison, burning, drowning) still leave a body unless
they crush (falls, anvils, mace, Powers' blunt marks). Corpse smashing unchanged. Not compile-checked; not seen in game.

## 0.5.47: dead snakes go limp (pack 0.19.53)
Andy: "a snake should go all noodle like when they ragdoll, this stiffness doesnt make sense". Naturalist's snake was a
rigid `BOX` ragdoll, its tail segments only swung by `LooseParts`, so it lay as a few stiff blocks bent at sharp angles.
New ragdoll shape `RagdollRig.Shape.CHAIN` (tag `jaymoskitchen:ragdoll_chain`, holding `naturalist:snake`): a small rigid
head (four corners, so it has a torso frame like every other shape) and `CHAIN_JOINTS` (10) joints behind it, each held to
the next by a stick and free to bend every way up to `CHAIN_BEND` (1.3 rad, kept by compression-only struts two joints
apart, `RagdollRig.strutA/strutB/strutMin`). Its belly grips what it lies on (`RagdollBody.CHAIN_GRIP`, `GRIP_GIVE`): a
slowly sliding point stops dead and barely gives to the sticks, so a snake draped over a step stays draped instead of
slithering off. A snake wedged among blocks that goes nowhere in `CHAIN_SETTLE_TICKS` falls asleep (`settleChain`), and
asleep it only wakes past `CHAIN_WAKE`. Laid down (`RagdollBody.lying`) it lies in a lazy S. Held by the tail's tip.
Drawing: new client `ChainSpine` finds the model's spine by name (a `tail...` run and a `neck`/`head` beside it; Naturalist:
main -> neck -> skull, main -> tail -> tail2 -> tail3 -> tail4) and lays it along the chain, head tip first: the first
segment each way is moved onto the chain, every segment turned so its far end lands on the chain its own length on, the
neck laid flat and the head level. `LooseParts` leaves the spine alone, and (when there's no physics, carried) follows a
run of same-named parts (tail, tail2, tail3...) to its end instead of stopping two deep. Old snake corpses keep their box.
`tools/ragdoll_sim` gains snake checks (settles flat, drapes over a bump and down a step, bends no further than it can);
the spine laying was checked against a stand-in of Naturalist's snake model. Not compile-checked against the game; not seen
in game.

## 0.5.48: fire drinkers (pack 0.19.57, Kingdoms 0.7.477)
`Thirst.setFireDrinker` (Kingdoms gives it the Emberborn): water only hisses to steam for them (no water, a steam puff,
an overlay line); sneak-use with an empty hand on a fire or lit campfire drinks it (+4; a loose fire goes out, a campfire
keeps burning), on lava gulps it (+12, a short regeneration, 3 s apart); soaking in lava gives a point every 3 s; the
Nether doesn't dry them. Non-water potions, milk, stews and fruit still count. The HUD's sip packet also goes out at open lava.

## 0.5.50: carried snakes drape, small bodies in one hand (pack 0.19.61)
Andy: "The snake is still very rigid when carried, but the ragdoll looks great." Carried, slung over a horse or falling,
a corpse has no physics, and `LooseParts` took the snake's neck and first tail segment as the trunk, so only the tail's
tip hung. Now `ChainSpine.drape` lays the spine over the arms by hand: the middle flat across them (`DRAPE_REST` either
side), rolling over their edge (`DRAPE_BEND` radius), and both ends hanging down, swung by the corpse's carry swing, more
the lower they hang (`DRAPE_LAG`). The head hangs off whichever side it already lay. It is drawn through `DRAPE_POINTS`
(24) points by the same segment laying as the ragdoll. Only chain-tagged bodies (`ragdoll_chain`) drape; old box snake
corpses drape too. A carried snake is no longer laid back like a tall body (`state.tall`). `LooseParts.Frame` gains a
`Drape`. The drape was checked headless against the snake stand-in; not compile-checked against the game; not seen in game.

Small bodies in one hand. Andy: "You should carry small mobs like that with one hand, so the snake and chicken would
be from the neck, you can remove the chicken corpse bag." The pocket pickup (a small corpse turned into a `CorpseItem`
in your inventory) is gone: an empty-hand click on a small corpse (`fitsInPocket`, now up to 0.6 wide and 0.8 tall:
chickens, rabbits, snakes, babies; never player corpses or machines) carries it in your right hand
(`CorpseEntity.handPosition`, `HAND_FORWARD/RIGHT/HEIGHT`). It hangs by the neck (`CorpseRenderer.hangFromHand`,
`NECK_FRONT/UP`), legs and wings dangling through `LooseParts`; a snake hangs its body down from the hand and trails the
rest of its length on the ground behind you (`ChainSpine.hang`). Your right arm holds it low and out (`CarryPose`
`ONE_HAND`, `HAND_HOLD/OUT/SWAY`), not both arms. `CorpseItem` stays registered so bags already held still work.
Checked headless against the snake stand-in; not compile-checked; not seen in game.

## 0.5.51: meat hooks, blood grates, hanging butchery (pack 0.19.64, Kingdoms 0.7.482)
Andy: "add a hanging carcass and a butchery inspired by theirs" (Alex's Butchery's hooks and blood grates; GPLv3 Forge
1.20.1 and needs Alex's Mobs, so ideas only, nothing copied). New package `butchery/`, the steps in `corpse/Hanging`.
- **Meat Hook** (`MeatHookBlock`; 2 from chain + iron ingot + nugget): hangs under any block with collision. Right-click it
  while carrying a carcass, or dragging one within 3 blocks (plus its height), and it hangs there by its hind legs: a
  ragdoll gripped at the hook (`Hanging.held`: both hind feet, a person's feet, a snake's tail tip), so it swings and
  turns. Picking it up or dragging it takes it down. Hook gone: it falls. Animals only (no fish, machines, iron).
- **Blood Grate** (`BloodGrateBlock`; iron bars over an iron basin): `level` 0-8, 250 mB a level, the blood drawn rising
  in it. A glass bottle takes a level as a **Bottle of Blood** (`BloodBottleItem`); right-click shows how full; a
  comparator reads it.
- **Steps on the hook** (right-clicks, each wears the tool): a cleaver (`#jaymoskitchen:cleavers`: axes, Armory and
  Tinkering cleavers, the warchief cleaver) bleeds it out (small 10 s / 250 mB, most 20 s / 1000 mB, big 40 s / 2000 mB)
  into a grate up to 4 blocks under it, else the blood pools on the ground (Powers lays stains); the cleaver takes the
  head (the body's drawn headless; Powers drops it as a trophy head that never despawns); a skinning knife
  (`#jaymoskitchen:skinning_knives`) takes everything in `#jaymoskitchen:skins` (hide, leather, wool, feathers, pelts),
  skipped if it has none; three cleaver cuts give the rest a third at a time, with the butcher table's extras, then
  1-3 bones (and 1-2 animal fat from anything bigger than a chicken) and it's gone. Drained, it can be taken down and finished on the ground.
- **Too big to lift** (cow and up): bled where it lies with a cleaver (no sneak), then cut up there as before, with the
  table's extras added.
- Hooks for the other mods: `Hanging.setOnDrip/setOnSpill/setOnHead`, `Butchery.addOnDrink`, `Butchery.drawGrates`.
- **Andy: "Yes all of this"** (the follow-up ideas):
  - **Unbled meat spoils** (`Spoilage`): raw meat cut from a carcass that was never bled (table, ground, cut up where it
    lay) is marked "Unbled" with the day; after `SPOIL_DAYS` (3) raw in a player's pockets it turns to rotten flesh. Bled on
    a hook, or cut by a village butcher, it keeps. Fish aren't marked.
  - **Prime skins**: skinning on the hook gives `PRIME_EXTRA` (1) more of each skin and 1-2 **Leather Scraps**.
  - **Village butchers use hooks** (`Butchers`): a butcher with a meat hook near the back of the shop hangs the body,
    bleeds it (`HOOK_CHOP_TICKS`) and works it there instead of on the floor.
  - **Blood Sausage**: blood bottle + pork/beef/mutton + wheat + animal fat = 3 raw (2 hunger), cooked in a furnace,
    smoker or campfire (7 hunger). Bottles come back.
  - **Blood Meal**: blood bottle + bone meal = 3, works as bone meal.
  - **Leather finishes**: tanned leather + animal fat = **Supple Leather** (book from 3 paper makes 2); + resin =
    **Harness Leather** (saddle); smelted = **Hardened Leather** (leather horse armour). Leather + a work blade = 4
    **Leather Scraps**; 4 scraps + resin = leather. Scraps, supple and hardened leather repair leather armour.
  - **Hide Rug**: 2 hides make 2 rug carpets.
  - Not done: skeleton displays (need a model per animal) and hide traits (need their own armour items); later if wanted.
- Tuning: `Hanging.BLEED_*`, `BLOOD_*`, `DRIP_EVERY`, `SPILL_EVERY`, `GRATE_DEPTH`, `DRAG_TO_HOOK`; `BloodGrateBlock.MAX`;
  `Butchery.MB_PER_LEVEL`; `BloodBottleItem.NAUSEA_TICKS/HUNGER_TICKS`.

## 0.5.52: Excalibur's look (pack 0.19.65, Kingdoms 0.7.483)
Item and block textures are graded toward Excalibur's darker, earthier palette by the pack's
`tools/excalibur_style/grade.py`. Rerun it after adding or redrawing a texture.

## 0.5.53: the Excalibur look made optional (pack 0.19.72, Kingdoms 0.7.485)
Every texture graded in 0.5.52 is back to its original. The graded copies live only in the pack's optional,
off-by-default `excalibur_style` built-in pack (`/excalibur on`).

## 0.5.54: thrown bodies keep their ragdoll, risen zombies keep their face (pack 0.19.76)
Andy: "thrown mobs should stop snapping to a pose, and instead keep the ragdoll, so they fall how they fall".
- Letting go of a carried body (dropped, thrown, tossed into a fire by a guard, its carrier gone, sliding off a horse)
  used to start its physics from `lyingBody`: sprawled flat, limbs splayed, a fresh random way up. So it snapped into
  that pose in mid-air. Now `RagdollBody.held` starts it in the pose it was drawn held in (`CorpseRenderer`): a
  humanoid on its back across the arms, head to the carrier's right, arms hanging and legs back; an animal belly down,
  legs hanging, head drooping; a small body hanging by the neck from one hand. It keeps the speed it was thrown with
  and falls however it falls from there.
- Carried humanoids' legs and heads (client `Limp`) hang as far back as the leg and head cones allow
  (`RagdollRig.HELD_LEG_HANG`, `HELD_HEAD_BACK`), so the physics never has to swing them on the first tick.
- The released body's points are sent at once, and clients forget a held body's old points, so it is never drawn for a
  frame where it lay before it was picked up.
- `tools/ragdoll_sim` checks a player, cow, chicken, snake and giant let go of in each hold: no point off by more
  than a hair on the first tick, bones their length, lands and settles out of the ground. All pass.
- A zombie (or skeleton) body that gets back up came back with a fresh random id. Excalibur picks each zombie's look
  (its people: hair, clothes) from that id, so it rose wearing someone else's face, or the plain zombie skin, and died
  again that way (Andy: "the zombie died and changed skins"). It now gets up with the id it had alive, unless
  something in the world already has it.
- Compile-checked; not played.

## 0.5.55: one HUD layout (pack 0.19.79, Kingdoms 0.7.487)
The stomach slots and the body-heat thermometer moved into the left dock beside the hotbar (`client/hud/HudZones`, a
copy of Powers'; see `docs/HUD-Layout.md` in the pack). The stomach no longer sits where the power chips and the
attack indicator are; the thermometer no longer covers the XP number.
## 0.5.56: butchers take coins (pack 0.20.0, Kingdoms 0.7.498)
Part of Kingdoms' "coins replace emeralds" (`docs/Coins-Plan.md`). A butcher villager's price is now asked in the coin of
the land where you stand (one emerald's worth in the old price is `KingdomsMoney.worth(1)`, paid in the town's coin and
copper bits). `KingdomsMoney` is a MethodHandles bridge to `com.jaymoskingdoms.money.Money`, so loose coins, a purse
(the worn belt purse too) and bundles all count, and change comes back as coins. The butcher screen is sent the price as
a server-made line ("6 Realm Silver"), one of that coin to draw beside it, the cost and what you carry (`OpenButcher`
now carries a Component and an ItemStack instead of a silver count). Without Kingdoms the price falls back to emeralds
one for one.
## 0.5.57: hooks for the Green Huntsman (pack 0.20.8, Kingdoms 0.7.509)
`Hanging.addExtraCuts` and `Hanging.addOnDone`: hooks for Kingdoms' Green Huntsman (more from a carcass, and the deed).
Kitchen stays free of Kingdoms; Kingdoms adds both by reflection (`KitchenCompat.skills`).
## 0.5.58: drinks are told (pack 0.20.26)
`Thirst.DRANK`: every drink of water (a sip, a bottle, a cup) is told to its listeners. Powers adds one by reflection: with
water in the lungs, a drink may go down the wrong pipe.
## 0.5.59: the stacked Nether (pack 0.20.30)
Body heat and thirst know the Nether band of a One Dimension world (Powers 0.20.30), where every band answers
`level.dimension() == OVERWORLD`: `Stacked.realm` asks CustomChunks for the realm at the player's height by reflection.
## 0.5.60: no cold or heat in heaven (pack 0.20.46)
Andy: "you should not freeze or overheat in heaven". `BodyHeat.addTemperate(Predicate<Player>)` lets other mods name places
the weather never reaches. There, body heat goes straight to neutral every second, no warning lines, no frost on the
screen. Powers adds the Other World (the Judge's hall and the grounds round it) by reflection.
## 0.5.61: no bodies in heaven (pack 0.20.47)
Andy: "player corpses dont spawn in the otherworld". `Corpses.addNoCorpseZone(Predicate<Entity>)`
lets other mods name places no body is left. Dying there (player or mob) leaves no corpse, a player's hotbar drops with the rest of the
inventory, and a rising body (zombie, skeleton, player) already there fades and drops what it held instead of getting up.
Powers adds the Other World (the Judge's hall and the grounds round it) by reflection.
## 0.5.62: villagers don't get stuck on the wagon
Andy: "this guy got stuck" (a quest villager up on a wagon's bench, the wagon stood nearly on end on a hillside).
`CartEntity`: a two-wheeler pitches over the real gap to its puller and never past 30 degrees (`MAX_PITCH`; before, a horse
up a bank tipped it to ~70 and hoisted the bench rider up at the top). A cart blocked at the foot of a bank its puller went
up is hauled up a block at a time (`HAUL_UP_RISE`). Mobs that climbed onto the wagon's bench or a coach seat by
themselves (not tamed pets) step down on the cart's right once it has stood still 30 s (`SIT_STILL_TICKS`); on the move
they stay aboard, and sneak + right-click still lets everyone out at once.

- **0.5.63 (Powers 0.20.51), no more redstone blood:** Andy (2026-11-05): "the redstone like particle effect needs to go
  as well. it does not ever resemble blood." Corpse cuts, gibs, scavengers, the chopper, hangings and blood grates sent
  redstone-block crumbs or red dust; `KitchenBlood.send` sends Powers' red blood instead (nothing without Powers).
  Gradle build only, not played.

- **0.5.64 (Powers 0.20.53), tall animals die as animals:** Andy (2026-11-05): "downed animals should fall to their side".
  `RagdollShapes` guessed any untagged mob 1.6x taller than wide a person, so Cube Animals' deer, moose, antelope and
  elephant (and Kingdoms' moose) died with a man's ragdoll. A wild creature (creature, ambient or water category) guessed a
  person gets the four-legged ragdoll instead (a box if under 0.6 blocks), and ragdoll_quadruped lists Cube Animals' big
  beasts. Not played.
- **0.5.65 (Powers 0.20.55), corpses stay bloodied:** `Corpses.ON_BODY` (dead body, new corpse) runs just before a mob's
  or player's corpse is added, and `CorpseDressing.BODY` (corpse, body state) as a non-plain body's state is made each
  frame, both for other mods by reflection. Powers uses them to keep the blood a body died with on its corpse, drying
  darker. Gradle build only, not played.

- **0.5.66 (Powers 0.20.57), small critters go like fish:** Andy (2026-11-05): "crickets and any new small animals should
  work like fish, if they drop an item the corpse disappears." A small critter's body is a fish's now (`CorpseKind.FISH`):
  one click spills its loot and it's gone, nothing to carry or butcher. `Corpses.isSmallCritter` counts the new
  `small_corpses` tag (Cube Animals' cricket, mouse, snail, chameleon; Naturalist's butterfly, caterpillar, firefly,
  dragonfly, snail; Alex's Mobs' bugs and hummingbird; vanilla tadpole, bee, silverfish, endermite) and, without a tag,
  any non-monster kind under 0.5 blocks both ways (`SMALL_CRITTER_SIZE`), so future small mobs are covered. It goes by
  the kind's size, so babies and rabbits, chickens and frogs still leave a body. Old critter bodies already lying around
  count too. On dry land they puff instead of splashing. Not played.

## 0.5.67 (2026-11-05): Powers decides which blasts blow bodies apart (pack 0.20.67)

- `Gibs.blownApart` follows Jaymo's Powers' roll by blast proximity (`BlastGore`): tag `jaymoskitchen.gib` blows the body
  apart, `jaymoskitchen.no_gib` leaves it whole. Without either (no Powers), the old 12-damage rule stays. Creepers
  still always burst. Not played.

## 0.5.68 (2026-11-05): modded animals' corpses fold their legs and shut their eyes

- Andy: "the deer also fell with their bodies clipping into the ground as corpses, they should flop". The ragdoll drove
  only legs with vanilla's names (`right_front_leg`...). Cube Animals' legs are "frontleg", "BackLegL", "FrontLeg1",
  inside a legs group and a wrapper turned a quarter round, so they only hung loose (barely swinging, as parts on a
  group) and went through the ground. `RagdollPose.stands`: on a four-legged body without vanilla's legs, the outermost
  four parts named *leg* that draw something (front pair the two furthest forward, right on -x) and the shallowest part
  named head in any case are turned with the ragdoll like vanilla limbs, whatever their parents' turn (`Stand.turn`).
- Andy: "all the new mobs need a corpse texture pass cause they dont close their eyes". `ClosedEyes.headFaces` read the
  head's faces in the cube's own space, so a head built sideways (Cube Animals') had one side and its back painted, not
  both sides; and it only knew a part called exactly "head" or "real_head", its first box. Now: the shallowest head in
  any case, every part on it except ears, horns, mouths, necks and the like (each by its biggest box, so snouts and
  horns on the head's own part are left alone), faces judged in the model's space. Not played.

## 0.5.69: zombie players fade in the Other World

Andy: "the zombie players still reanimate in heaven, theyre supposed to disappear". `ZombiePlayer.tick` checks
`Corpses.inNoCorpseZone` once a second; one standing there (risen before the rule, or brought in) fades in souls and drops
what it held and carried. Bodies there already never rose since 0.5.61; the pack had been shipping 0.5.57 (Powers 0.20.80
now ships Kitchen built from source). Built, not played.

## 0.5.70: a carcass bled where it lies drains where you can see it (pack 0.20.84)

Andy, on Jung's clip of a deer on a butcher table: "the deer was clipping through the butcher table, i didnt see any blood
draining either". A carcass bled on the ground or a table dripped from inside its own middle, so every drop and the pool
it left were hidden under the body. `CorpseEntity.throatPoint`: it bleeds from just past its head or snout (out from its
middle), so the drops fall and pool beside it, or run off the table's edge when the head hangs over. A hung carcass drips
from the bottom of its lowest part, not its middle. The clipping was the old 0.5.57 jar the pack shipped until 0.5.69:
Cube Animals' deer got a man's ragdoll and its legs hung loose through whatever it lay on, fixed in 0.5.64 and 0.5.68.
tools/ragdoll_sim checks a deer dragged off a 2x4 table never ends up inside it (0/128). Built, not played.

## 0.5.71: dishes count on the pack's advancement tab (pack 0.20.88)
`Kitchen.award` gives Powers' Home Cooking for any dish cooked and Cooked to Perfection for a perfect one
(`jaymospowers:pack/cooked`, `pack/perfect_dish`). Nothing happens without Powers. Built, not played.

## 0.5.72: every corpse can be aimed at, all of it
Andy: "some corpses dont seem to have hitboxes, so they cannot be interacted with, like this skeleton". A corpse's box is
small and low under its torso (so it drops to the ground and never hangs on a block edge), while the ragdoll lies two
blocks long. Aiming at a skeleton's skull, arms or legs, or at a body that had slid off its box, hit the ground behind
it. Now, on the client, the box takes in the whole drawn ragdoll (`CorpseEntity#makeBoundingBox`, from
`ClientRagdolls.Track#bounds`, refreshed every tick), so the crosshair finds any part of any corpse. It is left as it was
while the body is held, pinned, slung or in a cart. The server keeps the small box, so physics is unchanged. Built, not
played.

## 0.5.73: hearts from a meal stay after it wears off, but don't heal back
Andy: "instead of the hearts you gain from eating disappearing after the duration ends, now they just shouldnt come back
if you no longer have the nourishment, so you wont heal back to the same amount". When a meal wears off, its hearts you
still have filled stay as leftover health (`Stomach.LEFTOVER`, saved, emptied on death); the ones already empty are gone.
Every point of health you lose afterwards comes off the leftover hearts first, so your max health shrinks with each hit
down to what your stomach still holds, and nothing heals them back. Built, not played.

## 0.5.74: bodies fall where they stand; first person rides in the head
Andy: "the knockback ragdoll is still too strong, i know i wasnt killed by a knockback ability, you should just fall
where you stand or a bit further if knocked back" and "the first person POV should follow the head too, falling as you
fall, etc like it does for decapitations".
- A big hit (8+ damage) that knocks a player limp no longer adds its own 0.8-1.4 blocks/tick fling on top of the blow's
  knockback: the server sends only a topple (`LivingRagdolls.HIT_FLING` 0.1, lift 0.04), and the client carries on 70% of
  the speed the player already had, the real knockback included (`LimpController.KNOCK_CARRY`). A knockback ability
  still throws you; an ordinary blow drops you about where you stood.
- A mob or player who dies (not already limp) keeps 60% of its speed and none of vanilla's knockback hop
  (`Corpses.DEATH_CARRY`, `DEATH_LIFT` 0.05).
- Limp no longer flips first person to third person. In first person the view sits just in front of the ragdoll's face
  and turns and falls with the head (`client/ragdoll/HeadCam`, `RagdollHeadCamMixin`), while limp and, once dead, from
  your own corpse until you respawn. Third person is left as it is. Built, not played.
- **0.5.75 (pack 0.20.101), joining near a corpse disconnected you:** 0.5.72's drawn-body box (`CorpseEntity.makeBoundingBox`
  -> `drawnBounds` -> `ClientRagdolls`) looked the ragdoll up by `getId()`, but a corpse sent to a joining client is placed
  (and its box made) before its id is set, in the constructor and again in `recreateFromPacket`: "Tried to access entity ID
  before ID assignment", and the client dropped with "Network Protocol Error". The corpse now notes its id (`setId`
  override) and keeps its own box until then. Checked against the 26.3 jar; not built here.

## 0.5.76: tossed bodies follow your aim (Powers 0.20.103)
- `CorpseEntity.toss`: a thrown body goes along your look (up, level or down) at `TOSS_SPEED` with `TOSS_LIFT`, further the
  smaller the dead one stood (`tossLightness`, 0.5x to 1.8x of a person's) and +20% per point of `Hauling.brawn` (up to 5).
  Andy: "throwing held items and mobs should follow the cursor ... smaller things can be flung further w/ higher strength stat".

## 0.5.77: small animals cracked with a rock and roasted on a campfire (pack 0.20.113)
Andy: "i need a way to cook and eat this crab with just a fire and a rock, the most primitive barebones survival with small
mobs should be possible".
- A loose rock (any of Powers' ground rocks, item tag `jaymoskitchen:cracking_rocks`) in the main hand cracks open any
  small animal's body, one carried in one hand (`fitsInPocket`: a crab, chicken, rabbit, frog, baby...): `CHOPS` (3) blows,
  always a rough job, the rock isn't used up (`CorpseEntity.crack`). Before this only an axe or a flint/bone knife could.
- A rough job (rock, or an axe off the block) that would leave nothing now keeps one of the body's food, so a crab's single
  meat isn't lost to the halving.
- A small animal's body laid on a lit campfire (carry it and right-click the campfire, or drop/throw it on) roasts whole
  instead of burning away: smoke and crackle for 30 s (`ROAST_TICKS`), then its loot drops cooked by the campfire's own
  recipes (crab meat -> cooked crab meat); what won't cook drops as it is (`CorpseEntity.roast`). Flint and steel, open
  fire and lava still burn bodies to nothing. Raw meat still cooks on the campfire as in vanilla.
- Bats and other small non-animals were already searched by hand, and tiny critters loot in one click (0.5.66).
  Gradle compile clean; not played.

## 0.5.78: grizzly and Bear Minimum bears as big carcasses (pack 0.21.14)
- `jaymoskingdoms:grizzly`, `bearminimum:brown_bear` and `bearminimum:black_bear` in `big_carcasses`, `ragdoll_quadruped`
  and `scavengers`.

## 0.5.79: a body's armour can be marked (pack 0.21.28)
- `CorpseEntity.reworkArmour(ObjIntConsumer<ItemStack>)`: hands other mods every piece of armour a body still wears
  (0 boots ... 3 helmet) to change in place, kept on the body's look and coming off with it. Powers dirties, bloodies and
  washes a dragged corpse's armour with it (Andy: "i'd like players to pull dirty beaten armor off enemies").

## 0.5.80: iron guts drink dirty water safely
- `Thirst.setIronGut(Predicate<Player>)` / `ironGut(Player)`: anyone it names never gets a turned stomach from dirty water,
  wherever it came from (a sip from a river, swamp or puddle, a pond bottle, a dirty waterskin). They still get the water.
  Kingdoms sets it for the Iron Stomach perk (Andy: "the rotten meat eating skill should let you drink water from wherever
  too"). Gradle compile clean; not played.

## 0.5.81: headless player bodies stay down
- `CorpseEntity`: a player's corpse missing its head never rises as a `ZombiePlayer` (Andy: "decapitated player corpses
  cant reanimate"). It lies there with what was on it, searchable as before. Gradle compile clean; not played.

## 0.5.82: every quiver goes in a bauble slot and moves on your back (Powers 0.21.35)
- Andy: "all quivers should animate and go in baubles". The pack has four quivers: ours and the RPG Series' small, medium
  and large (Archers, worn in the bauble body slot for Spell Engine but never drawn, since that drawing is Trinkets-only).
- **Bauble slot:** our quiver is tagged for Powers' body slot (`jaymospowers:baubles/body`). `Quivers.baubles(Player)`
  reads Powers' `Baubles.worn` by reflection; a quiver worn there comes first for `worn`, for feeding bows (`drawAmmo`)
  and for what's drawn. Carried in the off hand or inventory still works as before.
- **Drawn:** the `worn_quiver` attachment is now a `WornQuiver` (item id + arrows). `Quivers.shown` picks a quiver worn in a
  bauble slot (ours, or any item in the new `jaymoskitchen:shown_quivers` tag, which holds `#archers:quivers`; their
  arrows are read from whatever `ContainerComponent` they keep, Bundle API's here), else ours carried. Every quiver uses
  our slung model and arrows; the RPG ones get their own colours (`textures/entity/quiver/<id>.png`, repainted from ours
  with their palettes by `tools/quiver_looks.py`; small dark leather with brass, medium brown with gold studs, large
  teal with an iron rim and grey cord).
- **Animated:** `QuiverModel.animate` swings the quiver with your stride, kicks it out at each footfall, breathes at rest,
  and rattles each arrow on its own beat; fletchings now pivot on their shaft's foot so they move with it. Drawing a bow
  or loading a crossbow lifts the top arrow out of the quiver over 5 ticks, then it's gone from the quiver (it's on the
  string). Gradle compile clean; not played.

## 0.5.83: lifting a carcass keeps its progress
- Andy: "every meter should work this way". Let go of a corpse's lift or leg hold before it fills and your next hold
  carries on where the bar was (someone else's hold starts fresh). Butchering a big carcass already kept its bar.
  Compile-checked; not played.

## 0.5.84: the risen dead get up from where they lay
- Andy: "zombies should have their own reanimation animation too". A body that reanimates (zombie, skeleton, a player's
  body as a zombie) now rises over 2.5 s (`corpse/Reanimation`, held still with no AI, tag `jaymoskitchen.reanimating`
  frees it if saved mid-rise), drawn by `client/corpse/ReanimatePose`: on its back with a twitch, the arms jerk up stiff
  first, then it tips up from the heels like a plank in four fits, never bending at the waist, and lurches forward past
  upright as it finds its feet, head lolling. Earth puffs up where it lay. Compile-checked; not played.

## 0.5.85: drag bodies through water
- Andy: "you need to be able to drag bodies that are in water". A corpse floating in water (`falling()` returned true
  because `onGround()` is false when the body isn't touching the bottom) was intercepted by the catch-falling-body
  interaction in `CorpseEntity.interact()` (kitchen/src/main/java/com/jaymoskitchen/corpse/CorpseEntity.java:1678),
  so drag never started -- the body was picked up into your arms or nothing happened. `falling()` now returns false in
  water, so shift + right-click (empty hand) drags a floating corpse onto dry ground like any other carcass. Compile-checked; not played.

## 0.5.86 (2026-11-07): Kitchen bleeds the body's own blood, or none
- Andy, on "Kitchen's own blood (meat grates, machines) wasn't checked and may still be red for every body": "double check
  that". It was: every body bled plain red, skeletons and golems' bodies included. Now, with Jaymo's Powers 0.21.50
  (`BladeBlood.bodyBlood`), the chopper's victims, a corpse being cut up, scavengers feeding, a hanging carcass's drips
  and a body blown apart without Powers' own blast blood spill that body's blood (an Emberborn's magma, a zombie's rotten
  blood, an Endborn's purple), and nothing from a body with no blood. A blood grate's blood stays red (it holds no one
  body's). `KitchenBlood.send(level, body, ...)`; plain red with an older Powers.
- Built; not played.

## 0.5.87: spit roast over an open fire
- Andy: "you should also be able to cook it on an open fire, similar to other animals". A new `jaymoskitchen:spit`, crafted
  from four sticks, goes on top of a lit campfire or another lit heat source (`jaymoskitchen:heat_sources`). Put a raw meat,
  fish or carcass on it and it turns slowly over the flames, cooking raw → cooked → burnt with a visible colour change.
  Right-click with an empty hand to tear a cooked chunk off, or sneak + right-click to take the whole cooked product when
  it's done (`cooking/spit/SpitBlock`, `cooking/spit/SpitBlockEntity`; `client/spit/SpitBlockEntityRenderer`). Tuning
  numbers (`COOK_TICKS`, `BURNT_TICKS`, `CHUNK`) are `static final` at the top of `SpitBlockEntity`. Compile-checked; not played.

## 0.5.88 (2026-11-07): gutting a fish gives more fillets

- With Jaymo's Powers 0.21.57's real fishing (a hooked cod or salmon, or a big tuna or shark catch that lands as
  several): a cod or salmon laid on a cutting board and cut with a knife is gutted and cleaned into 3 fillets
  (`Chopping.FISH_FILLETS`, was 2) and bone meal, more than the whole fish eaten raw is worth.
- Built; not played.

## 0.5.90: five new savoury dishes

- Rabbit Stew (Stir, Furnace/Smoker): rabbit, carrot, potato, onion, brown mushroom — Resistance + Regeneration
- Smoked Duck (Smoke, Smoker): duck, sugar — Fire Resistance + Strength
- Bushmeat Stew (Stir, Furnace/Smoker): bushmeat, turnip, potato, brown mushroom — Health Boost + Resistance
- Clam Chowder (Stir, Furnace/Smoker): clam meat, potato, onion, milk bottle — Water Breathing + Night Vision
- Grilled Anglerfish (Grill, Campfire): anglerfish, lemon — Night Vision + Conduit Power
- All original pixel art; recipes in the cooking table.
## 0.5.89 (2026-11-07): the server starts again

- Fix: 0.5.87's spit block never set its block id, so the game crashed at startup ("Block id not set" in
  `SpitBlock.register`). Its properties now carry `setId(key)` like every other block.
- Fix: the spit's recipe used the old ingredient format and a 4-row pattern (3 is the most), so the recipe
  registry failed to load and the server stopped. It is now four sticks as two posts (`S S` / `S S`).
- Fix: the vanilla rabbit-hide-to-leather recipe was switched off, but its vanilla recipe-book advancement still
  pointed at it, so without another mod supplying `minecraft:leather` (the server has Naturalist) the recipe
  registry failed with "Unbound values ... [minecraft:leather]". That advancement is now switched off too.

## 0.5.91: five new Kitchen dishes (Builder B)
- Andy: "have them work on adding more recipes we dont already have". Five new dishes for the cooking minigame, all baked goods, desserts, breakfasts and sides: Honey Bun (oven: dough, honey bottle, sugar; gives SPEED), Chocolate Cookie (oven: wheat, wheat, cocoa beans; HASTE, comes out in a batch of six), Pancakes (campfire grill: dough, egg, milk bottle; REGENERATION and SPEED), French Toast (campfire grill: bread, egg, milk bottle, sugar; REGENERATION and ABSORPTION) and Hash Browns (cutting board: potato, potato, onion; SPEED). Hand-drawn item textures via `kitchen/tools/gen_assets.py`, plus minigame recipes and lang keys. Compile-checked; not played.

## 0.5.92 (2026-11-07): fillets by the fish's weight, tuna steaks

- With Jaymo's Powers 0.21.61 a caught fish carries its weight. Gutting a weighed cod or salmon on the cutting board
  gives a fillet per 1.5 kg (2 to 8; an unweighed one still gives 3), and Powers' whole Raw Skipjack Tuna cuts into a steak
  per 1.5 kg (2 to 8) and bone meal (`Chopping`).
- Built; not played.

## 0.5.93 (2026-11-08): Rats in the kitchen, with snap traps, cage traps and cats (#1150)

- **Rats**: food left out and unguarded draws rats. Every 20 s, for each player, one food store near them may get a rat
  in a dark corner (4-10 blocks off, light 7 or less). This happens only if nobody's within 10 blocks of the store, no
  cat is within 16 and there are fewer than 3 rats about. The more food it holds and the more food dropped on the floor
  nearby, the likelier. Food stores are any storage block with food, grain, seeds or dough in it (chests, barrels,
  Kitchen cabinets and baskets; not shulker boxes), food left on a cutting board, and carcasses on meat hooks.
- A rat creeps up to the food, sniffs, sits up and nibbles. Then it either eats one piece and comes back a minute
  later, or runs off with it in its mouth. A thief that gets 16 blocks away with nobody within 12 is gone for good, with
  the food; kill it first and it drops what it took. Rats gnaw hung carcasses instead: that carcass's meat then spoils
  in a few days like an unbled one's, however well it's bled.
- Rats run from players (unless you sneak up on them) and from cats. They're weak (2 hearts) and never fight back.
  They come in brown, black and blue-grey and squeak now and then.
- **Snap Trap** (iron ingot, iron trapdoor, 3 wooden slabs): bait it with food (right-click), take the bait back with
  sneak + empty hand. A rat that runs onto it is killed and the bar stays down until you right-click it again. Stepping
  on a set one without sneaking hurts (1 heart). A shut trap gives a full comparator signal.
- **Cage Trap** (5 iron bars, 3 wooden slabs): bait it. A rat that goes in for the bait is shut in alive, and you can
  see it in there sniffing at the bars. Break the cage to carry it off as a Caged Rat, set it down far away and
  right-click it: the rat bolts and doesn't come back.
- **Cats** (and ocelots), tame or stray, hunt rats, and no rat turns up within 16 blocks of a cat.
- Baited traps draw rats from 16 blocks, before any other food. When a trap goes off, the other rats nearby scatter.
- The rat's model, animations (walk, run, sniff, sit up and eat, twitching nose and whiskers), coats and sounds, and
  the snap trap's model and texture are from the Rats mod (LGPL-3.0, by Alexthe666 and its maintainers;
  `LICENSE_rats`), redone on vanilla 26.3 models. The code is our own.
- Classes: `rats/Rats`, `Rat`, `FoodStores`, `RatSpawning`, `TrapBlock`, `SnapTrapBlock`, `SnapTrapEntity`,
  `CageTrapBlock`, `CageTrapEntity`, `BaitTrapEntity`, `CagedRatItem`, `client/rats/RatModel`, `RatRenderer`,
  `SnapTrapRenderer`, `CageTrapRenderer`, `RatsClient`. `CorpseEntity` marks a gnawed carcass's cuts as spoiling, and
  `MobAccessor` gained the target selector.
- Built; not played. Not tested in game: spawning, the raids, the traps, the cage's rat, cats hunting, the mouth item's
  placement, and the snap trap's and spawn egg's item icons.

## 0.5.94 (2026-11-09): Tossed corpses go by weight (#1162)

- A tossed body flies by the same weight curve as Jaymo's Powers' live throws: a person's body goes a few blocks, a small one about three times as far, a cow's about half as far (`CorpseEntity#tossLightness`).
- Built; not played.

## 0.5.95 (2026-11-09): cutting board - split a seared-bricks block back into bricks (#1163)

- **Brick split**: lay a seared-bricks block on the cutting board and right-click it with a pickaxe; it comes apart into the four seared bricks it was built from, so a smeltery wall can be taken down and rebuilt. A knife still does nothing to it, and food is still knife-only.
- Kitchen names the block by id (`jaymospowers:seared_bricks`), so Kitchen keeps no compile dependency on Powers; with Powers absent the board simply has nothing to split. The table of sturdy blocks lives in `Chopping.split` and the tool choice in `CuttingBoardBlock.cut`.
- Cooking pot, frying pan and saucepan already melt back to their iron at the smeltery — no change needed there, the melting table derives them from their crafting recipes.
- Not tested in game.

## 0.5.96 (2026-11-09): Animal meat and hides only from butchering (#1171)

- Andy: "Deer also drop their venison and hide immediately, it should only be acquired from butchery." Meat or a hide that a dying animal drops by any path other than its normal death loot, before its body appears, now goes into its body, so it only comes from butchering (meat hook, butcher block, knife). Applies to every animal that leaves a body, not only deer.
- `mixin/EntityMixin` (`strayCarcassLoot`). Built; not played. The path that dropped the deer's loot wasn't found in the code (its normal death loot already goes into the body), so this may not be the cause: check in game that a killed deer leaves a body and drops nothing.

## 0.5.97 (2026-11-09): dirty water gives a slow parasite, hot chocolate cures it (#1165)

- **Dirty water** (river/pond bottles and bank sips) no longer turns your stomach with nausea: it gives a parasite instead - slow damage at random ticks over a couple of in-game days, survivable, a reason to boil water rather than a death sentence.
- **Hot chocolate** (an existing Kitchen drink) clears the parasite when drunk.
- Kitchen: `climate/Thirst.java` applies the parasite on dirty drinks and cures it on hot chocolate in `consumed()`, new `climate/ParasiteEffect` (a Kitchen mob effect: HARMFUL, random tick damage, never lethal), registered in `climate/Climate.java`, new `data/jaymoskitchen/damage_type/parasite.json`, lang keys `effect.jaymoskitchen.parasite` and `message.jaymoskitchen.thirst.cured`.
- Built with `./gradlew buildKitchen` and `tools/pr_checks.py` pass; not tested in game.

## 0.5.98 (2026-11-09): waterskin tiers - leather, iron, dragon canteens (#1176)

- The waterskin now comes in three tiers instead of one item:
  - **Leather Waterskin** (3 sips) — crafted with leather and string
  - **Iron Canteen** (6 sips) — crafted with iron ingots and string
  - **Dragon Canteen** (8 sips, cleans water as it fills) — crafted with dragon breath and string
- Each tier has its own texture and tooltip showing the correct capacity. The dragon tier automatically cleans water when filled.
- Built; not played.

## 0.5.99 (2026-11-10): Kitchen: tanning recipes work again with tiered waterskins (#1208)

The `tanning_water` item tag referenced `jaymoskitchen:waterskin`, but that item no longer exists — the waterskin-tiers feature replaced it with `waterskin_leather`, `waterskin_iron` and `waterskin_dragon`. The missing tag made the `salted_hide` and `wet_tanned_hide` recipes fail to load, which crashed the server on startup.

The tag now lists all three waterskin tiers plus `minecraft:water_bucket`, and `gen_hides.py` was updated to match.

Not tested in game.

## 0.5.100 (2026-11-10): fix the server crash when a rat finishes raiding food (#1211)

- A rat that finished eating or stealing from a food store cleared its target, but its raid could tick once more before
  the game noticed it was over, and that tick crashed the server ("Ticking entity", `Rat$RaidGoal.tick`). The raid now
  waits out that tick instead. Built; not played.

## 0.5.101 (2026-11-10): Dirty water's parasite is cured by hot chocolate or either tea (#1215)

Dirty water gives a slow, survivable parasite instead of vanilla poison. Hot chocolate already washed it out; now Jaymo's Powers' willow bark tea and chamomile tea do too, so any of the three drinks clears it ("The warm drink washes the parasite out.").

- The cures are the item tag `jaymoskitchen:cures_parasite` (`ParasiteEffect.CURES`, checked in `Thirst.consumed`). The two teas are optional entries, so Kitchen still loads without Powers and never compiles against it.
- Built; not played in game.

## 0.5.102 (2026-11-10): Dirty water's parasite is cured by hot chocolate or either tea (#1233)

Dirty water gives a slow, survivable parasite instead of vanilla poison. Hot chocolate already washed it out; now Jaymo's Powers' willow bark tea and chamomile tea do too, so any of the three drinks clears it ("The warm drink washes the parasite out.").

- The cures are the item tag `jaymoskitchen:cures_parasite` (`ParasiteEffect.CURES`, checked in `Thirst.consumed`). The two teas are optional entries, so Kitchen still loads without Powers and never compiles against it.
- Built; not played in game.

## 0.5.103 (2026-11-10): Hardrock patch 2 - waterskins drink up the water (#1253)

- **Waterskins use up the water they're filled from** (Andy's TFC Hardrock picks): filling one now takes the water block
  it came from (a source block, or the water in a waterlogged block), the same rule Thirsty Bottles gives glass bottles.
  A lone pool runs dry; a river, lake or the sea, where water flows back in, keeps giving. `WaterskinItem.DRINKS_SOURCE`.
- Compile-checked; not played.

## 0.5.104 (2026-11-10): Hardrock patch 6 - familiar animals and small game traps (#1253)

Andy's TFC Hardrock picks:
- **Familiar farm animals** (`farm/Familiarity`, `#jaymoskitchen:farm_animals`: cows, sheep, pigs, chickens, goats,
  mooshrooms, rabbits): feeding one its food once a day makes it a fifth more familiar. Only one at least 60% familiar
  can be bred; before that the food goes to winning it over (a second feed the same day does nothing). Babies still grow
  from it. Familiar hens lay up to half again as fast, and a familiar sheep gives an extra wool when shorn.
- **Small game traps**: a baited snap trap or cage trap now also catches rabbits, chickens, foxes and Naturalist's
  squirrels, ducks, snails and lizards (`#jaymoskitchen:small_game`), killing it so its body can be butchered. Now and then
  the bait draws one in from up to 12 blocks. Tame, leashed and baby animals are left alone. JEI info on both traps.
- Compile-checked; not played.

## 0.5.105 (2026-11-10): Hardrock patch 5 - food that doesn't keep (#1253)

Andy's TFC Hardrock picks (ideas after TerraFirmaCraft, our own code and art, `tools/gen_fresh.py`):
- **Food rots**: food you carry is stamped with the day it was made (`jaymoskitchen:made`; food made the same day still
  stacks) and shows a freshness bar, green to red, with Fresh, Going stale or Nearly off on its tooltip. Raw meat keeps
  a week, raw fish 4 days, cooked meat and fish 2 weeks, fruit 2 weeks, vegetables and bread a season (21 days), soup 5
  days, anything else 2 weeks (`fresh/Freshness`). Rotten meat turns to rotten flesh, anything else to the new Spoiled
  Food, which goes into organic compost. Golden food, honey, dried kelp, candy and the like never rot
  (`#jaymoskitchen:keeps`). Creative players' food doesn't age.
- **Preserving**: salt in your hand and food in the other, use: it's salted (one salt to 8 food). A dish smoked well (good
  or perfect) in the smoker's minigame comes out preserved too. Preserved food keeps four times as long.
- **Cold cellars**: a chest or barrel somewhere dark and out of the sky, and below height 40 or within 2 blocks of ice,
  packed or blue ice or an icebox, ages its food half as fast (counted each time it's opened).
- **Food groups**: grain, fruit, vegetables, protein and dairy (`stomach/FoodGroups`; a Kitchen dish counts every group its
  ingredients do). Four or more groups in your stomach's slots at once add two hearts, three add one, and two or more
  meals of one group alone take a heart off. Five pips beside the stomach slots light up for the groups you've eaten, and
  a food's tooltip names its groups. This adds on top of Survivalist health and every other bonus.
- **Cheese** (`fresh/Cheese`): three buckets of milk and salt make a Cheese Wheel. Set down in a cold cellar it ages over
  about three days (young to aged, it darkens). Use it with an empty hand for a slice, four to a wheel: Cheese (3 food),
  or Aged Cheese (6 food, never goes off) once it's aged. An uncut wheel picks back up young; a cut one breaks.
- **Tired fields** (`farm/TiredSoil`): farmland keeps three nutrients, for grain, roots (carrots, potatoes, beetroot) and
  everything else. Each ripe harvest wears that one and lets the other two recover a step, so rotating crops pays. After 3
  harvests of one kind more than the soil has recovered, that kind grows at half speed, after 6 at a quarter. Fertilizer
  (bone meal or manure) rests the soil at once.
- The clay oven and greenhouse in the plan already exist (Kitchen's oven, Seasons' `#jaymoskitchen:greenhouse_roof`).
- JEI info pages on Spoiled Food, salt and the cheese wheel.
- Compile-checked; not played.

## 0.5.106 (2026-11-10): Hand Quern (#1253)

Andy's TFC Hardrock picks ("Replace our hand grinder"): the Hand Grindstone is now the Hand Quern, two round stones on a
spruce tray, the upper one with a feed hole and a wooden handle. Same block, same recipes and JEI page, so placed ones
just change their look.

## 0.5.107 (2026-11-10): Hardrock patch 7 - soot pollution (#1253)

Andy's TFC Hardrock picks: lit furnaces, smokers, campfires, smelteries and forges put soot into their chunk, which
thins over time (faster in rain) and drifts into the chunks around it. One furnace stays harmless; a town of forges
doesn't. In sooty air ash drifts about and rain is no longer clean to drink; thicker, you cough now and then (a little
hunger); thickest, crops in the open wilt back a stage.

## 0.5.108 (2026-11-10): Hardrock patch 1 - warmth you build (#1253)

Andy's TFC Hardrock picks (ideas after Cold Sweat, GPL-3.0, written afresh; art painted by `tools/gen_warmth.py`):
- **Hearth** (8 stone around a campfire): feed it coal, charcoal, logs, planks or sticks (up to a day's fuel). While lit it
  walks the closed room around it every 5 s (`HearthEntity`: through open doors, gates and trapdoors, not walls, closed
  doors, panes or open sky; up to 640 blocks, 12 away) and the cold can't push anyone standing in that room past
  comfortable (`Warmth.HEARTH`). Flames in its mouth, smoke, a crackle, light 13.
- **Icebox** (8 planks around packed ice): the same for heat, fed ice, packed ice, blue ice, snow blocks or snowballs.
- **Linings**: armour or clothes in the main hand, wool, rabbit hide or leather in the other, used on a loom. Wool counts
  as a warm piece, rabbit hide as a cool piece, leather half of each (`Lining`); shown on the tooltip.
- **Thermometer** (2 glass panes over a copper ingot): held in either hand, a brass-framed tube beside the body-heat tube
  shows the place's own heat, before clothes, meals and drinks (new synced `BodyHeat.Heat.air`).
- **Hot and cold waterskins**: a waterskin used on a lit campfire comes off clean and hot, used on snow or ice it comes
  away cold; for 5 minutes a drink of it warms or cools you for 2 minutes (`Warmth.HOT_DRINK`/`COLD_DRINK`).
- **Colder to the north**: the overworld's land is 5 colder per 1000 blocks north of the world spawn and warmer to the
  south, up to 25 (`Warmth.NORTH_COLD`).
- JEI info pages for the hearth, icebox, thermometer, the loom (linings) and the waterskins.
- Compile-checked; not played.

## 0.5.109 (2026-11-11): Old waterskins survive the tier update

A waterskin from before the tier update turns into a Leather Waterskin instead of disappearing, and keeps its water (up to the leather skin's 3 sips).

## 0.5.110 (2026-11-11): meat groups - any venison, game, fowl or fish cooks into the dishes (#1292)

- **Why**: Andy: "i should be able to make dishes with venison, more than just cooked venison, maybe add a tag to related
  items so not everything needs a specific recipe". Cube Animals' Raw Venison (roe and red deer) went into no dish at
  all: Venison Stew only took Naturalist's. Bear meat, whale meat, shark, tuna steak, reptile meat, bird legs and deep
  fish had no dish either.
- **Meat groups** (`cooking/Step`): an ingredient can name a group, the item tag `jaymoskitchen:cooking/<group>`, and
  anything in the tag does as well as the ingredient's own item. A new meat needs one line in a tag, no dish of its own.
  The ingredient's own item is used up first (beef before venison).
  - Red meat (every dish that asked for beef): beef, both venisons, mammoth, bear, Burrukai rib cut, whale.
  - Pork: porkchop, Taegore. Poultry (was chicken): chicken, duck, drumstick, bird leg, Prismallard leg.
  - Mutton: mutton, Kirrid loin. Small game (was rabbit): rabbit, bushmeat, morsel.
  - White fish (was cod): cod, bass, catfish, piranha, both shark meats, deep fish. Oily fish (was salmon): salmon, tuna steak.
  - Venison (both mods'), drumstick (and bird leg), lizard tail (and reptile meat), clam (and snail).
  - The cooked ones the same way: cooked red meat, pork, mutton, white fish, oily fish.
- **Cutting board** (`delight/Chopping`): any red meat minces, any pork cuts to bacon, any poultry to cuts, any mutton to
  chops. Minced Beef is now "Minced Meat", Beef Patty "Meat Patty".
- **Screens**: the dish list shows a group's meats in turn, a second each; the buttons read "Raw Red Meat", "Raw Poultry",
  "Raw White Fish", "Raw Small Game". The cooking table and JEI list every meat a dish takes (`MinigameRecipe` works its
  ingredients out when first asked, since tags load after recipes are read).
- The raw groups are in `raw_meats` (eaten raw they can make you sick, like beef) and `spit_foods` (they roast on the spit).
- Built (Gradle compileClientJava clean); not played.
- **Produce, eggs and bread the same way**: any egg (duck, eagle, Prismallard, vanilla's blue and brown) is an Egg; Berries
  (was sweet berries) take blueberries, strawberries, cherries, blue berries and wyndberries; Fruit (was apple) takes
  peach, kiwi, orange and white apple; either mushroom is a Mushroom; Pantry's cabbage, broccoli and cauliflower do for
  cabbage, its lettuce for a cabbage leaf, its rice for rice, soybeans for peanuts, bell pepper for chili; flatbread,
  bagels and croissants are Bread.
- `Kitchen.hasIngredients` and `takeIngredients` look for the pickiest ingredient first and never count one piece for
  two ingredients (a peach is a Fruit and the Peach of a Fruit Salad).
- Naturalist's Fat renders to tallow and goes into supple leather and blood sausage like our Animal Fat (tag
  `jaymoskitchen:animal_fats`).

## 0.5.111 (2026-11-11): other mods' cold cellars (#1332)

- `Freshness.addCold` (for other mods, by reflection): more places cold enough to keep food, still only where it's dark and out of the sky. Jaymo's Powers uses it for a gifted Cryo villager's cold larder.
- Built; not played.

## 0.5.112 (2026-11-12): The server starts again: the thermometer recipe's category

- The server refused to start (2026-11-11 21:24, "Failed to load datapacks": `Unknown element name:tools`): the
  thermometer recipe (`recipe/thermometer.json`, from the Hardrock patches) had `"category": "tools"`, which isn't a
  crafting book category (building, redstone, equipment, misc). It's `equipment` now, beside the other tools; every
  other recipe in Powers, Kingdoms and Kitchen was checked and has a valid category. Not built here.

## 0.5.113 (2026-11-12): The server starts again: the cheese wheel's loot table

- The server refused to start (2026-11-11 21:45, "Failed to load datapacks": `Unknown registry key ... loot_condition_type:
  minecraft:block_state_property`): the cheese wheel's block loot table (from the Hardrock patches) used the pre-26.3
  condition name. It uses 26.3's `match_block` now (`blocks`, `state`), written the way vanilla 26.3 writes its own block
  tables; a whole wheel still drops itself, a cut one nothing.
- `tools/check_data_refs.py` (PR checks) now also checks every loot table and predicate's condition, function and entry
  names against 26.3's own lists. All 986 pass. Not built here.

## 0.5.114 (2026-11-12): Soaking - other mods can leave a player wet for longer (#1342)

- `BodyHeat.soak(player, ticks)`: for Kingdoms' downpours, which leave you wet for 3 minutes where rain leaves you wet for 1. Nothing changes without Kingdoms.
- Built (compiles); not seen in game.

## 0.5.115 (2026-11-12): licence - All Rights Reserved

- **Licence**: Jaymo's Kitchen is now All Rights Reserved instead of MIT (`LICENSE` at the repo root, shipped in the jar
  as `LICENSE_jaymos`). The Rats and Horse Power parts (LGPL v3) and the Farmer's Delight and Nifty Carts parts (MIT)
  keep their own licences (`LICENSE_*`).
- Nothing changes in game. Built; not played.

## 0.5.116 (2026-11-12): corpses of the downed start lying

- A body that dies already on the ground no longer starts as a standing ragdoll that topples: another mod marks it with the tag `jaymoskitchen.lying.<u|d>.<degrees>` (face up or down, the way its head points) and `Corpses.deathBody` starts the corpse lying just so. Jaymo's Powers sets it on anyone who dies downed (Andy: executed zombies "popped up after, instead of being beaten into the ground").
- Built; not played.

## 0.5.117 (2026-11-12): tundra autumn - the tundra's grass turns with the year (#1358)

- **Tundra seasons** (Andy picked Klei_Wright's tundra, `docs/Tundra-Plan.md`): the grass of Powers' tundra and lichen
  woodland follows our calendar: straw in early spring, green-gold through the short summer, orange then red through
  autumn, dull straw in winter. Only the colour changes; they are too cold to be temperate, so nothing else about the
  seasons applies there.
- `Seasons.tundra` knows the two biomes by their base temperatures (-0.4 and -0.45, which nothing else uses), so the
  colour lookup needs no registry; `SeasonTints.TUNDRA_TINT` holds the twelve colours.
- Compiled; not played.

## 0.5.118 (2026-11-12): arrow wounds in heads

- **Arrow wounds**: an arrow stuck in anyone's head (players, villagers, traders, mobs, and the corpses that keep their arrows) now shows a wound where it went in: a small dark puncture with a bruised rim and, on the side of the head, a thin dried trickle running down. Dark and dull, in line with the toned-down blood. It lasts exactly as long as the arrow: pulled out of a corpse, or fallen out of a player, it's gone.
- On players it sits just over the skin's outer (hat) layer so painted-on hair doesn't hide it.
- `client/archery/HeadWounds` (new), `StuckArrowsLayer` (marks head parts by name), `mixin/StuckInBodyLayerMixin` (the game's own player arrow layer), texture `textures/entity/arrow_wound.png`.
- Built and checked in a dev game (Kitchen alone): villagers, a wandering trader and a player with arrows in their heads.

## 0.5.119 (2026-11-12): corpse impacts - a hook for bodies that hit hard

- New `corpse/CorpseImpacts`: a free-lying body (`CorpseRagdoll`) that loses 0.4+ blocks a tick of speed in one step, past what gravity explains, is told to Jaymo's Powers (`setOnImpact`), which smears its blood where it struck. Not while held or pinned on a table; 8 ticks between impacts.
- Built; not played.

## 0.5.120 (2026-11-12): Layered, reactive sounds for Kitchen's held sounds

- Kitchen gets its own copy of Powers' sound helper (`sound/Soundscape`): a sound is a stack of layers, each picking one of its variants at a varied volume and pitch, played at uneven intervals instead of every Nth tick, and loud ones echo in cellars and caves. The recipes and their tuning are in `sound/KitchenSounds`.
- **Hob**: a pot bubbles with a rolling boil under it, now and then a boil-over hiss or the lid knocking; a pan crackles with fat spitting, a low hiss and Farmer's Delight's skillet sizzle; an oven baking crackles with the metal ticking as it heats. A dish finishing on the oven boils or sizzles harder and more often.
- **Cookware, stoves, hearths and ovens** (their animation ticks) play the same layers: a fire crackles with a pop of sap and the draw of the flue.
- **Casks** work slow and low with the odd creak of the staves; **stills** bubble quicker and higher with a drip and a hiss.
- **A body roasting** crackles with fat dripping and spitting into the flames.
- **Rats and scavengers** eat with varied bites and the odd tear.
- Built; not played.

## 0.5.121 (2026-11-12): fillets from Powers' new fish

- Powers' new species fillet on the cutting board by their weight: white-fleshed ones (`#jaymospowers:fish/white`) into
  cod slices, oily ones (`#jaymospowers:fish/oily`) into salmon slices, with bone meal.
- Built; not played.

## 0.5.122 (2026-11-13): tundra - qiviut lining

- **Qiviut lining**: clothes made of Kingdoms' qiviut (the muskox's underwool) count as the warmest lining there is, warmer than wool and no help in the heat (`Lining.QIVIUT`, item tag `jaymoskitchen:qiviut`, which lists Kingdoms' qiviut as optional). Kitchen has no lang parts folder, so its tooltip line is in `en_us.json`.
- Built (`compileJava`); not played.

## 0.5.123 (2026-11-13): Balloon mushroom dishes

- Four new dishes from the small balloon mushroom of the Verdant World's mycotic forest (Andy: "Add some?"): Balloon Mushroom Soup (a slow-falling bowl food), Balloon Mushroom Skewer (a campfire grill that lifts the jump), Balloon Mushroom Omelette (two eggs and a mushroom on the campfire: a short slow fall and a lift) and Stuffed Balloon Mushrooms (two mushrooms, minced beef and onion baked in the oven: the longest slow fall). Powers' mushroom is reached by registry id, and the recipes load only when it exists.
- Kitchen's lang now merges small part files (`lang/parts/*.json`) into `en_us.json` at build, so new features keep their own keys.
- Built (`compileJava`); not played.

## 0.5.124 (2026-11-13): Hardrock parts left out: furs, tailor, curing, soot, familiars

- **Furs and linings**: wolves, bears and lions/tigers drop fur; a grown shepherd (the village tailor) sews fur or cloth linings into armour for a fee; lining tooltips show flame and snowflake pips.
- **Hearth screen** with a fuel bar and an Add fuel button.
- **Damp**: near sea, beach and river the air is damp, so cold bites harder and heat clings, more in rain.
- **Curing**: the drying rack now dries raw meat, fish and fruit, which then keep five times as long. (Brine and vinegar crocks were left out: Andy, "maybe no brine or vinegar because salt can handle that".)
- **Soot**: tall chimneys keep less soot at home and carry it downwind; thick soot wilts the top leaves of trees.
- **Tired fields**: bone meal and compost rest a field.
- **Familiar animals**: brush a farm animal once a day; familiar cows and goats can give a second bucket; hearts show under the crosshair.
- JEI info pages for all of these.
Built (`compileJava`); not played.

## 0.5.125 (2026-11-13): Left out of older PRs: corpses are lifted from 1 block; hides remember their animal; skeleton displays

- A corpse can only be taken hold of (lifted or dragged) from 1 block of open air away, the same reach Powers gives for lifting people (Andy: "you shouldnt be able to grab them unless you are able to touch it"). Further off, "Too far to take hold".
- Meals don't heal a Smog user standing in clean open air (Jaymo's Powers' `jaymospowers.clean_air` tag).
- Hides remember the animal they came off, through every tanning step, the bark-soaked tanned leather and its finishes. Leather stacks by animal, and its tooltip names it ("Cow hide"). Crafting takes the animal most of the hides came from; a tie or any plain leather gives plain leather.
- Leather armour made of one animal's leather takes that animal's small trait, which nothing in game lists: cow sturdier, horse cheaper sprinting, goat softer falls, llama warmer, hoglin tougher, mooshroom shorter poison, rabbit cooler, alligator unharmed by soaking, a rhino chestplate one armour more, zebra and deer harder for mobs to notice. Leather armour worn in water now slowly wears.
- Two hides of one animal make that animal's own rug, coloured and named for it (15 animals).
- Butchering a cow, mooshroom, pig, sheep, horse, donkey, mule, wolf, chicken or deer to its last cut leaves Frame Bones of that animal. Clean them by boiling in a heated cooking pot (about a minute) or in a Beetle Box fed rotten flesh (a day; the beetles starve after three days unfed). Stand them up on a Bone Stand (oak slab and an iron ingot); sneak and use to change the pose (grazing, rearing, howling and so on), use to take them down. Dirty bones on a stand look yellowed and give off a little dust.
- Built; not played.

## 0.5.126 (2026-11-13): the spit is a frame of forked posts (#1390)

From the camping-campfire Blockbench model Andy uploaded.
- **Spit**: the bare pole is gone. A spit is now two pairs of leaning forked posts and a crossbar, standing on the
  ground either side of the fire it sits over (`kitchen/tools/gen_spit_frame.py` makes the model from the file's frame;
  the file's own logs, stones and flames aren't used, the fire underneath keeps its own).
- The roast turns on the crossbar, about 3 pixels above the spit block's floor (it used to float a block higher).
- The spit's outline and collision are the low half of its block (it was a full cube), and it no longer hides the faces
  of blocks beside it.
- Credits: yair (@yairtalmy2111), Blockbench Workshop, CC BY 4.0.
- Compiled; not played. Unseen in game: a whole carcass on the lower crossbar may dip into the fire's logs.

## 0.5.127 (2026-11-13): fifth edition picks - kept bodies and graves

- **Kept bodies** (`corpse/Keeping`): a body under a rite of keeping or a salt-and-herb wrap neither rots nor rises while it's kept; fire and butchering still work on it.
- **Graves** (`corpse/Burial`): bodies can be lowered into a grave and raised again; a player's body gives back its hotbar for a rebirth (`CorpseEntity.takeHotbar`).
- Kingdoms' cold mould counts as cold for food.
- `Stomach.addMealBoost`: another mod can raise what meals heal per player (Kingdoms' Chef feat).
- Built; not played.

## 0.6.0 (2026-11-13): Clearer bone-boiling messages (#1416)

- Two messages from the bone pot and the beetle box read more simply: "The bones boil, about N minutes" and "The beetles return to the flesh".

## 0.6.1 (2026-11-13): No thin-air frostbite in the Aether

- Body heat's thin-air cold (colder a block above 40 over the sea) no longer applies in the Aether. Stacked over the Overworld in a One Dimension world the Aether stands 400-odd blocks over the Overworld's sea, which read as deep frostbite: everyone there froze, and the frostbite's hurt woke a sleeper partway through the night, so the night never reached morning (Andy, Morkeep). The Aether's own biomes still set its warmth (its arctic lands stay cold).
- Built; not played.

## 0.6.2 (2026-11-13): one look for screens, part 1: the shared style and a flat button (#1434)

- **Flat buttons**: the cooking, dough, rolling, hearth and butcher screens use flat plates with a thin rim in place of Minecraft's stone buttons.
- **Header in step**: titles sit one pixel higher (and one left when there is no icon), where Powers' screens put them. `KitchenUi` is now written by `tools/ui_style.py` from the same source as Powers' `UiStyle` and Kingdoms' `Ui`; `lineCentered` is `lineCentred` and `header` takes the text's width like the others.
- Compiled; not played.
- The plow's labels have the drop shadow the other panels' text has.
- The familiarity readout takes its gold and red from the shared HUD look; the shared style gains the flat hover box and the paper colours.

## 0.6.3 (2026-11-13): Kingdoms shadows leave no corpse

- The `no_corpse` tag now includes Kingdoms' Shadow: it breaks up into smoke instead of leaving a body.
- Built; not played.

## 0.6.4 (2026-11-13): Screens can be vanilla grey (#1436)

- With `/screenlook grey` (Jaymo's Powers) this mod's screens are drawn as vanilla's bevelled grey window with grey slots and dark text after a restart. Dark stays the default.

## 0.6.5 (2026-11-13): unpurified water: bottles give their glass back, more ways to purify (#1442)

- **Unpurified Water**: a plain water bottle is now called Unpurified Water, and its tooltip says it may make you sick and how to make it safe. Drinking it still risks a parasite (35% a bottle, 25% a waterskin sip, 15% a sip from the bank; Iron Stomach is still immune).
- **The glass comes back**: drinking a water bottle or a Clean Water always gives the glass bottle back (`WaterBottleBackMixin`). Both items already named the glass bottle as what's left, so this only steps in when a stack reaches the drink without that and the glass would be lost.
- **More ways to boil**: use a water bottle or a waterskin on a lit campfire, firepit or bonfire (as before), and now also on a lit bonfire edge, a lit hearth, or a cooking pot or frying pan standing on heat (`Climate.purifiesAt`). A glass bottle dipped in a water cauldron standing over heat comes out as Clean Water (`Climate.drawBoiled`). Pots and cauldrons now also heat on a bonfire and its edge (`heat_sources` tag).
- **Water Filter**: a new item crafted from wool, charcoal and sand stacked in a column (24 uses). Hold unpurified water in your other hand and use the filter: a bottle becomes Clean Water, and a waterskin's river water becomes clean (one use per sip). Filtered water is clean but not hot. `WaterFilterItem`; placeholder 16x16 art.
- Clean Water's tooltip reads "Purified"; the waterskin's dirty line says how to purify it. JEI info on Clean Water and the filter.
- Built; not played.

## 0.6.6 (2026-11-13): corpses can be spilled from a height (for Kingdoms' Unburied) (#1460)

- `CorpseEntity.spill(Vec3)`: a body let fall from whatever held it up, turning over as it drops as one let go of from someone's arms does. Kingdoms' Unburied uses it to drop its dead at daybreak.
- Built; not played.

## 0.6.7 (2026-11-13): Loaded-land checks wait for nothing (Deck crash 3:36 PM) (#1459)

- **Fix (watchdog crashes)**: in 26.3 `Level.isLoaded` and `hasChunkAt` are also true for a chunk only scheduled and still
  being made, so the reads they guarded waited on the server thread for it to generate. On the Deck, a quicksand-pit
  roll beside a player just set down on Mohknee (all fresh land) waited 44 s on chunk [1748, 1] and the server shut
  down (2026-11-13 15:36). Every such guard now goes through `Loaded.made`: on the server, true only for land that is
  made and loaded (`getChunkNow`); on the client and in world generation, the game's own check as before.
- Built; tested on the Deck server.

## 0.6.8 (2026-11-13): The long dead come apart: limbs tear off, skeletons drop in pieces, struck corpses lose parts (#1470)

- **Lifting a zombie's or a skeleton's body** (Andy: "the most that should come off is a limb, same with zombies, they are decaying and dead"): sneak + hold on one no longer brings the whole body up. A limb comes away instead (an arm or a leg, "It comes apart in your hands") and the rest stays lying; with Jaymo's Powers the limb is in your hand. Once it has no limbs left the trunk lifts as before. People-shaped ones only (not a zombie horse); guards, carts and Gravity still take them whole.
- **Skeletons fall to pieces on death** (Andy: "retaining maybe the central torso and legs if not otherwise knocked off"): the skull and both arms come loose as it drops; the ribs and legs stay together. One that gets back up is whole again.
- **Hits to a body on the ground dismember it** (Andy: "hits to these corpses on the ground should further dismember"): each blow may knock a part off (head, arm or leg), by its damage: 12% a point on bare bones, 8% on a zombie's body, and 3.5% on a fresh body but only under a sword or an axe. Fresh bodies only of the kinds Powers lets lose parts alive; never a player's body, a machine's or an animal's.
- **Too big to lift** (Andy: "i also should not be able to lift something that large"): any monster's body wider than 1 block or taller than 2.4 standing is dragged, not lifted (only animals had a size limit); the strong still lift those, but nothing 3.2 blocks long or tall. The Unburied leaves no body at all now (`no_corpse`).
- Parts off a corpse go to other mods through `CorpseEntity.setOnPart` (Powers makes them severed parts); without one a skeleton's is a loose bone and a zombie's a piece of rotten flesh.
- Code: `corpse/CorpseEntity` (`comesApart`, `losePart`, `fallToPieces`, `knockApart`, `tooBigToLift`, the `APART_` chances), `Corpses.spawnCorpse`, lang part `corpse_apart.json`.
- Built; not played.

## 0.6.9 (2026-11-14): Scavengers and werewolves eat every body with flesh on it

- For Jaymo's Kingdoms' werewolves: `CorpseEntity.isFleshForDevourer` (any body with flesh on it lying still: not bones, iron, or anything burning, carried or carted) and `Scavengers.devourable/devourBite` (a scavenger's bite, torn open after the number of bites the eater asks for). The scavengers' tearing is the same code (`Scavengers.tear`).
- Andy: "everything should be able to be eaten". Scavengers now eat every body with flesh on it: players' bodies, players' kills, monsters', the rotten dead's (not zombies eating zombies). Only skeletons and iron are left (`CorpseEntity.isCarrionFor`).
- A body torn open leaves what it wore and held on the ground too, and a player's body also its hotbar; a player's things never despawn, so nothing of theirs is lost to it.
- Built; not played.

## 0.6.10 (2026-11-14): Farmer's Delight: the other knives, Backstabbing, home comfort, hot cocoa (#1490)

Andy ticked all nine Farmer's Delight rows of the Portable Mods picks. Seven were already in Kitchen (crops and wild
crops, rich soil and compost, skillet, stove, cabinets/crates/bags/baskets, canvas and tatami, village compost heaps and
trader seeds, and the dishes). This adds what was missing (MIT, by vectorwing; LICENSE_farmersdelight).
- **Knives**: Flint, Copper, Golden, Diamond and Netherite Knives beside the Iron Knife (`delight/Delight`), with
  Farmer's Delight's art. Andy: "They need the same properties as other knives", so every one skins, butchers, cuts on
  the board, cuts straw from wheat and ham from a pig (tags `knives`, `butchering_tools`, `c:tools/knife`), and all six
  now also count as swords and as a thief's light blades, as the primitive and bone knives do.
- **Making them**: flint and a stick in the grid. The metal ones are forged when Jaymo's Powers is loaded (its change
  note); without it they keep a grid recipe like the iron knife's. Netherite is a smithing table upgrade of the diamond one.
- **Backstabbing** (`delight/Backstabbing`, `mixin/BackstabMixin`): a knife enchantment, I to III, from the enchanting
  table. A blow struck from behind the victim does 1.4x, 1.6x, 1.8x.
- **Home comfort** (`delight/HomeComfort`, Andy: "We can implement home comfort too"): wake at dawn in a bed with at
  least 4 homely things within 5 blocks (cabinets, baskets, crates, bags and bales, rugs, tatami, canvas signs, a hearth,
  carpets, candles, flower pots, banners, lanterns, bookshelves: block tag `jaymoskitchen:home_comfort`) and you get
  Comfort (the cold can't touch you), 30 seconds per thing up to 8 minutes. A bare room does nothing.
- The same storage and decor now count toward a cafe's comfort in Kingdoms (added to its `cafe_comfort` tag).
- **Hot Cocoa**: stirred in the pot from a glass bottle, a milk bottle, two cocoa beans and sugar. Gives Comfort like a hot bowl.
- Not added: Farmer's Delight's Beef Stew (our Hearty Stew is it), Apple Cider (we brew Cider) and its straw bed (26.3 has one).
- Built with Gradle; not played.

## 0.6.11 (2026-11-14): clean kills and skinning in strokes (#1486)

- Andy: "Yeah 1 and 3" (two ideas left over from a "Carcass Craft cleanroom" zip he sent; nothing is ported from it).
- **Clean kills** (`corpse/CleanKill`): how an animal died decides what its carcass gives. A blade, an arrow or an
  armed mob's weapon leaves it whole, as before. **Mauled** (a wolf, a bear, your own dog: any mob with empty hands):
  the hide is torn, half the skins are lost (a single hide is lost). **Burnt** (died on fire or by fire): no hide.
  **Battered** (a fall, a blast, bare fists, or a weapon in the new item tag `jaymoskitchen:bruising_weapons`: maces,
  hammers, cudgels, staves): a third of the meat is lost, never the last piece. The loss is taken from the body's loot
  when the body is made, so the ground, the butcher block, the hook and butcher villagers all see the same carcass.
  The first click on such a body with a butchering tool only tells you what happened to it
  ("Mauled: the hide is torn"); the next click starts the work.
- **Skinning in strokes** (`corpse/Hanging`): the skin comes off in 3 knife pulls instead of one click, each wearing
  the knife ("Skinning: pull 1 of 3"). A chicken or rabbit takes 2, a big carcass 5, and a flint or bone knife
  (new tag `jaymoskitchen:poor_knives`) 2 more. The skins and scraps still come on the last pull.
- **The hook is for the skilled** (Andy: "only the skilled can do it at all everyone else uses the buther table and
  now gets less returns"): `Hanging.setButcherSkill` lets another mod say how practised a butcher a player is
  (Jaymo's Kingdoms' Butcher's Hand ranks; with Kitchen alone everyone counts as 1). At 0, a carcass on a meat hook
  can't be worked ("You don't know the hook's work. Take it to a Butcher Block"), and a big carcass can't be bled
  where it lies. Each point past the first is a skinning pull fewer (never under one). At 3, the first click on a
  mauled or battered body puts back what was lost ("You trim round the damage: nothing is lost"); a burnt hide stays
  lost. What was lost is saved with the body (`Spoiled`).
- **The butcher block gives less**: just what the animal would have dropped. The extras (1-2 more meat and
  `ButcheringBonus`'s hides, bones and rare finds) now come only off the hook, or from a butcher villager. The
  ground is still about half.
- **Deer dropped venison the moment they died** (Andy): Cube Animals' 27 animals throw their death loot with
  `LivingEntity.drop`, which adds the item to the world directly, so the body never got it. `LivingEntityMixin`
  catches it into the body now (found by reading the mod's jar; the earlier `strayCarcassLoot` guess missed it).
- **Gutting** (Andy: "Yes i do"): after the skin and before the cuts, a hung carcass is gutted with a knife ("Gut it
  with a knife before the cuts"). Out comes **Offal** (new item: 1 from a small body, 2, or 4 from a big carcass), a
  raw meat (it can make you sick raw) that cooks into **Cooked Offal** on a campfire, in a furnace or a smoker. Icons
  painted in the manner of vanilla rotten flesh (a liver lobe on the slant, a loop of gut under it). Carcasses already past skinning skip it.
- **The work shows** (Andy: "Start work on 1 and 2"): a carcass skinned on the hook is drawn as bare red flesh with
  streaks of fat, and once gutted its trunk is a dark hollow crossed by ribs. `client/corpse/Dressed` paints a copy of
  the animal's own texture (per model, texture and state), so it works for any animal's model; the body's renderer
  draws with it through `LivingEntityRendererMixin`, after `ClosedEyes`. The trunk is the part named body, torso,
  tulow or chest; a model with none shows no ribs. Synced as `CorpseEntity.dressed()`, saved as `Dressed`. A carcass
  with no skin to take (or a burnt one) is never drawn skinned.
- **Offal has uses**: held in the other hand it baits a fishing rod like Fish Bait (`fishing/Bait`); dogs take it
  as food, raw or cooked (`minecraft:wolf_food`), and eat it off the ground; Raw Blood Sausage now needs one as its
  casing; and offal lying on the ground is a gut pile that wild scavengers (wolves, foxes, bears, zombies) smell
  from 16 blocks and come to eat (`corpse/Scavengers`), whoever dropped it.
- **Gut piles** (Andy: "The offal should place on the ground in piles like stones"): Offal is set down on the ground
  as a pile of 1-4 in one block (`butchery/OffalPileBlock`, as Powers' loose stones are): walk-through, a punch drops
  a piece each, a right click takes one back, more offal in hand adds to it. Wild scavengers smell a pile from 16
  blocks and eat it a piece at a time (`Scavengers.EatPileGoal`); left alone it rots away, about a piece every 9
  minutes. Offal is still eaten by using it at the air, as sweet berries are.
- **Salt licks** (Andy: "Can we do something similar to attract game animals?"): Salt is set down on the ground the
  same way, as a lick of 1-4 pieces (`butchery/SaltLickBlock`). Deer, boar, moose, bison, cattle, sheep, pigs, horses
  and rabbits (new entity tag `jaymoskitchen:salt_lickers`) come to it from 24 blocks, lick, and heal a little; after
  three visits one has had its fill for 4 minutes. They won't come while a player who isn't sneaking stands within 10
  blocks of the lick. About one visit in 4 uses a piece up; it never rots, but rain washes it away. Salting food
  (salt in the main hand, food in the other, used at the air) is as before.
- Only animal bodies are judged; monsters, villagers and players are as before. Bodies from before this are clean.
- Compiled with Gradle (compileJava, compileClientJava, processResources); not played.

## 0.6.12 (2026-11-14): Windmill sails after Better With Mods (#1497)

- A windmill's four sails are now Better With Mods' kind (MIT; its sailcloth texture): a spar running out to the tip with a
  blade of cloth beside it, pitched into the wind, instead of the flat sailcloth squares.
- **Dye them one at a time.** Right-click the windmill's hub with a dye to colour its next sail; each click moves on to
  the next, so four dyes make four colours. The dye is used up (not when that sail is already that colour). Colours are
  saved with the windmill.
- Code: `mill/power/{RotorEntity,RotorBlock}`, `client/mill/RotorRenderer`; texture `block/windmill_cloth`.
- Compiles (javac). Not played: the pitch and colours in the world.

## 0.6.13 (2026-11-14): Gearbox, and Better With Mods' hardcore lumber, hunger and beds (#1498)

- **Gearbox** (after Better With Mods; its MIT art): a shaft turns it through its input face (the face set against the shaft), and it turns a shaft out of each of its other five faces, the turn shared out evenly among the machines at their ends. A redstone signal disengages it. One gearbox per run: it never drives another. Planks, shafts and redstone (`PSP / SRS / PSP`). `mill/power/GearboxBlock`, `GearboxEntity`.
- **Tougher wood**: Kingdoms already gives nothing for a log broken without an axe; now a bare hand or wrong tool strips 1 bark and 2 sticks from it. `hardcore/Hardcore`.
- **Harsher hunger**: at 6 food or less you walk 15% slower, at 4 or less 30% slower with Weakness, at 2 or less half speed with Weakness II and Mining Fatigue. Jumping is left alone. Androids and the Divine-born are kept full, so they never feel it. `hardcore/Hardcore`.
- **Beds don't set your spawn**: you still sleep in them. This covers vanilla sleep, Kingdoms' bed rest and ship berths. Respawn anchors, lit outpost campfires and the world spawn are left. `mixin/BedSpawnMixin`.
- Changed classes compile against 26.3; not played.

## 0.6.14 (2026-11-14): Heavy hits and big blades knock bodies into ragdolls (#1501)

- **Heavy hits ragdoll everyone** (Andy, after Ragdoll Reactions, which is All Rights Reserved on CurseForge, so remade): players already went limp at 8 damage before armour. Now the same rules knock **mobs** limp too, and both get two more ways down. `ragdoll/HeavyHits`.
  - **A big blow** is 8 damage before armour for a body a player's size. A bigger body takes more, a smaller one less, by its standing box (an iron golem about 64, a chicken 4).
  - **A blow that takes 35% of the body's whole health at once** (and at least 3 damage).
  - **A solid swing of a big blade**, 5 or more damage. Big blades are greatswords, longswords, claymores, broadswords, zweihanders, flamberges, bastard swords, nodachi, great axes, war axes, battle axes, glaives, halberds, scythes, naginatas, bardiches and poleaxes, from any mod, by item name (not their blade or head parts). Only bodies up to 2.6 blocks tall and 1.4 wide go down this way: a person, a wolf or a cow, not a golem or a ravager. The blade has to be swung by hand, not thrown.
  - As before, fire, drowning, hunger and magic from nowhere never count.
- **Limp mobs**: a mob knocked limp falls where the blow put it, as a ragdoll worked out on the server (as a corpse's is) and drawn by every client. While it's down it has no mind: no goals, no walking, no attacks. Blows on it shove the body. It gets back up where it lies once it lies still (at least 1.5 s, at most 7 s), and can't be floored again for 2 s. If it dies down there, its corpse starts from exactly that body. A rider knocked limp falls off its mount. `ragdoll/MobRagdolls`, `mixin/LimpMobAiMixin`, `mixin/LimpMobTravelMixin`, `Corpses.deathBody`.
- **Never knocked limp**: bosses (`c:bosses`), anything over 4 blocks either way, mobs in water or lava, NoAI mobs, mobs carrying a rider, and bodies Jaymo's Powers has downed or is finishing (Powers draws them lying its own way). A limp mob that gets downed, lands in water or is picked up is let go of the ragdoll.
- **Drawing**: limp mobs are drawn from their ragdoll's points like corpses, with limbs following the physics and loose parts hanging (`client/ragdoll/LimpMobs`, `client/mixin/LimpMobRotationsMixin`). A GeckoLib mob is laid down on the ragdoll as a whole, and its bones keep their own animation (`client/mixin/GeoLimpMobMixin`).
- Built against 26.3 (Kitchen `gradlew build` passes); the mixins weren't loaded in a dev run, and none of it has been played.

## 0.6.15 (2026-11-14): Ender saddlebags (#1500)

- **Ender saddlebags**, not crafted: a court wizard sells them (Kingdoms). Worn in a horse's armour slot like saddlebags: the horse's owner opens their own ender chest from them, by sneak-clicking the horse or opening its inventory while riding. Anyone else gets the horse's own screen. Shears take them off. `horse/Saddlebags`, `mixin/AbstractHorseMixin`, client `SaddlebagLayer`.
- Our own art (the saddlebags recoloured). Compiles against 26.3; not played.

## 0.6.16 (2026-11-14): A corpse whose body won't fully load still draws (#1521)

- **Fix (client crash)**: a corpse draws its body by rebuilding the dead mob from its saved data. Re:Animal saves a
  wolf's ball-play but never makes it on the client, so reading it threw and the game crashed when a wolf's corpse
  came into view (Andy, drifting as a ghost after dying, 2026-11-14 3:35 AM). A body that only partly loads now
  keeps what was read and is drawn; the rest is logged.
- Built.

## 0.6.17 (2026-11-14): gore left behind - entrails, organs, ribs, spine, bone and tatters from bodies blown apart or eaten (#1527)

Andy: "It doesnt make much sense to me that the tiger ate me and left nothing, not even tatters, so explosions should gib
with the limbs like they do, but drop the offal piles as entrails and any other gore peices you can get from the mod."
- **Blown apart**: with the chunks of its own model, a body now throws what was inside it: 2-3 organs, 2 ropes of gut, a
  slab of ribs, a length of spine and 2-4 bone shards (more from a wide body, fewer from a narrow one), and its entrails
  land around it as **gut piles** (the butcher's offal piles: 2 pieces from a man-sized body, up to 6), set down a tick
  after the blast so the crater doesn't take them. Scavengers smell the piles and they rot away as any gut pile does.
  Players, villagers, illagers, witches and the risen dead also throw 1-3 scraps of cloth.
- **Eaten**: a body a predator tears open (`Scavengers`, werewolves' devouring too) leaves ribs, spine, 1-2 bones, a rope
  of gut, one gut pile and, if it was clothed, 2-3 tatters, lying 5 minutes (a player's 10) before they sink away.
- **Who has what** (`Gibs.Insides`): organs and gut are drawn in the body's own blood colour (Powers' `bodyBlood`: ender
  purple, a zombie's rotten brown; plain red without Powers). Skeletons throw bone only. Machines, creepers, anything
  with no blood, fish and small critters, spiders, the new `no_innards` tag (slimes, silverfish, bees, shulkers,
  phantoms...) and anything narrower than 0.35 blocks throw nothing extra. A carcass already gutted on the hook has
  bones but nothing soft.
- The pieces are `Gib`s with a `piece` kind, drawn by `GibRenderer` from our own models and `textures/entity/gore.png`
  (`tools/gen_gore.py`). Ideas from Gore Death (melamain, MIT, Forge 1.20.1): organs, spine, bone shards, per-creature
  rules. No code or art taken. CBC Explosive TNT (the other link) has no gore in it.
- None of it is drawn for a player with Powers' Blood setting on Off.
- Compiled; not played.

## 0.6.18 (2026-11-14): gore pieces in Blockbench, tatters cut from the body's own clothes (#1533)

Andy: "i might have you go back and make these parts in blockbench", then "the tatters should use the colors on the
corpse' model that it came from".
- **Blockbench models**: the six insides thrown by a body blown apart or eaten (organ, guts, ribs, spine, bone, tatters)
  are now one Blockbench file, `tools/bbmodels/gore-pieces.bbmodel` (six groups side by side, one 64x64 texture): a
  lobed heart with its vessels, a coiled rope of gut, an arched rack of four pairs of ribs on a breastbone, five
  crooked vertebrae with their spurs, a long bone snapped at one end with the marrow showing, a ragged scrap of five
  strips. Baked by `tools/bbmodel_bake.py` to `bbmodels/gore.json` and drawn through a Kitchen copy of the `BbModel`
  loader (`client/bb`). Edit the file in Blockbench and re-bake (the command is in `kitchen/tools/gen_gore.py`); organ
  and gut are painted grey because the game tints them with the body's blood.
- **Tatters**: a scrap is cut from the body it came off (`GibRenderer.tatters`): an MCA villager's own clothing texture
  (or the one MCA draws that player in), else the player's skin, from where clothes lie (trunk, arms, legs); any other
  creature gives a face of one box of its own model (a humanoid's trunk or limbs, never its head). Only a body the
  client can't rebuild leaves the plain cloth swatch. An outfit from MCA's online library falls back to the skin.
- Compiled; not played.

## 0.6.19 (2026-11-14): HUD pieces can be moved (#1542)

- `HudZones` reads the shifts set by Powers' `/hudmove` screen, so this mod's HUD pieces can be dragged to a new spot too.
- Compiled; not played.

## 0.6.20 (2026-11-14): a player's body can be made to rise (#1543)

- `CorpseEntity.riseNow`: a player's body gets up at once as the zombie wearing their face, with what was left on it, as if it
  had lain too long (Kingdoms' Reaper raises it). A headless body still never rises. Nothing changes without Kingdoms.

## 0.6.21 (2026-11-14): Other long-dead bodies come apart (#1536)

- A new entity tag, `jaymoskitchen:comes_apart`: bodies of the mobs in it come apart as a zombie's does (a limb comes
  away when you lift one, blows knock parts off) without being a zombie's body in any other way: they don't get back up
  or burn in the sun. Jaymo's Kingdoms puts its draugr and its reaped illagers in it. Newly turned MCA villager zombies
  are not in it and stay whole.
- A body of one of Jaymo's Kingdoms' Blockbench mobs (the zombie knight, the revenant) is drawn without the parts it
  has lost.

## 0.6.22 (2026-11-15): worn gear off bodies

- Andy got far too many near-new crossbows off illager bodies. Gear taken off a body now has 3-25% of its durability left nearly every time; 8% of the time it's a good piece (55-90%). A skeleton's weapon still never has more than half. Was 15-90% for everything but skeleton weapons (`CorpseEntity.wear`).
- Built; not played.

## 0.6.23 (2026-11-15): soaked through chills and wears leather (#1578)

- With Jaymo's Powers' Wet and Soaked (`climate/Wetness`, read by id): Wet chills as before (-10); Soaked chills twice that, and half as much again on cold land; soaked clothes keep half their warmth, wool all of it (`BodyHeat.warmPieces`). Without Powers the old wet timer is kept.
- Leather worn soaked through (out of water) wears at half the in-water rate (`HideTraits.soakWear`).
- Built; not played.

## 0.6.24 (2026-11-15): GT New Horizons picks, patch 2 - farms, herds, the food journal and the lunch box

- **Farmland only near water** (`farm/DryFields`): a hoe makes farmland only within 4 blocks of water (vanilla's
  hydration reach). The plow follows the same rule (`horse/CartEntity.tillOne`).
- **Seeds from dry grass** (`farm/DryFields`): grass and ferns drop no seeds any more (Kitchen's hemp and cabbage seed
  pools on short and tall grass are gone). A hoe used on a grass block more than 4 blocks from water forages instead:
  1 in 4 times a seed pops out, by biome (wheat and hemp anywhere; cabbage and beetroot on plains; pumpkin in forests
  and taiga; tomato in hot lands; pmeh in jungles and savannas; melon in jungles; rice in swamps), and each try costs
  1 durability.
- **Farms grow at half speed** (`farm/SlowFarms`, `SlowGrowthMixin`): everything in `#jaymoskitchen:slow_growing`
  (crops, saplings, cane, cactus, cocoa, nether wart, sweet berries, glow berries, Kitchen's crops, Powers' orange tree
  and berry bushes) takes half its random growth ticks, on top of the season rule. Other mods' fruit trees can join the tag.
- **Slow herds** (`farm/Herds`, `HerdAgeMixin`): young animals take twice as long to grow up and the wait to breed
  again is twice as long; hens lay half as often (`farm/LayingHens`); a cow, mooshroom or goat gives milk once every
  20 minutes, and a bucket on one milked since gives nothing.
- **Weaker bone meal** (`CropBoneMealMixin`, `StemBoneMealMixin`, the tomatoes): bone meal pushes a crop or stem one
  stage, never 2 to 5.
- **Hoes wear out fast**: tilling costs 5 durability (the vanilla hoe block transformer, overridden).
- **Crowded pens** (`farm/Herds`, `CrowdedPenMixin`): more than 12 adult farm animals of a kind within 8 blocks
  won't breed, and now and then butt one another for half a heart.
- **Kill clean or lose the meat** (`corpse/CleanKill`, `corpse/Gibs`): a farm animal killed by fist, blunt weapon or
  blast leaves a bruised corpse: half the meat and a torn hide. Farm animals never burst any more. A knife, cleaver or
  blade kill gives the full yield, as before.
- **Eat widely, grow stronger** (`stomach/Variety`): each kind of food eaten the first time adds points equal to its
  hunger value; every 50 points is a lasting extra heart, up to 10, kept through death. The Food Journal (book,
  feather and wheat) opens on two pages: the foods eaten and those not yet tried.
- **Lunch box** (`stomach/LunchBox`): a hemp-cloth pouch (string and five hemp cloth) holding 9 foods. Carried
  anywhere in the inventory, it feeds you the biggest food in it that your hunger has room for, or, once you're down
  to 3 shanks, the smallest even if it won't fit; bowls and bottles come back to you. Not while it's open.
- JEI: a Foraging category shows each hoe forage seed with where it grows and the odds; the food journal and the
  lunch box show through their recipes.
- Time Bloom (Jaymo's Powers) reaches all of these clocks: `SlowFarms.hurry` and `Herds.bloom` are its hooks.
- Built; not played.

## 0.6.25 (2026-11-15): GT New Horizons picks, patch 3 - water you can't copy and cactus water

- **Water you can't copy** (`climate/FiniteWater`, `FiniteWaterMixin`): two water sources make a third only in
  rivers, oceans and swamps (`#jaymoskitchen:renews_water`: `#minecraft:is_river`, `#minecraft:is_ocean`, beaches,
  swamp, mangrove swamp and `#c:is_swamp`, counted up to 6 blocks out so river banks and shores keep giving), or where the new source is open to the sky while it rains there. Anywhere else a
  pool holds the water put in it, so a pond drunk dry by bottles and waterskins stays dry and a 2x2 pool is no
  longer an endless bucket. Rain wakes a pond that settled in dry weather, so open pools refill while it rains.
  Dynamic Waters paints the river biome down the middle of its rivers; the 6-block reach covers their banks. The game rule
  `waterSourceConversion` still switches conversion off everywhere; lava is untouched.
- **Cactus water** (`climate/Climate`, `climate/Thirst`): eight cacti round an empty bucket make a Bucket of Bitter
  Water. Drunk straight from the bucket it gives 8 water but counts as unpurified (the same 35% parasite chance as a
  pond bottle). Used on any fire that boils a bottle (campfire, firepit, bonfire, hearth, hot cooking pot or pan) it
  becomes Boiled Cactus Water (a clearer bucket): clean, and it cools you like Clean Water. The bucket comes back.
- JEI: the recipe shows as a crafting recipe; the bucket has an info page.
- Built; not played.

## 0.6.26 (2026-11-15): GT New Horizons picks, patch 4 - heavy soot

- **Heavy soot sources** (`climate/Soot`): a lit block in the new tag `#jaymoskitchen:heavy_soot` counts 4 times over (`Soot.HEAVY`), chimney or not. It holds Jaymo's Powers' smouldering charcoal pit and brick blast furnace (both optional). Powers' coke oven counts as one ordinary lit source while it bakes.
- Built; not played.

## 0.6.27 (2026-11-15): GT New Horizons picks, patch 8 - steam and wind

- **Windmill sails** (`mill/power/SailKind`, `SailItem`, `RotorEntity`): a windmill now goes up as its hub and bare spars (eight sticks round a log), and its four sails are fitted by hand: use a sail on the hub and it goes on the first bare or torn spar. Hemp (four hemp cloth and two sticks) pulls hardest and lasts 5 days of turning; wool pulls 85% and lasts 3; leather pulls 70% but lasts 8 and seldom tears; paper pulls 60%, lasts 1 and the first storm shreds it. Sails wear only while they turn (faster in a strong wind) and can tear in a thunderstorm or a gale, worn ones twice as easily; a worn sail shows holes and a torn one hangs in rags and pulls nothing. Patch a sail that has used a twentieth of its life or more with its own stuff on the hub (a quarter of its life back; with nothing to patch, a wool block or paper does what it always did) or at an anvil; a torn sail is gone: put a new one on that spar. Sneak with an empty hand on the hub to take the last sail down, as worn as it is. Breaking a windmill drops its whole sails. Dyes still colour the sails in turn.
- **Our wind** (`mill/power/Wind`, `Rotor`): a windmill turns with the world's wind, Kingdoms' own (its storms and its ships' wind, reached by reflection) when Kingdoms is loaded, else Kitchen's day's wind (the one that carries soot). It turns faster the harder it blows, best with the wind square on its sails (either side), better the higher its hub stands over sea level (70% at sea level, full at 20 up, up to 125% at 60 up) and the more open the air before and behind it (40% boxed in). Its speed tops out where the old thunderstorm speed did.
- **Old windmills keep working**: a windmill from an older world, and every village windmill, carries four new hemp sails. A windmill item still in someone's pack goes up bare and needs sails.
- **Windsock** (`mill/power/WindsockBlock`, `WindsockEntity`, client `WindsockRenderer`): a pole with a red and white sock (three sticks, two sail cloth). The sock streams the way the wind blows, stands out level in a gale, hangs limp in a calm or under a roof, and ripples faster the harder it blows. No text.
- **Small steam boiler** (`mill/steam/`): a **firebox** (bricks round iron bars) burns anything a furnace burns, as long, stoked by hand (sneak with an empty hand to rake the fuel out); lit, it glows, crackles and puts soot in the air like a furnace. A **copper boiler** (eight copper ingots round a **safety valve**) or a **bronze boiler** (the same in bronze; its recipe only loads when something is tagged `#c:ingots/bronze`, Jaymo's Powers' bronze) sits on it and is filled a bucket at a time (water bucket or Powers' clay bucket, item tag `#jaymoskitchen:boiler_water`) or by any pipe that speaks Fabric's fluid transfer (it never gives water back). The fire boils it in about 10 seconds; a **steam engine** (a **steam cylinder**, a shaft, planks and cobblestone) set beside or on top of the boiler runs on its steam and turns a shaft out of its front for the mill machines and gearbox, at about speed 1 on copper, 1.25 on bronze; a copper boiler holds 4 buckets (about 7 minutes of running), bronze 8. The higher the pressure the faster the flywheel turns; full, the safety valve lifts with a hiss and a puff of steam.
- **Signs, not text**: the boiler's gauge glass shows the water left; hot, it ticks; boiling, it steams and bubbles; boiled dry over the fire it keeps heating and, after about 30 seconds, glows red-hot, smokes and hisses. Pour water into a red-hot boiler (by hand or pipe) and it bursts: a small explosion (copper 2, bronze 2.5; a creeper is 3) that breaks blocks only where the mob griefing rule is on, as the pack has it. Let it cool below red-hot first and it fills safely. The engine puffs and chuffs with each stroke.
- The steam cylinder and safety valve are parts of their own, for a trader to sell.
- Time Bloom: every clock here is a per-tick counter or rate, so extra block entity ticks just run windmills, fireboxes, boilers and engines faster.
- JEI: a Wind page (each sail with its patch, pull, life and how often storms tear it; the windsock), a Steam page (each boiler with its fuels, its water and the engine, what it holds and how hard it drives), and a Building a Mill page (windmill: shaft, windmill, sails, windsock; steam: firebox, boiler, engine, shaft; both to a horse mill). Every new recipe shows in crafting.
- Art: `kitchen/tools/gen_gtnh_steam.py` (vanilla textures recoloured; the hemp sail's worn and torn looks from Kitchen's sailcloth).
- Built; not played.

## 0.6.28 (2026-11-15): mobs keel over before they ragdoll

- **Keel-over**: a mob that dies standing on the ground no longer drops straight into a ragdoll. It sways (leans away, back through upright, toward the fall), its legs give and splay out under it, its head drops, then it tips over and goes limp. Andy asked for the Promenade fall-asleep look on every mob; this is our own animation of it (Promenade is Polyform Shield, so none of its code or keyframes are used).
- **By body**: four-legged animals, box-bodied ones (chickens, cube-shaped animals, slimes, spiders) and any other non-humanoid go over onto a side, land with a small bounce, and lie still on it. Humanoids sag at the knees, drop their chin, and topple the way the killing blow pushed them (any way if it didn't), and the ragdoll takes over partway down so their limbs flop. Bigger bodies tip slower. Each body's timing varies by up to 20% so a herd doesn't fall as one.
- Skipped (falls as before): mobs thrown by the killing blow (over 0.3 blocks a tick), already limp from a heavy hit, crawling from a leg shot, asleep, flying, swimming, in water or lava, riding, nailed to a wall, marked as lying, and snakes. A blow, a jolt, a grab or a shove during the keel ends it, and the body falls with the push. So does keeling over a ledge (3 ticks touching nothing).
- Code: `ragdoll/KeelOver` (pure, steers the ragdoll's points through its physics, so ground and walls still hold it), `Corpses.keelFor` / `spawnCorpse`, `CorpseRagdoll` (steering, ending the keel), synced `CorpseEntity.keeling()`; client `ClientRagdolls.Track.settle` doesn't ease a keeling animal onto its side, then keeps it drawn on that side for 2 s afterwards (its physics rolls it back onto its legs). Player deaths are unchanged.
- `tools/ragdoll_sim` checks cows, wolves, chickens, a cube animal, players and a giant: bones keep their length, nothing goes into the ground, animals end on their side nearly still, humanoids let go of partway over and end lying down.
- Built; not played.

## 0.6.29 (2026-11-15): Cactus water and JEI notes (#1591)

- A bucket of cactus water only quenches thirst: it no longer shows meal hearts or takes the stomach's drink slot.
- Long notes under the Mill pages in JEI (sails, building a mill or steam engine, pressing, foraging and others) wrap onto as many lines as they need instead of ending in "…", and each page grows to fit them.
- Built; not played.

## 0.6.30 (2026-11-15): Bodies knocked into walls slump against them

- Andy: "can enemies who ragdoll into walls pose similarly? as if they were knocked into the wall and slipped down onto the floor? basically so they dont all default to lying flat."
- A person-shaped corpse (players, zombies, villagers, illagers, skeletons...) that's thrown into a wall, or killed beside one hard enough to hit it, now slides down it (turning round if it hit face first, bouncing a little off it) and ends sitting on the floor with its back to the wall: legs out in front, arms fallen to its sides, slumped a little to one side, head lolled forward. About 85 in 100 do; the rest crumple as before. A body lying on the floor that gets shoved into a wall stays lying, and animals never sit (only the humanoid ragdoll does).
- It stays sat there (and still sits after a reload) until something moves it: a hit, an axe, rummaging, someone walking into it, picking it up or dragging it, or the wall or floor being broken. Then it falls over as a normal ragdoll.
- It needs a solid wall face where it struck that goes down to a floor no more than 3 blocks below it; a body thrown at a wall high over a drop just falls.
- `ragdoll/WallSlump` (the slide and the pose, tuning at the top), `CorpseRagdoll` (spotting the hit, holding it sat), `CorpseEntity#slumpWall` / `#stillPropped`, `RagdollBody#settle`, `CorpseImpacts#setOnSlump` (tells Jaymo's Powers). Checked in `tools/ragdoll_sim` (new wall-slump section); not played.
- A body that dies sat against a wall while downed (Jaymo's Powers, `Corpses.PROPPED_TAG`) starts sat there instead of lying down (`CorpseEntity#sitAgainst`, `WallSlump#sit`).

## 0.6.31 (2026-11-16): A corpse roasting on the spit is drawn without crashing

- The spit drew its corpse through a stand-in that was never in the world and had no id, and asking for it threw. The stand-in now has an id of its own.

## 0.6.32 (2026-11-16): Killed and knocked-down mobs fall with the blow instead of popping into the air

- Andy: mobs killed or hit hard "should instantly be affected by the ragdoll, so the momentum carries them in the proper direction; right now they are dying then popping into the air". A ragdoll made from a body on its feet started with its feet sunk into the ground; pushed out on the first step, they threw the whole body up a fifth to half a block, and the blow's push was lost in the hop. Bodies now start standing on the ground, so a dying or knocked-down mob slides and crumples along the blow.
- A mob killed by a blow (a sword, an arrow, a bite, a blast) goes limp at once and falls the way it was hit, even when the blow hardly moved it. Only deaths from nowhere (fire, poison, hunger, drowning) still sway and keel over first.
- The keel-over plays out in full: it used to stop after three ticks because the body, stood right on the ground, never counted as touching it.
- A mob already knocked limp and then killed by an arrow or another mob keeps its body as its corpse, instead of standing back up and falling again.

## 0.6.33 (2026-11-16): burnt corpses leave ash piles (#1642)

When a corpse burns away on the ground (not in lava - lava burns leave nothing), it leaves a pile of ash where it
lay: a zombie a small heap, a horse or bear more, a ghast or giant a big pile across several blocks. Ash piles
stack 1-8 layers and stay put - they don't melt in rain and can't be shovelled up yet.

- `com.jaymoskitchen.corpse.CorpseEntity`: a burnt corpse leaves an ash pile where it lay before the body is
  discarded; lava burns leave nothing, as before.
- `com.jaymoskitchen.corpse.AshPileBlock`: new snow-style ash block, 1-8 layers, with loot table and lang.
- Built; not played in game.

## 0.6.34 (2026-11-16): Ash piles fixed (#1654)

Ash piles left by burnt corpses now look and feel like their height: you sink into them like snow instead of
standing on an invisible full block, a single layer doesn't stop you, and the blocks next to a pile no longer show
holes. Breaking one drops it (its loot table was in the old folder the game no longer reads), and it has a proper
inventory icon.

- `com.jaymoskitchen.corpse.AshPileBlock`: shape and collision per layer, default state of 1 layer.
- `items/ash_pile.json` added; the item model is the 1-layer pile. Loot table moved to `loot_table/blocks/`.
- `Corpses`: registration indentation fixed. Not built locally (CI checks it); not played in game.

## 0.6.35 (2026-11-16): A scavenger at a pile that's gone no longer stops the server

- A zombie or other scavenger eating at an offal pile or salt lick took a piece from it after the pile was already gone (eaten up by another, or washed away), and the server stopped (2026-11-16, 5:49 PM). It now stops eating when its pile is gone, and taking from a pile that isn't there does nothing.

## 0.6.36 (2026-11-17): Ragdollified: corpses lie down where its ragdoll lands

- **Dying bodies**: with Ragdollified loaded, a mob or player that dies falls as its ragdoll (their physics, their blow impulses). Our corpse is made at once with its loot as before, but isn't drawn while the ragdoll is (`CorpseEntity.origin`, a new synced id; a client that has no such ragdoll draws it at once, and a corpse nobody reports on is drawn again after 30 seconds). When the ragdoll comes to rest, the client sends `RagdollNet.Settled` (where its middle and ground are, which way its head points, from Ragdollified's `getState`); the corpse lies down there (`CorpseEntity.settleAt`, Kitchen's fallen pose, not carried, hung or dragged) and the ragdoll is removed the moment the corpse is drawn. Butchering, carrying, hanging, burial and corpse costumes work on that corpse as before. The server checks the report (the corpse still waiting, the reporter within 128 blocks, the spot within 64 blocks of the corpse and in a loaded chunk).
- **Limbs**: Ragdollified is told which limbs a body lost (the `missing_*` tags Dismember sets, `Corpses.missingParts`) through its `SeveredPartProvider`, so the ragdoll falls without them.
- **Reactions**: with Ragdollified Reactions loaded, our player limp (crashes, blasts, carts, hard landings, the limp key) and the mob limp from big hits and heavy blades stand down; its own do those. The first-person head camera yields to Ragdollified's camera while its ragdoll plays, and is ours again once the corpse lies.
- Without Ragdollified (the dev game) nothing changes: our ragdolls do all of it. All calls into Ragdollified are by reflection (`compat/RagdollifiedCompat`, `client/ragdoll/RagdollifiedBridge`).
- Not played. Corpses lie in our fallen pose, not the pose the ragdoll landed in (its pose isn't mapped onto our rig).

## 0.6.37 (2026-11-17): Corpses lie in the pose Ragdollified's ragdoll landed in

- With Ragdollified loaded, a humanoid corpse now lies exactly as its ragdoll came to rest, not in our fallen pose. The client maps Ragdollified's six part boxes onto our humanoid rig (`client/ragdoll/RagdollifiedPose`): the torso box gives the frame (up toward the head, right toward the right arm), our torso points sit in it, each arm and leg runs from its shoulder or hip along its box's long axis away from the torso for the length of our stick, and the head runs on from the neck toward the head box. The pose rides on `RagdollNet.Settled` as a sleeping `RagdollSnapshot`; the server checks it (our rig for that corpse, middle within 2 blocks of the reported spot, every point within reach, every stick within 15% of its rest length) and the corpse takes it as its body (`CorpseEntity.settleAt`), so jolts, carrying and hanging go on from that pose with our own code.
- A limb Ragdollified no longer has (Dismember) hangs straight down and stays missing on the corpse.
- Only the humanoid rig is mapped (players, zombies, skeletons, villagers, illagers, piglins...). Quadruped, box and chain bodies have no matching part list, so they lie in our fallen pose at the landed spot as before. A pose that can't be read or doesn't pass the server's checks does the same; the 600-tick timeout and play without Ragdollified are unchanged.
- Not played.

## 0.6.38 (2026-11-17): Blunderbuss gibs

- **Gibs**: a mob Jaymo's Powers marks as blown apart by a point-blank blunderbuss shot bursts into chunks as from a
  blast (farm animals still leave a body).

## 0.6.39 (2026-11-17): parasites you can feel: hunger, growls, late cramps (#1677)

- **Parasite** (dirty water): now eats your food from the start, at the Hunger effect's rate, and your stomach growls
  now and then (a low gurgle and slosh that people near you hear too). The damage is unchanged (a point roughly every
  15 seconds, never the killing blow) but only starts a third of the way in (about 13 minutes): each cramp comes with a
  louder growl, a sickly olive flash from the screen's edges and your head jerking down, and a faint olive tint stays at
  the edges while the cramps last. Hot chocolate and the teas still cure it. Hungry enough, Jaymo's Powers' fainting
  takes over (now with warnings). `ParasiteEffect` (`HUNGER`, `GROWL_EVERY`, `CRAMPS_AFTER`), `Payloads.Cramp`, new
  client `ParasiteHud`.
- Not built in the cloud session (Modrinth's CDN was blocked) and not played.

## 0.6.40 (2026-11-17): Corpses say whose they are to those who can read them, and drop what a lost hand held

- **Corpse names**: a corpse is named for what it was, "Deer Corpse" or "Steve's Corpse" for a player, and an
  animal's adds how it was killed and what that left of its pelt ("Deer Corpse, mauled, hide torn"), so Jade tells you.
  With Jaymo's Kingdoms only someone with its Read the Ground perk sees this (and is told at the first cut what the
  killing did to the carcass); to everyone else it's just "Corpse". Without Kingdoms everyone sees it.
- **Fix**: an arm that comes off a corpse (torn away lifting a rotten body, struck off, a skeleton falling to pieces)
  lets go of what its hand held: it drops loose beside the body. It used to stay on the body, drawn hanging in the air
  where the hand had been (a pirate lobber's TNT).

## 0.6.41 (2026-11-17): Legend feasts: Skyfall Roast, Giant's Marrow Broth, Deep King's Platter

Andy's scaling pick "feasts": a late food tier. Three feast dishes from Legend-age ingredients, each giving its buff for
3 minutes, and only when cooked to Perfect:
- **Skyfall Roast** (campfire roast: wind-dragon meat, potato, carrot): Strength II.
- **Giant's Marrow Broth** (pot: bowl, giant's marrow, carrot, potato): Resistance II.
- **Deep King's Platter** (campfire grill: a legend's fillet, dried kelp, flip, flip): Strength II.
- The ingredients come from Kingdoms (wind dragons, the Aether's Giants) and Powers (landed legend fish), looked up by id
  (OptionalItems), so Kitchen still loads without them; the recipes load only when they're present.
- Built; not played.

## 0.6.42 (2026-11-18): hands-on cooking: at the block

- **Cooking at the block, no screen** (game rule `jaymoskitchen:hands_on_cooking`, on by default; off brings the cooking screens back as they were). Sneak and right-click a station with an ingredient to put it on; the station reads what is on it and says (in the HUD plate and the action bar) what it would make; sneak and scroll chooses between dishes that match; the dish's tool starts it.
- **One dish at a station, shared**: anyone with the right tool can step in; it is judged once, with the same judging as the screen games, and as left if the last cook is more than 8 blocks away or logs out.
- New tools: Wooden Spoon, Kitchen Tongs, Smoker's Fan, Baker's Peel (the knife is the Kitchen's own).
- Built; not played. Cooking methods move to the block one patch at a time; those not yet moved keep their screens.
- **Chopping, stirring, dough and joints by hand**: swing the knife to chop on the board, point the spoon round the pot to stir, hold use to pour water and oil then knead for dough, and grind, sprinkle and roll a joint at the worktop. Several cooks can work the same dish; it is judged by the same rules as the screens.
- **The fire, by hand**: turn the spit with an empty hand, flip the grill with the tongs, pull oven dishes with the peel, press the tongs when the marker is in the gold to sear, and hold use with the fan to keep the smoker's heat in the green. Same judging as the screens.
- **Step recipes at the block, no screens**: stews and the like are done step by step where they cook (empty hand for ingredients, spoon to stir, sneak and spoon to simmer, tongs to flip, peel to bake). With the game rule on, sneaking empty-handed at a station says what is on it and what it would make instead of opening a screen.
- **Sandwiches on the board**: sneak and put bread, fillings and bread on a cutting board in order, then cut it with the knife; the sandwich is as filling as its layers.
- **New stations, all by hand**: Brewing Keg (a cask's drinks in one sitting), Tea Kettle (over a lit fire; new Cup of Tea from herbs) and Sushi Mat (rice rolls and the like), poured and rolled like dough. New recipes for each.
- **Andy's rulings on the above** (what these change wins over the lines before): a step recipe uses nothing up when it starts; each ingredient goes in with **a right-click holding it**, and the wrong ingredient is a mistake; the **sear marker is a bar in the world** above the pan, for everyone near; a **sandwich's cut is timed** like a chop, and a missed cut gives a squashed sandwich. Fixed: the last step of a step recipe, and serving a grill, oven or roast, could crash the server.

## 0.6.43 (2026-11-18): shared screen style: pills and the gold frame (#1722)

- `KitchenUi` (generated from `tools/ui_style`) gains `pill`, `pillWidth`, `frame` and `panelFramed`, the same as the other mods' copies. No Kitchen screen uses them yet.
- Built; not played.

## 0.6.44 (2026-11-18): hide_armour tag: mailed and studded leather count as leather (#1729)

- `HideTraits.isLeather` also takes pieces in the new `jaymoskitchen:hide_armour` tag (optional entries for Jaymo's Powers' mailed and studded leather), so their hide traits and soak wear work as on leather armour.
- Built; not played.

## 0.6.45 (2026-11-18): Studded leather as one warm piece (#1730)

- Body heat counts a full set of Jaymo's Powers' studded leather (`jaymospowers:studded_armor`, all four slots) as one warm piece, for the cold and the heat alike. Harness layers are not counted on this side. Built; not played.

## 0.6.46 (2026-11-18): bodies that die flat start lying

- Andy: "the death ragdoll when enemies and players are prone or crawling should keep them in that position". A mob's pose is already DYING when its corpse is made, so the old crawling/sleeping check never fired and crawlers popped up to standing. The pose a body dies in is now noted as `die` begins (`LivingEntityMixin`, `Corpses.noteDying`), and a body that died crawling, asleep, gliding or down on its belly from a leg shot starts lying (a leg-shot crawler face down) and doesn't keel over.
- Built; not played.

## 0.6.47 (2026-11-18): Animals stop re-pathing to food they cannot reach (#1741)

- Fixes: an animal by dropped food it couldn't reach (behind a fence, across water) worked out a new path to it every tick for ten seconds, a large share of the server's freezes on fresh land. It now tries once a second, and leaves the food when there is no way to it (`EatGroundFoodGoal`).
- Built by CI; not played.

## 0.6.48 (2026-11-18): drawn progress bars - corpse lifting and butchering (#1747)

- Lifting, taking hold of and butchering a corpse show three drawn bars under the crosshair with a caption ("Butchering (3 pieces left)") instead of a `||||....` line, drawn by Jaymo's Powers (`HudBars`; without Powers the old kind of line shows). They still stop your swings while you hold.
- Compiled; not played.

## 0.6.49 (2026-11-18): ash pile texture fixed (#1759)

- **Ash piles**: `ash_pile.png` had a broken zlib stream (no header) and an RGB colour type over RGBA data, so every client showed the missing texture. Re-encoded as a valid 16x16 RGBA PNG with the same pixels. The eight ash pile models now also set a `particle` texture.
- Scanned every PNG under the three mods: this was the only malformed one.
- Not built or played.

## 0.6.50 (2026-11-18): Placed slabs remembered across restarts (#1755)

- Fixes: the slabs a player placed in a chunk were forgotten when the chunk loaded before the class did (dropped as unknown data). The attachment is now registered at start-up.
- Built by CI; not played.

## 0.6.51 (2026-11-18): Add Cooking Block (#1687)

Added a new **Cooking Block** to the Functional creative tab. The block has iron-like properties (metal sound, hardness 5.0, resistance 6.0) and uses a single cube_all texture for both block and item models.

## 0.6.52 (2026-11-19): drinks and kitchen - vines, press, vintage, tea, smoke chips, black wine (#1797)

- **Grape vines**: a vine on a trellis (Grape Vine; crafted from grapes and two sticks), wild ones on the edges of plains, savanna and flower forests. Prune it with shears in winter and it bears three bunches; a vine bears one crop a year (after picking it stays bare until it has been through a winter), and one left unpruned bears one fewer each year, down to one. Ripe bunches in the open are stripped by birds now and then; a net (string) keeps them off and adds a bunch. Pick with an empty hand.
- **Treading tub and apple press**: load grapes (or crimson and warped grapes) into the tub and jump in it, or apples into the press and turn the screw with an empty hand; draw the juice into glass bottles. Three bottles of juice fill a cask on their own. Our grapes make Grape Wine alongside Pantry's.
- **Vintage**: wine drawn from a cask carries the year it was made. Left in a cask in a cool cellar (`Freshness#cellar`) it improves each in-game year, up to five. Sneak and use a bottle on a villager, wandering trader or (with Kingdoms) its folk and Hornkin to sell it; older wine pays up to 3.5 times as much (`KingdomsMoney`).
- **Tea**: tea bushes in jungles, cherry groves and windswept hills; they grow in rain and shade. Fresh leaves dry on the drying rack, only with the sun on them, into Dried Tea Leaves, which the tea kettle brews like any tea herb. A tea pot on a table, filled with cups of tea, serves everyone sitting on a cushion nearby with a short calm and a little warmth.
- **Smoke chips**: oak, birch, cherry, apple and dark oak wood chips (crafted from logs). One from your pockets goes on the coals when the smoker's minigame ends well: each keeps the food a different time (oak 5x, birch 4x, cherry 5x, apple 4x, dark oak 7x; plain smoke 4x) and fills a little more.
- **Black wine**: crimson and warped vines grow along the Nether's lava shores and only near lava; their grapes make juice and Black Wine, which sells for a lord's price.
- JEI: a Tub and Press page, a Cask page, tea leaves on the Drying Rack page, and notes on the vines, tea bush, pot and wood chips.
- Classes: `vintner/Vintner`, `GrapeVineBlock`, `TeaBushBlock`, `JuiceBlock`, `JuiceEntity`, `TeaPotBlock`, `Juice`, `Vintage`, `WineTrade`, `Chip`; `CaskEntity`, `Brew`, `Brewing`, `Curing`, `Kitchen#award`, `Hides#dried`, `DryingRackEntity`, `MillJei`.
- Built; not played.

## 0.6.53 (2026-11-19): farm, field and water: barrels, trough, watering can, fish trap, scarecrow (#1799)

- **Water barrel**: a glass bottle takes a level as clean water (Thirst), a bucket takes the lot, a water bucket or bottle tips water in, a waterskin or watering can fills from it, and an empty hand drinks a sip. Rain under the open sky refills it, slowly.
- **Fish barrel**: a barrel (barrel and two salt); fish kept in it age at half speed (counted when it's opened, like a cold cellar), and its top shows none, a few or a good many fish.
- **Feeding trough** (planks; hay, wheat, seeds or carrots in it): farm animals within 8 blocks come to it, eat, heal and stay fed for 5 minutes; a fed adult may fall in love. Bites slowly use it up; empty, they graze as before. A fed sheep leaves the grass alone (`EatBlockGoalMixin`), so a fed herd crops the ground less.
- **Watering can** (5 iron ingots, 16 waterings, filled at water or a water barrel): on a crop on a dry day it gives the crop and the ones touching it a few more chances to grow, as random ticks (so season and slow farms still count), and wets the farmland. Never needed.
- **Fish trap** (sticks and string; set in water, baited with Fish Bait or offal): fills over a day, emptied with an empty hand. What it holds comes from the water's stock (`WaterStock`): per chunk, set by how much water is round the trap, drawn down by every catch and recovering a fish every ~3 minutes, so a trap in a puddle, or in water already trapped out, comes up near empty. Setting and emptying one counts as fishing to the Tideborn (`TideCompat` into Kingdoms' `TideFishing`).
- **Scarecrow** (hay and sticks; set a carved pumpkin on its head, sneak with an empty hand to take it back): rabbits won't raid carrots within 8 blocks of it (`RaidGardenGoalMixin`) and crop eaters (`#jaymoskitchen:crop_eaters`, rabbits and rats) nearby run from it. Hook for the vine birds and the Practice Dummy: `Scarecrows.guarded(level, cropPos)`, `Scarecrows.addGuard(...)` and `Scarecrows.scare(level, at)`.
- Classes: `farmwater/` (`FarmWater`, `WaterBarrelBlock`, `FishBarrelBlock`/`Entity`, `TroughBlock`, `Troughs`, `WateringCanItem`, `FishTrapBlock`/`Entity`, `WaterStock`, `ScarecrowBlock`, `Scarecrows`), `compat/TideCompat`. Art: `tools/gen_farm_water.py` (own textures, the rest vanilla block textures).
- Not built: fish barrels in Kingdoms' fishers' huts and market stalls. Built by CI only; not played.

## 0.6.54 (2026-11-19): scarecrows keep the birds off the vines (#1807)

- **Vine birds**: a scarecrow wearing a carved pumpkin (`Scarecrows.guarded`) now keeps the birds off ripe grape vines within its reach, as it already kept rabbits off the crops. A net still works anywhere.
- Built by CI; not played.

## 0.6.55 (2026-11-19): Droppings: dung lands on the ground, piles up, and differs by animal (#1822)

- Andy: "the dung should drop on ground and be visible and pile high like offal and rocks do", then "can different land
  animals drop different piles? so rangers have a new way to track?"
- **Droppings on the ground**: an animal's manure lands as droppings at its feet. If droppings are already there, the new
  pat goes on top. Up to 8 pats fit in a block: they spread out first, then heap up.
- **Each animal leaves its own kind**, shaped like the real thing:
  - cow pats: cows, mooshrooms, musk oxen
  - horse apples: horses, donkeys, mules, war elephants
  - pellets: sheep, goats, rabbits, llamas, camels, armadillos, moose, serow, shrine deer, great goats
  - lumpy logs: pigs, hoglins, wild boar
  - bird splashes with white caps: chickens, cranes
  - twisted scat full of fur and bone: wolves, foxes, cats, ocelots, polar bears, pandas, coyotes, feral wolves,
    raccoon dogs

  Kingdoms beasts and other mods' deer and boar go by tag (`jaymoskitchen:droppings/*`). Manure set down by hand is a
  plain dung heap.
- **They age**: fresh droppings crust over within minutes and dry out over most of a day, turning paler each time. Flies
  hang over fresh droppings, fewer once they're crusted, and none once they're dry. Dry droppings under the open sky
  weather away a pat at a time, while a heap under a roof keeps.
- **Wild animals leave them too**: any grown animal near a player now and then leaves droppings on open ground, at most
  once every three days. Tamed pets don't. Fed or bred farm animals still go once a day. A fed animal's manure drops
  loose where there's no room or on a nitre bed, which works it in by itself.
- **Reading spoor** (with Jaymo's Kingdoms): a Ranger, or anyone with Read the Ground, can sneak and right-click
  droppings with nothing in either hand. The hint line says what left them ("Deer droppings", or by their look after a
  restart) and how old they are. If the animal that left them is still about, its trail shows to them, as far and as old
  as the best tracker reads. Rangers earn class experience for it now and then. Anyone else takes a pat as usual.
- Manure in hand sets down a dung heap or adds to whatever droppings are there. Sneak to put it beside them instead.
  Right click takes one pat back, a punch drops one manure a pat, you can walk through them, and they pop off if the
  ground under them goes. Scavengers leave them alone. Composting, tanning, fertilizer and nitre beds work as before.
- Code: `farm/ManurePileBlock` (kinds, ages, spoor), `farm/Manure` (who drops what, where). Textures, models, blockstate
  and the outline table come from `tools/gen_manure_pile.py`.
- Built; not played.

## 0.6.56 (2026-11-19): the spit can be used by camp cooks (#1858)

- SpitBlockEntity.skewer and tear: something that isn't a player (Kingdoms' camp cooks round their fire) can put a piece on the spit and tear a cooked chunk off, as a player's hands do.
- Built; not played.

## 0.6.57 (2026-11-19): entrail variety, intestines on the ground, crushed skulls

- **Why intestines never showed**: a body blown apart threw its gut ropes only as short coils that tumbled and sank away in 20-45 s (and looked much like an organ), while its entrails landed on the ground only ever as gut piles (offal). Now a blast's entrails land as **Intestines** piles and gut piles in turn (two pieces or more give both), and a body a predator ate leaves one or the other.
- **Intestines** (new block + item, `Butchery.INTESTINES_PILE`): ropes of gut lying in 1-4 coils, set down, taken back, smelled by scavengers and rotting away as a gut pile does (an `OffalPileBlock`); raw meat, wolf food.
- **More entrail looks** (`tools/bbmodels/gore-pieces.bbmodel`, from `kitchen/tools/gen_gore.py`): an organ is now a lump, a heart, a liver, a lung or a pair of kidneys, and a gut piece a coil, a long trailing rope, a loop or a heap folded on itself. Each thrown piece picks one by its id (`GibRenderer.GORE_BONES`).
- **Crushed skulls** (`Gibs.skullCrushed`, called by Jaymo's Powers): pieces of skull and jaw (`Gib.SKULL`) and lumps of brain (`Gib.BRAIN`) fly a little way, a puff of white bone dust, and **Brain Matter** (new block + item, `BrainMatterBlock`) lands under the head: small pale pebbles with white chips of skull, 1-4 to a block, rotting away like offal. Bodies with no blood leave only the bone, machines nothing.
- Art and models from `kitchen/tools/gen_gut_piles.py`.
- Built; not played.

## 0.6.58 (2026-11-19): gut piles, intestines and brain matter lie at eight facings

- Andy: "the drops should randomly rotate orientation like item frames". Gut piles, Intestines and Brain Matter now lie at one of eight facings (45 degree steps), picked at random by where they lie, not four: each pile size has an eighth-turned copy of its model (`*_turned.json`, every element rotated 45 degrees about the block's middle) beside the quarter turns. Written by `kitchen/tools/gen_gut_piles.py`.
- Not played.

## 0.6.59 (2026-11-19): great spit for whole beasts, 3D roasts, tearing pieces off (#1881)

- **Great spit** (Andy: "yes", to a big-game spit for whole gutted carcasses): crafted from three sticks over two logs, set on a lit campfire like the spit, its bar running across the way you face. Carry or drag a carcass that's been skinned and gutted on the hook (a sheep, a pig, a calf, a deer...) onto it and it turns there whole, lying along the bar, drawn skinned and gutted and browning as it roasts (3 min to cooked, 2 more to burnt). Done, an empty hand tears off a piece at a time, as many pieces as there was meat in it, cooked; its bones fall away with the last. Sneak + right-click takes all that's left. Not dressed yet: "Skin and gut it first."
- **The spit holds five** (Andy: "they could put maybe 5 steaks on that thing"): pieces of meat take places along the bar, each cooking at its own pace. A tear takes the most done one off; a burnt one is thrown out first. Drawn in 3D (kitchen/tools/gen_great_spit.py): mutton, chicken and rabbit as a shank on its bone, other meat as a steak with a rim of fat, raw to browning to cooked to charred; fish as before.
- **Tearing** (Andy: "animate ripping chunks off, for both them and players"): whoever tears a piece off either spit (a player, a camp's cook) is seen by everyone near reaching in with both hands and ripping it away (TearPose), and the roast shakes.
- Nobody stands on a spit any more (no collision): a camp cook was stood on top of it in the smoke.
- Kingdoms' camp cooks use it all through `SpitBlockEntity.skewerWhole`, `tear(ServerLevel, Entity)`, `full` and `CorpseEntity.dressForSpit` / `spitWholeable` / `dressedWhole`.
- The roasting piece was passed as the item's outline colour; now pieces draw with none.
- Built (Gradle compile); not played. The 3D shank and steak are new models nobody has looked at in game.

## 0.6.60 (2026-11-19): Any hide stands in for rabbit hide (#1883)

- A loom lining takes any hide or pelt (`c:hides`) as it takes rabbit hide; the furs keep their own warmer linings (`Lining`).
- Built; not played.

## 0.6.61 (2026-11-19): Thirst can be switched off for some players (#1885)

- `Thirst.setUnthirsting`: another mod (Kingdoms, for its Pallid Hollow) names players who never thirst; their water stays full.
- Built; not played.

## 0.6.62 (2026-11-19): Bodies can be cut up where they lie (#1887)

- A beast's body can be cut up where it lies by someone who isn't a player (`CorpseEntity.butcherWhereLies`). Jaymo's Kingdoms' town hunters use it to carry their kills home as cuts, the same cuts a butcher block gets.

## 0.6.63 (2026-11-20): meat hooks easier to hang a dragged carcass on (#1910)

- **Meat hooks**: right-clicking a meat hook while dragging a big carcass (a cow, a horse) used to drop it without a word when the body lagged too far behind you, or when the click just missed the thin hook and hit the beam or ceiling behind it. Now a click on the hook, or right by it, heaves the carcass up as long as you're standing near the hook; too far away, you keep hold and are told to get under the hook. The same forgiving click works when carrying a smaller carcass.
- The dragging prompt now names the Meat Hook alongside the Butcher Block.
- `Hanging.hookAt`, `CorpseEntity.dragOnto`, `JaymosKitchen` (carried branch).
- Built; not played.

## 0.6.64 (2026-11-20): ragdolls no longer flung across the field (#1922)

- Andy (bear clip, 2026-11-19): "the super knockback ragdolls are back. can we tame them". A blow or shove on a body lying limp, or one that knocks it limp, now carries it at most 0.45 blocks a tick along the ground with at most 0.1 lift, for players (`LimpController`: shoves while limp went in at full strength before, with no lift cap) and mobs (`MobRagdolls`). You slide a block or two, never across the field. Throws a power means to make (being thrown by a carrier, a crash) are untouched.
- Built; not played.

## 0.6.65 (2026-11-20): A leg or bagged corpse of a modded creature no longer crashes the game (#1927)

- **Fix**: drawing a severed leg (`SpiderLeg`) whose creature another mod adds saved data to (Re:Animal's wolves) crashed the game: that mod's part of the save isn't set up on a body rebuilt only to be drawn. The leg now keeps what was read before it (as corpses already did), and a corpse taken out of a body bag does the same (`CorpseEntity.rebuildFrom`). A warning is logged instead.
- Built by CI; not played.

## 0.6.66 (2026-11-20): body controls - hold drags a body, tap searches it (#1935)

- Andy: "right click hold should always be drag, tap can loot". An empty hand on a body lying loose (not on a hook):
  - **Hold use**: drags it by the legs (bar "Taking hold"), any kind, a player's body too; anything pocket-sized is taken up in one hand by the neck. Solid iron says it's too heavy.
  - **Tap use** (worked out once use is let go, `CorpseEntity.press/tickPress/tapped`): arrows come out first, one a tap; a fish is looted; a machine is stripped; a player's body gives back what they carried; a skeleton gives its gear, then bones; anything else is searched. An animal carcass tells you its bleeding, or how to move it.
  - Sneak + hold still lifts it into your arms; tools, hooks and flint work as before.
- Built; not played.

## 0.6.67 (2026-11-20): corpse loot screen - take only what you want (#1940)

- **Loot screen**: once the arrows are out, a tap on a monster's or a person's body (zombies, skeletons, villagers, Kingdoms folk, anything that isn't an animal, a fish, a machine or a player's body) opens a chest-like screen instead of spilling everything: the body itself in the middle, drawn as it lies (its own ragdoll, wounds, arrows and shut eyes, seen from above and turning a little with the mouse), its helmet, chestplate, leggings and boots down the left, its main hand, off hand (and body armour, if any) beside it, its pockets (up to 12 stacks) on the right. Click or shift-click to take a piece; whatever you leave stays on the body (and is drawn on it), for later or for someone else. Nothing can be put on a body.
- A body with nothing left on it gives the old "Nothing left on it" line; a bare skeleton gives up its bones, a tap at a time, as before.
- Gear's wear is put on once, the first time the body is looked at, so looking again doesn't wear it more. Several players can look at once (one shared view, nothing taken twice); a Kingdoms looter won't rob a body someone is going through. Taking counts as robbing the dead for Kingdoms, a piece at a time, as before.
- `CorpseLoot`, `CorpseLootMenu`, `CorpseLootScreen`, `CorpseEntity#openLoot`. Compiled; not played.

## 0.6.68 (2026-11-22): meat hooks take a carried or dragged body on any click, people's bodies too (#1989)

- **Meat hooks**: right-clicking a meat hook while carrying or dragging a carcass now hangs it, wherever in the hook's block space you click (the hook, the air around it, the beam above). Before, your own game let go of the carcass before the click ever reached the server, unless you clicked a butcher block, so the hook never took it. Out of reach, you keep hold and are told to get under the hook.
- **People's bodies hang too** (a player's, a villager's, a raider's, a zombie's): a warning to others, and a cleaver or skinning knife opens the throat so the blood drains into a blood grate under it, to be bottled (for a vampire who'd rather not bite). They're only bled, never butchered.
- **Great spit and campfire**: a carried carcass can be heaved onto the great spit again, and a dragged one onto it; a small one carried can be laid on a campfire to roast. Those clicks were being turned into "let go" too.
- `MinecraftUseMixin` (client: walks the view for a hook, sends `HangOn`; lets spit and campfire clicks through), `Payloads.HangOn`, `JaymosKitchen` (its receiver), `Hanging.hangsAsPerson`/`bleedPerson`, `CorpseEntity.interact`.
- Built by CI; not played.

## 0.6.69 (2026-11-22): the butcher's shop: table work, skin rack, mincer and mince, display, head mounts, barrel of bones (#1993)

- **Butcher's block, step by step**: a carcass laid on a butcher block can be worked the way it is on a meat hook (by anyone a hook would let): a cleaver bleeds it there and takes the head; a skinning knife skins it (a whole, prime skin, as on the hook) and guts it; then three cleaver cuts. An axe on the block still chops it up in one go, as before.
- **Skin rack**: raw hides hang on the drying rack now. Splash them with water (a water bucket, a water bottle or a waterskin's sip), then rub in a piece of salt: they're salted where they hang (two raw hides to a salted hide, as at the crafting table) and start drying into dried hides at once.
- **Mincer** (iron ingots, a stick, planks): right-click it with raw meat of any kind, or offal, and mince comes out of its mouth, one piece at a time. **Mince** does for red meat, pork, mutton, poultry, small game and venison in the kitchen's dishes.
- **Butcher's display** (smooth stone slabs over planks): lay up to four pieces of food on its cold stone top to show them; an empty hand takes the last one back.
- **Head Mount** (planks and an iron nugget): a carved plaque for a wall. A severed head carried in the hand and set down looking at it goes up square in its middle.
- **Barrel of Bones** (a barrel and a bone block): a barrel heaped with bones, for the shop.
- The whole-carcass rotisserie is the great spit, already in: a carcass carried or dragged onto it works again (fixed with the meat hook clicks).
- `butchery/ButcherShop`, `MincerBlock`, `HeadMountBlock`, `ButcherDisplayBlock`/`Entity`, `client/butchery/ButcherDisplayRenderer`, `Hanging.use` (the table), `DryingRackEntity.treat`, `Chopping` (mince isn't cut again); art from `tools/vanilla_style/butcher_shop.py`.
- Built by CI; not played.

## 0.6.70 (2026-11-22): survival picks: thirst per action, wetness, temperature sources, cold breath, sprint stamina (#1995)

Andy's picks from Legendary Survival Overhaul (ideas and numbers only) and Walk Jog Run (LGPL, idea only).
- **Thirst per action**: a jump, a block broken, an attack and each second of sprinting cost water, after LSO's
  thirst (jump 0.15, block 0.07, attack 0.3, sprint 0.1 of its exhaustion; 4 make a point of water). This replaces the
  old flat sprint drain. The hotter you are the faster all of it goes, and the cold already burns food (both were
  there before).
- **Wetness meter** (`Wetness`): every half second the rain adds 7, standing in water adds 10 times how deep you're in
  it, and otherwise you dry 3 (100 is wet through). It's the one wet chill on body heat, up to 25 (10 LSO degrees)
  at full; soaked through (80 and up) on cold land is worse, and soaked clothes keep half their warmth (wool all of
  it). Jaymo's Powers' Wet and Soaked keep the meter at least 40 or full, and Kingdoms' downpours fill it. It shows
  as a small blue glass beside the thermometer while you're wet. This replaces the old one-minute wet timer and the
  separate in-water chill. About six seconds of rain makes you soaked through (clothes at half warmth, hides wearing as
  soaked), sooner than Powers' own Soaked.
- **Dousing**: sneak-use a water bottle, a bottle of clean water or a waterskin with water in it (not while aiming at
  water, where it fills): you pour it over yourself, are wet through, and any fire on you goes out. A bottle gives its
  glass back; a waterskin loses a sip. With Powers you're Soaked as well.
- **Temperature**: one LSO degree counts as 2.5 body heat. Height now chills from sea level, 6 degrees every 64
  blocks (it used to start 40 blocks up, so hills are a little colder). The day swings 2 degrees either side, warmest
  at noon and coldest at midnight, on top of the sun and night sky. Fires, campfires, lava, magma and lit furnaces
  warm you from up to 20 blocks away (was 5), less with distance, and half as much out under the sky as inside.
  The Nether counts as out of doors. So a campfire three blocks off indoors now gives about 25 (was 12), and lava
  in the Nether warms you from further off (heatstroke only right beside it, as before). For 90 seconds after joining
  or respawning the world can't make your body heat any worse.
- **Cold breath**: a small puff of breath at the mouth, drifting the way you face, every two seconds when the air is
  cold (25 below comfortable) or you're chilly. Everyone sees it.
- **Sprint stamina** (`Stamina`, game rule `jaymoskitchen:stamina`): sprinting spends wind instead of food. A full
  hunger bar holds a full bar of wind (about 13 seconds of sprinting), half a hunger bar half of it. Run out and you're
  winded: slowed for 3 seconds, and no sprinting until a quarter is back; it refills a second after you stop. The bar
  shows in the focus band over the hotbar while it isn't full, the part you can't hold for hunger shaded off. Powers'
  feathers stay what dodges, powers and fighting or running in armour spend. Powers' overclocked speedsters run
  without spending wind (`Stamina.addTireless`). Switching the rule off clears the bar.
- Built; not played. Not checked in game: the breath puff's look, the HUD placement of the wetness glass and wind bar,
  the heat-source scan's cost on a busy server, how the sprint bar feels next to feathers.

## 0.6.71 (2026-11-22): Burning bodies only spread fire on wood, pat out with a right click, and leave ash in their shape that blows away (#2002)

- **Fire from burning bodies**: a body burning in the daylight (or any fire) only spreads fire while it lies on
  something that burns (planks, logs, wool, hay), and only onto spots that sit on burnable blocks. One burning on dirt,
  grass or stone sets nothing alight.
- **Pat it out**: right-click a burning body to put it out. The sun can't set it alight again for 10 seconds, so you can
  drag it into the shade. Its burn starts over, as when it's dunked.
- **Ash in its shape**: a body burned away leaves its ash along where it lay, as long and broad as the creature, deepest
  over the trunk and thinner at the ends: a zombie leaves a body-long streak, a spider a broad patch, a ghast or giant a
  long mound (up to 12 blocks).
- **Ash blows away**: ash under the open sky loses a layer now and then, sooner in a strong wind (Jaymo's Kingdoms'
  wind, read when it's loaded) and in rain, and puffs of it drift off downwind until none is left. Ash under a roof
  stays. Break it to gather it as an ash pile, as before.
- Classes: `corpse/CorpseEntity` (`spreadFire`, `interact`, `leaveAshPile`), `corpse/AshPileBlock`.
- Built; not played.

## 0.6.72 (2026-11-22): Zombies go for shade by day instead of feeding on the dead (#2010)

- A zombie (anything that burns in the sun) no longer gnaws a body, eats torn meat or gut piles out in the sun while
  the sun burns; it goes for shade (Jaymo's Powers' shelter search). Its gnawing ran at the same goal priority as the
  shelter search, and a running goal is only cut off by a higher one, so a body held it there burning
  (`Scavengers.sunlit`). In shade, or with a helmet on, or in rain, it still eats. With Jaymo's Powers, "in the sun" is
  Powers' own ray test, the one the sun burns by (leaves don't shade: `Scavengers.setSunTest`); without it, open sky.
- Built by CI only; not played.

## 0.6.73 (2026-11-23): Scavengers eat a body a limb at a time; vultures land; feeding animals notice less (#2033)

- Andy (2026-11-23, a clip of vultures eating his body while he was in Limbo): "vultures should land and pick at the body limb from limb, until disturbed by other mobs or players ... all scavengers and body eaters should go limb at a time".
- **A limb at a time** (`Scavengers`, `CorpseEntity#nextPart`/`eatPart`): a scavenger tears off one arm or leg at a time, then the head, and eats each beside the body (about 5 s, a mouthful showing in a vulture's beak). Only after that does it tear the trunk open (the old spill of meat, bones and gear, and the emptied MCA grave). Each part takes 5 bites plus 3 per block of the body's width. A scavenger that's full (3 parts) leaves the rest. Fish, critters and bodies with no limbs are still torn open whole. Werewolves (`devourBite`) eat a part at a time too.
- **Landing and turns**: a flier at the body comes down onto the ground before it eats. Only 2 tear at one body at once; the others stand by and wait their turn, so a flock no longer strips a body in seconds.
- **Disturbed**: a monster, or a scavenger half as big again, coming within 3 blocks drives a feeding scavenger off. A vulture, fox or coyote (`skittish_scavengers` tag) also bolts from a player it notices within 12 blocks, about 1 s after first noticing them. A vulture leaps up with Naturalist's own startle. One driven off halfway through tearing a part takes it with it, still in its mouth, and eats it elsewhere. A scavenger that's been driven off leaves the bodies alone for 20 s. Monsters (zombies, ogres) aren't driven off.
- **Feeding animals notice less** (`ScavengerSightMixin`): a scavenger tearing at a body or eating meat or a gut pile, and game at a salt lick, notices anyone at 40% of the usual distance. That counts for every goal that looks for someone, including a vulture's own flight from players, so a sneaking player can get close.
- Dead quadrupeds are now drawn without the legs they've lost (`Severed`: front and hind leg names).
- Not built on the PC (CI builds it); not played.

## 0.6.74 (2026-11-23): Players' bodies keep everything they carried, heaped ash that crumbles when punched (#2032)

- **A dead player's things stay on their body** (Andy: "when players are killed, they should keep the loot on their corpse
  like npcs do, now accessed with a right click. the only time loot should burst like the video is when the body is
  gibbed"). Nothing drops on death any more: the whole inventory, armour and off hand stay on the body (it used to keep
  only the hotbar; the rest burst onto the ground). Right-click (tap) the body to open its loot screen, a wider one for a
  player: their armour and off hand down the left, the body in the middle, their inventory in a 9 by 4 grid beside it
  (hotbar on the bottom row), anything else left on them (Kingdoms' harness and hidden blades, Powers' baubles and web
  shooters, up to 24 pieces) in a block on the right. Anyone can take from it; it isn't robbing the dead. The old one-tap "take your hotbar back" is gone.
- Where it all goes if the body goes: **blown apart** (a strong enough blast), it bursts out with the gore; **burned
  away**, it's left lying in the ash and never despawns (in lava it burns with the body); **eaten**, left lying as
  before; **gets up** as a zombie player, that zombie carries all of it (dropped when it's killed) and no longer despawns while carrying anything; a rebirth or
  Limbo's return gives it all back; a body butchered on a meat hook drops it.
- **Lost limbs shed their armour** (Andy: "as long as the torso is there, the loot should be as well, the leggings and arm
  harness armor should be ripped off as limbs go"): a body that died without its head drops the helmet, without a leg the
  boots, without both legs the leggings, and the harness pieces worn on the lost part (arm and hand plate with the arms,
  thigh and shin plate with the legs, hood and crest with the head; rings, bracelets, web shooters and hidden blades with
  the arms; foot baubles with the legs). A player torn apart by a blast leaves their torso with everything else on it. A
  part taken off the body later (cut, or a head taken on the meat hook) sheds its piece the same way. The body isn't
  drawn wearing the armour it holds (as before).
- Nothing is lost if a player respawns or leaves the game before their body appears: the body appears then.
- **Ash piles lie heaped** (Andy: "ashpiles should disintegrate into dust if you punch them, and they should resemble
  mounded piles, adding more for larger burned bodies. like the entrails, not sheets, until it starts to blow away and
  flatten out"): fresh ash is a mound, taller with more little heaps round it the deeper it is (a big body leaves more,
  deeper mounds), in one of eight turns. Once the wind takes its first layer it lies flat as before, and keeps blowing
  away. Punch it (anything but a shovel) and it crumbles into dust and is gone; a shovel still gathers it. Loose heaped
  ash has nothing to stand on.
- Classes: `PlayerMixin`, `PlayerCorpses` (`keepWith`, respawn/disconnect safety), `CorpseEntity` (`tearOff`,
  `lootPlayer`), `CorpseLoot`, `CorpseLootMenu`, `CorpseLootScreen`, `ZombiePlayer`, `Hanging`, `AshPileBlock`; models from
  `kitchen/tools/gen_ash_piles.py`.
- Built by CI; not played. The wide loot screen, the mound models and the punch-to-dust haven't been seen in game.

## 0.6.75 (2026-11-23): Wind for Jaymo's Powers' adrenaline (#2040)

- The wind bar is what Jaymo's Powers' adrenaline runs on: it's filled as adrenaline kicks in, and while it lasts it
  burns (about 30 s standing, 11 sprinting) and nothing comes back; run dry, you're winded as from a sprint.
- `climate/Stamina`: `fill`, `addBurning`, `BURN` (for other mods, by reflection).
- Built; not played.

## 0.6.76 (2026-11-24): The thermometer burns when heat is a danger, and freezes and shakes in the cold (#2057)

- **On fire**: from overheating up, the body-heat thermometer burns, flames licking up round the top of the tube,
  taller and wilder the hotter you get (Andy: "whenever heat is a danger the thermometer should be animated on fire with
  the flames growing near the top of the meter").
- **Frozen**: from freezing down, frost crusts the glass from the bulb up, icicles hang off the bulb, and the
  thermometer shakes, harder and faster as it drops. `ClimateHud#flames`, `ClimateHud#frost`, tuning at the top.
- Built on CI only; not played, so the look and size haven't been seen on screen.

## 0.6.77 (2026-11-24): JEI shows how to make hides on a server (#2066)

- **Tanning recipes in JEI**: raw hide, salted hide, wet tanned hide, leather scraps and string from wool (the crafting
  recipes that keep your knife or waterskin) now show in JEI on a server. Andy's clip: wet tanned hide had no recipe.
  JEI only asks the server for Minecraft's own kinds of recipe, so ours never reached the players;
  `Hides` now has the server send them (`RecipeSynchronization`).
- Built on CI only; not played.

## 0.6.78 (2026-11-24): A bear stays on the meat hook (#2068)

Andy: "why doesnt the bear stay on the hook?" It did stay, but it didn't look like it. Clients draw a four-legged body that has stopped moving as lying flat on its side at its lowest point, and they didn't know the body was on a hook. A bear hung from a hook two blocks up rests its head on the floor, stops moving at once, and was drawn tipping over onto the floor within half a second. A small animal that had stopped swinging was drawn lying flat in mid-air the same way. Clients now know when a body is on a meat hook (a synced flag, `CorpseEntity#onHook`), and a hung body is always drawn hanging as its points have it.

## 0.6.79 (2026-11-24): Feeling too hot or too cold is said in your own voice (#2070)

- The action-bar lines when your body heat changes read as the character: "Brr... I'm shivering.", "I'm freezing. Need a
  fire, or warmer clothes.", "The cold's biting into me!", "Phew... I'm sweating.", "I'm overheating. Need shade, or
  water.", "Heatstroke... my head's swimming." (lang `message.jaymoskitchen.body_heat.*`).
- Built; not played.

## 0.6.80 (2026-11-24): zombies kneel and gnaw on bodies, chunks flying, the body jerking with each bite (#2093)

- **Gnawing pose** (Andy: "zombies should also bend over and down to gnaw on bodies in a new gruesome animation, chunks flying everywhere and the body they are eating reacting to the movement"): a zombie (husk, drowned, zombie villager, anything drawn with a humanoid body) feeding on a body now goes down on its knees over it, bent double at the waist, head down at the meat and both hands on the body. Each bite it dives in, then rips back, head jerking up and worrying side to side, hands dragging up what they hold. With a limb torn off it sits back and gnaws it in its hand, head bobbing. It eases down and back up over a few ticks. Baby zombies kneel the same way at their own size.
- **Chunks**: every scavenger bite (zombies, wolves, bears, werewolves) throws one or two small lumps of flesh up and back the way the jaws ripped, a scrap of clothing now and then; a limb coming off throws more, and a bone. Small and gone in 3 to 6 seconds, not a blast's mess (Gibs.bitten). Blood stays the toned-down flecks.
- **The body reacts**: each bite tugs the body toward the eater, the bitten side lifting (its ragdoll is struck there; Flop draws the jolt); harder when a part comes away (CorpseEntity.tug).
- Baby zombies now feed on bodies too.
- **Cubs fed first** (Andy: "cubs should first, escorted by their parent, and guarded while they fill their stomachs"): a wolf pup, bear cub or fox kit eats from a body only with a grown one of its kind within 12 blocks, and only the body that one leads it to (the parent walks at their pace). At the body the parent doesn't eat while any of its cubs is still hungry: it stands guard, growls at anyone, any monster or other scavenger that comes within 8 blocks of the body, and goes for it within 4. A fox (skittish) bolts with its kits instead. Cubs fill up after one piece; then the parent eats. Guarded cubs aren't driven off the body by monsters or bigger beasts.
- Synced to everyone by a non-saved attachment, Gnawing.GNAWING (DOWN/BITE/CHEW), set by Scavengers' GnawGoal and by Jaymo's Powers' eaters of the downed. Client: GnawPose (LivingEntityRendererMixin, ModelFeatureRendererMixin).
- Built; not played.

## 0.6.81 (2026-11-24): Butchers work the town's carcasses on the meat hook through the day (#2090)

- Andy: "Butcher at the hook on their own": in working hours a butcher with a free meat hook within 14 blocks of their
  workstation fetches a carcass lying within 20 blocks of the hook (a passive animal's, fresh, loose, and never a
  player's kill), carries it over, hangs it, and works it with the hook's own steps: bled into the grate, head off,
  skinned, gutted, three cuts. About ten steps fill a working day, with the blade worked between them, a cleaver or a
  skinning knife in hand for each step.
- What comes off goes to the town's stores (Jaymo's Kingdoms, `Butchers.setStock`), else a chest within 4 blocks of the
  hook, else at the butcher's feet. A carcass they can't get to (fenced in) is left alone.
- `Hanging.dressStep` runs the hook's steps for a villager (no tool wear, no messages; a player's blessings and perks
  aren't added). `CorpseEntity.killedByPlayer()`, `Butchers.butchering` and `Butchers.wantsCarcass` are new for other mods.
- Built in CI; not played.

## 0.6.82 (2026-11-24): Vanilla+ picks: Ocean's, Nether's and Ender's Delight (#2102)

- **11 new dishes** after Ocean's, Nether's and Ender's Delight: honey fried kelp, braised sea pickle, kelp-encrusted cod, stuffed cod, seagrass salad, fugu roll, magma gelatin, warped moldy meat, strange eclair, chanterelle stew and drift jelly pudding (`Dish`, with new `Step` ingredients). The strange eclair, chanterelle stew and pudding use Enderscape's fruit, mushrooms and jelly and only load with it.
- **Ender's Delight ported** (MIT, by Ax3dGaming; `delight/EnderDelight`), chorus included (Andy's "Port all of it, chorus too"):
  - **End plants** growing wild on the End's stone and on Enderscape's in the Beneath, and on farmland: void pepper (creeps over end stone, sets a pepper when it stops; picking it starts it creeping again; it won't crowd past 12 bushes in a small space), ethereal saffron, the amberveil mushroom and chorusflame (grows in three sizes).
  - **Knife cuts**: an enderman, endermite or shulker killed with a knife drops an enderman sight, mite crust or shulker mollusk. On the cutting board an ender pearl gives 2 ender shards, an enderman sight 2 sight fragments, a mollusk 2 shulker filets.
  - **Shulker bowls** (8 from a shell). The End stews, curries and the cereal are served in one and give it back; a hot one gives Comfort like a wooden bowl.
  - **15 dishes**: chorus juice, chorus stew, crispy skewer, crawling sandwich, twisted cereal, endermite stew, pearl pasta, ender paella, uncanny cookies, amberveil stew, amberveiled curry, chicken curry, steak fries, veil of flames risotto, and the chorus pie (four slices). Plus the **stuffed shulker** feast, cooked in a shulker shell, four servings taken with a shulker bowl. A Perfect cook gives Ender's Delight's good effects; its Nausea stays only on the raw bites.
  - **Ender Phasing**: a blow carries you a few blocks aside (at most every half second), and water and rain hurt you while it lasts.
  - **End stone stove** (works as the stove), **chorus crate**, and Ender's Delight's **end house**: an empty cook's house out on the End's highlands and midlands, its stove still lit.
- Ocean's, Nether's and Ender's Delight art is used under MIT (`textures/item/CREDITS-delight.txt`). Chanterelle stew and drift jelly pudding have our own.
- Built; not played.

## 0.6.83 (2026-11-24): thirst lasts twice as long (#2119)

- **Thirst** drains half as fast: a point of water every 150 s at rest (was 75 s), and jumping, sprinting, mining and attacking cost half the water they did (8 exhaustion to a point, was 4). Heat, swimming and the Nether still speed it up by the same shares. (`Thirst.DRAIN`, `Thirst.EXHAUSTION_POINT`)
- Not built or played; only two constants changed.

## 0.6.84 (2026-11-25): New art for the waterskins: a leather bag, a round iron canteen, a glass flask of dragon's breath (#2124)

- **Leather Waterskin**: a soft, lumpy hide bag with a cork, stitched down the middle and tied at the neck with string.
- **Iron Canteen**: a round, flat metal canteen with a pressed ring, a screw cap and a string strap over the top.
- **Dragon Canteen**: a two-bulb glass flask of glowing pink dragon's breath, with a purpur stopper, the same string tied
  round its waist and a wisp of breath at the top.
- The old three were one bag in three colours; now each reads by its shape alone, even at inventory size. Textures
  only (`textures/item/waterskin_{leather,iron,dragon}.png`), same names, no code changes.
- Picked by an independent judge from four sets (three Claude artists, one Codex), then touched up. Not checked in game.

## 0.6.85 (2026-11-25): End plants no longer break End worldgen (#2130)

- **Fix**: the four End plants (voidpepper, ethereal saffron, amberveil, chorusflame) now generate in the last decoration step instead of the vegetal one. Where Enderscape and Stellarity biomes share one End, Enderscape adds its own plants to the same biomes later, and the clash made the server log "Feature order cycle found" and fail to generate End chunks.
- Not tested in game (CI build only).

## 0.6.86 (2026-11-25): Visceral gore: corpses that wear, rot, freeze, feed and get gutted (#2133)

- **Corpse wear**: bodies char in fire, rot to bone over days, stiffen, sink in water, and freeze into statues that shatter. Endermen fade away and slimes melt into goo. Skeletons shed loose bones, and a corpse can be strung up to a fence with a lead.
- **Piñata**: bodies that burst apart in Alex's Caves' Candy Cavity burst into sweets. Gamerule `jaymoskitchen:pinata` makes this happen everywhere.
- **Crushing**: falling weight crushes bodies flat. Spider legs bounce.
- **Ragdoll budget**: past `jaymoskitchen:ragdoll_cap` (24), the farthest ragdolls go still.
- **Feeding**: zombies that eat from a corpse stop hunting for a while unless hurt, and the body goes to bone where they bite.
- **Gutting**: hold use with a sword, dagger or knife on an animal carcass to open it stroke by stroke. Each stroke shows the cut, then the ribs, and lays the insides beside the body. Gutting from the hook uses the same strokes.
- **Yield**: lost limbs, bare bone and rot cut a carcass's meat and hide. A burned body gives cooked meat and no hide.
- **Gear**: worn and held gear stays in the ash when a body burns, except in lava. A mob's body that loses its head or legs drops what it wore there.
- Classes: Decay, Wear, Passing, Goo, Strung, GoreRules, RagdollBudget, StreamerSafe, Gutting, Yield, ScavengerFedMixin.
- Built and compiled; not played.

## 0.6.87 (2026-11-25): Corpse search hint only when there's something to search (#2137)

- A body now tells clients what a tap on it will do (`CorpseEntity#tapDoes`, synced every 5 ticks and whenever the loot screen closes): open the loot screen, give up a bone (a picked-clean skeleton) or nothing. Jaymo's Powers' context hints read it through the object share (`Corpses.SHARE_TAP`), so the "search the body" line goes away once a body has nothing left, instead of players tapping on and on at it.
- A tap on a body with anything on it still always opens the loot screen; whether it still wears gear is read once per look, not on every check.
- Built; not played.

## 0.6.88 (2026-11-25): a corpse's part off tells how the body looks (#2163)

- A part coming off a body lying dead (`CorpseEntity.shed`) also hands the hook the body's `dressed()` and `wear()`, so Jaymo's Powers draws the severed limb rotted, charred or skinned as the body is.
- Built; not played.

## 0.6.89 (2026-11-25): carts have weight (drive model after the Cars mod) (#2179)

- **Pulled carts roll on a pole, not a rigid bar**: `CartPhysics` (new), the drive model of Cars: Drive, Drift & Force Feedback (MIT, by Pokato; licence in `licenses/cars/`) rewritten for a cart. The pole is a spring with a pull limit, so a cart gathers speed slowly and coasts; its heading turns at a limited rate that falls with speed (no instant turns); side-slip is scrubbed by a saturating tyre curve scaled by the block's slipperiness, so on ice it slides on and hardly turns; a smoothed slope reading slows it uphill and speeds it downhill; and a horse (not a player) that hauls it feels a small pull back. A hard leash keeps it from falling far behind. Tuning is in `static final` constants at the top of `CartPhysics`. `CartEntity.follow` uses it.
- No cars are added (that is a later patch).
- Built; not played or tuned in game.

## 0.6.90 (2026-11-25): the forager's kitchen and the Harvest Hive (#2179)

- **Wild mushrooms** (from Spore & Stem, Apache-2.0, 3D models and art; licence in `licenses/spore-and-stem`): morel, chanterelle, deathcap (poison), frostcap, emberstool and puffball, all in `c:mushrooms`, compostable and pottable. They grow sparsely in the biomes Spore & Stem uses (morels in forests, chanterelles in taigas and birch woods, deathcaps in dark forests, frostcaps in the snow, puffballs on plains, emberstools in deep caves and the Nether's crimson forest and basalt deltas), and Truffle Soil lies in pockets under woods (breaking it gives 1 to 2 truffles).
- **Seasons**: the mushrooms keep the year (the `jaymoskitchen:seasons/*` block tags). Morels fruit in spring, chanterelles in the last third of summer and in autumn, frostcaps from autumn through winter; autumn is the big flush, when every fruiting mushroom spreads faster; a winter in the open rots the ones that are out of season. Caves, roofs and Mycelial Soil keep no season.
- **Mycelial Soil** (dirt, bone meal, 2 mushrooms makes 2): any mushroom stands on it in any light and it slowly spreads the one on top. **Cultivation Log** (3 logs over thread, soil, thread makes 2): use a mushroom on it, four stages (twice as fast on Mycelial Soil, half as fast under open daytime sky), a ripe log gives 2 to 3 and goes back to its first flush; morel, chanterelle, frostcap and emberstool, and Jaymo's Kingdoms' glowcap, bouncecap and inkcap if installed (found by id and the item tags `jaymoskitchen:glowcaps`, `bouncecaps`, `inkcaps`). **Foraging Knife** mines mushrooms fast, takes two from each, and scrapes **Mycelial Thread** off mycelium and Mycelial Soil (bare mycelium is spoiled now and then).
- **Dishes** in the cooking minigame: roasted morel, chanterelle toast, glowcap soup, bouncecap jelly, frostcap tea, ember skewer, truffle stew and forager's stew (any three good mushrooms), with Spore & Stem's effects as the Perfect cook's buffs. The glowcap and bouncecap dishes show only when Kingdoms' mushrooms exist. No spore-rot cure parts (the rot comes later).
- **Psithurism** (`OptionalItems.PSITHURISM`): its rice joins the rice group, and soybeans and fugu are cooking ingredients in three dishes: soy rice bowl, seared fugu, fugu rice stew.
- **Harvest Hive** (planks, honeycomb, a barrel): put up to three vanilla bees in it with a **Bee Jar** (use the jar on a bee to catch it, on the hive to let it in; on any other block it lets the bee go). By day and not in rain a bee flies out to a ripe crop within 10 blocks, picks it, plants it again and carries the harvest home into the hive's nine slots (right-click to open, hoppers can pull). With no flowers in range the bees work at a third of the pace, a trip home may pollinate a nearby flower (so a worked hive makes its own flowers), and a kept hive fills with honey (bottle or shears at the top level). Our own code and art.
- Classes: `forage/Forage` (registry), `ForageMushroomBlock`, `MycelialSoilBlock`, `CultivationLogBlock`, `CultivationFungus`, `ForagingKnifeItem`, `ForageWorld`, `HarvestHiveBlock`, `HarvestHiveEntity`, `HiveWorker` (the bee's job and goal), `BeeJarItem`, `JarredBeeItem`; new `Step` and `Dish` entries; tools `port_spore_and_stem.py` and `gen_forage.py`.
- Compiled; not played.

## 0.6.91 (2026-11-25): giant carcasses (#2179)

- Giants (ogres, the Bogre, trolls, the minotaur, the Aether's giants) and the Deep beasts are big carcasses: a 2x2 butcher table, or cut up where they lie with a butchering tool, piece by piece from what they dropped. Cut to the bone, they leave extra bones (`jaymoskitchen:giant_carcasses`).
- Frostborn Siege Rigs and Tinkerer's Colossi are heavy corpses (machine scrap).
- Built; not played.

## 0.6.92 (2026-11-25): the wicked harvest - rotten pumpkins, Spark of the Harvest, woken scarecrows (#2179)

- **Rotten pumpkins**: a pumpkin that grows beside a stem now and then turns rotten (6%, 20% in late autumn). `RottenPumpkins`, `RottenPumpkinMixin`.
- **Crow range**: `Scarecrows.guardedFromCrows` keeps crows off within 16 blocks (the old 8-block guard is unchanged); Kingdoms' field crows ask it by id.
- **Woken scarecrows**: a Spark of the Harvest used on a scarecrow with a pumpkin wakes it. It reaps ripe crops within 6 blocks, replants them, never tramples farmland, and carries the harvest to a chest you choose (empty hand, then click the chest). It works only while mended with straw: a hay block gives 64, wheat 6. A well-kept one sometimes brings in an extra crop. Nobody is punished for not having one. `Farmhand`, `FarmhandEntity`, `ScarecrowBlock`.
- Art from Seasonal: The Wicked Harvest (MIT, Lazurium), licence in `licenses/seasonal/`.
- Compiled; not played.

## 0.6.93 (2026-11-25): Truffle soil no longer stops the server starting (#2181)

The truffle soil worldgen feature named its block the old way, so 26.3 refused to load it and the server crashed on start. It now uses the 26.3 form.

## 0.6.94 (2026-11-26): body heat fixes: hot springs warm, rain counted once, cloth doesn't bake like metal (#2184)

- **Hot springs warm you**: in water over a magma block (the hot springs Powers digs in snowy, taiga and mountain lands) the water's wet no longer chills you and holds you at least comfortably warm (`BodyHeat.HOT_SPRING` 20). Before, a soak in a snowy hot spring froze you in about 20 seconds. You still come out wet.
- **Rain counted once**: rain took the sun away, soaked you (the wet meter, -25) and also had its own -15, so a summer shower at night on the plains reached Freezing. The extra -15 is gone; falling snow keeps its -20.
- **Rain where you are**: the sun's warmth and the sea damp went by rain anywhere in the world, so a desert under a clear sky lost its sun whenever it rained elsewhere. Both now go by what falls at your head.
- **Cloth doesn't bake like metal**: armour in the sun on a warm land added heat for every armour point, leather and wool included (on top of leather's stuffiness). Now only the points of pieces that aren't warm or cool clothing count (`BodyHeat.metalArmour`).
- **North cold not counted twice**: with Jaymo's Kingdoms the overworld's lands already follow its climate map (cold north, hot south), so `Warmth.north`'s extra cold to the north of the world spawn (and warmth to its south) is only added when Kingdoms isn't there.
- **Worn pieces from other mods**: `BodyHeat.addWorn(warm, pieces)` lets a mod count warm or cool pieces worn outside the armour slots (Kingdoms' harness).
- Built; not played.

## 0.6.95 (2026-11-26): How body heat feels (#2190)

Body heat reads the world more fairly. Frostbite and heatstroke now give you 25 seconds of warning before the first hurt, and the count starts over once you're out of them. Heatstroke no longer makes you sick: your steps slow the longer it lasts (up to about 15 percent), Weakness stays, and the red edges of the screen shimmer like heat haze. Once you're out of the cold or heat that was hurting you, your body comes back to comfortable twice as fast. Being on fire heats you hard. A brand-new character gets ten minutes of grace the first time they wake, shown as a small Fresh Start icon; later deaths and wake-ups don't renew it, and a final Reincarnate gives it again.
A fire's warmth now fills the room it's in and spreads through open air and doorways, never through stone, the same way a hearth's does. What gives off heat is a set of block tags (heat_sources/molten, flame, soul, stove and warm: our bonfire and firepit, stoves, firebox, boilers, forges, smelteries, braziers and the vanilla fires), and ice, packed ice, blue ice and snow chill the hot air near them (chill_sources). Holding a lit torch or lantern takes a little of the cold off, and holding ice or a snowball takes a little of the heat. Below about y -32 the rock grows warmer the deeper you go, and thin-air cold starts at the treeline (about y 120) instead of the sea. Swamps, bogs and marshes count as damp air, and biome feel tags (feels_hot, feels_warm, feels_cool and the rest) let a land say how it feels when its own temperature reads wrong: Verdant World's lakeside desert and wind valley, the Aether's contaminated jungle, and the Nether's demon gloam and pale grove. Riding a warm-blooded beast in the cold warms you a little, and the rickshaw and carriage canopies keep the sun off (see Kingdoms).

## 0.6.96 (2026-11-26): Seasons shape the weather, the hot lands and the farm (#2190)

The year now sets the weather. Winter goes four times as long between thunderstorms and they are short when they come; spring and summer storm often and long; autumn rains often and for a long while. It works on the world's own weather clock, so a storm a power or a rite calls up is left as it was cast, and Kingdoms' storm cells still run beside it.
Jungles and savannas keep a wet season (summer and autumn) and a dry season (winter and spring) instead of being always summer. In the wet season rain comes often and lasts; in the dry it stays away for long stretches. Cocoa, melons, pitcher plants, torchflowers and rice grow in the wet season there and wait through the dry. You thirst about two fifths faster in the dry season there, and fire catches nearby wood and leaves more readily; with Forest Fire, its wildfires find the air drier and run further. Frost never kills a crop in the hot lands.
Snow and ice melt slowly on the first days of spring and a little faster every day, and fast by summer. Hovering a seed or a sapling now shows which seasons it grows in, and, for the tropical ones, that they need the wet season in jungles and savannas.
A new block, the Season Dial (copper, a clock and redstone), shows the season on its face and gives it to redstone for farms and greenhouses. Use it to turn its setting: it counts the seasons (1 for spring up to 4 for winter), or gives a full signal in just spring, summer, autumn or winter. A comparator reads it too.

## 0.6.97 (2026-11-26): Food, drink and house blocks for the climate (#2190)

A cup of any of the vintner's juices (grape, apple, black) cools you for a minute, like a cold waterskin drink. A new dish, Ice Cream (sweet milk, sugar and two pieces of ice or snow, crushed on a cutting board), cools you harder for four minutes in the heat. Roast meat torn fresh off the spit warms you for three minutes after, as a hot meal does, and so do hot pies and slices (eaten from the whole pie or cut and carried), roasts and hot drinks: the item tag `jaymoskitchen:hot_foods` lists them, and `jaymoskitchen:cool_foods` lists the cold ones, so other packs can add theirs. Snow blocks and packed ice do as well as ice in any dish that asks for ice (the `cooking/frozen` tag).
Use an empty wooden bowl on still water to scoop a Bowl of Water. It's unclean like a pond bottle (it may turn your stomach) until you boil it over a lit fire, when it is a Bowl of Clean Water, which also cools you a little. Drinking one gives the bowl back, and they stack four high.
A new Rain Barrel fills with clean rain, a level at a time, while rain falls on its open top (where the rain falls, not just anywhere the weather says it rains). Use a glass bottle, a waterskin of any tier or an empty bowl on it to draw clean water; a comparator reads how full it is. Kingdoms' village builders set one beside every house they put up.
Butchering a big animal properly (on the block, on the hook, or by a town butcher) sometimes gives Sinew. It is in the `c:strings` tag and crafts into string one for one, and the Kitchen's own recipes that want string (waterskins, quiver, saddlebag, fish trap, lunch box, tallow candle, a vine's netting) take any string.
A new Climate Stove (a hearth, an icebox, iron and copper) does both jobs in one block. Load it with fuel (coal, charcoal, logs, planks, sticks) and it warms the closed room round it as a hearth does; load it with ice, packed ice, blue ice or a snow block and it cools the room as an icebox does. It does one thing at a time: the last thing loaded decides, but only once it has run empty (loading the other kind while it still burns is refused with a line on screen). The Add fuel button feeds it what it is doing now. Use it with fuel or ice to load it, or with an empty hand for the hearth's screen. A new Air Gauge (copper, a glass pane, a thermometer and redstone) hangs on a wall and gives redstone a signal of 0 to 15 by how cold or hot the air is where it hangs, from freezing to overheating; use it to set it stronger the hotter or stronger the colder. A comparator reads it too.
The Dragon Waterskin survives fire and lava when dropped, as netherite does. An icebox, or a climate stove loaded with ice, no longer boils water held to it (only a lit hearth does).
- Classes: `climate/Warmth` (`consumed`, the fresh mark, `roomAt`, the regulator), `climate/WaterBowls`, `climate/RainBarrelBlock`, `climate/GaugeBlock`, `climate/AirGauge`, `climate/RegulatorBlock` (with `HearthEntity`), `climate/HouseBlocks`, `corpse/Sinew`, the `ICE_CREAM` dish.
- Built; not played.

## 0.6.98 (2026-11-26): Clothes and charms: trims, dragon-hide lining (#2190)

- **Armour trims**: a copper trim holds warmth (each trimmed piece counts as a quarter of a warm piece), a quartz trim stays cool (a quarter of a cool piece).
- **Dragon-hide lining** (`Lining.TEMPERED`): sewn only by a master tailor (a shepherd traded up to the top level) for 12 emeralds. It counts as a full warm and a full cool piece, and the wearer's body heat never goes past chilly or warm; if already past, it comes back 10 a second. Dragon hide comes from the `jaymoskitchen:dragon_hide` item tag (Powers' dragon hide).
- Built; not played. The master tailor gate reads the villager's trade level, so a tailor that never levels (some MCA villagers) can't sew it.

## 0.6.99 (2026-11-26): Thirst.parch: a salty meal's thirst (#2190)

- A small public hook, `Thirst.parch(player, points)`, takes water off without telling the drink listeners (Kingdoms' salted food uses it by reflection, so salted meat and salty dishes leave you thirsty).
- Built; not played.

## 0.7.0 (2026-11-26): a fallen person's harness is on the loot screen (#2188)

- Andy: "the downed loot screen should have a harness section". A body's loot screen (a tap on a fallen person, which is where everyone downed ends up once they're finished) now has a **Harness** block to the right of the pockets for a mob's body that wore any of Jaymo's Kingdoms' harness (shirt, hose, hood, cloak, padding, mail, plate): one slot a place, take only, shift-click works, your inventory centred under the wider screen. A body that wore none has the plain screen.
- The harness is read out of the body's own look (`CorpseHarness`, at `fabric:attachments` → `jaymoskingdoms:harness`, where Fabric saves a mob's attachments, so Kitchen still needs no Kingdoms) and written back there on every take, as its gear is: the body is drawn without what's been taken, a second person looking sees the same, and a body that rises as a zombie after has only what was left. Damageable pieces are worn down the first time the body is searched, with its gear.
- A tap opens the screen for a body with only harness on it (before, it searched and found nothing). Robbers (`hasValuables`) still look at gear and pockets only. A player's body keeps its harness in its own slots, as before.
- Not done: harness doesn't come off with a lost arm or leg on a mob's body (a player's does). Someone still alive and down has their own harness screen (Kingdoms' body menu: Take their harness); their weapons and pockets keep the body menu's rows.
- Built; not played, and the Java is compiled only by CI.

## 0.7.1 (2026-11-26): Eaten bodies leave their remains; zombies go for brains, deer for limbs; only hordes and blood moons finish a body (#2197)

- Andy (2026-11-25, clip of baby zombies eating a guard): "when he was fully eaten he dropped nothing. i'd like to change that so anything the monster couldnt eat is dropped, and a realistic amount of entrails should drop, that npc died and there was one intestine and no bones", and "this small zombie was ravenous, it should only be this aggressive when hungry".
- **Who eats what first** (`CorpseEntity.nextPart`, `CorpseEntity.GUTS`): Andy, zombies "should also prioritize brains, then guts/entrails" and "focus on the head and body, then move on", while deer and the other scavengers "will moreso go for limbs and then body and move, most leaving the head alone". A monster tears off the head, then opens the belly and pulls the guts out; any other scavenger takes the arms and legs, then the guts. Pulling the guts out (`Gibs.gutsPulled`) drops the organs, gut ropes and gut piles it didn't finish round the body, and the body is drawn gutted. Before, every scavenger took the limbs in any order, then the head.
- **Deer scavenge** (tags `scavengers`, `skittish_scavengers`: Naturalist's deer, Cube Animals' red, roe and reindeer): as real deer gnaw carcasses now and then, they come to bodies, bolting as foxes and vultures do. A skittish scavenger now gives way to any hunter that comes to the body and drives nothing off itself.
- **Most bodies are left half eaten** (`Scavengers.finishes`, `CorpseEntity.pickedOver`): Andy, "the only time someone should be completely devoured is during an encounter with a horde (as they all will want a bite) and during blood moons". Once an eater has had its share (a monster the head and guts, anything else the limbs and guts), it leaves the body lying with what it wore, unless 4 or more scavengers are within 8 blocks of it or the eater is ravenous; those go on to the rest and then tear the trunk open.
- **Ravenous under a blood moon** (`Scavengers.ravenous`, `compat/MoonCompat`): during Jaymo's Kingdoms' Blood Moon or Super Blood Moon a monster is never fed or full, so it hunts on and eats until the body is gone. Without Kingdoms there is no blood moon.
- **What a finished body leaves** (`Gibs.eaten`, `Gibs.bonesLeft`): the ribcage, the spine, a skull (a person's body), 2-3 bone shards, 1-2 organs and two ropes of gut, 2-3 gut piles round it (intestines and offal in turn), the tatters of its clothes, and 3-5 bones as items (was a rib, a spine, a bone or two, one gut rope and one pile, and 1-2 bones). A bigger body leaves more, a smaller one fewer. Its gear and pockets drop as before; monsters that can pick up loot still take them up and wear armour that's better than theirs (Andy: "thats fine ... they should equip armor too").
- **Fed monsters stop hunting** (`Scavengers.fedPace`): a monster that has swallowed a part lately or is full no longer takes up prey (full now counts too, not only the two minutes after a part), drops whoever it was after unless they hurt it in the last 10 seconds, and ambles at 70% of its speed. Hungry, it hunts as hard as ever. Wild scavengers only stop taking up prey, as before.
- Built with Gradle; not played.

## 0.7.2 (2026-11-26): Scavengers take longer over a body (#2200)

- Andy (2026-11-25): "it should take longer for them to finish eating across the board, even longer for passive scavengers, and the hostile ones are faster. make it about double and modify from there."
- **Slower meals** (`Scavengers.pace`, `HOSTILE_PACE`, `WILD_PACE`): a monster now takes 1.6 times the bites to tear a part off and 1.6 times as long to chew it (a man's limb about 15 seconds, was about 9); any other scavenger (wolves, bears, vultures, deer) 2.4 times (about 22 seconds a part).
- **Crocodiles scavenge** (tag `scavengers`: Cube Animals' crocodile, alongside Naturalist's alligator): they eat the bodies they drag into the water (Jaymo's Kingdoms' death roll).
- Built with Gradle; not played.

## 0.7.3 (2026-11-26): CC0 picks: organs, soap, raw milk, cook-fire comfort, ice chests, 60-bite hunger, climate-paced crops (#2212)

- Finer hunger: the hunger bar now goes down a third of a point at a time instead of a whole one, at the same pace overall. The top shank shows how much of it is gone. Once a bite is gone you can eat again, and food that would overfill the bar fills the bitten point first, so nothing is wasted. The bar still counts whole points, so AppleSkin, thirst, sprinting and the stomach read it as before.
- Cake is a dessert: you can eat a slice off a placed cake even on a full bar.
- **Organs, soap, raw milk, cooking-fire comfort, ice chests**
- **Animals have real insides** (`butchery/Organs`, after Chest Cavity, CC0; its organ art, our own code): gutting a carcass with a blade, or a butcher dressing one on the hook or for the spit, now brings out the organs that animal really has along with its gut pile, a piece at a time. A cow, sheep, goat, llama or camel gives a heart, a liver, two kidneys, two lungs and two lots of tripe (a four-chambered stomach); a horse, pig, hoglin, wolf, bear, panda or strider one tripe; a fox, cat, rabbit or armadillo a heart, liver and two kidneys; a chicken its heart, liver and gizzard (tripe); a turtle its heart, liver and lungs. Spiders, cave spiders, creepers and ghasts can be gutted too (a blade or a skinning knife): two silk glands from a spider, a silk and a venom gland from a cave spider, the powder gland from a creeper, two gas bladders from a ghast. People are never gutted. Other mobs go by their size.
- **What organs are for**: hearts, livers, kidneys and tripe are food. Raw they count as raw meat (its sickness and its week to keep); cooked on a campfire, in a furnace or a smoker they're a good meal. A lung cooks into cooked offal. Lungs and livers bait a hook or a fish trap like offal. A butcher (from apprentice) buys 4 hearts or 4 livers for an emerald; a cleric (from journeyman) buys 2 venom glands for an emerald and a gas bladder for 2. An apothecary reads each organ for its essences. A silk gland crafts into 3 string, a powder gland into 2 gunpowder.
- **Soap, made the old way** (`tanning/Soapmaking`, after Soapistry, CC0; its soap, lye and ash art): burn leaves in a furnace or on a campfire (or crumble charcoal: 2 ash) for **Wood Ash**; craft a water bucket with 3 ash for 2 **Lye**; then hold tallow in one hand and lye in the other and use them on a water cauldron over a fire: they boil down into 2 bars of **Soap** for a level of water (a cooking pot, tallow and lye in the crafting grid works too). A bar lasts 32 uses. Soap is the best scrub there is (see Jaymo's Powers). Used on a block it washes a step of green off weathered copper, and the slime off a sticky piston (you get the slime ball back).
- **Milk is raw until it's heated** (`farm/RawMilk`, after Raw Milk, CC0): every bucket and bottle of milk, from a bucket, a clay bucket, a milk jar or a familiar cow, is raw, and its tooltip says so. Drunk raw it still clears what ails you, but about one time in three it turns your stomach (Hunger for 30 seconds, sometimes Nausea too). To pasteurise it, use the bucket or bottle on anything that boils water (a lit campfire, firepit, hearth, or a pot or pan on heat) or on a water cauldron over a fire, or cook it in a furnace or smoker; the tooltip then says Pasteurised. Every recipe and dish takes either kind; a bottle poured from a raw bucket is raw.
- **A fire with supper on it is a comfort** (`cooking/CookfireComfort`, after Soothing Campfires, CC0): while food is cooking on a lit campfire, or on a spit over a fire, players and villagers within 5 blocks get a gentle Regeneration that keeps going as long as the food cooks; a signal fire (hay under it) reaches 10 blocks. A stronger or longer Regeneration you already have is left alone. An empty fire doesn't do it (sitting by one still heals, from Comfortable Campfires, and resting by one from Jaymo's Powers).
- **Ice chests** (`fresh/Freshness`, after Expired Food's cold items, the idea only): a chest or barrel with a block of ice, packed ice, blue ice or snow in among the food keeps it as a cold cellar does (it ages at half the speed), anywhere, even in a lit room.
- Built with Gradle; not played.
- **Crops grow by the climate**
- **Crops grow best in their own climate** (`ClimateGrowth`, after Climate Based Growth by me.user, CC0): each crop has the warmth it likes and how far from it it will still grow. In its own climate it grows as before, or a little faster; the further off, the slower, down to half speed. Wheat and carrots take almost anywhere; sugar cane, cactus, melons, cocoa, rice and Kitchen's tomatoes like it warm; cabbages and onions like it cooler. Saplings go by their tree's land too (spruce and sweet berries the cold, jungle and acacia the heat). Warmth is the land's climate where Kingdoms is there (the same heat map the land's biomes were picked by), the biome's otherwise, less in the cold seasons, and less high up the mountains.
- **Looking after a crop helps it stand the wrong weather**: watered farmland and fertile or rich farmland let a crop stand a wider range of warmth. Under a greenhouse roof, or in a room a hearth warms or an icebox cools, the warmth is drawn toward what the crop likes; any solid roof helps a little. No crop is left unable to grow in the temperate starting lands.
- Built with Gradle; not played.
- Built (all three mods build); not played. Mixins checked against the 26.3 sources only.

## 0.7.4 (2026-11-26): Cut parts off a body with a blade or an axe (#2215)

Andy: "there should be a way to dismember them from the inventory screen so you can take the limb if it doesnt drop", then "it needs a blade, or an axe to butcher the same way we do animals, but only for gear not meat". A person's body (or one built like a person) can have its head, arms and legs cut off: hold use on it with a blade or an axe, and a bar fills the way a big carcass is cut up; the part comes off (a severed part with Jaymo's Powers) with whatever was worn on it. No meat comes of it.
- The loot screen has a cut-off button above the hands: pick a part there, and the next cut takes it off. With nothing picked, a blade or axe held on the body cuts off a part with gear bolted to it, and otherwise does what it always did.
- Gear bolted onto a body (Jaymo's Powers says which: the Rig on the future's troopers and androids) can't be taken from its slot. Its slot is washed red, its tooltip says which part it comes off with, and a click on it picks that part. A piece bolted to the torso never comes off.
- A machine's body wearing bolted gear (an android in its Rig plate) opens the loot screen on a tap too, instead of coming apart when searched.
- `CorpseEntity#setAttachedGear` (a reflection hook, plain types), `attachedParts`, `canCutOff`, `pickCut`, `cutApart`; parts lost any way drop their bolted gear with them. `CorpseLootMenu` buttons (`CUT`, `CUT_GEAR`), `CorpseLootScreen` button and part list, lang part `corpse_cut_off.json`.
- Built; not played. Player bodies can't be cut apart this way.

## 0.7.5 (2026-11-27): tiny bodies picked up like items (#2266)

- Andy (clip of a dead fly with a lift prompt): "Things this small should be picked up as items, there shouldnt be a lift prompt for something so light you could grab in hand like any other item".
- A fish, or any body under half a block both ways (a fly, a cricket, a mouse, a mole, a maggot, a chick), goes straight into your pack on a click of an empty hand, sneaking or not, tapped or held: no drag, no lift, no bar. Caught as it falls, it's pocketed too. Arrows still in it come out first, one a click.
- What you get: a fish or critter with something in it gives that (a cod gives its raw cod); an animal's carcass, or a body with nothing in it, goes in whole as its Corpse item ("Fly Corpse"), to put down again, crack open with a rock, roast or butcher. A full pack drops it at your feet.
- Rabbits, frogs, chickens and snakes are still taken up by the neck; players', machines', zombies' and skeletons' bodies never count.
- `CorpseEntity.handSized` / `pickUp`; shared to Powers' hints as `jaymoskitchen:corpse_hand_sized` (`Corpses.SHARE_HAND_SIZED`).
- Built; not played.

## 0.7.6 (2026-11-27): Stations say what's missing (#2269)

- An empty cutting board says to lay food on it and cut with a knife; the mincer says it takes raw meat.
- Built (compileJava); not played.

## 0.7.7 (2026-11-27): Hunter's Road 6, part B: monster organs carved with a skinning knife (#2289)

- **Monster organs** (`butchery/MonsterOrgans`, `Organs`): six new organs (mire gall, grave tongue, pack marrow, wight sac, imp gizzard, troll liver) that a skinning knife carves from a grown monster's body, the way a spider's silk is taken. Which monster gives which organ is a data table (`data/<ns>/monster_organs/*.json`, `entity` and `organ`); a baby gives nothing, and nothing is ever added to a loot table. The troll is in the table now (troll liver); the hag, gnawer leader, fog-wight and imp warrior are filled in by their own patches adding a file each.
- Each organ has essences, so the Scrying Lens reads them; Jaymo's Powers' monster brews are made from them.
- Built; not played.

## 0.7.8 (2026-11-27): Hunter's Road 7A: monster fat and grease (#2290)

- A grown monster of the four kinds the oils bite (the dead, beasts, brutes, people) gives 1 to 2 lumps of its kind's fat when gutted with a knife; villagers and players give none (`jaymoskitchen:no_fat`).
- Fat renders to grease on a campfire, in a furnace or in a cooking pot; Jaymo's Powers' crucible turns grease into blade oils. Items `dead_fat`, `beast_fat`, `brute_fat`, `folk_fat` and the four greases (`MonsterFat`).
- Built; not played.

## 0.7.9 (2026-11-27): Hunter's Road 7b: scalpel, parts of poisoned beasts, poisoned sweets (#2290)

- **Scalpel**: cuts one part from a body that died poisoned: a venom fang (wolf), green spit (llama), poison sac (squid), brittle bone (bogged, always poisoned) or poison jelly (slime). Carved, never dropped; one cut a body; babies have none. Which beast gives which part is data (`poisoned_parts`).
- **Poisoned sweets**: a toxic cake (placed, or thrown and spent), milk, mint and dark chocolates, and a gift box.
- Classes: `corpse/PoisonedParts`, `cooking/PoisonedSweets`.
- Built; not played.

## 0.7.10 (2026-11-27): Night's Blood 3 - a bottle remembers whose blood it is (#2291)

- **Bottle of blood**: a bottle filled from someone (Jaymo's Kingdoms' vampires) is named "Blood of <name>", remembers who they were, the taste of their people's blood and whether they were a king or lord, and shows the taste under its name. Grate bottles are as before.
- **Hooks for Kingdoms**: `Butchery.addOnDrinkBottle` (a hook that is given the bottle drunk), `Butchery.filledBottle`, `BloodBottleItem.donor/donorId/taste/great`, and `WinterCold.addColdProof` (more than one reason the cold can't touch someone).
- Built; not played.

## 0.7.11 (2026-11-27): Rotting bodies bare bone in patches, not checks (#2294)

- Andy's clip: a rotting black bear's body looked broken, bone-white squares all over black fur and its legs striped
  like a ladder. Rot and bared bone (`Dressed.weather`) were painted in hard 3-pixel squares picked at random across
  the skin. They now come through in soft, ragged-edged patches (a smooth noise about 6 pixels across), each level of
  rot baring about its share, with a rim of raw dried flesh round the bone and a little grain in it. Same for a body
  a scavenger has eaten down to the bone.
- Built; not played.

## 0.7.12 (2026-11-27): Air combo throws mobs as ragdolls (#2300)

- `MobRagdolls.thrown(mob, vx, vy, vz)`: Jaymo's Powers' air combo knocks a mob limp (or takes one already limp) and throws the body at that speed, not cut to the knockback caps (a throw on purpose, as players' `LivingRagdolls.knock`), with a flick at the head (`THROWN_TUMBLE` 0.2) so it turns over in the air; its limp time starts again so it doesn't get up in mid-air. Does nothing with Ragdollified Reactions loaded.
- Built; not played.

## 0.7.13 (2026-11-27): Burning bodies no longer spread fire (#2315)

- A burning corpse no longer lights anything around it (Andy: "bodies that catch fire should no longer spread the flame. it gets far too rampant far too quickly and often burns loot"). It still burns down to bone and ash on its own and drops its worn gear in the ash. Fire from anything else spreads as it did (the faster fire from Kingdoms is untouched).
- `CorpseEntity`: `spreadFire`, `burnable`, `flammableBeside` and the saved `FiresLit` count removed.
- Built; not played.

## 0.7.14 (2026-11-27): longer wind for sprinting (#2322)

- **Sprint wind lasts longer**: a full wind bar now lasts 20 seconds of sprinting instead of about 13 (it still holds as
  much as your hunger bar is full, and refills at the same speed after the same one-second pause). Under adrenaline's
  burn a full bar now lasts about 12 seconds sprinting instead of 11.
- `Stamina.SPRINT_COST` 0.075 to 0.05 a tick.
- Built; not played.

## 0.7.15 (2026-11-28): Body rot clock shared for Kingdoms' flies (#2339)

- `CorpseEntity.decayTicks()`: how long a body has lain rotting (its saved rot clock), so Kingdoms' flies can wait 3 minutes of rot even across a reload.
- Built; not played.

## 0.7.16 (2026-11-28): heavy blows floor players far less (#2347)

- A heavy blow (`HeavyHits`) knocks a player limp only if it is a blast or it throws them back (the attacker's attack knockback, a Knockback or Punch weapon, a player's sprinting swing: `LivingRagdolls.knocksBack`), and then only one time in five (`PLAYER_FLOOR_CHANCE` 0.2), down 80%. Blows to the legs fell through Powers' LegFell. Hard landings and mobs' ragdolls are unchanged.
- Built; not played.

## 0.7.17 (2026-11-28): Players and NPCs floored less by heavy blows, leg shots and run-overs (#2346)

- Follows "heavy blows floor players far less" (Andy: "Players are knocked on the ground far too easily. lower that
  chance by 80% and require targeted hits to the legs, knockback or explosions", then "npcs can get the same
  resilience"):
- **NPCs and heavy blows** (`MobRagdolls`): a mob built like a person (its ragdoll is a humanoid's: villagers, MCA folk,
  illagers, zombies, skeletons...) is knocked limp by a heavy blow only as a player is: a blast, or a blow that knocks it
  back (`LivingRagdolls.knocksBack`), and then 20% of the time (`NPC_FLOOR_CHANCE`; was every heavy blow). Animals and
  other bodies, and hard landings, are unchanged.
- **Leg shots and blows on a broken leg** (a player's arrow or full swing low): a player or an NPC goes down to crawl
  20% of the time (`PERSON_DOWN_CHANCE`; was 100%); otherwise they only get the limp, with no fall thud. Animals still
  always go down.
- **Run over** by a boat, cart or ridden mob: floors a player 20% of the time (was 100%), one roll per run-over (not
  one per tick of contact; 1 s before the next roll).
- `MobRagdolls.humanoid`, client `LimpController` (`RUN_OVER_CHANCE`, `RUN_OVER_ROLL_TICKS`).
- Built; not played.

## 0.7.18 (2026-11-28): NPCs knocked down 1 in 2, players stay 1 in 5 (#2349)

- Andy: "players 1 in 5, npcs 1 in 2". NPCs (mobs built like a person) are now floored half the time by heavy blows
  (`MobRagdolls.NPC_FLOOR_CHANCE` 0.5, was 0.2) and leg-shot crawl (`LegShots.NPC_DOWN_CHANCE` 0.5, was 0.2). Players
  stay at 1 in 5 (`LivingRagdolls.PLAYER_FLOOR_CHANCE`, `LegShots.PLAYER_DOWN_CHANCE`, run-overs).
- Built; not played.

## 0.7.19 (2026-11-28): corpse limbs stay on body, visible drag arm, first person drag pose (#2360)

- **Carried/dragged quadrupeds**: legs now hang from their hip/shoulder pivots instead of floating loose. The `Limp.dangle` method now rotates legs relative to their initial pose (pointing down) rather than setting absolute rotations.
- **Third-person drag arm**: the player's arm(s) now visibly reach to and hold the dragged body's leg. `DragPose.of` falls back to the corpse's position when the ragdoll track isn't ready yet, so the arm appears immediately when dragging starts.
- **First-person drag pose**: added a drag pose in `FirstPersonHandsMixin` where the holding arm reaches down and back toward the body behind the player. Two-handed for large bodies.
- Not tested in game: first-person drag pose angles, two-handed drag visual, quadruped leg swing while carried/dragged.

## 0.7.20 (2026-11-29): Hunter's Road 4 - organs of the hags and the fog-wight (#2377)

- The mire hag gives a mire gall, the grave hag a grave tongue and the fog-wight a wight sac to the skinning knife (`data/jaymoskitchen/monster_organs/`).
- Built; not played.

## 0.7.21 (2026-11-29): Ashen bodies and scattered ash (#2386)

- **Burnout**: burned bodies now go ash-grey and shrink to 45% of their size, then stay where they fell instead of immediately turning to dust.
- **Scattering**: nearby creature movement, a natural gust, a direct shove, or a hit breaks an ashen body into separate mounds. Piles vary in depth with the body's size and scatter along the disturbance.
- **Gathering**: ash piles remain until collected. Shovels are the proper tool and gather one ash item per layer; punching a pile still turns it to dust without gathering it.
- Burn progress, shrinkage and the fully burned state survive saving and reloading; burned-out bodies no longer rot, reanimate, or catch fire again.
- Main classes: `CorpseEntity`, `Decay`, `CorpseRenderer`, and `AshPileBlock`.
- Built with Minecraft 26.3 sources; not played in game.

## 0.7.22 (2026-11-29): a scavenger chewing meat that was already gone no longer stops the server (#2393)

- **Crash fixed**: a zombie (or wolf, or any scavenger) eating meat off the ground stopped the server with "Item must be
  non-empty" when the meat it was chewing had been emptied but not yet removed (Deck, 2026-11-28 7:17 PM). The likely
  other eater is an Alex's Mobs animal, which takes the last piece and leaves the empty item lying until its next tick.
  Scavengers (`Scavengers.EatMeatGoal`) now drop meat with nothing left to it. Farm animals going for food on the ground
  (`EatGroundFoodGoal`) had the same gap and are covered too.
- Built; the crash wasn't reproduced in game and the fix wasn't played.

## 0.7.23 (2026-11-30): A body split head to toe keeps its half as a corpse (#2396)

- A body Jaymo's Powers split down the middle leaves a corpse of the half it kept: that side's arm and leg are gone, and
  Powers draws its head and trunk cut down the middle. Butchering, dragging and loot work as on any body missing an
  arm and a leg.
- Classes: `Corpses#missingParts` (reads Powers' `right_side` and `left_side` tags), `CorpseEntity` (`PART_RIGHT_SIDE`,
  `PART_LEFT_SIDE`).
- Built; not played.

## 0.7.24 (2026-11-30): A body split head to toe keeps its half as a corpse (#2398)

- A body Jaymo's Powers split down the middle leaves a corpse of the half it kept: that side's arm and leg are gone, and
  Powers draws its head and trunk cut down the middle. Butchering, dragging and loot work as on any body missing an
  arm and a leg.
- Classes: `Corpses#missingParts` (reads Powers' `right_side` and `left_side` tags), `CorpseEntity` (`PART_RIGHT_SIDE`,
  `PART_LEFT_SIDE`).
- Built; not played.

## 0.7.25 (2026-11-30): Guts a living body spills, seen only at Brutal (#2398)

- Jaymo's Powers can spill organs and ropes of gut from a living body cut through the trunk (`Gibs#livingGuts`, two of
  each for a man, more or fewer by size). Those pieces are marked Brutal (`Gib#brutal`, saved) and drawn only for a
  player whose Powers gore preset is Brutal (`GibRenderer#brutal`, reading Powers' setting by name).
- Built; not played.

## 0.7.26 (2026-11-30): A body split head to toe keeps its half as a corpse (#2400)

- A body Jaymo's Powers split down the middle leaves a corpse of the half it kept: that side's arm and leg are gone, and
  Powers draws its head and trunk cut down the middle. Butchering, dragging and loot work as on any body missing an
  arm and a leg.
- Classes: `Corpses#missingParts` (reads Powers' `right_side` and `left_side` tags), `CorpseEntity` (`PART_RIGHT_SIDE`,
  `PART_LEFT_SIDE`).
- Built; not played.

## 0.7.27 (2026-11-30): dead birds look dead, and aren't pocketed (#2404)

- **Alex's Mobs bodies** (a dead seagull sat up with its eyes open): Alex's Mobs draws its animals from its own boxes, so the
  ragdoll, loose parts and shut eyes never reached them. `AlexBodies` copies each model as the game's parts, poses the copy
  and puts the pose on Alex's boxes (`compat/alexsmobs/` mixins, skipped without the mod). All of its animals get it.
- **Birds lie on their side** (chickens and parrots too) instead of sitting upright (`RagdollPose`).
- **Birds are never picked up as an item**, chicks and hummingbirds included: new tag `jaymoskitchen:birds`. A small one is
  carried by the neck and can be butchered. A small bird's body from before becomes an animal's carcass.
- Built; not played.

## 0.7.28 (2026-11-30): Forest Fire dry-season mixin removed (#2412)

- Peterwolf's Forest Fire left the pack, so `ForestFireDryMixin` (its air drier in the tropics' dry season) and
  `Tropics.DRY_HUMIDITY` are gone. Vanilla fire still spreads faster in the dry season (`FireDryMixin`).
- Built; not played.

## 0.7.29 (2026-11-30): Hunter's Road 3: corpse-eaters eat the dead (#2428)

Kingdoms' grave-gnawers and bone-burrowers join the scavengers tag, so they go to the dead and eat them a limb at a time. A spined gnawer gives up its pack marrow to a skinning knife (`monster_organs/grave_gnawer_leader.json`). Data only, not played.

## 0.7.30 (2026-11-30): One stamina bar, and a thermometer that hides (#2433)

- The body heat thermometer fades out while you're comfortable. It comes back when you're hot or cold, when the air is taking you there, and while you hold a thermometer.
- **Sprint wind** is part of Powers' stamina bar when Powers is there (`Stamina.MERGED`); alone, Kitchen keeps its own. Adrenaline fills and burns that bar.
- The thirst row moved down into the feathers row's place.
- Built; not played.

## 0.7.31 (2026-11-30): mobs knocked back by a heavy blow ragdoll (#2439)

- `MobRagdolls#knockedBack`, for Jaymo's Powers' heavy blows: thrown limp, even one that has only just got up.
- Built; not played.

## 0.7.32 (2026-11-30): GeckoLib mobs' corpses lose the red death tint (#2436)

- **Corpses**: the new mobs (grave-gnawers, bloated dead and every other GeckoLib mob) leave a corpse in their own colours instead of tinted red. `CorpseRenderer`.
- Built; not played.

## 0.7.33 (2026-12-01): Ghouls leave bodies, and GeckoLib bodies' limbs follow the ragdoll (#2443)

- **Bodies**: the Graveyard's ghouls, revenants and corrupted illagers leave a corpse (their own death code went round ours). Tag `own_death`; `LivingEntityMixin`, `Corpses`.
- **Ragdoll**: GeckoLib mobs built like people go limp limb by limb, knocked down or dead, instead of stiff. `RagdollPose`, `GeoLimpMobMixin`.
- Built; not played.

## 0.7.34 (2026-12-01): Use (cook) opens the recipes, and the spit cooks everything it takes (#2447)

- Sneak + right-click, empty-handed (or Use in the box), at any lit station, board or worktop opens its recipes; the one
  picked is started by hand at the block. What lay there comes back first. A fire also says what is cooking on it
  (`HandsOn#menu`, `prepMenu`, `hintFire`). A refusal keeps its own reason.
- The spit gives every meat it takes cooked, by its campfire, smoking or smelting recipe (`SpitBlock#cooked`).
- Powers' fish (carp, pike and the rest) count as white or oily fish: on the spit, and in dishes that want cod or salmon.

Not tested in game.

## 0.7.35 (2026-12-01): Loot any body the same way; burnt bodies go flat instead of small (#2451)

- **Loot**: sneak + a tap of use, or a double tap, opens a body's loot screen every time, with arrows still in it and whatever is in hand (it still hands over a fish's or a machine's things at once). One tap still pulls an arrow, or loots once they're out; a hold still drags and sneak + hold still lifts. Two quick taps no longer read as a hold. Not on an animal's carcass, a body small enough to pocket, or one on fire or burnt out. `LootGesture`, `CorpseEntity.lootGesture`.
- A click with something in hand opens the loot screen too; it used to spill the pockets on the ground or take the gear a piece at a time.
- **Burnt bodies** flatten to 35% of their height and keep their length and width, instead of shrinking to 45% all over. One held, dragged, hung, pinned or in a cart isn't flattened. `CorpseRenderer`.
- Built; not played.

## 0.7.36 (2026-12-01): Reel n Creel's fish in the dishes (#2456)

- Powers' 44 new fish, raw and cooked, count as white or oily fish in every dish that takes one.
- Built; not played.

## 0.7.37 (2026-12-01): Ragdolls that weigh like bodies and don't pass through themselves (#2463)

- **Weight**: every ragdoll point has a mass (trunk heaviest, legs more than arms, hands light). Sticks and joints pulled straight move the light end more, so a flailing hand no longer hauls the trunk about and a body falls trunk first (`RagdollRig#mass`).
- **Limbs stay out of the body**: a humanoid's hands, feet and the middles of its limbs can't sink into its own trunk (they rest at its side or lie over its chest or back), and arms and legs can't pass through each other (`RagdollBody#limbs`). In the offline sim, bodies flung onto flat ground came to rest with a limb sunk through the trunk 90 times in 120 before, 0 now; limbs crossed through each other 52 in 120 before, 2 now.
- **Limbs stay out of blocks along their length**: the middles of limbs, the neck and the torso's rim are pushed out of blocks as the joints are, so a leg across a block's corner no longer sinks into it to the knee (`RagdollRig#edgeA`, `RagdollBody#edges`). On rubble: 7 in 120 before, 2 now.
- **Settling**: a point resting on the ground and barely sliding grips (no creeping down slopes or shivering), and limbs' swing about their joints is damped, so thrown bodies flop and come to rest instead of windmilling.
- **Lost parts weigh nothing and touch nothing**: a corpse's missing head, arms or legs (`CorpseEntity#missing`, also when cut off as it lies) no longer collide with the ground or walls or drag the body about (`RagdollBody#setLost`); a body with both legs gone doesn't keel over on them, it drops.
- New offline check `tools/ragdoll_sim/RagdollRealismCheck.java` (flung bodies on flat ground and rubble, legless/armless bodies); `RagdollSimCheck` still passes in full.
- Built; not played.

## 0.7.38 (2026-12-01): drag bodies by the nearest part (#2474)

- **Drag grip**: holding use on a body to drag it now takes it by whichever part is nearest your hand, not always the
  right leg. A person by an ankle, a wrist, a shoulder or the head (hair); an animal by a leg or the scruff; a snake by
  the tail or the head; anything else by a corner. A part you can't reach clearly past a block (a wall, the ground)
  counts 2 blocks further off, so a body with its legs in a corner is taken by the shoulders or the head instead. Parts
  the body has lost are never picked (a headless body isn't dragged by the hair, a legless one not by the ankle).
- The hold bar names the part ("Taking hold of the head", "a shoulder", "an arm", "a leg", "the scruff", "the tail").
- The chosen point is synced to clients (`CorpseEntity.GRIP`), so the client drag sim (`DragSim`) and the dragger's arm
  pose (`DragPose`) hold the same part. `CorpseEntity.gripPoints`, `nearestGrip`, `gripName`; the old fixed grip is
  `defaultGrip` (used until the grip arrives).
- Downed (living) people are unchanged: Jaymo's Powers already drags them by the shoulder.
- Built in the cloud; not played.

## 0.7.39 (2026-12-01): Throw a dragged body, set a body down where you point (#2478)

- Andy (2026-12-01): "I'd also like a way to throw bodies from a drag, or at least dropping them where your cursor is."
- **Dragging a body:** sneak + right-click heaves it along your look (`CorpseEntity.heaveFromDrag`: the carried throw's
  reach, 0.8 of it since it's swung from one end; smaller bodies and more brawn go further). A plain right-click on a
  block swings it over and lets go so it lands on that spot (`swingTo`). A click at the air still just lets go; butcher
  blocks, the great spit and meat hooks work as before.
- **Carrying a body:** a plain right-click on a block now sets it down on that spot with a short lob (`setDownAt`)
  instead of dropping it at your feet. A click at the air still drops it; sneak still throws; butcher blocks, campfires,
  the great spit, hooks, horses and butchers work as before.
- The spot is where the crosshair meets the block (its top, or just off the side clicked), checked on the server to be
  within your reach. `Payloads.DropCarried` carries it. The "Dragging it" line says the new controls.
- Built (Kitchen compileJava + client); not played. Dragged downed people (Jaymo's Powers' carry) are unchanged: sneak +
  right-click still lifts them.

## 0.7.40 (2026-12-01): Bodies stay where they lie; a dead villager's made arm, scouter or wooden limb can be taken off it (#2482)

- **No more drifting bodies** (Andy, "the dead body was drifting"): someone walking up to a body, standing over it or stepping across it to loot it no longer shoves it along. A walker kicks a body only at a sprint or faster, or coming down on it hard, never while sneaking, and never the one dragging or carrying it. Carts, boats and galloping horses still kick bodies as before (`LevelRagdollWorld.stepsOver`).
- **The Frostborn's work on the loot screen** (Andy, "no loot menu for the corpse, so i couldnt extract the cybernetic arm"): a dead villager's made arm or leg, scouter, or a smith's iron or wooden limb (Kingdoms' FrostTech) was only drawn, never an item on the body, so a body with nothing else on it read as bare and a tap said "Nothing left on it". Now the body counts it, the loot screen opens, and each piece sits in its own slot after the harness (titled "Fitted", or "Harness, fitted"). A made limb comes off as a Rig arm or leg, a smith's as an iron or wooden one, the scouter as a scouter. Taken, the body is drawn without it (`CorpseFitted`, `CorpseEntity.fittedPieces/takeFitted`, `CorpseLoot`, `CorpseLootMenu.fitted`).
- Built; not played.

## 0.7.41 (2026-12-01): Hunter's Road 5: a warrior imp's gizzard (#2484)

- A grown imp warrior (Kingdoms' burrow-imp warrior) now gives the imp gizzard to a butcher's knife (`monster_organs/burrow_imp_warrior.json`), the stuff of the faster-mount monster brew. The troll's liver entry was already there.
- Data only; not played.

## 0.7.42 (2026-12-01): The dead get the same body controls as the downed: lift from a drag, tap for the body menu (#2488)

- Andy (2026-12-01): "make it consistent and also the interact window with all the options".
- **Sneak + right-click while dragging a corpse now lifts it into your arms**, like a dragged downed person
  (`CorpseEntity.liftFromDrag`). Too heavy or too big to lift says so and you keep dragging. Throwing moved to the menu.
- **A tap of use on a lying corpse opens Jaymo's Powers' body menu** by the crosshair (`CorpseMenu`, through the
  `jaymos:body_menu_things` / `jaymos:body_menu_thing_kinds` shares) with what fits: Pull the arrow, Search / Take the
  bone, Drag, Lift. Tapping the body you're dragging gives Lift, Throw (the old sneak heave) and Let go. Holding use
  still starts the drag at once; a click on a block while dragging still swings it to that spot.
- Pocket-sized bodies keep the old tap. Without Jaymo's Powers the tap works as before (`CorpseEntity.tapMenu`).
- Carried bodies can't be pointed at, so they keep the click controls (block = set down there, air = drop, sneak = throw).
- Built (Kitchen compileJava + client); not played.

## 0.7.43 (2026-12-01): Hunter's Road 8, part A (#2492)

- Powers' bone saw counts as a butchering tool, a cleaver and a gutting blade (tags only, optional when Powers is absent).
- Built; not played.

## 0.7.44 (2026-12-01): body menu: roll a dead body over (#2497)

- The dead body's menu has **Roll <name> over** for a body lying loose (not sat against a wall, keeling over or tied
  down on a table): it's turned about its length, the far side coming up and over toward you, over 8 ticks, kept on the
  ground, then flops onto its other side. To see who it is.
- `CorpseEntity.rollable/rollStep`, `CorpseMenu` row `jaymoskitchen:roll_over`.
- Built in the cloud; not played.

## 0.7.45 (2026-12-01): big bodies eaten from the belly (#2541)

- Andy (2026-12-01): "the larger dinos should get their insides eaten instead of the limbs, as they are much smaller and less of a target for the hungry".
- New entity tag `jaymoskitchen:guts_first`: every scavenger tears such a body open at the belly first, and once its guts are out it's picked over and left lying. Only a horde or a blood moon goes on to finish it (`CorpseEntity.gutsFirst`, used by `nextPart` and `pickedOver`). Empty in Kitchen; Jaymo's Powers fills it.
- Built; not played.

## 0.7.46 (2026-12-01): rolled animals turn over along their length; ragdoll limbs for other models (#2542)

- **Rolling an animal over** (body menu "Roll over"): a dead sheep, cow, horse, raptor or bird now turns over its back
  along its length and lands on its other side. It used to turn its physics body, which under the drawn side-lying pose
  often sat up on its rump or lay on its back, so a sheep flipped end over end and stood on its head for a few seconds
  before dropping back on the same side. Now the roll is drawn from how the body lies (ClientRagdolls.Track.spin,
  RagdollPose.of's spin), and at the end the physics is laid down on the new side, still (CorpseEntity.rollSide,
  RagdollBody.lying with a chosen side). A synced roll count (CorpseEntity ROLLS, saved as "Rolls") tells everyone.
- Which side an animal is drawn lying on, when its physics lies on its back or belly, is now fixed per body and flips
  with each roll (RagdollRig.sideUp/tie), not a coin toss on every jostle; the server picks the same side.
- RagdollPose.limbDirection and lying() hand a body's leg and head directions to models that aren't the game's (Jaymo's
  Powers' dinosaurs). All ten dinosaurs are tagged ragdoll_quadruped.
- Corpse paint (rot, bare bone, char, frost, roast, skinned hide) can now be put on a skin drawn without the game's
  model parts (Dressed.texture(state, texture)); a belly cut and gutted ribs still need a model's trunk and aren't.
- Gib chunks can come from a body's own renderer when it has no model parts to cut (GibRenderer.Chunk and
  CHUNK_SOURCES); Jaymo's Powers' dinosaurs use it.
- Built; not played.

## 0.7.47 (2026-12-01): grappled mobs hang limp from the holder's hands (#2540)

- MobRagdolls.grip / letGo: Jaymo's Powers' grapple holds a mob limp by its two top torso corners (a person's shoulders) or one hand by the scruff; it doesn't get up while held, and drops and lies a while when let go. RagdollBody.gripOne.
- **A corpse in your arms throws like everything else in your hands**: sneak + hold right click, let go (it was a sneak click). A bar shows the wind-up; under 0.25 s nothing is thrown, then 45% of the old throw rising to all of it at 1 s. Payloads.TossHold, CorpseEntity.tossHold, client corpse.TossHoldClient.
- **A grappled player hangs limp from the hands too** (Andy: "yes do it, their legs and arms should flail as they struggle out"): LivingRagdolls.addGrip gives another mod's hands on a limp player, asked on their client; LimpController pins the body's shoulders (or neck) to them, the arms and legs writhing and kicking out at each heave (LivingRagdolls.flail, RagdollBody.kick). Let go with a throw's fling (LivingRagdolls.knock), the body flies and lies as any knock leaves it; let go without one (broken free), they get straight up.
- Built (compiles); not played.

## 0.7.48 (2026-12-02): Visceral picks: bodies pile and float face down, shots pin bodies to walls, death throes, legless crawl, Take all (#2550)

- Andy's Visceral picks (second pass), Kitchen side:
  - **Bodies pile up**: a corpse lies on the bodies under it (their ragdoll points are solid to it) instead of sinking through them; the body underneath doesn't feel the one on top, so they never shove each other about (`LevelRagdollWorld.bodiesUnder`).
  - **Bodies float face down**: a person's body in water floats with its trunk high and its arms, legs and head hanging under, and rolls over until its chest faces the bottom (`RagdollBody.floating`; ragdoll_sim checks 8 bodies, face up and face down, all end face down).
  - **A shot pins the body to a wall**: an arrow, bolt or thrown spear (anything flying as an arrow) of at least 7 damage that kills something standing with a wall within 1.2 blocks behind it nails the corpse to that wall, as the Archer's pins do, until someone pulls it down (`WallPins`). Not players.
  - **Death throes**: a person dying on their feet staggers about half a block along the killing blow, a step on each foot, before going over, then twitches two to five times once down (`KeelOver`, `CorpseRagdoll.twitch`).
  - **A mob that loses a leg crawls on**: a mob built like a person with a leg cut off stays down crawling on its arms for as long as it lives (`LegShots.legless`).
  - **Take all**: a body's loot screen has a Take all button that moves everything that can be taken into your inventory (`CorpseLootMenu.TAKE_ALL`). No chat line about where your body lies (Andy's note).
  - **Shoulder to hip**: a corpse cut from shoulder to hip keeps that cut (`Corpses.missingParts`, `CorpseEntity.PART_RIGHT_DIAGONAL`), and can't be dragged by the shoulder that went.
- Built; not played.

## 0.7.49 (2026-12-02): Bodies bled out through their stumps go pale (#2592)

- `CorpseEntity.pale(int)`: raises a body's grey wash (Wear GREY) to at least that level, never lowering it, for Jaymo's
  Powers' arterial spurts from cut-off parts (a body that has bled out looks pale, and stays so).
- Built; not played.

## 0.7.50 (2026-12-02): grave-gnawer ragdolls lie flat (#2622)

- **Hunched GeckoLib bodies ragdoll properly** (Andy: "Grave gnawers dont ragdoll correctly"): a dead or limp grave-gnawer kept its modelled hunch on the ground, chest and head sitting up off it and arms reared into the air, because GeckoLib adds whatever we set to the turn each bone is modelled with. Now the limbs are set outright (`RagdollPose.geo`), everything they hang from is straightened (pitch and roll taken out, animation stilled), and a deep-chested body is shifted so its spine runs where the ragdoll's does instead of sinking its back into the ground (`GeoStraighten`). The same stoop came off the gnawer leader, river drowned, mire hag, grave hag, grave brute, fog-wight and bloated dead; upright GeckoLib people are unchanged apart from limbs no longer carrying their modelled angle on top of the physics'.
- **Four-legged GeckoLib bodies** (the bone-burrowers) now have their legs and head follow the ragdoll too, lying on their side with legs out as a dead animal's do, instead of lying stiff in their standing pose. Only models with four legs by name (`right_arm`/`left_arm` or `*_front_leg`, `right_leg`/`left_leg` or `*_hind_leg`); others lie as before.
- Built; not played.

## 0.7.51 (2026-12-02): Mythos k7 - olives, olive oil, the amphora, marble, wine courage (#2620)

- **Olive tree** (plains, sunflower plains, meadow and savanna, wild here and there): log, planks, stairs, slab, fence, gate, leaves and sapling. Wild leaves set olives in summer, ripen in autumn and drop the ripe ones over winter and spring (now and then a fallen olive roots a sapling nearby); in a world without seasons they just cycle. Use a fruiting branch with an empty hand to pick: green olives give 1, ripe 2. Leaves you place yourself never bear.
- **Amphora** (five bricks in a jar shape): set it on the ground and put olives in one at a time (up to 8), seal it with a clay ball, and set it over a lit campfire, furnace, fire, magma or lava: after a minute the olives are fired to oil (4 bottles' worth). Break the seal by sneaking with an empty hand; draw oil out with glass bottles. It also holds up to 4 bottles of olive oil or wine (grape, berry, black; the wine keeps its year). Picked up, it keeps what is in it, sealed or not.
- **Olive oil**: hold it with food in your other hand and use it to marinate up to 8 of that food: +2 hunger and half again the saturation each (the tooltip says "Marinated"). The bottle comes back. Jaymo's Kingdoms lanterns and oil lamps burn it.
- **Marble**: marble (in the ground under plains, meadows, savannas, windswept hills and badlands, or smelted from calcite), marble bricks, marble pillar, smooth marble (smelted marble) and gold-veined marble (8 smooth marble round a gold ingot). Stonecutter recipes too.
- **Wine courage** (Mythos & Mortals' idea, our own code): any wine gives a minute of **Boldness** with its drunkenness. While it lasts nothing frightens you (Jaymo's Kingdoms' fear).
- Classes: `olive/Olives`, `OliveLeavesBlock`, `OliveOilItem`, `AmphoraBlock`, `AmphoraEntity`, `Marble`; `brewing/Boldness`; client `olive/OliveTooltips`. Art from vanilla pixels (`tools/gen_olive_marble.py`).
- Built; not played. Not seen in game: the textures, the tree's shape, the marble veins, the jar's tooltip.

## 0.7.52 (2026-12-02): weighty get-ups - heavy staged rise off the ground (#2629)

- **Getting up has weight** (Andy: "this is the kind of get up animation i want, these enemies have real weight to their animation"): a mob, NPC or player knocked limp no longer pops straight up when the ragdoll settles. On its back it strains onto its side and flops over onto its belly; then it plants its hands and pushes up, sags under its own weight and heaves again, drags its knees under onto all fours, brings one foot forward onto a knee with a hand on it and its head hung, gathers itself, leans over the knee and heaves up onto its feet, rocks back past upright and staggers a step either side before it has its balance (about 2.3 s face down, 3 s from its back). A zombie's arms come up into its reach as it finds its feet. Animals and other bodies rock, then scramble over off their side and wobble (1.2 s).
- While it rises a mob has no mind (no walking, no attacks); a player can't steer, swing or use anything, and in first person the view rides up with their head. A heavy blow can still put it straight back down. GeckoLib mobs rise as a whole body.
- Jaymo's Powers hands its own get-ups over to this: a downed mob or NPC coming round (or a player revived), and anyone tripped or swept.
- `ragdoll/GetUp` (synced `getting_up` attachment, the hold, `start(body, faceUp, headYaw)` for Powers by reflection), client `ragdoll/RisePose` (body about the hips, limbs, first-person eye); hooks in MobRagdolls.getUp, LivingRagdolls (limp player let up), LimpController.finish (starts at once on the player's own client), LimpMobAiMixin, LimpInputMixin, MinecraftLimpMixin, MinecraftUseMixin, LivingEntityRendererMixin, RagdollAvatarRendererMixin, GeoLimpMobMixin, RagdollModelMixin, RagdollHeadCamMixin.
- Built; not played. Pose keys were checked numerically for a player-sized body (hands and feet on the ground, not in it); bodies built very differently from a person may sink or float a little mid-rise.

## 0.7.53 (2026-12-02): Soap comes out as separate bars (#2633)

- A bar of soap wears down, so it never stacks: boiling tallow and lye made one over-full stack of two, and the cooking-pot recipe asked for two in one slot ("stack size of 2 was larger than maximum: 1", JEI couldn't show it). The boil now hands over two separate bars (`tanning/Soapmaking`); the cooking pot in the grid makes one bar.
- Built; not played.

## 0.7.54 (2026-12-03): GeckoLib ragdolls no longer crash the game (#2638)

- **Crash fixed** (Andy's crash 2026-12-02 19:54, `StackOverflowError` in `GeoBone.hashCode`): a GeckoLib body going limp (a grave-gnawer, hag, drowned and the like) could crash the game, because the straightening added for hunched bodies kept its bones in a `HashSet`, and GeckoLib's own `GeoBone.hashCode` hashes a bone's parent and children, which hash it back without end. `GeoStraighten.spine` now keeps them by identity.
- Built; not played.

## 0.7.55 (2026-12-03): Cooking fires no longer heal anyone mid-fight (#2640)

- **Cook-fire comfort waits for the fight to end** (Andy's clip 2026-12-02 20:33, picked on the card): a fire with food cooking gave Regeneration to everyone within 5 blocks every 2.5 s, even while they were being beaten in an enemy camp, so three hearts kept filling back up between blows. Now anyone struck by something, or who struck something, in the last 10 s gets nothing from it; the comfort comes back once things are quiet. `CookfireComfort.fighting`.
- Built (Kitchen compiles); not played.

## 0.7.56 (2026-12-03): gibs: torn chunks in the body's own skin, a real tumble (#2679)

- **Chunks are torn, not shrunk**: a blown-apart body's chunks used to be a whole box of its model (an arm, a head) squeezed into a toy of itself. Now each is torn out of one box at its true size: thin sides stay whole, a long side is cut to a third to two thirds of its length (3 to 8 pixels), with the body's skin on the outside and raw meat in its blood's colour where it was torn (a golem's or skeleton's shows its skin there instead).
- **Every chunk wears the body's real skin**: Andy's clip had an old dead zombie burst with one small piece in the game's plain zombie skin. A chunk (and a scrap of a creature's skin) now asks the body's own renderer what it actually draws the body with, the first time it's drawn, so anything that dresses a body as it's drawn (the old dead's skins, resource-pack random skins) carries over; the texture its renderer names is only the fallback.
- **Tumble**: pieces spin end over end across the way they were thrown, each its own way (small ones faster), slowing in the air; a hard piece (bone, ice, sweets) is kicked back into a spin when it bounces, a soft one slaps down squashed and springs back. On the ground they roll over onto the broad side they're nearest and never stay standing on end; they sit on their lowest corner as they turn, so nothing sinks into the ground mid-tumble. Squashed-flat pieces slide along lying down.
- **Blood**: chunks, organs, gut and brain drip their body's blood as they fly and spatter a little where they slap down (Powers' blood flecks; none with blood off, streamer safe on, or Brutal-only guts for other presets).
- Classes: `client/corpse/GibRenderer` (slabs, drawn skin, tumble drawing), new `client/corpse/DrawnAs`, `corpse/Gib` (tumble, squash, drips), `corpse/Gibs` (chunks carry their blood), `KitchenBlood.fleck`.
- Built; not played.

## 0.7.57 (2026-12-03): bodies: every kind lies on the others, not through them (#2683)

- Andy (2026-12-03): "dead bodies still seem to be clipping, can they ALL have collision?" Before, only corpses heaped on other corpses. Now every ragdoll (corpses, mobs knocked limp, limp players on their own client, a body being dragged) lies on every other ragdoll under it, and on anyone downed lying on the ground (Jaymo's Powers), who is solid as four low boxes along their length (`LevelRagdollWorld`).
- Which body lies under is now decided by where the two bodies' middles are, not where their entities stand: a body draped over another used to count as level with it, and the older one sank through the newer. Within 0.08 blocks, the one made first lies under, as before.
- Gibs and spider legs come down on bodies lying under them and rest there, instead of falling through to the ground (`LevelRagdollWorld.bodyTop`, also used by Jaymo's Powers' severed limbs).
- Walkers still step over bodies (the drifting fix of 2026-12-01); a body isn't a wall. A client doesn't know who is downed, so a limp player's own body doesn't lie on the downed (the server's bodies do).
- Built; not played.

## 0.7.58 (2026-12-03): mutant zombies blown apart or beheaded stay down (#2688)

- **No getting up headless**: a mutant zombie lies down when it dies and gets back up on a spare life. Blown apart, or with its head (or a half of itself) gone, it now stays down for good on the spot. It bursts into chunks there, or leaves a body like any other mob, with its loot and the kill credited as at its last death. Before, its own death never reached the point where a body is left, so it was never blown apart, and it would have got up again headless.
- Classes: `corpse/Corpses` (new `gets_up` tag, `downForGood`), `mixin/LivingEntityMixin` (the game's own death dealt past the mutant's).
- Built; not played.

## 0.7.59 (2026-12-03): dead bodies block the way (#2695)

- **Bodies block paths** (Andy: "they should be able to block paths, giving dragging bodies more of a reason"): a dead body lying on the ground is solid to the living, each part of it as solid as it lies. A lone body is stepped up onto and crossed at half pace. A heap (one body lying on another) or a big body (a horse, a bear: 1.2 blocks wide or more standing) can't be stepped up at all; it has to be jumped, or vaulted with Jaymo's Powers' parkour vault, like a fence. Small bodies (chickens, rabbits, cats) are walked over as before. Whoever is dragging a body isn't stopped by it. Bodies carried, slung, pinned to a wall or on a meat hook don't block, and neither do the downed or the knocked limp.
- **Mobs walk round them**: the ground a body lies on counts as a danger to a walking mob's path, so mobs and villagers go round bodies and only cross one when there's no other way (guards still go to bodies to clear them).
- Players are stopped by their own game (the server takes where they say they are), so the server never sets them back over a body it knows slightly differently.
- Classes: `ragdoll/BodyBlocks` (new: the bodies' boxes, step limit, pace, `vaultable` for Powers' vault, the server's map of body ground for paths), `ragdoll/BodyWalker` (new), `mixin/EntityBodyBlockMixin` (new: `Entity.collide` and `move`), `mixin/WalkNodeBodyMixin` (new), `ragdoll/LevelRagdollWorld` (`downed` opened to the package).
- Built; not played.

## 0.7.60 (2026-12-03): menu declutter, wave 1 - the new hover box (#2699)

- **The hover box** (Andy's menu picks, 2026-12-03): every hover box on a Kitchen screen takes the pack's dark panel with a bronze stripe (`textures/gui/sprites/tooltip/hover_*`), shows after the mouse rests a quarter of a second, and can carry a bold title (`KitchenUi.hover`, `KitchenUi.hoverLocked`; shared with Powers and Kingdoms through `tools/ui_style.py`). The Kitchen's own screens are decluttered in wave 2.
- Built; not played.

## 0.7.61 (2026-12-03): menu declutter, wave 2 - cooking and prep (#2702)

- **Cooking station**: the detail box under the dish list is gone, so the list shows nine dishes. A dish's hover box says how it's cooked, what a perfect one gives (green) and what's missing (red); an ingredient icon shows the item's own tooltip; the station's hint is the hover box over its header.
- **Prep table**: the three how-to lines, the oil hint and "the bowl is kept" moved into the hover box of one "How it goes" row; the ingredient wells show their items' tooltips; the roll-or-press choice is the header's box.
- Kept on purpose: the rolling mini-game keeps its step hint on screen, since the mouse is busy while it runs.
- Built; not played.

## 0.7.62 (2026-12-03): menu declutter, wave 4 - the butcher and shorter item tooltips (#2707)

- **Item tooltips**: our items' long tooltip lines (over 40 letters) wait behind Shift, with a dim "Hold Shift for more" line; names and short lines stay (`KitchenUi.foldTooltip`). Only Kitchen's own items.
- **Butcher**: what he says about himself is the hover box over his name and skill; the panel is shorter.
- Kept on purpose: the cooking result's write-up (shown once, after a dish), the corpse cut list.
- Built; not played.

## 0.7.63 (2026-12-04): the kitchen knives swing as daggers (#2743)

- The flint, copper, iron, golden, diamond and netherite knives and the foraging knife swing as Better Combat daggers instead of the bare vanilla arm (Andy: "tag everything with their applicable animated weapon type").
- Built; not played.

## 0.7.64 (2026-12-04): Water quality: fewer parasites, and foul water you can see (#2758)

- **One roll per drink**: a parasite is rolled once when you start drinking, not on every sip. Sipping again from the same kind of water within 30 s (up to 2 min in all) is the same drink. A stream fill-up used to be about 9 in 10; it is now that stream's chance once.
- **The water decides the chance** (`WaterQuality`): mountain or high (y > 100) running water 2%, rivers and streams 6%, the sea 8%, lakes 10%, ponds 20%, swamps 35%, and any water within 16 blocks of rot (a corpse dead 3 min, offal, fresh manure, a blood grate) 35%. Biome tags `jaymoskitchen:foul_water`, `clear_water`, `sea_water`.
- Halved in winter (not in the Tropics), halved while garlic guards you (other mods call `WaterQuality.guard`), and scaled by other mods (`setScale`; Kingdoms scales it by world tier).
- **Carried water remembers where it came from**: bottles, waterskins and water bowls keep the chance of the water they were filled from (`jaymoskitchen:water_chance`); water with no source (presses, casks, old bottles) counts as a pond. Cactus water is unchanged.
- **Signs on the water** (`WaterSigns`, client): foul water shows flecks of scum and, out of winter, little clouds of midges; clear running water glints in the sun. Lakes and the sea show nothing.
- `Thirst.FOUL_DRANK`: other mods hear when a player starts drinking foul water.
- The parasite itself is unchanged. Built; not played.

## 0.7.65 (2026-12-04): body dragging - quicker hold, charged right-click heave, sneak-tap arrows and bones (#2772)

- **Taking hold of a corpse** (Andy: "a [right] click hold for .8s starts the drag, the bar should reflect that much quicker speed"): an empty hand's right-click held on a body lying loose takes hold at 0.8 s (`CorpseEntity.DRAG_HOLD_TICKS` 16): dragged by the nearest part, or a small one taken up by the neck. The bar fills evenly from the press and is full the moment it's taken (it used to start after the tap and grab early); a press let go doesn't run on into a grab in the grace after it. A tap is still the search (or the body menu with Jaymo's Powers); sneak + hold still lifts; solid iron still won't budge, said once it's plainly a hold.
- **Right-click held while dragging charges a heave** (`CorpseEntity.heaveHold`, `heaveAhead`, `Payloads.HeaveDragged(down)`, `HeaveHoldClient`), replacing the swing-to-the-block: a "Heaving it" bar fills over 0.8 s, and let go it lands along your look, a little higher looking up, a quarter of the way for a tap up to the whole reach fully charged: about 4 blocks for something small, 2.5 for a person, down to 0.5 for the heaviest you can drag; brawn adds up to +50%; half as far in water; costs wind by weight and charge (`Stamina.spend`, Powers' feathers when it's there), half as far when out of it. A click on a Butcher Block, the great spit or a Meat Hook still heaves a carcass up onto it; a tap on the body itself still opens the menu.
- **Sneak + right-click while dragging** takes it up into your arms, and the rest of that press does nothing (no run-on into a throw).
- **Left click while dragging lets go** where it is (`DragLetGoClient`, `DragLetGoAttackMixin`: no blow while dragging).
- **Sneak + right-click tap on a body pulls an arrow out first, then a skeleton's bones one a tap, and loots anything else** (Andy: "sneak right click tap should pull arrows and bone"; `CorpseEntity.sneakTap`, `LootBody(entity, sneak)`). A double tap still loots.
- Built; not played.

## 0.7.66 (2026-12-05): Closed eyes on illager corpses and the Unburied (#2781)

- **Corpse eyes**: extended `ClosedEyes` head-face vertical scan to cover `8x10` illager and villager eye rows (`y = 14`) as well as `8x8` heads, and paired small white sclera pixels with adjacent coloured/medium-dark pupils (including pupils directly under dark eyebrows) so dead illagers on the ground and on the Unburied all keep their eyes shut without altering eyebrows (`ClosedEyes`).
- Built and verified against vanilla and Kingdoms illager textures; not played.

## 0.7.67 (2026-12-05): unconscious knockout ragdoll hold for mobs (#2792)

- **Knockout ragdoll hold**: `MobRagdolls.knockOut(Mob, Vec3)` floors an NPC away from a knockout blow and holds the physics ragdoll limp for as long as the mob carries `jaymospowers_knocked_out` (releasing if carried, in water, or finished, and standing up naturally once the tag is cleared).
- Compiled cleanly; not played in a live client/server run.

## 0.7.68 (2026-12-05): Reliable ragdoll grabs and get-up grip handling (#2794)

- **Ragdoll grip reliability** (`ragdoll/MobRagdolls`): allow `MobRagdolls.grip` to seize a mob immediately even during its post-get-up cooldown (`READY_AT`), wake and dampen an already-ragdolling mob's residual slide while pulling it cleanly into the grappler's hands, and keep gripped ragdolls from expiring or detaching mid-hold.

## 0.7.69 (2026-12-06): the new deep beasts leave carcasses (#2797)

- The Deep Wretch, Skitter, Horncrest and Matriarch (Kingdoms' new kaiju) are in the big and giant carcass tags, so they
  leave carcasses to butcher like the other deep beasts.
- Built; not played.

## 0.7.70 (2026-12-06): Auto HUD hides Kitchen's HUD too (#2840)

- **Auto HUD hides everything**: Auto HUD now fades Kitchen's own HUD pieces (the thirst drops and the rest) with the vanilla bar each one sits by, and they come back with it (`client/compat/AutoHudLayers`, its `autohud` entrypoint).
- Built. Not played: hasn't been seen in game.

## 0.7.71 (2026-12-06): Joining a world no longer crashes with Auto HUD (#2859)

- **Joining works again**: joining a server or world with Auto HUD on no longer ends in "Connection Lost: Network Protocol Error" and then a game crash. Kitchen no longer names itself through Auto HUD's `autohud` entrypoint (`client/compat/AutoHudLayers` removed). A mod named there must register its own Auto HUD elements, so Auto HUD skipped our HUD layers, and a vanilla bar whose last attached layer was ours got a parent that didn't exist (NPE in `HudElements.init` on world load). Without the entrypoint Auto HUD treats our layers as it did before: each one fades with the vanilla bar it is attached to.
- Built. Not played: the join hasn't been tried in game yet.

## 0.7.72 (2026-12-07): drag slowness by body size and strength (#2841)

- **Corpse dragging (`Hauling`, `CorpseEntity`)**: dragging a body now slows you according to how much larger the body's standing volume is than yours (`DRAG_FREE_RATIO`, `DRAG_RATIO_STEP`, `DRAG_SLOWNESS_MAX`), instead of a flat Slowness IV. Bodies no larger than you add no Slowness; larger carcasses slow you more, with each point of brawn (Strength, size, Might, Packhorse, Lend a Hand, Z Fighter) taking a level off as before.
- Built; not played.

## 0.7.73 (2026-12-07): owls scavenge bodies (#2881)

- **Owls** (barn owl, ambient owl) join the scavengers: they eat at bodies, a limb at a time, as the others do (`scavengers` tag).
- Built; not played.

## 0.7.74 (2026-12-07): Reactor Implant - cut it out in the search screen (#2887)

- Andy: "they should have an option for removal along side arms legs and head in the corpse search screen". A body with Jaymo's Powers' Reactor Implant still in it lists **Reactor Implant** in the cut list, under the head, arms and legs, on any body, a player's too. Pick it, then hold use on the body with a blade or an axe, as for a part; the implant comes out into your pack. If the owner already had it taken out elsewhere, the socket is empty.
- Classes: `corpse/CorpseEntity` (`PART_REACTOR`, `reactorIn`, `cutReactor`), `corpse/CorpseLootMenu` (`CUT_REACTOR`, a synced `reactor` slot, `canCut`), client `CorpseLootScreen`, lang. Powers answers through the object share (`jaymospowers:reactor_in`, `jaymospowers:reactor_out`).
- Built; not played.

## 0.7.75 (2026-12-08): corpses of Fresh Animations' mobs no longer fall apart (#2906)

- **The bug** (Andy: "a few models are broken like the iron golem and wolf"): a dead wolf (or golem, or any mob Fresh Animations rebuilds) was ragdolled by vanilla's part names. On Fresh Animations' rig those are handles: the wolf's head, mane and tail hang off `body`, and the golem's `right_leg` carries both legs. So the corpse was drawn in twisted pieces.
- **Fix**: `PackRig` (asks Entity Model Features by reflection, once) tells a non-humanoid model a resource pack rebuilt. On one, the limb passes (`RagdollPose`, `Flop`, `Limp`, `RisePose`, `CrawlPose`) leave its parts alone. The body is still laid where its ragdoll lies (the corpse's pose stack). Fresh Animations draws the limbs, and Powers no longer pauses it for such a body.
- Player corpses, humanoid mobs and vanilla-shaped models ragdoll as before.
- Built; not played.

## 0.7.76 (2026-12-08): thirst from bad water, rare parasites, shivering and frostbite (#2916)

- **Thirst (new effect)**: a drink of pond, swamp or foul water gives 45 s of Thirst, of sea water 30 s; clearer water never does. Sips of the same water in a row are one drink. More bad water adds to what's left, up to 2 minutes. While it lasts you lose a point of water every 10 s (the water bar's Hunger), so a dirty bottle still leaves you a little ahead. It wears off, or a drink of clean water (boiled, filtered, rain, a clean skin or rain barrel) ends it at once. The water drops go murky while it lasts, it has its own icon, and now and then you give a dry cough anyone near hears. Iron Stomach never gets it; fire drinkers and the unthirsting don't drink water. (`ThirstEffect`, `Thirst.quench`)
- **Parasites are rare**: every water's chance is cut to a quarter when rolled (`WaterQuality.RARITY`): mountain 0.5%, running 1.5%, sea 2%, lake 2.5%, pond 5%, swamp and foul about 9%; winter, garlic and world tiers still apply. Bitter cactus water likewise (about 9%). The kinds keep their own numbers for the scum, glints and townsfolk warnings. The parasite itself is unchanged.
- **Shivering**: chilly you shiver lightly, freezing hard (`Shivering`, synced to everyone). Your view twitches in short bursts (3 to 5 tiny in-and-out twitches, then a 1-3 s pause, bigger and more often the colder) and trembles side to side while a burst runs (`ShiverView`, `ShiverFovMixin`, `ShiverCameraMixin`; the twitch follows the FOV Effects slider, the tremble the Distortion Effects slider). Everyone sees your arms draw in and tremble and your shoulders quiver (`ShiverPose`), and in a hard shiver your teeth chatter.
- **Frostbite**: 10 s into a hard shiver, half a heart every 6 s, quickening to every 3 s at the deepest cold. It keeps hurting a downed body, so someone has to carry you in. The count starts again only after 5 s out of the hard shiver. Replaces the old frostbite (25 s at -85, every 4 s, never while downed). The frosted screen and slowness at freezing stay.
- New sounds `climate.dry_cough` and `climate.chatter`, synthesized by `tools/gen_cold_thirst_sounds.py`.
- Built; not played.

## 0.7.77 (2026-12-08): more ways to water: springs, snow, rain, groundwater, plants, catcher, dew cloth, sun still, sea salt, bladder flask, clay jug (#2917)

- **Snow**: a bottle, bowl or waterskin used on snow fills with clean, cold snowmelt; each fill takes a layer (a snow block turns into layers). Snow or ice dropped into a cauldron over heat melts into a level of water, which bottles draw clean as from any boiled cauldron.
- **Rain**: out in the rain, hold use with an empty bottle or bowl, or a waterskin that isn't full, pointed up: a bottle (or a sip) every 10 s of holding. Rain through soot fills it dirty.
- **Groundwater**: water at least 8 blocks under the surface with something solid over it is clean, however it got there: bottles, bowls, skins and sips of it. A groundwater source taken up comes back after an in-game hour (`WaterSources.REFILLS`, a level attachment).
- **Plants**: a work blade on vines, bamboo or a big dripleaf gives a clean sip, once a plant a day.
- **Bark Rain Catcher** (4 tree bark, 4 sticks): fills with rain like the rain barrel, holds 2 bottles, no iron.
- **Dew Cloth** (3 wool, 2 sticks): on grass, dirt or sand under the open sky it gathers dew overnight (spring and autumn most, summer less, deserts some, never in winter); wring it out by day into a bottle, bowl or skin, or straight into your mouth.
- **Sun Still** (glass and a bowl): set over a one-block hole of any water, sea water too; about 2 bottles of clean water a sunny day.
- **Sea salt**: sea water (bottle, bowl or skin) used on a cooking pot or pan over heat boils away to a piece of salt and no water.
- **Bladder Flask**: gutting anything sheep-sized or bigger gives a bladder 1 time in 3; dried on a drying rack it becomes a flask of 2 sips. **Clay Water Jug**: an unfired jug from 6 clay balls, fired in a furnace; 4 sips, never breaks. Both fill, drink, boil and chill like a waterskin (`WaterskinItem.Tier` BLADDER, JUG; `WaterCarriers`).
- **Springs in the hills**: a source bubbling up out of a mossy Spring Rock in a hillside, spilling a short trickle downhill, in hills, mountains and forests (1 chunk in 120 tries; `Springs.HillSpringFeature`). Spring water and its trickle are clean, and the rock refills its source whenever it's taken. Broken, the rock drops mossy cobblestone.
- Waterskin checks now go by `instanceof WaterskinItem`, so every carrier boils, chills and pours alike. JEI notes on the new things.
- Built; not played.

## 0.7.78 (2026-12-08): wells and springs read as clean (#2918)

- `WaterSources.SAYS`: other mods can say water at a spot is clean (true) or fouled (false); Kingdoms uses it for town wells. `WaterQuality.kind` takes it too, so a well reads clear and a fouled one foul, and spring pools (the source right over a spring rock) read clean on both sides, so no scum shows on them.
- Spring rocks are a point of interest (`jaymoskitchen:spring`), so a spring can be found from afar.
- Built; not played.

## 0.7.79 (2026-12-08): easier leather: rawhide, more hides, the tanning vat, salt crusts, scraps (#2919)

- Rawhide: a raw hide hung on a drying rack and left unsalted dries into rawhide (quick poor leather for straps, bindings, waterskins, quivers, saddles, books; never armour). Carried into water it turns to soaked rawhide until it dries again (out of water and rain, or on the rack). A work blade cuts rawhide into 2 leather straps.
- 4 leather per hide: salting now gives a salted hide for each raw hide (2 raw hides + salt + water = 2 salted; on the rack, a salted hide per raw hide for the one salt).
- More animals give hides (`hide_animals` / `small_hide_animals` entity tags, checked against the pack's animal mods): whole hides from the sheep-sized and bigger, a small hide (1 raw hide) from the smaller, 75%, never from young or when the loot already has a hide or pelt. Naturalist, Alex's Mobs and Kingdoms pelts cut into raw hides and remember their animal. Wolf, fox and bear leather is named a fur and has the llama's warm trait.
- Butchering: pigs and sheep give a hide extra 50% (was 15%); the butcher table now gets the hook's hide extras at half the chance (not on top of a hook cut).
- Tanning vat (barrel + resin): water, 4 bark, up to 8 salted or dried hides, leather in one in-game day; the bark is spent after 8 hides.
- Salt crusts on desert and badlands sand and on dry cave floors (under those and in dripstone caves), 1 to 3 salt each.
- A work blade cuts any leather item back into scraps, one per leather its recipe used (`jaymoskitchen:leather_salvage`, read from the loaded recipes).
- Built; not played.

## 0.7.80 (2026-12-08): rawhide stands in for leather where leather is only a strap (#2920)

- Recipes that use leather as a strap, a grip, a binding or a cover now take `#jaymoskitchen:strap_leather` (leather or rawhide): metal armour straps and barding, riding gear, belts, bags and pouches, weapons, tools and gear with grips or thongs, books (Andy's leather picks g2, g4-g7).
- Cloth clothes with a leather trim take `#jaymoskitchen:trim_leather` (leather, rawhide or leather scraps) (g3).
- Leather and fur armour still takes leather only (g1).
- Built; not played.
- The game's book and saddle take rawhide too (overrides of `minecraft:book` and `minecraft:saddle`).

## 0.7.81 (2026-12-08): the butcher dresses a body you drag in, and charges by liking (#2921)

- A town butcher now takes a carcass you drag up to them (not just one in your arms or your bag), and lets go of your drag when they take it (Andy's leather pick b9).
- Their fee follows how well they like you, with Jaymo's Kingdoms: half a percent off for each heart, down to half price, and up to half as much again for someone they dislike (`Butchers.price(villager, big, player)`, `Butchers.setLiking`).
- Built; not played.

## 0.7.82 (2026-12-08): Sawpit, chopper on fallen trunks, chopping block as a cutting board (#2922)

- **Sawpit** (`SawpitBlock`): a hand-worked bloody chopper (iron ingot, 3 sticks, 2 logs). Use it with an empty hand to pull the saw; 6 strokes cut the log in front into planks (one more than the crafting table) and bark. Each player strokes every 8 ticks, so two sawing together go twice as fast. Its model is drawn from vanilla textures (spruce log, iron block) until an art agent paints one.
- **Bloody chopper on trunks**: the chopper (and the sawpit) saw the logs of a fallen tree lying in front of them, ours, settled or Felled's (`TrunkCompat` asks Kingdoms' `TrunkSaw`).
- **Chopping block as a cutting board** (`BlockBoard`): with a knife in one hand and something the cutting board cuts in the other, use one of Powers' chopping blocks to cut it there. After 32 food cuts that block is too dirty for food, but it still splits logs.
- Built; not played.

## 0.7.83 (2026-12-08): scavengers - grave-gnawers and ghouls smell the dead from three times as far (#2923)

- New `keen_noses` tag (grave-gnawers, their leader, The Graveyard's ghoul): they smell bodies and gut piles from 48 blocks (other scavengers 16). The ghoul is a scavenger now, and in the new `zombie_gnawers` tag it gnaws like a zombie: ahead of a fight, villagers' bodies first.
- Built; not played.

## 0.7.84 (2026-12-08): Screens follow the texture look; shared motion and light helpers (#2910)

- Kitchen screens are vanilla grey on the vanilla texture look (`/texturelook vanilla`) and dark on the Reason look, read at start (`/screenlook` is gone).
- `KitchenUi` gains the shared motion and light helpers (spring, glow, shadows, gradient rims, ripple, reveal); nothing in the Kitchen uses them yet.
- Built; not played.

## 0.7.85 (2026-12-08): Grab holds: a beast by the scruff and the back, small things round the middle (#2939)

- For Jaymo's Powers' F + M1 grab (Andy, 2026-12-08): `MobRagdolls.grip` holds a four-legged beast taken in both hands by
  the scruff of its neck (the holder's right hand) and its back (the left), spaced as on its body so the hold doesn't
  stretch it. A one-handed hold now takes something small round its middle (a person's chest, a beast's or block's middle),
  where it took a person by the neck and a beast by a front corner.
- Built; not played.

## 0.7.86 (2026-12-09): Field Guide - reading spoor fills a beast's page (#2948)

- Reading a dung pile (sneak + right click) that names its maker now tells Kingdoms, which writes that beast's Field Guide page for Rangers (`ManurePileBlock.setRead`).
- Compiled; not played.

## 0.7.87 (2026-12-09): Corpse inventory first: sneak tap and menu row 1 open it, arrows pulled from it, pulls twitch in place (#2960)

- **Sneak + right-click tap** on a body now always opens its loot screen, arrows still in it or not, even with nothing left on it (it used to pull an arrow, then a skeleton's bones). The double-tap loot gesture does the same. A body with no loot screen (an animal's carcass, a fish, a machine) still has an arrow pulled first, as before (`CorpseEntity.openInventory`, `hasInventory`).
- **Body menu**: "Search" (the loot screen) is always row 1 for any body that has one (order 1, was 20). "Pull an arrow out" leaves the menu for those bodies; it stays only on animals, fish and machines. "Take a bone" pulls a bone straight away (`CorpseEntity.takeBone`), no longer an arrow first (`CorpseMenu`).
- **Arrows in the loot screen**: while arrows are stuck in the body, an arrow button sits in the body well's bottom-right corner with the count on it. Hover says how many; a click pulls one out, with the same whole-or-snapped roll each arrow carried when it went in (`CorpseLootMenu.PULL_ARROW`, `CorpseEntity.pullArrowFromScreen`). A whole arrow goes in your inventory.
- **Pull twitch**: pulling an arrow no longer shoves the ragdoll along. One limb jerks up a little where it lies and the rest of the body takes none of it; the drawn flop is lighter too (`CorpseRagdoll.twitch`, `CorpseEntity.twitch`, entity event 73). Opening the loot screen still jostles it as before.
- Built; not played.

## 0.7.88 (2026-12-09): Searching a body takes time and makes noise: a short bar, then its slots turn up one at a time (#2965)

- **The bar**: opening an NPC's or monster's body (sneak + right-click tap, the body menu's Search, or the double-tap) first fills a short "Searching ..." bar (0.6 s) while you rummage. Stepping out of reach, being hurt, or another screen stops it (`CorpseSearch`).
- **The search** (Andy's picks: like Tarkov or Arc Raiders): what it wears and holds shows at once; its pockets, harness and fitted pieces are dark slots that turn up one at a time, top to bottom. The one being searched fills from the bottom with a light running round its edge. Each takes 0.5 s for a common thing, 0.8 s uncommon, 1.2 s rare, 1.6 s epic, 0.3 s to find a slot empty. What's turned up can be taken while the rest is searched; Take all takes only that (`CorpseLootMenu` order/found/into, `CorpseLootScreen.covers`).
- **Per player**: each player searches a body for themselves; closing the screen keeps how far you got. Walking out of reach or getting hurt closes it.
- **Noise**: a rummaging sound every 0.4 s that matches what it wore (chain clinks, plate rings, leather and cloth rustle, a pack's buckles when it wore harness), and a pick-up sound for each thing turned up, louder and lower for rarer ones. Players within 16 blocks hear it; held sneaking through the bar it carries 8 blocks and the search takes 1.5x as long.
- **Player bodies** show everything at once with no bar, so you get your own things back fast.
- Kingdoms hooks: `CorpseSearch.setPace` (Stealth/Thief) and `setOnRummage` (who hears).
- Built; not played.

## 0.7.89 (2026-12-09): Body search: empty slots left at the end turn up at once (#2985)

- Once every slot still to be searched on a body is empty, they all turn up together instead of 0.3 s each (Andy: "empty slots at the end of the inventory search should fill instantly"). A body with nothing in its pockets shows them empty straight away (`CorpseLootMenu.restEmpty`).
- Built; not played.

## 0.7.90 (2026-12-09): windmill sails furl, grinding stones rumble and dust (#3007)

- **Furled sails**: a windmill's sails can now be furled (rolled up on their spars): it stands still, only the bare spars show, and the sails neither wear nor tear. Jaymo's Kingdoms' millers furl them at dusk and in storms and set them at dawn; a player's own windmill is never furled. (`RotorEntity.furl`, `wantsSail`)
- **Grinding**: a grindstone turned by a horse or a shaft now rumbles low and puffs a little white flour dust while it works. A windmill creaks oftener, louder and a little higher the faster it turns.
- Built; not played.

## 0.7.91 (2026-12-09): Wok & Bowl - the wok, the bamboo steamer, noodles, sticky rice, bean sauce and floor cushions (#3008)

- **Wok** (wok/WokBlock, Station.WOK, cooking/hands/WokRun): set over any fire like the pan. Sneak-put the ingredients in,
  use the wooden spoon to start. Now and then it calls for a toss (it flares and sizzles, the readout says "Toss it!"):
  hold use with the spoon and flick the view up. A missed call is a step down (it cooks twice as fast while it waits);
  3 missed burns it. Sneak and use the spoon to serve: before doneness 0.8 it's Undercooked, 0.95-1.15 is Perfect, past
  1.35 (or walking off) it's a Burnt Wok Dish (2 food, 40% chance of 8 s Nausea). Flint and steel flambés it (a step
  up) unless it's calling (then it's ruined); one splash of bean sauce is another step up. A soul campfire, stove or
  burning furnace under it is 1.35x hotter: faster, more calls, shorter windows. No grid recipe: forged at the Tool
  Forge once a Mohknee cook has taught you (player tag jaymoskitchen.wok_known, kept across death).
- **Wok dishes**: Stir-Fry, Stir-Fried Noodles, Noodle Bowl (fish broth), Fried Rice (moved from the furnace pot to the
  wok), and the Mixed Stir-Fry: any food in the wok that makes no dish, its food 1.1x what went in.
- **Bamboo Steamer** (wok/SteamerBlock, Station.STEAMER, SteamRun): stack 1-3 baskets on a heated wok; each basket
  steams one dish from what was put in (Steamed Sticky Rice, Steamed Pork Bun, Sweet Bean Bun, and Dumplings, which
  still boil on the stove too). Lift the lid with an empty hand in the window (green band; gold is Perfect); late is
  soggy (Burnt). Crafted (bamboo + string) only by a player a Mohknee cook has taught (WokCraftMixin).
- **Hand work on a board** (PullRun): dough becomes 3 Noodles (4 if done in 10 s) by holding use with an empty hand and
  pulling the view up and down 8 times; Steamed Sticky Rice + sugar is pounded (left clicks, one every 6+ ticks) into 3
  Sweet Rice Cakes. Rice Balls (steamed sticky rice + dried kelp) on the board or the sushi mat.
- **Sticky rice** (wok/StickyRiceBlock): planted in a paddy like rice; stalls at age 3 until bone-mealed; grown, it
  drops sticky rice (no panicles). Uses rice's models.
- **Bean sauce**: 3 soybeans + 1 salt in an empty cask ferment for half a day into 3 bottles (CaskEntity).
- **Fish bones**: the board's cod/salmon filleting gives fish bones instead of bone meal: simmer 2 with dried kelp into
  Fish Broth, craft one into bone meal, or feed them to cats (minecraft:cat_food).
- **Floor cushions** in all 16 colours (2 wool + feather -> 2), soft landing (half fall damage) and a small bounce.
- Item icons are CC0 (textures/item/CREDITS-wok.txt, kitchen/tools/gen_wok_bowl.py); the blocks use Farmer's Delight's
  skillet and basket art and vanilla wool. Fish bones show vanilla's bone; the Burnt Wok Dish is the stir-fry tinted dark.
- The Blossom land's sunken hearth (Kingdoms) is now a heat source for cookware, so a wok cooks on it.
- Built (main and client compile, data checks); not played.

## 0.7.92 (2026-12-09): village mills 2 - townsfolk work the mill machines (#3012)

- Kingdoms' townsfolk can now work Kitchen's mill machines: a town's horse is tied to a horse grindstone and let go by its keeper without a lead being dropped, people pushing the bar turn it like a slow shaft, and a hand quern's handle can be turned by someone who isn't a player (the grinding sound plays as when you turn it).
- Built; not played.

## 0.7.93 (2026-12-09): Vanilla-look panels: vanilla window frame with a hard drop shadow, stripe gone (#3016)

- The shared UI style (`KitchenUi`) draws vanilla-look panels and windows with vanilla's own window frame and a hard one-step drop shadow, without the coloured stripe, as in Powers; vanilla buttons are available to `FlatButton`.
- Built and compile-checked. Not played.

## 0.7.94 (2026-12-09): warm shared beds (#3010)

- BodyHeat.addHuddled: other mods (Kingdoms' shared beds) mark players sharing a bed; while cooling they lose heat at half the rate.
- HomeComfort gives Comfort only for a night in a bed (not Kingdoms' floor sleep).
- Built; not played.

## 0.7.95 (2026-12-09): Fix the server not starting after Wok & Bowl (#3022)

The wok, the bamboo steamer and the floor cushions had their drop rules written in a way the server could not read, so it would not start. They drop as they should again.

## 0.7.96 (2026-12-09): a cooking recipe with no foods for a step (#3031)

- A cooking-table dish whose step needs foods only other mods add no longer stops the server starting when those mods aren't there. That step is left off the recipe's display instead of failing ("Ingredients can't be empty").

## 0.7.97 (2026-12-09): Tinkered daggers are kitchen knives (#3034)

- A tinkered dagger (Jaymo's Powers) is in `jaymoskitchen:knives` (optional entry), so it cuts on the cutting board and chopping block, slices pies, harvests by knife, skins, gets knife kill drops and counts as the cooking knife, like Kitchen's own knives.
- Built; not played.

## 0.7.98 (2026-12-09): Sawpit model: a spruce trestle and a two-handled saw out over the log (#3038)

- The sawpit's stand-in boxes are replaced by a proper model, all from vanilla textures (Andy: "Here, vanilla textures only"): a low trestle of stripped-spruce legs, spruce cross beams and a stringer each side, with guide pegs holding a long iron saw that runs north out over the log in front. Its near handle stands up behind the trestle; its far handle pokes up over the top of the log, as if the blade were down in the cut.
- Each stroke moves the saw (`sawn` 0-5): pushed out toward the log, then pulled back, so you see it work.
- The item shows the trestle and saw together, drawn smaller in a slot. Made by `tools/gen_sawpit_model.py`.
- Built; checked with a rough block preview, not in a running game.

## 0.7.99 (2026-12-09): Only the infected dead get up; players' and infected bodies rot 3x slower (#3042)

- Andy: "dead players and npcs should still reanimate after dying, but only if they were infected already. it is currently too difficult to get to the body before 5m and it turns. they should also rot at 3x slower rate than any other npcs." Answers on the question page: all suggestions.
- A player's body no longer gets up as a zombie by itself after 5 minutes (`CorpseEntity.rises()` is zombies and skeletons only). One that died infected is raised by Kingdoms the next night (`riseNow`); the Reaper still raises any player's body as before.
- Every player's body, and any body marked infected (`Corpses.INFECTED_TAG`, `jaymoskitchen.infected`, set by Kingdoms), rots 3x slower: 30 minutes instead of 10 (`CorpseEntity.SLOW_ROT`). A player's body that rots away leaves everything it carried lying where it lay for good, as when a body burns, with a few bones.
- A player's body in the Other World still fades instead of rotting.
- Built; not played.

## 0.8.0 (2026-12-10): freerunning for players without Jaymo's Powers (Vanilla+) (#3053)

- **Freerunning** comes to Kitchen for a world without Jaymo's Powers (Andy's picks for Jamuu's Vanilla+ server): all of Powers' freerun set, the same keys and poses: climbing walls (cling, climb, shimmy, slip, round corners), the ledge grab with right-click climb-ups (and pulling yourself in flat under a one-block gap, then crawling till there's room to stand), vaults, wall kicks, wall runs and up-runs, bar swings, pole climbs, narrow-top balance, wall slides, slides, the landing roll and hero landing, Leap of Faith, the air flip, the run moves (long jump, charge jump, tricks, safety tap, sky dive, fast swim, hiding in leaves or hay, coyote time, jump buffer, ladder moves), NPCs climbing as players do, climbing onto mounts and leaping off them, wading, and the Traceur Gloves and Boots.
- **The dodge** (Left Alt: dash, roll, the standing backflip) comes too, since the landing roll, the safety tap and the backflip start from it. No stamina: moves are free; hunger costs stay as in Powers.
- **Ranks rise with practice**: no skill tree; every move is practice (at most a point every 2 s), and practice levels open Climber, Freerunner, Backflip, Leap of Faith, Air Roll, Bar Swing and Wall Runner ranks; a soft chime when one opens (freerun/Practice).
- **No climbing below 3 hearts** in place of Powers' wounds; a hit that knocks you off a ledge or wall drops you into Kitchen's own ragdoll.
- **Off whenever Jaymo's Powers is installed**: Powers' fuller version runs and Kitchen's code, mixins, items and recipes stay out (freerun/KitchenFreerun, freerun/FreerunMixins), so the pack plays as before.
- The code is Powers' own, copied under `com.jaymoskitchen.pw` with stand-ins for the parts that need powers, Kingdoms or wounds. With Player Animation Library installed the vaults, flips, slides and landings play its clips (LGPL-3.0 Legends Mod Core clips, credited in player_animations/legends_core/CREDITS).
- Built; dedicated server and client boot tested. Not played.

## 0.8.1 (2026-12-10): dark UI mode - Kitchen screens follow it (#3056)

- **Dark UI** (`/uilook dark`, set in Jaymo's Powers): the Kitchen's screens follow through KitchenUi (generated with Powers' UiStyle): charcoal vanilla windows with white words on the vanilla look, brighter dim text and hints on both dark looks.
- Built and compiled; not played.

## 0.8.2 (2026-12-10): menu text stays inside its panel (#3058)

- `KitchenUi.panel`, `panelFramed` and `window` note where each panel is drawn, so Powers' text-room net keeps a line too long for a Kitchen panel sliding inside it instead of running past the edge (shared style regenerated from `tools/ui_style/core.java.txt`).
- Built; not played.

## 0.8.3 (2026-12-10): Powers' combat for players without Jaymo's Powers (Vanilla+) (#3059)

- **The combat** comes to Kitchen for a world without Jaymo's Powers (Andy's picks for Jamuu's Vanilla+ server): the lock-on (middle mouse) and posture bar, the guard and parry on F with its stances and the wheel's guard lines, clashes, blade locks and chambering, poise, stagger and hyper armour, hit weight, hit-stop, screen shake and hit reactions, sparks, blade and hit sounds, the bash, kick and shove, grapples and ground fighting, dash attacks and lunges, shield bangs, vaults and shatters, grips (two hands on a one-hander, one on a great weapon), Flourish and hit streaks, fights against crowds, edge dulling, armour deflection and holes, and the mobs' side: attack tells (the white and red stars), lunges, pounces, husks burrowing, beast moments, staggers and stuns.
- **Kitchen's own combat mode** in place of Combo Clash (Andy's pick w1): off when you join; the grave key turns it on and off, and a hit, a hostile in sight or a lock-on onto a foe puts it on for a while. In it a click is the next blow of a 3 or 4 hit string, held it's a heavy (Jump held too: the launcher), a forward dodge makes the next blow a lunge, Jump in a blow's recovery cancels it, and the dodge key while flinching vents once four blows have landed on you (combat/CombatMode, client/combat/CombatModeClient).
- **The swings are Fiery Combat's** (Andy's pick w2): swords swing as its sword; axes, maces, hammers, staves and polearms as its greatsword; rapiers, spears and daggers as its rapier; fists and claws as its gauntlet; each blow lands as the arm comes through. Played through Player Animation Library (third person). The stance you stand in follows the same families. The string's blows can be picked per family from the string picker (StringPicks, open from the start: Kitchen has no Weapon Forms).
- **Stunned mobs really stop** now (DarktideStatus + MobStunMixin).
- Left out: anything that needs a power, Kingdoms or Powers' wounds (executions, gore, limb loss, hanging limbs), stamina (moves are free), Powers' armour wear rules, air combos, Better Combat's swings, and Combo Clash's own block (bare hands have no block of their own). Knockdowns use Kitchen's ragdoll.
- **Off whenever Jaymo's Powers is installed**, like the freerunning (combat/KitchenCombat, freerun/FreerunMixins).
- Built; not played.

## 0.8.4 (2026-12-10): The ] wheel, lying down and cuddling for Vanilla+ (#3062)

Off whenever Jaymo's Powers is installed (Powers' and Kingdoms' own win).

- The ] key and wheel, same key and look as Powers: hold ] to open it, point and let go (or click); a tap of ] repeats the last pick (Sit at first).
- Two slices: Skills (Combat Mode, Grip, String) and Gestures (Sit, Lie down, Wave, Taunt, Clap, Whistle, Snap, Shush, Cheer, Bow, Laugh, Bird call, Stomp, Expressions).
- Sitting stops the walking keys till Sneak or Jump gets you up, as in Powers. All twenty expressions are known from the start (Powers learns them from Kingdoms).
- Lie down: on any solid floor. Asleep at night, resting by day (drop off once night falls). Only a night by a fire counts toward skipping the night and keeps phantoms off; a cold night leaves you Groggy (slow for a minute). Sneak to get up.
- Cuddling for two players: use a bed another player sleeps in (or right-click one lying by a fire) to ask; they get "Let them in" / "Not tonight". Someone let in once climbs in without asking after. The two lie together, hearts rise now and then, and a close camera shot shows the pair. A shared night gives Regeneration I for a minute (half on the floor) and the two keep each other warm (body heat).
- Each player can switch the close shot and the hearts off: two buttons in the corner of the bed screen.
- Left out (Vanilla+ has none of it): the heritage, class, horse, dog, Darkvision, scouter, draught and Powers slices; shadowboxing; MCA spouses coming to bed; the night time-lapse camera; Kingdoms' NPC reactions to emotes.

## 0.8.5 (2026-12-10): ragdolls built of solid parts (Ragdoll Deaths' physics) (#3063)

- **Bodies fall as solid parts now**: a falling, lying or kicked-about body (a corpse, a downed mob, your own limp body) is a trunk, a head and four limbs as real boxes joined at the neck, shoulders and hips, run by Ragdoll Deaths' rigid-body solver (Frostfleee, MIT), in place of the old points and sticks. Parts rest flat on the ground and on each other, bodies pile up, limbs can't pass through the trunk or each other, and joints bend only as far as a body's do (the neck, the shoulders, the hips, a beast's legs).
- **The dead don't stand**: a body left on its feet tips over, a person the way they were moving or leaning (else onto their face), a four-legged animal onto its side.
- **Water**: a drowned person still turns face down; parts float by how deep each is, lava drags.
- Blows still land where they struck (a blow to the head tips the whole body over); held, dragged, pinned (butcher table), keeling-over and wall-slumped bodies still use the old point physics, and a body goes back to it if the solver ever fails.
- Code: `ragdoll/physics/` (ported from Frostfleee Library Modules, MIT notice in `LICENSE_ragdoll_deaths`), `ragdoll/RigidParts` (our rigs as boxes and joints, points to parts and back), `RagdollBody` runs it. `tools/ragdoll_sim` checks pass (depth now measured from the boxes' corners).
- Built; checked in the ragdoll sims, not played.

## 0.8.6 (2026-12-10): Shadowboxing, just for show (#3067)

Off whenever Jaymo's Powers is installed (Powers' own shadowboxing wins).

- Shadowboxing is back from Jaymo's Powers, purely for the look. Hold I (Powers' key) or pick Shadowbox on the ] wheel, and you throw punch-and-kick combos at nothing. You get Powers' fighting stance, the bounce, the side and spinning kicks, its martial-arts moves, and a swish and a puff of air on every blow.
- It earns nothing, heals nothing and hits no one. There's no mastery, no Might and no training.
- When you hold I, it starts again once you stand still. When you pick it on the wheel, it carries on until you move, press Sneak or pick it again. Sitting down ends it.
- Everyone gets all seven of Powers' combos from the start, since there are no abilities in Kitchen to unlock them.
- Left out: the heavy-gravity stance (it needs training weights or a gravity field, and Kitchen has neither) and shadowboxing beside a partner (it only mattered for mastery).

## 0.8.7 (2026-12-10): Finite water steps aside for Flowing Fluids, trash slot beside the helmet (#3072)

- Kitchen's finite water and rain refill (`FiniteWaterMixin`, `RainRefillMixin`) moved to their own mixin config, `jaymoskitchen.water.mixins.json`, whose plugin `climate/FiniteWaterMixins` skips them when Flowing Fluids is installed. `FiniteWater.enabled()` says which is in charge.
- With Trash Slot installed, its slot in the player inventory starts on the left edge beside the helmet, where the empty bauble box sat (`client/compat/TrashSlotSpot`, `TrashSlotLayouts`; the player can still drag it). Other screens keep Trash Slot's own spots.
- Built only; not played.

## 0.8.8 (2026-12-10): Lock-on dot and a crash fix for Vanilla+ (#3076)

- Every lock-on is now the one small dot on the part you're aiming at. The bracket and the region name under it ("Torso") are gone, since Vanilla+ has no hails to tell the two locks apart. Scrolling still moves the aim between head, torso, arms and legs, and the dot follows it.
- Fixed a crash that threw players off the server: a magic glint had no particle art in Kitchen. Kitchen now ships its own mote, murk, spark and rune particles, and an effect that can't be drawn is skipped instead of dropping the connection.

## 0.8.9 (2026-12-10): ragdolls throw out their arms as they fall, and corpses twitch (#3068)

- **Fall reflexes** (Ragdoll Deaths' Reflexes, MIT): a person going over on their face throws their arms out toward the ground; one going over backward tucks the chin and swings the arms back and out. The pull is a soft spring no stronger than about twice the limb's own weight, so it moves the arm but never holds the body up, and it lets go as soon as the trunk or head touches down. Plays for corpses and for limp players and mobs knocked flying (again each time they're knocked flying after landing); bodies keeling over or held keep their own steering.
- **Twitches**: once a fresh corpse is down, its limbs and head jerk a few times, weaker each time, for about a second and a half, then it lies still. Only bodies that have just died, never the downed, and not corpses loaded from a save. These replace the old hand-and-foot flicks after keeling over, for every body shape but snakes.
- **The killing blow lands where it struck**: the push goes into the part the blow met (a player's blow where they were looking, a mob's at the chest from its eyes, a shot along its flight), so a blow to the head snaps it back and one to the legs sweeps them out. A shot body falls the way the arrow flew. Still no harder than before (well under the 0.45 blocks a tick cap, no lift); blasts are left for the blast patch.
- **Riders**: one who dies on a mount leaves it with the mount's speed, a little away from the blow and with a small hop; one who dies in a boat or a cart slumps out of the seat as it moves.
- A body buzzing in place (a limb wedged between the ground, the other limbs and its joint's stop) now falls asleep after two seconds of going nowhere, as snakes already did.
- Code: `ragdoll/RigidParts` (reflexes, twitches, `fallAgain`, real per-tick motion for sleeping), `RagdollBody.setDead`, `CorpseEntity.startRagdoll` marks fresh corpses, `Corpses.deathBody` (struck part, riders). New checks in `tools/ragdoll_sim/RagdollSimCheck` ("The fall").
- Built; checked in the ragdoll sims, not played.

## 0.8.10 (2026-12-10): ragdolls bend at the knees and elbows (#3068)

- **Knees and elbows** (Ragdoll Deaths' limb splitter, MIT): every arm and leg of a person-shaped body (players, villagers, zombies, skeletons, piglins and the like) is now two parts joined at the middle. Knees only bend forward and elbows only back, up to just short of a right angle, so a body folds onto its knees, sprawls with bent arms and slumps down steps instead of lying like a plank.
- The drawn body follows: the model's arm or leg is cut in two at the joint and each half drawn on its own, with any sleeve, trouser leg or armour piece on it cut the same way. A limb a model can't cut is drawn straight as before.
- Knees give a little under the body's weight rather than locking straight, so a corpse doesn't stay propped up on stiff legs.
- Four-legged mobs, snakes and small bodies keep their straight legs. Bodies being carried, dragged or pinned are drawn straight. GeckoLib mobs' limbs stay straight for now, and an item held in the hand follows the whole arm.
- Code: `ragdoll/RigidParts` (limb halves, hinges, `bends`), `RagdollBody.bends`, `RagdollSnapshot` (carries each limb's bend), `client/ragdoll/LimbSplitter` (new), `RagdollPose.bend`, `ClientRagdolls` (bends smoothed between ticks). New checks in `tools/ragdoll_sim/RagdollSimCheck` ("Knees and elbows").
- Built; checked in the ragdoll sims, not played.

## 0.8.11 (2026-12-10): modded and GeckoLib mobs ragdoll with their own body shapes (#3068)

- **Every mob gets its measured body**: last patch gave vanilla mobs ragdolls built to their real parts; now every other mob that falls as a person or on four legs gets one too, as long as its model names its head, body, arms and legs (most do, GeckoLib ones like the grave gnawer and the hag included). Before, they all fell as one of four guessed shapes worked out from their height.
- How: the server has no models, so the first time your game draws a mob nobody has measured, it reads that model (its head, body, arms and legs by their names, GeckoLib bones stood straight as they're laid on a ragdoll) and sends the measurement. The server checks it makes sense for that mob, keeps it in `config/jaymoskitchen/learned_rigs.txt` and sends it to everyone, so a mob is measured once for good. Delete that file to measure them all again.
- Names read the way Ragdoll Deaths reads them (MIT), split at capitals too, so GeckoLib's `leftArm`, `LegFrontRight` or `armR` count. A model with no such names (a slime, a blob), six legs, or drawn floating off the ground keeps its guessed shape, as before.
- Babies use the grown mob's body, made smaller. Resource-pack models (Entity Model Features) aren't measured.
- Code: `ragdoll/ModelMeasure` (new: reads the parts into a measured body), `ragdoll/LearnedRigs` (new: server check, keeping, sending), `MeasuredRig.learn`, `client/ragdoll/RigMeasure` (new: reads game and GeckoLib models), `RagdollModelMixin` and `GeoLimpMobMixin` call it; mixins `LivingEntityRendererInvoker` and `GeoEntityRendererAccessor` (how much bigger a renderer draws its model). New checks in `tools/ragdoll_sim/RagdollSimCheck` ("Bodies measured from their models in play": a zombie and pig model read this way match Ragdoll Deaths' own measurements).
- Built; checked in the ragdoll sims, not played.

## 0.8.12 (2026-12-10): ragdolls built to each mob's real measurements (#3068)

- **About 50 kinds of vanilla body (76 with babies) now fall with their own proportions** (Ragdoll Deaths' measured rigs, MIT): zombies, skeletons, villagers and illagers, piglins, the iron golem, the enderman, the warden, players; cows, pigs, sheep, horses and their kin, wolves, cats, foxes, goats, bears, hoglins, llamas, camels, ravagers and more, and their babies. Their shoulders, hips, necks, legs and trunks sit where the model has them and are as thick and as long as the model's, in place of one of our four shapes guessed from the mob's size. An iron golem's long arms and broad chest, an enderman's stilts, a horse's long body and a pig's short legs now fall as themselves.
- Mobs nobody measured (modded mobs, and the vanilla ones our ragdolls draw as a box or whose measured build differs from the shape they get: spiders, fish, birds, slimes, blazes, turtles, axolotls, frogs, the creeper) keep their guessed shape as before.
- **Dead don't stand, more firmly**: a body left upright tips over the edge of its feet the way it leans or moves, instead of sliding along on them; a beast goes onto its side. A body already knocked, thrown or dropping falls on its own.
- Code: `ragdoll/MeasuredRig` reads `jaymoskitchen/ragdoll/measured_rigs.txt` (converted from Frostfleee's rigs.json by `tools/ragdoll_rigs/convert_rigs.py`); `RagdollRig.of(shape, width, height, measure)` builds from it; `RagdollShapes.rig` picks it by mob type (a baby's own when much smaller; a player as the mannequin); `RigidParts` sizes its boxes from it; the ragdoll snapshot and saved corpses carry which measured body it was.
- `tools/ragdoll_sim`: measured zombie, villager, iron golem, enderman, cow, horse, wolf, pig and baby zombie checked standing, dropped and let go from the arms. All checks pass.
- Built; not played.

## 0.8.13 (2026-12-10): skeletons come apart under crushing blows and blasts, blaze rods fall free, lava scorches what it touched, scroll to hold a body out (#3068)

- **Skeletons come apart** (Ragdoll Deaths, MIT, as Andy picked): a mace smash, a hard blow from a blunt weapon (8 damage or more) or a blast takes a skeleton's body apart, whether it kills the skeleton or hits its bones lying there: skull, arms and legs come off as loose parts, and the ribs, spine and a bone or two fly away from the blow. Struck down any other way it falls whole now (before, its skull and arms always fell off as it died), so it can still rise again; ordinary hits still knock bones loose where it lies.
- **Blaze and breeze rods fall free**: as a blaze dies its twelve rods drop from their three rings and roll out round it, still carried round the way they spun; a breeze's three do the same. The rods it would have dropped are among them, picked up off the ground (no longer in its body's loot); the rest crumble to smoke (a breeze's to a puff of wind) after a few seconds. Its body lies without them.
- **Lava scorches what it touched**: a hand, a foot, a head or a beast's leg that goes under lava comes out burnt black, with a darker ring at the edge of the burn, and stays that way. Only that part: the body catches fire and burns away only once its trunk goes in. Armour isn't scorched (it's drawn separately).
- **Scroll to hold a body out**: while dragging a body (RMB held), the scroll wheel holds it out in front of you, from a block up to three, half a block a step, and scrolling back brings it in to trailing behind you again. It stops short of walls. Sneak + scroll still does what it did.
- Code: `CorpseEntity` (`comeApart`, `crushingBlow`, `HOLD_OUT`, `scrollHold`, `holdHand`, `bodyInLava`, lava only lights it once its trunk is in), `Corpses` (skeleton deaths, rods; `spawnCorpse` takes the killing blow's damage), `Gibs.boneScatter`, `corpse/RodFall` (new), `corpse/Scorch` (new), `Wear.RODS_GONE_BIT`, `Payloads.HoldScroll`; client `Severed` (rods hidden), `Dressed` (scorch painting), `CorpseRenderer`, `DragLetGoClient.scrollHold`, `DragSim`.
- Built, not played. No sim checks for these: they need the game's blocks and items.

## 0.8.14 (2026-12-10): bodies slide on ice, bounce on slime, catch in webs, ride currents and pistons, and are thrown far by blasts (#3068)

- **Surfaces** (Ragdoll Deaths, MIT): a body slides far on ice and packed ice, bounces off slime blocks (and a little off beds), and grips hard on honey. Before, every block gripped the same.
- **Soft blocks**: a body falling into a cobweb is caught and held nearly still, one in powder snow sinks part way and stays there, a sweet berry bush slows it.
- **Water**: currents carry a floating body along, a soul sand bubble column carries it up fast, a magma one pulls it down. Each part still floats on its own: trunk high, limbs hanging.
- **Pistons**: a block a piston moves into a body shoves the body along with it, so chutes and traps work. A body lying asleep wakes when one starts moving.
- **Blasts throw the dead far** (Andy: "keep the blast throws"): a mob killed by an explosion is thrown part by part away from it, harder the nearer each part is, so it tumbles. From a blast at its feet it lands about 35 blocks away, from the edge of the blast 10 to 15. Bodies already lying near a blast, or a wind charge's burst, are thrown too, less hard. A block between a part and the blast shelters that part. Big bodies go less far. Only the dead: the living, limp or not, keep the knockback limits.
- **Landings are heard**: a body's trunk or head striking the ground thuds with that block's own sound, a limb only taps it, a hard landing throws up that block's dust, a body coming down into water splashes, and a skeleton's bones clatter. Everyone nearby hears it; no text.
- Left for later: elytra on bodies (corpses don't draw a worn elytra yet).
- Code: `RagdollWorld` (surface grip and bounce, `medium`, `current`, `pistons`), `LevelRagdollWorld` (the game's blocks for each), `RigidParts` (holds, currents, piston carry, thuds and splashes), `RagdollBody` (`shovePoint`, `impacts`, a piston wakes a sleeper), `ragdoll/BlastThrows` (new) with mixin `ExplosionThrowsBodiesMixin`, `CorpseEntity.pushFromExplosion`, `Corpses` (a blast death is thrown, not keeled over), `corpse/BodySounds` (new). New checks in `tools/ragdoll_sim/RagdollSimCheck` ("Meeting the world").
- Built; checked in the ragdoll sims, not played.

## 0.8.15 (2026-12-10): waterwheel brake for village millers (#3078)

- `RotorEntity.furl` now also holds a waterwheel still (its brake), with a wooden knock and the chain instead of the canvas flap. Kingdoms' watermill millers let the wheel turn at dawn and hold it at dusk. A player's waterwheel is never braked unless something calls it.
- Built only; not played.

## 0.8.16 (2026-12-10): F blocks only in combat mode, solid load bars, first-person view switches (#3079)

- F (guard), and the bash, kick, grab and shield bang that ride on it, now work only in combat mode. Outside it, F swaps hands as in plain Minecraft.
- Kitchen draws its own hold and gauge bars when Powers isn't installed: one solid filling bar each, no more blocks of text on the action bar.
- Lifting a body (and taking hold of one) shows no load bar any more, as in the main pack. Heaving, tossing, butchering and searching keep theirs.
- Two switches on the ] wheel's Skills slice, kept between sessions: Stance Hands (your fists or weapon raised in a guard in first person) and Climbing View (climbing a wall or ladder in first person, the view eases back off the wall).

## 0.8.17 (2026-12-10): a ragdoll's arm no longer stays sticking up in the air (#3080)

- Andy's clip: a body thrown down came to rest with one arm standing straight up, and punching it did nothing. The arm balanced up there (or rested in the air at the end of its swing) slowly enough that the body was taken for still and went to sleep. Now a limb left raised with nothing under its end is tipped over, a little more each tick, out to its own side, then the way it leans, then back, until it falls; the body doesn't sleep while it does. A blow starts it again. A limb leant on a wall stays where it is.
- The throw that left the arm up in the clip no longer does: since the Ragdoll Deaths patches merged today, solid bodies tell real stillness from a slow balance. This covers what's left.
- Code: `RigidParts.tipStandingLimbs` (`STANDING_LIMB_TICKS`, `STANDING_UP`, `STANDING_TIP`), counted in `stirring()`. New check in `tools/ragdoll_sim/RagdollSimCheck` (an arm set straight up falls).
- Checked in the ragdoll sims, not played.

## 0.8.18 (2026-12-10): a spider killed by an ordinary hit always leaves a body (#3082)

- Andy's clip: a spider punched to death sank into the ground and left no body. It had been smashed: any spider kill had a 1 in 4 chance to burst it into legs that sink away, and that read as a body falling through the floor. Now a full-size spider is smashed only by a crushing blow (a mace or other heavy blunt blow, a slam, a long fall, something falling on it); any other kill leaves its body. Cave spiders and other small ones still smash on any kill.
- Code: `SpiderCrush.crushed` (the any-kill chance removed).

## 0.8.19 (2026-12-10): Held blows wind up and go on release; grabs take man-sized mobs (#3087)

- A held blow of the combat-mode string now winds up while the attack key is down and swings when it's let go. The arm's swing and its whoosh wait for the let-go (a plain click still swings at once), and in first person the weapon or fist draws back while held, even with Stance Hands switched off.
- Grabs (F + hold attack, let go) no longer say "too strong" for zombies, villagers and other mobs a little taller than a person. Without Jaymo's Powers there was no brawn to give, so nearly every grab failed.

## 0.8.20 (2026-12-10): Ragdolls read only loaded land (#3091)

A body lying still no longer makes the server look up its chunk the slow way every tick while it checks for pistons, which took a large share of the server's time on a busy server. A body flung toward land that isn't loaded treats it as a wall instead of loading or generating it, so a body can't make the server wait on new land.

## 0.8.21 (2026-12-10): Fist punches and blocks show in first person; no more kick to the title screen (#3098)

- Bare-fisted, a punch now snaps your fist out toward the crosshair in first person (before, it only shrugged sideways).
- New bare-fisted block: in combat mode, hold F with nothing in your hands that blocks. Both fists come up to your face; a blow from ahead lands at half, and one caught just as you raise them is knocked aside and staggers the attacker. It stays up through a flinch.
- The view no longer widens back while you hold a charged blow.
- Fixed a kick to the title screen ("Resource reload failed") when a heavy blow landed on 26.4. If the impact flash can't load, it is now turned off for the session instead of dropping you from the world.
- Hits, guards and swings now play their own sounds (they were silent).

## 0.8.22 (2026-12-11): Vanilla+ fishing: Powers' fishing core copied into Kitchen (#3106)

- Kitchen now carries its own copy of Jaymo's Powers' fishing for players without Powers (Andy's Vanilla+ picks): the fight (fish swim to the hook, the strike, drag, runs and leaps, rod bend, line tension), baiting by hand, every rod, bait and lure, the tackle bench, landing net, trolling and magnet fishing, the rod pod, crab pot, keepnet and trophy plaque, about 50 new fish with their own models plus crabs, lobsters, crayfish and jellyfish, tuna and sharks, weighed catches, live fish you can grab (F + tap attack) and hold up by the tail, seasons, schools, spawning and the salmon run, ice and lava fishing, flotsam on moon tides, crates and torn notes.
- With Powers installed all of it stays off and Powers' own fishing runs, as with freerunning and combat.
- Fishermen: hand a vanilla fisherman a fish to sell it by weight for emeralds; his own trades sell bait and lures. Coin, contests and MCA talk stay in Powers and Kingdoms.
- Left in Powers: legendary fish, the Fisher's Journal, personal bests and catch-and-release records. In Kitchen a torn note's hint reads in its tooltip.
- No Tinkering in Kitchen: the metal sea rod is crafted (fishing rod + 3 iron ingots), barbed hooks are crafted (iron ingot over flint, 4), and a new Netherite Fishing Rod (smithing table upgrade of the metal rod) is the heat-proof rod for lava fishing.
- Kitchen's chopping board fillets Kitchen's own fish as it does Powers'.

## 0.8.23 (2026-12-11): Vanilla+ combat: rolls and get-ups no longer sink you into the ground; streak ends at death (#3107)

- The dodge roll no longer lays Kitchen's keyed roll over Fiery Combat's roll clip (the body rolled twice and sank into the ground), as in Powers.
- Getting back up: the first-person view rides up from your feet at a standing eye height, not from the crawling or lying camera height it starts at, so it no longer dips under the ground.
- The hit streak ends when you die, and nothing counts while you're dead (it kept counting "Streak 4, 5, 6" on the death screen).

## 0.8.24 (2026-12-11): Vanilla+ combat: executions for every weapon, grapple blows that animate, and a steady view in super sprint (#3111)

- Executions come to Kitchen (Reason's finishers; off when Powers is installed, which has its own). Hold attack (left click) on a foe to finish them once they're on the ground (tripped, swept, slammed, thrown down or floored) and under a third of their health, or standing while their posture is broken.
- Every weapon kind finishes its own way, open to everyone: swords, greatswords, daggers, axes, blunt weapons, spears, polearms, staves, bows and crossbows (these spend an arrow; with none, a slam), guns. Bare hands: a stamp on a foe on the ground, a knee on a broken one standing. No neck snap and no kneeling.
- Any mob can be finished, villagers and animals too; tamed animals can't. Bosses (Ender Dragon, Wither, Warden, anything with 150+ health): a finisher on a broken boss takes a third of its health and throws it back, and only the last third ends it. Small creatures are sliced or smashed.
- The finished foe's body stays limp under you; a finished player can struggle free by mashing Sneak.
- The grapple's blows play their animations, in third person and first person: the jab snaps out from the grip, the punch drives through (and plays out when it throws them off), the slam heaves both hands up and drives them down.
- In first person, your hands now show the whole grapple: drawn back while you wind up, swept in from the edges, holding on, or clapping on air on a miss.
- Held in someone's grapple or locked in their execution, your hands shove and strain against them, and each Sneak press is a hard shove.
- Super sprint no longer widens the view (Jamuu found it too much). The ] wheel's Skills slice has a new Sprint Widening switch to turn it back on. Plain sprinting, Speed and the game's FOV Effects slider work as before.
- A heavy charging in combat mode has your arm: holding attack no longer cracks the block you're looking at, and right click uses, places and opens nothing till you let go. With no fight about, holding attack at a block still digs as before.

## 0.8.25 (2026-12-11): Corpses no longer get checkered arms and legs with Sodium (#3114)

- A dead body's bent elbows and knees were drawn from the wrong corner of the skin when Sodium was installed (Andy's Vanilla+ corpses showed his bandana's red checks on their arms and legs). The bent limb halves now draw their own faces, so they show the right part of the skin with or without Sodium.

## 0.8.26 (2026-12-11): Open chat: drag to look around, scroll past the newest line, F1 hides it (#3115)

- **Drag to look**: with chat open, dragging the mouse anywhere off the typing box turns your view, as moving the mouse does in play (your own sensitivity and invert settings), so you can keep an eye on the world while you read back. Selecting text in the typing box still works; in bed the bed's own look-around drag stays as it was. Andy's picks from the scrollable chat page (2026-12-11): chat itself stays as it is (20 lines tall, last 100 messages, the wheel and Page Up/Down scroll it).
- **Scroll past the newest line** (Andy: "you should be able to scroll past any new messages so the screen is black"): with chat open, scrolling down carries on past the last line, which rises and leaves by the top row by row until the chat is empty. Scrolling up brings them back, then on into the older lines. New lines that come in while it's emptied don't show; closing chat or sending a line puts it back as normal.
- **F1 with chat open** ("or disable it with nohud"): hides and shows the HUD as in play, and while the HUD is hidden (also when you pressed F1 before opening chat) open chat draws only its typing box, and the hidden lines can't be clicked.
- **New lines below**: when lines come in while you're scrolled back, a small gold "▼ New lines below" shows under the chat until you scroll down to them or close chat.
- Classes: client/chat/ChatLook, mixins ChatScreenLookMixin, ChatScrollPastMixin and ChatComponentAccessor (in jaymoskitchen.client.mixins.json). Comes with Kitchen, so both the main pack and Vanilla+ get it.
- Built; injection targets checked against the 26.3 bytecode; not played.

## 0.8.27 (2026-12-11): Vanilla+ combat: throw your weapon with Q (#3116)

- In combat mode, hold Q with a melee weapon in hand to wind it back, and let go to hurl it. Holding longer throws harder and faster; a quick tap still throws. Sneak+Q still drops as before, and Q out of combat mode drops as always.
- The weapon spins end over end (spears and polearms fly point first), strikes the first thing it meets for part of its swing damage, then lies where it fell until you pick it up. Spears and other polearms fly slower, hit softer and wander more.
- A thrown blunt weapon (a mace) staggers and dazes whoever it hits.
- An axe, dagger, knife, hatchet or cleaver that hits someone and leaves them alive sticks in them where it struck: the face, the back of the head, the chest or the back. Up to three can be stuck in one body. Pull one out with an empty hand's use (it hurts them), or it drops where they die.
- In first person the weapon draws back while you hold Q, and your empty arm follows through after the throw.

## 0.8.28 (2026-12-11): Vanilla+ combat: air combos, enemy steps and falling attacks (#3117)

- After your launcher (a held blow with Jump held, in combat mode) throws a foe up, each hit on it before it lands bumps it back up and holds you up with it, up to 5 juggles. Mobs fly limp as ragdolls.
- Sneak and hit a foe in your combo in mid-air to slam it down: 6 damage plus 1 for each juggle where it lands, and 3 to whatever stands within 2.5 blocks (your pets, allies and villagers are spared).
- Enemy step: press Jump in mid-air next to a foe up in your own combo to kick off it. The combo's juggles and time start over. No second jump needed.
- Press Jump just after your launcher lands to spring up after the foe.
- Press Jump in mid-air over a standing foe's head to step off it. With Strength II or more, or if you're big, the step hurts it, and stepping off a foe in your combo rides it down pinned underfoot while Jump is held, then throws it into a slam.
- Left Alt in mid-air during your own air combo is a short dash that gives the combo its time back. One per jump; an enemy step gives it back.
- Falling attacks: a hit landed after falling 2.5 blocks or more hits harder (1 per block, up to 8) and breaks your fall, in or out of combat mode. Each weapon kind adds its own: a greatsword's splash, a dagger through armour, an axe's stagger, a blunt shockwave, a spear's pin, a staff's shove. Bare hands get half. The mace keeps its own smash.
- Foes you step on squash down for a moment.

## 0.8.29 (2026-12-11): Vanilla+ combat: the Strings screen (#3118)

- The ] wheel's Strings slot now opens a Strings screen like Reason's: a page for fists and for every kind of weapon (swords, axes, maces, spears and so on). Kinds you haven't held since you last died are greyed and say to hold one first.
- Each kind keeps its own string now, so your axe and your mace can throw different blows.
- Each blow is a button showing its swing by name. Left click steps to the next swing, right click steps back, and "default" throws the plain string's swing.
- Each string has more to pick from: the family's own swings, its lunge, and for great weapons an overhead slam.

## 0.8.30 (2026-12-11): Fix a server crash from air combos (#3122)

An air combo no longer crashes the server when a blow sets off another one in the same moment.

## 0.8.31 (2026-12-11): Vanilla+ combat: a blow a foe's poise shrugs off still shows (#3127)

- When an enemy's poise takes your blow (no stagger, its swing goes on), the part you struck now twitches, so the hit reads as one that landed. Its attack is not interrupted.
- The same goes for a player whose heavy armour carries their wind-up through a blow.
- Enemies with a weapon or fists up, a levelled pike or a guard now show a blow's flinch, and their reflex or shaky block, over that stance. Before, they showed nothing.

## 0.8.32 (2026-12-11): Close bed shot stays in the room (#3128)

- The close shot of two in one bed (`CloseShot`) no longer climbs up through a low ceiling or out through a wall: a block in the way brings the camera in nearer the two of you instead. Vanilla+ gets this too.
- Built; not played.

## 0.8.33 (2026-12-11): a tap loots any corpse, falling, dying or slumped against a wall (#3129)

- Andy (2026-12-11, clip): "right click tap looting didnt seem to work until the mob was on the ground, it should work with a tap on any corpse."
- **Why it failed**: a body only counted as on the ground while its ragdoll touched it. One still keeling over as it dies (steered without gravity), or sat slumped against a wall after a throw, never did, so it counted as falling: the body menu had no rows ("There's nothing you can do for ... just now"), the sneak tap and double tap did nothing, and a click caught it into your arms.
- **Fix**: `CorpseRagdoll.footing()`: touching the ground, asleep, propped or sliding on a wall, or keeling over on its feet counts as on the ground (entity `onGround` and tumbling follow it). New `CorpseEntity.lootable()` (`lyingLoose()` without the falling test) gates the menu's search, pull-arrow and take-bone rows, the search bar and opening the screen; `lootGesture`/`sneakTap` no longer refuse a falling body.
- **Bodies really in the air** (thrown, dropped, blown off a ledge): a tap of an empty hand loots them too; a hold catches them into your arms once it's plainly a hold (0.2 s, was the first click); sneak + hold lifts as on the ground. Just let go of (the 1 s grab cooldown), a tap still loots, the hold takes nothing.
- Unchanged: bodies in a cart, on a meat hook, held, dragged, burning, fading or ash.
- Built; not played.

## 0.8.34 (2026-12-11): Vanilla+ first person set up like Reason's (#3130)

- With First-person Model loaded (the 26.4 Kitchen jar carries it), your own body in first person has the top of its torso cut off at the waist, so looking down shows your body, not your collar and shoulders.
- Riding with something in hand shows the plain first-person hand and item, since the body's hand sits out of view in a saddle, boat or cart.
- A held spear hides the body's own arms and items, so you no longer see two spears at once.
- First-person Model stays out of the title-screen panorama shots.
- Its "Toggle Firstperson" key comes off F5 and F6 once per install, so switching the camera no longer switches your body off. Controls can set it again.
- All of this is off when Jaymo's Powers is installed, which does the same itself.

## 0.8.35 (2026-12-11): gibs: the old chunks are back (#3131)

- **Old chunks back**: Andy (two clips of bodies blown apart): "we need to go back to our old gibs, these chunks are too uniform and cartoony". The torn 3-8 pixel slabs with pale meat sides (the 2026-12-03 rework) are gone: a chunk is a whole box of the body again (a head, an arm, a leg, a piece of trunk), each its own shape, shrunk to at most 9 pixels, as it was before that rework.
- Kept from that rework: a chunk still wears the skin the body is really drawn with (an old dead zombie's chunks wear its own skin, not the game's zombie skin), pieces still tumble and settle, and soft pieces still drip blood.
- **No squash**: a chunk no longer slaps down squashed and springs back; it lands as it is (organs and gut still squash).
- Classes: `client/corpse/GibRenderer` (whole boxes again, slab code removed), `corpse/Gib` (no squash for chunks).
- Built; not played.

## 0.8.36 (2026-12-11): Crowd fights hold their turns when players are in different dimensions (#3137)

- **Crowds** (Vanilla+ combat): with one player in the Overworld and another in the Nether (or the End), each dimension's crowd step let go of every foe that wasn't waiting in its own dimension, so the other crowd's waiting foes swung out of turn and stopped circling. Each dimension now only lets go of its own foes (`pw/combat/Crowds`).
- Built; not played.

## 0.8.37 (2026-12-11): no steel ring from figures on screens (Vanilla+ copy) (#3144)

- Kitchen's copy of the weapon stances (used without Jaymo's Powers) gets the same fix: a figure drawn on a screen holding a weapon no longer plays the weapon-draw sound every frame. New `GuiFigureMixin` (combat client mixins), `ArmedPose.figureDepth`.
- Built; not played.

## 0.8.38 (2026-12-11): Foes waiting their turn swing again after a reload (#3139)

- **Foes stuck waiting their turn** (`pw/combat/Crowds`): a foe waiting its turn round a player carries a tag that is
  saved with it, but the list of who is waiting lives only while it stays loaded. One that was waiting when its chunk
  unloaded or the server stopped came back still tagged with nothing to take the tag off, and never wound up a blow or
  closed in again. Any mob loaded in now has the tag cleared; it waits again only if a crowd puts it back in line. Same
  in Reason and in Vanilla+.
- Built; not played.

## 0.8.39 (2026-12-11): Ground butchering always gives food (#3150)

- Chopping a body up where it lies now always gives at least one of the animal's food drops. Before, the rough job's halving could leave you with only hide or bones.
- A butcher block, a meat hook and a village butcher still give more.

## 0.8.40 (2026-12-11): Loot and gear drop where no body is left (#3149)

- **Fix**: a mob that died where Kitchen leaves no body (the Other World, or one unmade by a vaporizing blow from Jaymo's Powers) dropped nothing: its death loot and the gear it would have dropped were caught for a corpse that never appeared. Now it drops them loose where it died, as the game has it.
- `LivingEntityMixin`: the death-loot catch skips mobs in a no-body place (`Corpses.inNoCorpseZone`); and if a mob is marked to leave no body only after its loot was caught, what was caught (and the gear kept on for the body) drops loose instead of vanishing with it.
- Built in CI; not played.

## 0.8.41 (2026-12-11): Vanilla+ strings: new weapon swings and sixteen punches (#3153)

- The Strings screen (] wheel) has more swings to set a string from, beyond each weapon family's own Fiery swings:
  - **Pommel strike**: swords, rapiers, daggers. **High backhand cut**: swords, axes, daggers, claws. **Spinning chop**: swords, axes, maces.
  - **Rising cut**: greatswords, axes, staves, polearms. **Reaper's chop**: greatswords, hammers, polehammers. **Shove and thrust**: spears, polearms, polehammers, staves.
  - **Quick chop**: axes, maces. **Rising hack**: axes, hammers. **Switch-blade cut**: daggers, claws.
- **Fists** can pick any of 16 punches alongside the gauntlet's own blows: jab, cross, tight lead and rear hooks, uppercut, long straight, pull counter, lead hook to the body, shovel hook, lead uppercut, double jab, jab to the body, stepping straight, overhand, check hook and cross to the body. Each has its own animation from the fist stance, and in first person lead punches come off the lead hand, hooks sweep in, uppercuts rise and body shots go in low.
- **Body shots** count double against a foe's poise, so it flinches sooner.
- The new swings are as quick as their family's own, and a held click still makes any of them a heavy or a launcher. All are open from the start.
- Classes: pw/combat/StringMoves (new), CombatMode (Family.pace, extras), StringPicks (options, allowed), ClashPoise/Poise (share), client StringsScreen, FirstPersonCombatStance; clips from tools/kitchen_string_clips.py.
- Built; not played.

## 0.8.42 (2026-12-11): NPCs climb up to a foe standing at a ledge's edge (#3159)

- Kitchen's freerunning copy (used without Powers) gets the same fix: chasers head for the block you stand on at a ledge's edge, not the ground under you (`Footing.cell`, `EntityTrackerFootingMixin`, `GroundPathFootingMixin`), and climbs from dirt path, farmland, mud and soul sand get a little more reach (`NpcClimb.CLIMB_HEIGHT` 2.15, `CATCH_HEIGHT` 3.15).
- Built; not played.

## 0.8.43 (2026-12-11): flesh chunk gibs, illager corpses lose the right arm (#3162)

- `Gibs.fleshChunk`: the small meat chunk thrown when a heavy hit takes a chunk out of a body or corpse (called from Powers' wound gouges); soft bodies only, small bodies none.
- Illager-shaped corpses (folded arms) that lost an arm unfold their arms so the body shows only the arm it kept (`Severed.unfoldArms`); Entity Model Features' rebuilt bodies skip the cached part lookups.
- Built; not played.

## 0.8.44 (2026-12-11): Climb out of the water onto a boat, jetty or bank (Vanilla+ freerunning) (#3170)

- Kitchen's copy of the ledge moves (used when Jaymo's Powers isn't loaded) gets the same swim-up catch as Powers: at the surface, forward and Jump into an edge in reach catches it, and holding forward pulls up and over onto it. Edges under the water aren't caught.
- `pw.client.LedgeClient.tryGrab`.
- Built; checked by compiling. Not played.

## 0.8.45 (2026-12-11): Vanilla+ fights as vanilla unless combat mode is on (#3172)

For players who prefer vanilla combat (Andy's picks, 2026-12-11). Each player goes by their own switch; Reason (with Powers) is untouched.
- **The switch:** only the grave key or the ] wheel's Combat Mode slot turns it on or off. Hits, hostiles in sight and lock-ons no longer do. It starts off the first time and then stays as you left it (`config/jaymoskitchen-views.txt`, `combat_mode`). A blade is heard drawn going on and sheathed going off (new `armed.sheathe` sounds, `tools/gen_sheathe_sounds.py`); nothing on screen.
- **Your blows with it off:** vanilla swings, cooldown, sweep and knockback; no stance poses, no grip, blade style, two blades, hit streak, flourish, clash, blade lock, crit cue or dull edge. Our damage rules still count: the weapon kind's best distance and armour met by cut, thrust or blunt. Falling attacks stay. The lock-on is the camera's only.
- **Right click with it off:** a shield blocks as in vanilla; weapons' right click is vanilla's; F swaps hands.
- **Moves with it off:** no shove, bash, kick, grab, execution, shield bang, shield vault or weapon throw.
- **Hit with it off:** a vanilla hurt (no posture, stagger, hit-stop, camera kick, red edges, armour holes; vanilla armour sums) with a light screen shake.
- **Mobs** keep their own moves against every player (glints, lunges, pounces, crowds, ground strikes). Mobs fighting mobs, golems or wolves fight as vanilla.
- **Looks kept:** a player's blow on a creature still shows its flinch, bone and metal sounds, sparks, thud and white flash. Kitchen's corpses, knock-limp ragdolls, get-ups and gibs stay for everyone.
- Classes: pw/combat/Fights (new: `ours`, `blowsOurs`, `lands`, `damageRules`, `shown`) gates Poise, Stagger, HitStop, Impacts, HitShare, Blows, Guard, GuardKey, Clash and the rest; client CombatModeClient (no rouse), ViewToggles, ArmedPose, HitWeightClient, FinisherClient, ShoveClient.
- Built; not played.

## 0.8.46 (2026-12-11): Get up quicker; your swings on your first-person body (#3173)

- Knocked down, pressing Shift or the roll key gets you up sooner. You stand as soon as the body stops tumbling, and the get-up takes half the time. Pressed while already getting up, the rest of it goes at that pace.
- With First-person Model, your swings, heavy wind-ups and punches now play on your own body in first person. Before, they were left off it, so nothing showed. Rolls still tuck the body instead of tumbling it under the camera.
- Holding attack through the end of a heavy, after clicking a moment too early, now starts and charges the next blow once the last one is done. Before, that early click was dropped, so holding did nothing.

## 0.8.47 (2026-12-11): Joining a server on a different version says which mod to update (#3177)

- A client whose Jaymo's Powers, Kingdoms or Kitchen version differs from the server's is turned away at join with
  Fabric's "Required mod versions are mismatched!" screen, listing each mismatched mod with your version and the
  server's (Local / Remote). Before, the join went through and the player was dropped moments later with
  "Connection Lost ... Failed to decode packet (fabric:attachment_sync_v1)" whenever synced data had changed
  between the two versions (Kitchen 0.8.46's get-up data vs a 0.8.44 server, 2026-12-11).
- fabric.mod.json `custom."fabric:mod_protocol_v1"`, `require_client: "=<version>"` (Fabric Mod Protocol API).
  Only the client is checked: a client with our mods can still join a server without them.
- Every release now needs the server and every player on the same jars (pbdr + the new zip).
- Built; join not tested in game.

## 0.8.48 (2026-12-11): Vanilla+: weapons count as weapons again (grip, throw, guard), swings at the ground are swings (#3178)

- Kitchen's BoxingGear stand-in answered every item as worn boxing gear, so Armed.kind saw no weapon in any hand:
  the ] wheel's Grip said "Nothing in hand to change your grip on" with an axe (Andy, clip 2026-12-11 15-06-09), and
  everything else keyed on it was off too: Q weapon throw, the weapon guard's hold check, shove with a weapon,
  two-handed guard weight and footing, heavy-weapon load, blade sounds, crit cue, third-person armed poses and the
  first-person weapon stance. It now answers "not gear" for everything, as Powers' does for non-boxing items.
- Combat mode: a click at a block with no foe about was taken as a dig for anything but a pick/shovel/hoe, so axe
  swings at the grass and ground drew nothing (the "animations stopped after the first few strikes"). A weapon now
  digs only a block it's the tool for (an axe at a log, not instant plants); anything else is the string's blow.
  Sneaking still digs anything; empty hands and non-weapons keep the old rule.
- Grip's "need Might" overlay now says Strength II (Kitchen has no Might).
- Built; not tested in game.

## 0.8.49 (2026-12-11): Vanilla+: an axe has two grips (#3180)

- An axe now swings as a one-hander in its own grip: the sword's stance, walk and string (Fiery's sword clips), with
  the axe's own extra swings still pickable. Taken in both hands from the ] wheel's Grip it's the great weapon's
  stance and string. Before, the axe was always the greatsword's, so both grips looked the same (Andy, clips
  2026-12-11 15-24-22 and 15-24-47).
- A great axe Better Combat holds two-handed is still the great weapon's. Maces and hammers are unchanged.
- Axe string picks are now made from the sword's swings; any old pick that no longer fits falls back to the plain swing.
- Built; not tested in game.

## 0.8.50 (2026-12-12): Take All on your own body puts your gear back as you had it (#3190)

- On your own body, the loot screen's Take All now puts each thing back in the slot it had when you died: armour
  worn again, the off hand, and the same hotbar and inventory places. The hotbar slot you had picked is picked again.
- If something else is in a slot now, that item goes wherever there's room, as before. Things other mods left on the
  body (harness, baubles) still go into the inventory. Other people's bodies are unchanged.
- Built; not tested in game.

## 0.8.51 (2026-12-12): Vanilla+ combat mode: a tap at a downed foe is a swing, holding executes (#3191)

- In combat mode every click at a foe that was down under a third of its health, or reeling with its posture broken,
  was taken for an execution: the swing was dropped, and if no execution began nothing happened at all. So after a
  swing or two knocked a zombie down, the swings stopped showing (Andy, clips 2026-12-11 19-09-59 and 19-10-12).
- Now a tap there throws the string's next blow as anywhere else (a plain blow, never a heavy). Holding attack on them
  for 0.3 s starts the execution, and the blow under way is cut as it begins.
- Out of combat mode nothing changes.
- Built; not tested in game.

## 0.8.52 (2026-12-12): Freerun moves work straight away in a second world (#3184)

- Vanilla+ freerunning: in single player, after playing one world and opening another in the same game, Long Jump, Leap, Air Roll, Swim Burst and Breach no longer stay locked until the new world's clock passes the old one's. Their last-used times are cleared when the server stops.
- `pw/freerun/moves/RunMoves` clears `LongJump`, `Breach`, `AirRoll`, `SwimBurst` and `Leap` on `SERVER_STOPPING` (same fix as Powers).
- Built by CI; not played.

## 0.8.53 (2026-12-12): A hooked fish saved mid-fight swims again after a crash (#3189)

- Vanilla+ fishing: a shark held on the line, or a fish grown to its weight while hooked, no longer stays that way if the game was saved during the fight and then crashed. Before, the shark's AI stayed off for good and the grown fish kept its bigger size.
- `pw/fishing/FishingReal` tags a hooked fish while the fight lasts (`jaymoskitchen.fish_held`, `jaymoskitchen.fish_grown`); one that loads with a tag and no fight gets its AI back and its normal size (same fix as Powers).
- Built by CI; not played.

## 0.8.54 (2026-12-12): birds give raw chicken (#3194)

- **Birds have meat**: a grown bird whose own loot has no food in it (a parrot, crow, pigeon, crane, owl, seagull and the like) now leaves a body holding raw chicken: one for a small bird, two for a big one (at least 0.9 blocks wide or 1.2 tall, such as a crane, an eagle or an emu). Butcher it, crack it with a rock, or eat it raw once that lands. A chick has none; a chicken keeps its own drop. How it died still spoils some, as with any meat.
- Classes: `corpse/Corpses` (`birdMeat`, called in `spawnCorpse`).
- Built in CI; not played. Check: shoot a parrot or pigeon, butcher the body with an axe or knife, and see raw chicken come out.

## 0.8.55 (2026-12-12): limp mobs can thrash (#3196)

- `MobRagdolls.thrash(Mob, strength)`: flings a limp body's hands (and feet, half as hard) a random way, so it flails as it flies or lies; it also keeps the body from counting as settled. Used by Kingdoms' grave gnawer when it is knocked down.
- Built; not played.

## 0.8.56 (2026-12-12): Skeleton bodies hold together until struck or stripped (#3198)

- A skeleton's body no longer falls apart 3.5 seconds after it dies. It lies whole until 3 blows land on it (any blow:
  yours, a mob's, an arrow, a small blast) or until nothing is left on it and the loot screen is shut. Then its limbs
  and skull come loose and bones scatter, as before.
- A crushing blow or a big blast still breaks it at once.
- A whole skeleton can still get back up later; one that has come apart stays down.
- Every skeleton kind that came apart before (strays, bogged, wither skeletons, modded ones), in both packs.
- Built; not tested in game.

## 0.8.57 (2026-12-12): eat a body raw (#3197)

- **Eat it raw**: a tap on a body (with Jaymo's Powers) now has an "Eat ... raw" row for anything with flesh on it, people too, when you're hungry or have room in your stomach. In Vanilla+, a tap on an animal's carcass starts it. You go down on one knee at it and eat on your own, a bite every 0.6 s with a red bar filling for each piece, until you're full, step away or it's gone.
- **The bites**: torn at as the scavengers tear a body: it tugs with each bite, blood and small chunks fly, the flesh goes in patches, and a limb (then the belly, then the head) comes away with each piece; the trunk last. Your hands go down to it and back up to your mouth with each bite.
- **What you get**: each piece is one of the body's own meat out of what's left of it (as butchering works it out), eaten as that food: its hunger, a stomach slot and raw meat's chance of sickness. A monster's flesh is rotten flesh; a body with no meat in it (a villager, a player) gives rotten flesh, one a piece. A rotting body always makes you sick; one burnt through is cooked and safe. Whatever you don't eat is still there to butcher; eaten up, the bones, hide and what it wore are left where it lay.
- **Kingdoms**: eating a settlement's dead in its land counts as grave robbing, a crime if seen.
- Classes: `corpse/RawEating` (new), `corpse/CorpseMenu` (the row), `corpse/CorpseEntity` (the Vanilla+ tap, `takeOne`, `resetBites`, `tearApart` without the leftover flesh), `corpse/Scavengers` (the bite's look and sound shared as `chew`/`partOff`), `corpse/Gnawing` and client `corpse/GnawPose` (the one-knee pose), `stomach/RawFood` (`sicken`).
- Built in CI; not played.

## 0.8.58 (2026-12-12): Over-the-shoulder camera (#3201)

- F7 puts the view over your shoulder; F7 again goes back to first person. F5 still cycles the game's own views.
- O swaps shoulders, and the view moves to the other shoulder by itself while a wall is close on your side.
- The crosshair shows over the shoulder and sits where your aim lands.
- The view pulls in at walls, and your body turns see-through when the camera is right on top of you.
- Stands aside when Shoulder Surfing Reloaded is installed.

## 0.8.59 (2026-12-12): Execution camera (#3203)

- Your executions, and one done to you, are filmed in cuts round you instead of from behind your back:
  - a wide shot from the side for the grab and wind-up;
  - a close shot on each blow, pushed in a little as it lands;
  - a low shot from behind the one taken, looking up at you, for what comes after.
- The HUD clears and black bars slide in while it plays.
- A shot that would sit inside a wall is taken from the other side, or else from over your shoulder.
- On by default; switch it with Execution Camera in the ] wheel's Skills slice, beside Sprint Widening.
- Built; not played.

## 0.8.60 (2026-12-12): Vanilla+ combat mode works again after you die (#3220)

- Combat mode left on when you died stayed on for you but came back off on the server. Every click in it was then
  swallowed and nothing was thrown, until combat mode was switched off and on again.
- Now your new body tells the server combat mode is on as soon as you respawn.
- Built; not tested in game.

## 0.8.61 (2026-12-12): Vanilla+ combat mode: the stance and swings keep showing after a swing or two (#3221)

- When a swing or a parry handed back to the stance, the blend between them was set up as a fade out, and the
  animation library never takes a fade out off again. Once it had run longer than the clip playing, it hid that clip and
  every one after it. So after a swing or two your guard dropped, your arms hung, and every later blow showed only as a
  plain arm swing, though the blows still landed (Andy, clip 2026-12-11 21-39-30).
- Now the stance blends in from where the swing left your body, and the blend is taken off once it's done.
- Built; not tested in game.

## 0.8.62 (2026-12-12): Raw eating is for small birds and goes a mouthful at a time; bigger bones; a gore switch (#3224)

- **Raw eating** (Andy, Vanilla+: "the corpse eating should only be for small birds, and sequential"): only a grown small bird with its meat in it (a pigeon, a parrot, a crow, a chicken) can be eaten raw now, by the tap on its carcass or Powers' "Eat it raw" row. A sheep, a cow, a big bird (a crane, an emu), a chick or a person is butchered instead, and a tap on one gives the lift hint again. Each piece of meat goes down in four mouthfuls of three bites, a bite every 0.8 s, so a small bird takes about ten seconds; the bird goes bare a little with each mouthful, the bar fills over the whole of it, and the meat is eaten (hunger, stomach, raw meat's sickness) with the last mouthful (`RawEating`, `Scavengers.chew`).
- **Bigger bones** (Andy: bones and ribcages came out tiny beside the offal and intestine piles; his pick, bigger bones): ribcages, spines, skulls and bone shards are drawn half again as big as a body's other insides, a small body's never under three quarters of a man's, and a bone a bite cracks off is 0.7 of a whole one, not 0.4 (`Gibs.boneSize`). Flesh lumps and gut piles stay as they were.
- **Gore switch** in the ] wheel's Skills slice (bone icon, beside Execution Camera), for a pack without Jaymo's Powers: Gore off hides gibs and their drips, draws bodies whole and keeps rot from showing bare bone, as Powers' streamer safe does. On till switched off; kept in `config/jaymoskitchen-views.txt` (`ViewToggles.gore`, `StreamerSafe`). Gut piles on the ground (they're blocks) still show with it off.
- Not built here (the build machine couldn't reach Fabric's maven); not tested in game.

## 0.8.63 (2026-12-12): Dismemberment for Vanilla+: a blade takes heads, arms and legs off mobs (#3225)

- Andy (Vanilla+, 2026-12-12): "return the gibbing and dismemberment", and his pick, port Powers' severing into the Kitchen. A slim copy: a sword, axe or other blade can take a part off a mob built like a person (zombies, skeletons, villagers, illagers, piglins). Where the blow lands picks the part (high for the head, low for a leg, the side for which arm or leg). Players never lose parts.
- A killing blow takes the part it lands on 30% of the time, the head too, and the body lies without it. A heavy blow that doesn't kill (a third of the mob's health or more) takes an arm or a leg 12% of the time, never the head. Armour over the part lowers the chance (3% a point, at most 60%, as in Powers).
- A mob fights on without the part: an arm gone drops what that hand held, and with both gone a zombie can only bite and the rest only kick; a leg gone slows it hard, both all but stop it. The part flies off as a lump of its own flesh with the bone it was cut through (a skull for a head), and the mob is drawn without it. With the Gore switch off it's drawn whole.
- `pw.core.Severing` (new), `pw.core.Dismember` (the lost parts kept and synced, so the armless and legless fighting already in the port reads them), `Gibs.severed`, `LivingEntityRendererMixin`. Stays off with Jaymo's Powers installed, with the rest of Kitchen's combat.
- Not built here (the build machine couldn't reach Fabric's maven); not tested in game.

## 0.8.64 (2026-12-12): Food waits 5 minutes before it starts to rot, and stacks with different dates join (#3227)

- **A 5-minute wait**: food you pick up, cook or take out of a chest has no freshness date (and no freshness bar) for its first 5 minutes in your inventory. The 5 minutes count from the first undated piece of that kind, so everything of a kind you gather in that window gets the same date and stays one stack. Andy: "items that expire shouldnt start to deteriorate until 5m in your inventory, that way more items can stack".
- **Stacks join**: stacks of the same food with different dates join into one in your inventory (every few seconds, not while you're eating) and in a chest or barrel when you open it (both halves of a double chest). The joined stack takes the older date, so nothing gets fresher by stacking. Food still in its 5-minute wait doesn't join until it's dated.
- **Unbled meat** follows the same rules: its 3-day clock starts with the freshness clock, after the 5-minute wait, instead of the moment it's cut, and unbled cuts of different days join taking the older day. Unbled and bled meat still don't mix.
- `fresh/Freshness` (`GRACE_TICKS`, `WAITING`, `stamp`, `join`, `sameFood`), `butchery/Spoilage` (`PENDING`, `started`, `setDay`; `mark` no longer takes a day), `corpse/CorpseEntity` (the two `Spoilage.mark` calls).
- Built in CI; not played.

## 0.8.65 (2026-12-12): A dead player's body wears their armour, lying and swinging with it (#3228)

- Andy (Vanilla+): "player corpses dont animate the armor they are wearing". A dead player's armour was left standing in their death pose beside the body, which was drawn bare.
- The body now wears the armour they died in (copied from what the body carries, only for drawing), posed with every limb: ragdoll, carried, hanging and lost parts.
- The dead player's own armour and held items are no longer drawn while their body is by.
- The armour is on Kitchen's own model layers, so animation packs that move a standing player's armour leave it with the body.

## 0.8.66 (2026-12-12): Hold Q to throw any item (#3229)

- Andy (Vanilla+): "hold to throw wasnt working on items". Vanilla+ only had the combat-mode weapon throw, so holding Q with anything else just dropped it.
- Now a tap of Q drops as before, and holding Q winds up and throws what's in hand on release, further the longer it was held (up to about a second). Ctrl throws the whole stack.
- In combat mode with a melee weapon in hand, Q is still the weapon throw.

## 0.8.67 (2026-12-12): Lock-on lets go when you look away, and only pulls your view inside a small deadzone (#3230)

- Andy (Vanilla+, 2026-12-12): "No more view dragging outside a small deadzone from your target ... looking away should break the lock, while it stays magnetic within the deadzone". An old lock kept dragging the camera back and, in combat mode, kept every swing on the locked one, so he couldn't hit who he was looking at.
- The lock now only pulls the camera while the crosshair is within 10 degrees of where it aims (the body part picked with the wheel) or on the target's body. Inside that it stays magnetic as before.
- Turn the camera out of it with the mouse and a combat lock lets go at once: no pull back, and your swings hit whoever you look at again. The social lock (out of combat mode) also stops pulling, and lets go after 1.5 s looking away, as before.
- A target that moves out of the deadzone by itself while your mouse is still (a mob dodging or running) is still followed; only your own turning breaks the lock. Turning the mouse during the short ease right after you press lock on a target far off the crosshair breaks it too.
- `pw.client.LockOnClient` (`DEADZONE_DEGREES`, `HAND_STILL_DEGREES`, `inDeadzone`; `AWAY_DEGREES` and `offCrosshair` replaced). Client only.
- Built in CI only (this machine can't reach Fabric's maven); not played.

## 0.8.68 (2026-12-12): Locked-on swings also hit the other enemies you're fighting (#3231)

- Andy (Vanilla+, 2026-12-12): "there still seems to be a problem hitting enemies i am not locked onto. I made the change to avoid aggroing your allies in dense combat, but maybe there should be an override for vanilla+".
- The cause: while locked on in combat mode, a swing struck only the locked foe (Andy's Nov 27 rule for Powers). Since 0.8.67 the lock lets go only when you turn more than 10 degrees off it, so an enemy right beside the locked one stayed in the deadzone and every swing passed through it.
- Now a locked-on swing (and its sweep or cleave) also lands on anyone else in its arc you're fighting: a monster, a mob that's after you, or one you hit or were hit by in the last 10 seconds. Everyone else is still spared: villagers, golems and other neutral mobs that aren't after you, pets, your mount and other players.
- Kitchen's combat only runs without Powers, so Powers keeps the locked-foe-only rule.
- `pw.combat.LockedSwings` (`foe`, uses `StrayBlows.fighting`). Server side.
- Built in CI only (this machine can't reach Fabric's maven); not played.

## 0.8.69 (2026-12-12): Right-click climbing for everyone in Vanilla+ (#3232)

- Andy (Vanilla+): "I am for some reason unable to climb?" Holding right-click with empty hands at a wall waited on Climber rank 1. In Powers that's a skill-tree pick, but in Kitchen it takes practice level 3 (45 practice points, at most one every two seconds of freerunning), so a new Vanilla+ player's right-click did nothing.
- Now right-click held with empty hands climbs from the start, as jumping at a wall holding forward already did. Climber's ranks still lengthen the grip and speed the climb.

## 0.8.70 (2026-12-12): Mobs getting up no longer sink through the floor (#3233)

- Andy (Vanilla+, 2026-12-11, a clip): "enemies clip through the floor on getup".
- The cause: a knocked-down mob is stood up at the lowest point of its ragdoll as it lay. The physics lets a resting part sit a few thousandths of a block into the floor, so the mob's feet started just inside the floor block, and once its own gravity came back the game let it fall straight through that block (it only stops a fall onto a block top the feet are above).
- Now the feet are lifted onto the top of any block the standing mob would sink into (at most a step, 0.6 blocks), so it gets up on the floor.
- `ragdoll.MobRagdolls` (`getUp`, `standY`). Server side. Players weren't affected (their client puts them).
- Built in CI only (this machine can't reach Fabric's maven); not played.

## 0.8.71 (2026-12-12): Attack tells show their line as a shape: a straight line, an up arrow or a down arrow (Vanilla+) (#3235)

- **Shapes**: Kitchen's copy of Powers' attack tells (Vanilla+). A mob's blow at a player shows, beside its star, nine motes about half a block tall: a straight line across for a middle blow, an up arrow for a high one, a down arrow for a low one. They start loose and dim, drift together, and stand solid and full bright for the last 0.8 s before the blow lands. White or red as the star. They face your camera, ride the mob, and go when the blow is called off. Replaces the old 4-speck streak (the middle had none).
- **Timing** (Andy's picks): a plain blow winds up 1.1 s (was 0.7 s): 0.3 s gathering, 0.8 s solid. A veteran pressing you and a punish for a missed swing wind up 0.8 s, solid at once (were 0.5 s and 0.3 s). A red charge still has no set length (now 0.8 to 1.5 s) and its star and shape come out, already solid, 0.8 s before it lands (was 0.45 to 0.6 s).
- **Feints**: a veteran turns the blade only while the motes are still gathering; the old shape's motes scatter and the new one gathers. A solid shape is always the real line.
- Classes: `pw/combat/AttackTells` (`Shape` particle, timings, feints), client `pw/client/combat/TellShapeParticle` (new), `TellGlintParticle` (registers it, clears it on a called-off blow). Texture `particle/tell/tell_mote.png`.
- Built in CI only; not played. Vanilla+ needs the 26.4 jar and a pack bump after this merges.

## 0.8.72 (2026-12-12): Corpse controls in Vanilla+: tap drags, hold lifts, sneak + right-click sets it down (#3237)

- Andy (Vanilla+, 2026-12-12): "a single tap right click should drag whatever corpse, holding right click from there charges up the heave, and shift right click should set it down where you are looking, telling you if it is to heavy to do so, then a right click hold lifts into the hands and the same throw/ drop mechanics".
- Only without Jaymo's Powers' body menu (Vanilla+). In the Powers pack a tap still opens the body menu and a hold still drags.
- A lying body, empty hand: a right-click let go before it's a hold (under 0.8s) takes hold of it the moment it's let go (timed on the client, `TapBody`): dragged, a small one taken up by the neck. A hold of 0.8s lifts it into the arms; one too big for you is dragged instead and you're told. A grown small bird you could eat raw is still eaten on the tap. Sneak + a tap still opens the loot screen. A quick second tap on the body you just took lets it go and opens its loot screen (not a carcass).
- Dragging: right-click held still charges the heave; sneak + right-click on a block sets it down there (swung over onto it), or tells you it's too heavy and keeps it in your hand; at the air it's laid down where it lies. Left-click still lets go. Carrying: unchanged (right-click sets down or drops, sneak + hold throws).
- Before, a tap looted (arrows first) and the tap on a carcass started raw eating or gave a hint; arrows now come out from the loot screen.
- `corpse.CorpseEntity` (`tapTake`, `doubleTapped`, `takeUp`, `setDownFromDrag`, `takeHoldTick`, `tickPress`), `net.Payloads.TapBody`, client `LootGesture`, `MinecraftUseMixin`. New lang part `drag_tap.json`.
- Built in CI only (this machine can't reach Fabric's maven); not played.

## 0.8.73 (2026-12-12): Executions show your weapon in your hand (#3236)

- Andy (Vanilla+, clip 2026-12-11 23-28-18): an execution "didn't show the weapon in my hand". His arm swung up empty while the axe stayed low by his hip, and it came back to his hand only at the end.
- The combat-mode stance clip kept playing under the execution. The weapon followed the stance's arm while the arm you see followed the execution, so the two split apart.
- Now no stance or swing clip plays during an execution, so the weapon moves with the arm.

## 0.8.74 (2026-12-12): Grab a wall in midair with Space or right-click, from a longer fall, and out of the water (#3243)

- Andy (2026-12-12): "can you make the wall climb activate while pressing or holding space in midair on the wall, or also right click so its consistent with climbing? i cant get onto the boat reliably after falling or jumping off". His picks:
- **Space**: in the air, pressing or holding Jump at a tall wall you face grabs it, with or without forward (it took forward + Jump). Holding Jump from the jump grabs as soon as you're close enough. With Freerunner 2, the kick off the wall ahead now takes Back, A or D held with Jump; a wall beside you still kicks with Jump alone. Jump also catches a ledge you face as forward does (not with A or D held alone).
- **Right-click** (empty hands, everyone in Vanilla+): grabs the wall rising or falling (it grabbed only while rising; falling it was always the wall slide). Falling too fast to grab, it slides you down the wall first and grabs once you're slow enough. Sneak + right-click only slides, as does right-click at glass, ice or leaves, or once the grip is spent.
- **Falls**: a wall can be grabbed from a fall of about 6 blocks (it was about 3), `Freerun#CLING_CATCH_FALL` 0.6 to 0.9. The pole grab uses the same limit.
- **From the water**: treading water at the foot of a wall that rises over your head, Space or right-click held pulls you up out of the water against it, and you grab it once clear (three ticks out of the water, so the server sees you dry). Lower edges are still the ledge grab's.
- `pw.client.freerun.FreerunClient#tryStart`, `#waterClimb`, `Freerun#canClimbFromWater`, `LedgeClient#tryGrab`.
- Vanilla+ only: Kitchen's freerunning, which runs only without Jaymo's Powers (Powers has the same change for Reason).
- Built in CI only (this machine can't reach Fabric's maven); not played.

## 0.8.75 (2026-12-12): The crosshair cue's dots form the blow's arrow (Vanilla+) (#3252)

- **Crosshair cue**: Andy (2026-12-12): "I also need the arrow to form from the existing indicator particles near the crosshair". The five dots that close on the crosshair for an incoming blow now gather into the same shape as the motes beside the mob's star: an up arrow for a high blow, a down arrow for a low one, a straight line across for the middle. They gather as the motes do and set with them, upright, on the side the blow comes from, a little further out than the arc so they clear the crosshair. Colours, gold window, pulse and ring are unchanged. A feint re-forms them into the new line's shape. A blow with no shape (a player's swing) keeps the arc.
- Classes: client `pw/client/combat/IncomingBlowsClient` (shapes), `TellShapeParticle` (`line`, `formed`).
- Built in CI only; not played. Vanilla+ needs the 26.4 jar and a pack bump after this merges.

## 0.8.76 (2026-12-12): Vanilla+ carry action card; sneak + tap right-click searches a body you hold (#3253)

- Andy (Vanilla+, 2026-12-12): "when carrying anything, the possible actions should show like they do in reason, and a shift right click while dragging or lifting should open the inventory too"; his pick for the shared input: "Tap opens, hold places".
- Only without Jaymo's Powers' body menu (Vanilla+). The Powers pack keeps its own hint card and inputs.
- Dragging or carrying a body shows a card in the top right (client `corpse.CarryCard`, drawn like Powers' TipCard): a gold title, then the actions one to a line, wrapped. It comes up when you take hold (or switch from dragging to carrying), stays 9s and fades. The long "Dragging it..." action-bar line is no longer sent there.
- Sneak + right-click on a body you drag or carry is timed (client `corpse.SneakPressClient`): let go within 0.4s, it lets go of the body and opens its inventory (`TapBody` second tap, `CorpseEntity#doubleTapped`); held 0.4s, a dragged one is set down where you look (as before) and a carried one's throw winds up (as before, from 0.4s in). A hand-sized body held by the neck, or a carcass, isn't let go by the tap.
- `MinecraftUseMixin`, `CorpseEntity` (`drag`, `doubleTapped`), new lang part `carry_card.json`; `drag_tap.json` loses `dragging_tap`.
- Built in CI only (this machine can't reach Fabric's maven); not played.

## 0.8.77 (2026-12-12): Vanilla+ guard: every raise starts in the middle, and the middle stops everything for wind (#3254)

- **Every raise starts in the middle.** Pressing F always brings the guard up on the middle line, whatever line it was on last time, so you never have to scroll back to it: let go and press F again for a middle block. F + scroll still steps it high or low while it's up.
- **The middle guard stops every blow from the front whole**, high, middle or low, and arrows too. Each blow it stops costs wind (the sprint bar): half a point of wind per point of damage, at least half a point, with Iron Guard 0.35 a point (a full bar is 20; a zombie's 3 costs 1.5). A shield still costs no wind.
- **Out of wind, the guard drops.** The blow that empties your wind is still stopped, then the guard breaks (the old guard-break stagger) and stays down while you're winded, until the wind is back to a quarter. Sprinting yourself winded holds a weapon's guard down the same way.
- **Raised bare fists** are a middle guard now: they stop the blow whole for wind instead of letting half through, and stay down while you're winded.
- **High and low keep their bonuses**: the covered line is stopped whole with a longer parry window, a shield's matching block repels, and the open line still gets through.
- **Every parry plays the clash's burst** (Andy's clip at 23 s, a clash won bare-handed): the black-and-white frame with the orange ring round the crosshair, and the clash's bigger sparks and ring. Before, only a perfect parry, a clash won or a finisher got the frame. Fists caught on the raise show it too.
- Classes: pw/combat/GuardStances (`MIDDLE_SHARE`, `blocked`), Guard (`BLOCK_WIND_PER_DAMAGE`, `IRON_GUARD_WIND`, `BLOCK_WIND_MIN`, `windLocked`, out-of-wind break at tick end), GuardKey (fresh press resets the stance, no raise while wind-locked), BareGuard, climate/Stamina (`guard`), client GuardKeyClient, FieryFeedback (parry cue).
- Not compiled here (the cloud can't reach Fabric's maven); not played.

## 0.8.78 (2026-12-12): Vanilla+ guard: blows at the edge of the guard cost wind too (#3259)

- **Edge blows pay wind.** The guard stops blows from up to 90 degrees either side of where you face, but only charged wind for blows within 75 degrees, so a blow from the side of the guard was stopped for free. Every blow the guard stops now costs wind. Blows past 75 degrees still can't be parried (as before), only blocked.
- Classes: pw/combat/Guard (`met`: wind checked out to `GUARD_ANGLE`, parry only inside `PARRY_ANGLE`).
- Built by the PR checks; not played.

## 0.8.79 (2026-12-12): Executions: Shift + attack, the scene only for the last foe (#3271)

- **Shift + M1**: executions are combat mode's in Vanilla+, so each one now wants Sneak held with the press of attack, and begins on the press (the short hold that told a tap from an execution is gone). A click at someone down without Sneak is the string's blow, held a heavy, as at anyone (FinisherClient, CombatModeClient).
- **The scene for the last foe only**: the execution camera (cuts, black bars, cleared HUD) plays only when no other foe is left in the fight: no other living mob within 24 blocks that is after a player, traded blows with you in the last 5 s, or is a hostile within 10 blocks (foes still downed count). Others play in the usual view (Finishers#lastInFight, Finish#film).
- Not built here (Fabric's maven unreachable from the session); the PR checks build it. Not played.

## 0.8.80 (2026-12-12): red blows can be parried with tight timing; gunshots go through guards (#3269)

- **Red blows parry with precise timing** (Vanilla+, as in Powers): a red-glint blow is no longer block-only. Raise the
  weapon guard or shield just as it lands (no more than 2 ticks before untrained, up to 4 at Keen Timing 3, no lock-on
  bonus) and it's a perfect parry; raised earlier it's blocked as before. Gun shots and the auto parry still never parry
  it (`pw.combat.Guard.RED_PARRY_TICKS`, `Guard.timing`).
- **Gunshots are unblockable**: a gun's ball or bullet (and a gunman's hitscan shot) now goes through a raised weapon
  guard or shield whole, on players and mobs, and costs nothing to hold. The guard isn't knocked aside: it stays up for
  the next blow (`Guard.shot(DamageSource)`, `Guard.knockAside`). Power guards are unchanged.
- Built; not played.

## 0.8.81 (2026-12-12): Tie hair gesture on the ] wheel (Vanilla+) (#3270)

- **Tie hair**: the same new gesture as Jaymo's Powers' on Vanilla+'s ] wheel (Gestures slice, between Stomp and Expressions; Vanilla+'s wheel has no Utility slice, so it stays there): both hands up behind the head, the hair gathered, a tie looped round it and pulled snug, the head dipped for it. About 2.8 seconds, a soft rustle, seen by everyone, repeated by a tap of ].
- Classes: `pw.core.Emotes` (`TIE_HAIR`, `LAST`; the emote end times now run to `LAST`), `pw.client.EmotePose#tieHair`, `pw.client.ActionWheelScreen` (slot `tie_hair`), `pw.client.EmoteFirstPerson` (doc only); lang `wheel.json`.
- Built by the PR checks only; not played.

## 0.8.82 (2026-12-12): getup options for players - dodge to your feet, guard, rising kicks (#3272)

- **Getting up your way**: Andy, "our tekken getup option work should extend to players too ... it should actually let me roll straight to my feet, and the other options as well". Knocked down, once you've about stopped tumbling (or early in the rise), a player now picks how they get up, the same ground options downed NPCs have:
  - **Dodge to your feet**: the Dodge key (Alt). Andy, "the alt dodge should be what plays so it doesnt overlap": it stands you up at once, with no rise, and the pack's own dodge plays from your feet (Kitchen's in Vanilla+, Jaymo's Powers' in Reason). Works part way up too.
  - **Up behind the guard**: the Guard key (F; Andy, "our guard is F in reason"). A quicker rise turning to face where you look, arms up; blows from the front are turned aside while you rise.
  - **Rising middle kick**: Use (right click; Andy, "move middle kicks to right click now"). Up onto one knee, stood, then a front kick: a shove back, and into a raised shield it knocks the shield aside.
  - **Rising low kick**: Shift + Attack. From one knee, a sweep at the shins that can take a foe's legs out (as often as any sweep floors them), else slows them.
  - **Spring kick**: Jump. A kip up off your back kicking out, the strongest blow, but into a raised shield it leaves you slowed and open.
  - **Stay down**: hold Back (S) to keep lying there (until the longest limp). Back + Attack is a toe kick from the floor that can sweep whoever is over you; into a shield it leaves you open a moment.
  - Shift alone still hurries the plain rise. A press while still tumbling is kept and used once you've stopped.
- Drawn the same in first and third person and for everyone else (the rise is synced as before, with the option and its way added).
- Classes: `GetUp` (Rise option and way, `choose`, `STAND`, kicks landing from the tick), new `RiseMoves` (the blows, the guard, the floor kick, receivers), `RagdollNet` (`Choose`, `FloorKick`), client `LimpController` (the keys, the stand for the dodge), `RisePose` (`chooseLocal`, `standLocal`), new `OptionPose` (the poses).
- Not built locally (the Fabric maven was out of reach), so the PR checks are the compile test. Not played.

## 0.8.83 (2026-12-12): grab debug logging - [grab] log lines for a mob that vanishes from your hands (#3276)

- **Nothing changes in play.** A grabbed mob that went missing in the hands (Dec 11 clip) left nothing in the log, so the
  grab now writes `[grab]` lines (logger `jaymoskitchen-grab`) to find where it goes next time.
- **Server**: `Seize.take` logs who grabs what, both positions and the distance; `MobRagdolls.grip` logs where the limp
  body starts against your hands; `MobRagdolls.write` logs a held mob moving more than 1.5 blocks in one tick;
  `MobRagdolls.tick` and `Seize` log why a hold or limp ends (slipped out, downed, water, lava, riding, body broke,
  holder or mob gone); an unload of a limp mob logs its removal reason.
- **Client**: `ClientRagdolls.put` logs the first pose it gets for a mob's ragdoll (and where its middle is against the
  mob), a pose dropped for a rig size mismatch, and once per ragdoll a body drawn more than 3 blocks from its mob; an
  unload of a limp mob logs on the client too.
- New `GrabDebug` holds the logger and the formatting.
- Built; not played.

## 0.8.84 (2026-12-12): Wound hit sounds play in Kitchen; no parried packet warnings in the client log (#3275)

- **Wound sounds**: a blow that hits bone, metal, slime or flesh, a limb breaking and a disarm now play their sounds in
  Kitchen (Vanilla+), with subtitles. Kitchen named these sounds but its `sounds.json` never listed them, so the client
  logged "Unable to play unknown or empty soundEvent: jaymoskitchen:wound.hit.bone" and played nothing. They point at the
  same vanilla sounds as Powers' copies.
- **Parried packet**: a parry no longer sends the old cue packet that no client handles, so the client log stops
  showing "Unknown custom packet payload: jaymoskitchen:parried" on every parry. Parry effects are unchanged; the
  `Guard.PARRIED` event still fires.
- Classes: `pw/combat/Guard` (`cue`), `sounds.json`, lang part `wound_sounds.json`.
- Not built locally (CI builds it); not played.

## 0.8.85 (2026-12-12): weapon stances from the manuals, dual wielding, blocks that bounce off into a bind (#3274)

- **Stances**: daggers, claws, axes, maces, staves, polearms and spears get their own guard and ready pose from the fighting manuals (Fiore, Liechtenauer, Meyer, Silver, Le Jeu de la Hache, Hurstwic), as do two hands on an axe or mace, one hand on a polearm, and a pair. Swords, rapiers and fists keep Fiery's.
- **Dual wielding**: any two one-handed weapons pair. The Grip switch on a dagger, claw or fists with the off hand empty takes a partner from the inventory; switching again puts it back. In the string, a pair's off hand throws every other blow but the last (the swing mirrored), landing for 0.8 of the main hand's scaled by the two weapons' damage.
- **Blocked blows**: a blow turned by a guard bounces off wide, the attacker twisting back to guard (first person: flung out, and the blocker's guard jolted). The next string blow soon after comes out of the bind as a technique (Zwerchhau, Krumphau, Schielhau, Mordhau, axe hook, crown blow, butt strike, dagger over the arm, off-hand cut), 1.15 times as hard.
- **Saved stances** (Andy, 2026-12-12): a Stances slot on the ] wheel beside Strings opens a small wheel of four stances. Click an empty one to save your strings into it, a saved one to fight in its strings (mid fight too), Shift+click to save over one. With Stances picked last, a tap of ] goes to the next saved stance. Stances outlast a death, and the one worn last comes back with you.
- **Stance idles and transitions** (Andy, 2026-12-12): the eleven weapon stances breathe at rest, draw a 0.15 s windup over the first blow of a string (the blow lands when it always did), and recover from the follow-through over 0.4 s after each blow. Classes: client/combat/StanceMotion, FieryCombatClient, FieryAnimations. Not seen in game.
- Classes: combat/StringStances, client/combat/StanceWheelScreen, ActionWheelScreen, combat/DualWield, combat/Bind, Grip, Armed, CombatMode (Shown carries the off hand), StringMoves (the techniques, never offered as picks), FieryCombat, GuardRiposteMixin; client FieryCombatClient, BlockJolt, FirstPersonCombatStance, FieryFeedback.
- Built by the PR checks only; not played.

## 0.8.86 (2026-12-12): Executions keep the weapon in the hand that swings it (#3277)

- **Executions (Vanilla+)**: the weapon now stays in your hand through an execution. Before, the arm went up for the
  wind-up and came down empty while the weapon stayed down by your hip, where the plain standing arm holds it (Andy's
  clip: an iron axe on a downed zombie, under the execution camera).
- Cause: the held item is placed by a render layer from the arm as the renderer animates it just before the layers, and
  Kitchen laid its combat poses only later, when the body is drawn. Reason (Powers) has laid them at both points since
  `PoseLayersLivingEntityRendererMixin`; the Vanilla+ port of executions (#3111) didn't bring that pass.
- New `CombatPoses` (grapple, finisher, guard line, armed stance, attention, flinch over a stance) laid at both points:
  `ArmedModelFeatureRendererMixin` (as before) and the new `PoseLayersLivingEntityRendererMixin`. So a weapon held in a
  fighting stance, a guard or a grapple blow follows the arm too, for players and armed mobs.
- Built in CI; not played.

## 0.8.87 (2026-12-12): A mob knocked onto a step gets up on the step, with its hitbox on its body (#3279)

- Seen in a Vanilla+ clip (2026-12-12): a husk knocked up and back onto a one-block step lay on top of it while its hitbox stayed on the ground below, then stood up at the foot of the step with its body drawn half inside the step's side.
- The cause: while a mob lies limp it is put under its body's middle but at the height of its lowest point, and gets up from there. Draped over a step's edge, the torso lies on top and the legs hang down the side, so the lowest point is the foot of the step, and the get-up's lift (at most 0.6) couldn't reach the step's top a block up.
- Now the mob is put, limp and getting up, on top of what its torso lies on: the floor is looked for from its lowest point up to 0.6 over its torso's underside (`RagdollBody.torsoBottom`). A wall it only lies beside is still out of reach, so it isn't lifted onto one.
- `ragdoll.MobRagdolls` (`write`, `getUp`, `standY`), `ragdoll.RagdollBody` (`torsoBottom`). Server side; players weren't affected. New check in `tools/ragdoll_sim/RagdollSimCheck` ("Thrown onto a step").
- The other thing in the clip, a husk drawn under flat grass for about a second while its hitbox stood on top, isn't changed here: the server code doesn't explain it, and the clip was recorded minutes before the earlier floor fix (#3233) was merged, so it may be gone already.
- Built in CI only (this machine can't reach Fabric's maven); not played.

## 0.8.88 (2026-12-12): own parries for the newer stances (#3281)

- **Parries**: dagger, claw, axe, mace, hammer, staff, halberd, poleaxe, spear, one-handed polearm and pairs each have two parries of their own instead of borrowing the sword's, and a parry plays from the stance you hold. `FieryCombatClient`.
- **Shield stances**: with a shield in the off hand and a dagger, sword, axe, mace or hammer, or a polearm in one hand, you take a shield stance, raised to the eyes when you block, instead of vanilla's blocking arm. `FieryCombatClient.shield`.
- **Guard lines**: a raised guard looks different on the high, middle and low line, for every stance and shield stance. `FieryCombatClient.line`.
- Built by the PR checks only; not played.

## 0.8.89 (2026-12-12): every key struggles out of a grapple or an execution (#3288)

- **Held in a grapple or being executed**: jump, sneak, any walk key and a swing at nothing now all count as a heave, not just Sneak. A swing that lands on someone is still a blow. The hold still counts heaves at its own pace.
- Classes: client `StruggleKeys` (new), `GrappleClient`, `FinisherClient`, `KitchenCombatClient`.
- Built; not played.

## 0.8.90 (2026-12-12): Hellish Quart picks: the beat, the hand check, the leg slip, the leap-back thrust, afterblows (#3291)

- **The beat** (combat mode): armed, hold F and tap attack at an armed foe just past shove reach (about 2.4 to 4 blocks): you knock their blade aside. Their guard opens for a second, and a blow they had started is knocked off its line. 2 feathers, a second between beats. Closer than that, the tap is still the shove. Veteran NPCs beat your blade now and then and follow with a blow. `Beat`, `Bash`.
- **The hand check**: armed, a shove at an armed foe inside about 1.7 blocks now pushes their sword hand aside instead of a pommel strike. Their guard opens for a little over a second, and an NPC can't strike while you hold the hand (up to 24 ticks). A dodge back breaks free; a veteran steps out of it now and then. NPC shoves do it to you too. Further out, and unarmed, the shove is as before. `Beat`, `Shove`.
- **The leg slip** (combat mode): start a blow with back held, and a blow at your legs coming in during the next 8 ticks misses as you draw the leg back. Your next blow at that foe lands 25% harder. Veteran NPCs slip your low blows about a third of the time and answer at once. `Footwork`, `Blows`.
- **The leap-back thrust** (combat mode): attack within 8 ticks of a dodge back, weapon in hand and on the ground: the lunge comes out as a thrust whatever the weapon, carried 2 blocks further than the forward lunge. `Footwork`, `DashAttack`, `CombatMode`.
- **Afterblows**: a blow in its last 6 ticks before landing still lands if its thrower is killed or goes down, for players and for mobs' wound-up blows. `Afterblow`, `AttackTells`, `CombatMode`.
- Built by the PR checks only; not played.

## 0.8.91 (2026-12-12): Hellish Quart picks: the long guard, the hanging guard, the thrust parry (#3294)

- **The long guard** (combat mode): with F held, a notch of the wheel below the low line puts the point out at the foe's face (any weapon but fists and claws). Raised, it stops a thrust whole and has a longer parry window against one, but a cut or a blunt blow gets more of its damage through (about a third stopped) and is harder to parry. A mob coming at you onto the point is stopped and pushed back. In it, a thrusting weapon (dagger, rapier, spear, polearm) reaches 0.75 blocks further. It counts as the middle line for everything else; a fresh raise still starts in the middle. `GuardForms`, `GuardStances`.
- **The hanging guard**: a notch above the high line, for swords, rapiers and greatswords: the hand high and the point hanging down over the head. It guards as the high line does, with a longer parry window still against blows at the head. The guard and the first-person weapon show both forms. `GuardForms`, `GuardStances`, `ParryPose`, `FirstPersonCombatStance`, `GuardLineScroll`.
- **The thrust parry**: a thrust (a dagger, rapier or spear blow, or a polearm's lunge) parried on a weapon guard is turned with a small circle of the blade (a ring of sparks and a scrape), and its thrower is staggered half again as long. `Guard`.
- The hanging cut as a string blow is still to come, with the step blows. Built by the PR checks only; not played.

## 0.8.92 (2026-12-12): Hellish Quart picks: weapon finishes from the grapple (#3297)

- Holding a foe in the grapple, the charged blow (hold attack and let go, not looking down) is now the weapon's own when one is in hand. A rapier or a dagger runs the foe through for 1.2 to 2 times its edge, by wind-up, and it slides off the blade where it stands. An axe hooks the neck and drags the foe down at your feet, stunned as a slam leaves it. A sword or greatsword strikes with the pommel, rocking the foe back dazed for 1.5 seconds. Bare hands and every other weapon punch as before; the jab, the slam and the throw are unchanged. `Seize` (Vanilla+ copy).
- Built by the PR checks only; not played. No new clips: the arm swings as it does for the punch.

## 0.8.93 (2026-12-12): Lead foot switching (Hellish Quart pick) (#3299)

Every weapon's swings, combat mode's and Better Combat's, now come in a left-foot and a right-foot version. Swing while
stepping forward (walking or running, on the ground) and that swing is a passing cut: your back foot comes through, and
that cut and the swings after it lead with the other foot. Stop swinging for a few seconds and the swing's own foot leads
again. Other players see the same thing on you.

It's only how the legs are drawn: the lead doesn't change a swing's reach, timing or damage.

Classes: `pw/client/combat/LeadFoot` (new), `pw/client/mixin/FreerunAvatarRendererMixin`, `pw/client/mixin/FreerunModelMixin`.

Not tested in game: how the swapped legs look on each clip, and how fast a step has to be to count as a passing cut
(0.09 blocks a tick, a first guess).

## 0.8.94 (2026-12-12): Hellish Quart picks: step blows, the feint step, close blows (#3295)

- **Step blows**: in combat mode, the first blow of a string thrown with a walking key held steps that way: W in, S out, A or D off the line, about a block. The picked first blow is still the one thrown. `StepBlows`, `CombatMode`.
- **The feint step**: feint a side-stepping first blow (F mid wind-up), then attack within 16 ticks: you step in on the other side and the real cut lands on poise as a heavy blow. Veteran NPCs' line feints step aside and in again the same way. `StepBlows`, `Poise`, `AttackTells`.
- **Close blows**: with the foe inside arm's length and a weapon in hand, the string's blows are a knee, an elbow and a pommel strike in turn (70%, 75%, 85% of the blow; the knee is a body shot). The knee dazes, the elbow turns the foe aside, the pommel rocks it back and dazes. The last blow of the string and lunges stay the weapon's. New swings `KNEE_STRIKE` and `ELBOW_STRIKE` at the end of `StringMoves` (never picked), clips from tools/kitchen_string_clips.py. `CloseBlows`, `CombatMode`, `StringMoves`.
- Built by the PR checks only; not played.

## 0.8.95 (2026-12-12): Hellish Quart picks: the wrist cut, the hanging blow, fighting manners (#3296)

- **Wrist cut** and **hanging blow**: two new picks for sword and rapier strings (StringMoves `WRIST_CUT`, `HANGING_CUT`, appended last so saved picks keep their numbers). The wrist cut is a quick flick at the hand at 70%; the hanging blow steps aside to the left and cuts down at 115%. Here the wrist cut knocks nothing loose (that is Reason's). `QuartCuts`, `CombatMode`.
- **Fighting manners**: a Manner button under each string on the strings screen, kept with the string so a saved stance keeps it, with combat mode on: Italian school and Destreza for rapiers, Ginga for fists, claws, daggers and rapiers, Drunken sway for any weapon, as in Reason. `Manners`, `StringsScreen`.
- New clips `string_wrist_cut` and `string_hanging_cut` (tools/kitchen_string_clips.py).
- Built on the step blows pull request. Built by the PR checks only; not played.

## 0.8.96 (2026-12-12): No string_swing warnings in the client log when a player dies mid-swing (#3280)

- Seen in a Reason client log (2026-12-11 23:40:11, two seconds after a player was slain by a husk): "Received attachment change for unknown target! Attachment identifier: jaymoskitchen:string_swing".
- The likely cause: a player who died during or just after a combat swing kept that swing shown to everyone until it timed out, about 1.5 s on. By then the other clients had already taken the dead body away, so the swing's removal reached them for an entity they no longer had. Fabric drops such a change, so nothing broke; it only left the warning.
- Now a player's death cuts a swing under way and takes the shown swing and the heavy hold off at once, while every client still has the body.
- `pw.combat.CombatMode` (`died`, on `ServerLivingEntityEvents.AFTER_DEATH`). Server side.
- Not built locally (no JDK 25 here); built in CI. Not played: the cause is read from the code and the log's timing, not reproduced.

## 0.8.97 (2026-12-12): Bodies in a heap settle instead of shoving and flinging each other (#3255)

- Andy (Vanilla+, 2026-12-12): husk bodies "glitching and flying around" while lying still; his hitbox clip showed a heap of husk bodies reshuffling while he stood still.
- Two bodies lying through each other at about the same height swapped which one lay under almost every tick (it was worked out afresh from their middles, within 0.08 blocks), so each in turn was solid to the other and shoved it out. Now each pair keeps its order, shared by both bodies, until the one under rises 0.2 blocks above the other (`LevelRagdollWorld#under`; forgotten after 100 ticks without being asked).
- In the point solver (a body keeling over, held, dragged or pinned), a point pushed out of another body kept the whole push as speed, so a body that fell or was dragged deep into a heap was flung off it. It now keeps about 0.15 blocks a tick of each push as speed, like the rigid solver's cap (`RagdollBody#collide`, `Boxes#addBody`). Pushes out of blocks, and out of someone downed (Jaymo's Powers), are unchanged.
- Log: `[ragdoll] bodies swapped which lies under (...)` with both bodies, where they are and their middles, at most once a second, so a heap still moving on its own shows in the log.
- All of Kitchen, so Reason and Vanilla+ alike. Built, not played.

## 0.8.98 (2026-12-12): a body sat against a wall stays sat while you loot it (#3306)

- Andy (2026-12-12, clip): "looting seated corpses like this shouldnt make the body jump like it did, they should stay on the wall and only move slightly as you first inspect."
- **Why it jumped**: opening a body's loot screen, and every thing taken off it, gave it a light jolt (`CorpseEntity.jolt(false)`), and a jolt takes a body off the wall it sits against (`CorpseRagdoll.jolt` unprops it) and knocks a random part up, so with gravity back it hopped and slid down or toppled over. Sat bodies only became lootable on Dec 11 (a tap loots any corpse), which is when this started showing. Pulling an arrow out did the same: its twitch was harder than what counts as being kicked over.
- **Fix**: looting a body (its screen opened, something taken off it, its pockets emptied, a Kingdoms looter robbing it, an arrow pulled out) goes through `CorpseEntity.rummaged()` / `CorpseRagdoll.rummagedSitting()`. A body sat against a wall stays propped: the first time it's gone through, its torso, head and arms slump over a little further toward the side it already leans to (`WallSlump.Stir`: about 0.1 rad about its hips, its head moving some 5 to 6 cm on a man; its hips, legs and hands on the floor stay put), then it rests again. Nothing after that moves it. A body still sliding down the wall goes on sliding. Bodies lying on the ground jolt as before.
- Checked in tools/ragdoll_sim (new "looted" checks on the WallSlump bodies: still sits up, back to the wall, hips put, nothing in a block, asleep again after 400 ticks). The same check with the old jolt left the body toppled (torso up from about 0.9 to between 0.16 and 0.6). Built by the PR checks; not played.

## 0.8.99 (2026-12-12): heavies stagger and push back by Might, and ragdoll only on an interrupt or a get-up (#3312)

- **Combat mode heavies** (a held blow, not the launcher): Andy: "the ragdoll should only happen if you interrupt an enemy heavy attack or hit them during their get up animation. otherwise it should be a stronger stagger if landed, that pushes them back up to 3 blocks scaling on might."
  - A heavy that lands on a mob winding up a red blow of its own (a red tell, or a Kingdoms fighter's red swing), or on anyone getting up off the ground, throws it back as its ragdoll, half as far as heavies used to throw (Andy: "make them half as far"; `HEAVY_LIMP` 0.6 to 0.3), even if it was thrown in the last 5 s.
  - Any other heavy staggers the foe with the longest reel (`pw/combat/Stagger#heavy`, 24 ticks) and pushes it back on its feet: 1 block at no Might up to 3 at Might 100 (`pw/combat/HeavyBlows`). With Kingdoms its Might is read; without, each point of brawn (Strength's level, size) counts as 25. Something that can't go limp is staggered and pushed too.
- **Big hits** (`ragdoll/MobRagdolls`): the 8+ damage and big-blade floor leaves a player's heavy alone (`MobRagdolls#heavyBlow`, also called by Jaymo's Powers), so a heavy floors only in the two cases above.
- Built by CI only; not played.

## 0.9.0 (2026-12-12): Incoming-blow arrows round the lock mark, warnings at the screen's edges (#3311)

- **Your lock's blow** (Andy, after The Blood of Dawnwalker and God of War Ragnarok, ideas only): the five cue dots close on the lock mark instead of the crosshair, and its chevron forms just outside it: a high blow's over the mark, a low blow's under it, a middle blow's line on the side the foe's weapon comes from. Colours, the gold perfect-parry window and the pulse for a second blow are as before.
- **Every other blow** (anyone you aren't locked onto, or your lock while the mark is off screen): a soft glow at the screen's edge in the cue's colour (Andy's picks: "a more subtle vignette" in place of the dots), faint as the blow starts and stronger as it comes, with the blow's chevron showing in it once its line is known. A foe on screen glows on the edge it's toward from the middle; one off screen (or right in the middle) by the compass: ahead at the top, behind at the bottom. A blow from behind or off the screen can now be seen.
- A hook (`IncomingBlowsClient.sense`) lets Powers give Web and Chrono a white flash and lightning at the edge instead; alone, nobody has it.
- **Chevrons, not arrows** (Andy: "instead of a full arrow it should just be a chevron like dawnwalker"): a high blow's cue forms an up chevron, a low blow's a down chevron; the middle stays a line across. The in-world shape beside a foe's star is a chevron too (Andy: "Make it a chevron").
- `pw/client/combat/IncomingBlowsClient` (aroundMark, way, atEdge, vignette, bolts, weaponSide, sense), `TellShapeParticle` (the chevron), `pw/client/LockOnClient` (markX, markY).
- Built in CI only; not played. Same change as Powers' (Vanilla+).

## 0.9.1 (2026-12-13): hands-on cooking - Andy's picks from Hands-On Delight (#3317)

- **Food on stations**: what is in a pot, pan, oven, board or steamer is drawn on the station for everyone, spinning while it's stirred or tossed, flipping when it's turned; the finished dish sits there until it's taken.
- **Recipe book**: sneak while looking at a station to see what you can make there with what you carry (and what's on it), what you're one thing short of, and, for a dish you picked, its ingredients and tool.
- **Drinks on tap**: the brewing keg's and tea kettle's drinks no longer pop out all at once; they wait in the station and are poured one at a time into an empty glass bottle (honey drips from the keg's tap, water from the tipped kettle). A new brew waits until the last is poured; what's left spills on the floor if the station is broken.
- **Frying pan toss**: at a pan, click with an empty hand to toss the food and flip it (the tongs still work).
- **Cutting board**: takes up to 16 of the same item; one cut does them all, and the pieces go into your inventory.
- **Sushi**: after the roll comes a timed knife cut, like the sandwich's; a clean cut keeps the roll's grade.
- **Close-up camera**: while you're working a station you clicked, the camera moves above it, slides along a row of stations as you move between them, and your look shows as a dot on the station; it goes back when you stop or step away.
- Classes: cooking/hands/Table, HandsOn, Runs, PourRuns, GrillRun, SequenceRun; delight/CuttingBoardBlock; net/Payloads (HandsSync shown, tap); client/hands/StationFood, RecipeBook, CookCam, HandsHud, Readouts, HandsClient; client/mixin/CookCamMixin; client/delight/CuttingBoardRenderer; lang part handson_picks.
- Built; not played. Not tested: none of this was compiled or run here; the camera, the food drawn on stations and the recipe book page haven't been seen in game. Drinks left in a keg or kettle are lost on a restart (dropped as items when the server stops).

## 0.9.2 (2026-12-13): no more eating corpses raw (#3337)

- **Corpse eating is gone** (Dege's clip of 2026-12-12: going to pick up a dead chicken started "Eating Chicken Corpse"
  instead). An empty-handed tap on a small bird's body now takes hold of it and drags it like any other small body, and
  Jaymo's Powers' body menu no longer has an "Eat ... raw" row. Birds still keep their meat, to butcher as before.
- Removed `RawEating`, its menu row and tap paths in `CorpseEntity`/`CorpseMenu`, the player's on-one-knee eating pose
  (`Gnawing`'s kneel flag, `GnawPose`'s kneel), `RawFood.sicken`, and their lang lines. Scavengers and Powers' eaters
  of the downed gnaw as before (`Gnawing.feed` keeps its signature).
- Built; not played.

## 0.9.3 (2026-12-13): third-person guards: the high, middle and low blocks show again (#3339)

- **The bug** (Dege's clip, 2026-12-12 22-30-20: "the third person block animations dont seem to work. each weapon should have one for high middle and low"): in F5, and to other players, a raised guard showed only the game's plain held-item block, the same on the high, middle and low lines, and the weapon stance didn't show either. Every weapon already has its own high, middle and low guard clips (standing and moving, and with a shield for the one-handed ones); they were being covered.
- **Fix**: Entity Model Features animates the player again as it is drawn (Fresh Animations: Player Extension), after our poses and the guard clips are laid on, so its arms came back over them. Kitchen never paused it; Powers does. Now a player under one of our poses or clips (a guard on its line, the stance, a swing, a parry, a roll, or any pose the stances give way to) has Entity Model Features paused by its per-player pause, the one Powers uses because Touch'n Motion lifts EMF's other pauses (`EmfHold`, by reflection, since Kitchen doesn't build against EMF; `PoseTakeover#posed`, `#beginDraw`; `FieryCombatClient#SHOWN`).
- Every stance's guard has all three lines: dagger, claw, axe, both hands on a haft, mace, sword, greatsword, rapier, staff, a polearm in one hand, halberd, poleaxe, spear, a pair, fists, and the shield stances (checked: each has `base`/`move` `_guard`, `_guard_high` and `_guard_low`, and the three differ).
- Not played: not seen in game, in F5 or by another player. The cause is worked out from the clip (the body held the game's own block pose and no stance) and the code; Entity Model Features' pause is reached by reflection and hasn't been tried against its jar here.

## 0.9.4 (2026-12-13): Tie hair reads Untie hair once your hair is tied (#3357)

- **Untie hair** (Andy: "While your hair is tied, the option should say untie, and vice versa"): once you've tied your hair with the ] wheel's gesture, its slot reads Untie hair (the tie's motion run back and quicker, 2 seconds), and Tie hair again after. A gesture cut short leaves it as it was. Vanilla+ has no hair of its own to change, so this only remembers which way you left it.
- Classes: `pw.core.Emotes` (`UNTIE_HAIR`, `HAIR_UP`, `hairTied`), `pw.client.EmotePose`, `pw.client.ActionWheelScreen`; lang `wheel.json`.
- Built by the PR checks only; not played.

## 0.9.5 (2026-12-13): Vanilla+: hang small animals by the tail: click to shake, hold to kill (#3363)

- Without Powers, the same as Powers' tail grab: sneak + right-click, or F + a tap of attack, at a small wild animal with an empty main hand hangs it upside down by the tail from the right hand; a click of attack shakes out what it holds, holding attack kills it (2 seconds, 0.7 with a weapon or a tool in the off hand). Right-click sets it down, sneak + right-click throws it.
- Live fish held by the tail: a click now shakes it and holding attack kills it.
- `pw.core.TailHold` (new), `pw.core.Carry.grabByTail` (an animal held stays still at your feet and is never put in water), `pw.combat.Bash` tap, `pw.client.TailHoldClient` (new), `FishCarryPose` (the animal hangs upside down, struggling), `HeldInputMixin`, `BashClient`; `FishingRealClient`'s old tap-to-kill removed. Its legs don't flop as in Powers.
- Built in PR checks; not played.

## 0.9.6 (2026-12-13): smoother frames with MCA - pose check no longer throws every frame (#3324)

- Kitchen's copy of `pw/client/PosedCopy` had the same miss: with MCA installed, every humanoid model drawn had its
  class searched for MCA's flag again each frame, throwing a `NoSuchFieldException` per superclass. Misses are now
  kept, so each model class is searched once.
- Built by PR checks; not played.

## 0.9.7 (2026-12-13): Gib chunks of arms, legs and trunk have their bone sticking out (#3351)

- A chunk of a humanoid blown apart that is an arm, a leg or a slab of trunk now has a bone through it in the skeleton mob's skin, half the box's thickness (at most 2 px), sticking 1 px out of both torn ends (`GibRenderer#bone`). Heads stay shut; skeletons' chunks get no extra bone.
- Built by the PR checks; not played.
- **Charred skeletons** (`CharredBones`): when a burned-out person's ashes are kicked or blown away, the ash piles are left and so is their whole skeleton, charred black and as tall as they were. Charred bones never rise or burn again; each right click picks out charcoal (40%), a bone (35%) or ash (25%), and after 4 picks (more for big bodies) the last of them crumbles. A body vaporized all through (Jaymo's Powers) leaves the same charred skeleton instead of a corpse.

## 0.9.8 (2026-12-13): grab logging - a mob picked up already limp, or one that can't go limp in the hands (#3370)

- **Nothing changes in play.** `MobRagdolls.grip` now logs a `[grab]` line when the grapple picks up a mob that was
  already ragdolling on the ground, and once per mob when it can't go limp in the hands (so it's held upright), with why.
- Built by the PR checks; not played.

## 0.9.9 (2026-12-13): interact key - X shows and does what you can use, tap drags bodies (#3371)

- **Interact key** (X by default, rebindable in Controls, under Interact): as you walk up, the nearest thing in front of you within reach that the key can use gets a gold outline; with the crosshair on something usable, that one is the key's instead. The prompt ("X: Open") is the first line of the list right of the crosshair. Vanilla+ gets that list new: the key's line, and on a body what right-click does.
- **What it does**: opens doors, gates, trapdoors, chests and every station's screen (furnace "Bake", anvil "Repair", stove "Cook" and so on), pulls levers, presses buttons, sleeps in beds, rings bells, rides a tame horse or an empty boat, trades with a villager, picks up items on the ground and lanterns. A loot chest nobody opened says "Search". On a body it searches it, pulls an arrow, takes a bone, pats out flames or picks up a hand-sized one.
- **Candles**: the key lights and snuffs candles, campfires and any lit-state candle block. Lighting needs flint and steel (a little wear), a fire charge or a torch in the pack, unless Jaymo's Powers says you conjure fire.
- **Bodies, both packs**: a tap of right-click on a dead body drags it; searching it is the key's. Hold of right-click lifts in Vanilla+ as before.
- Classes: `interact/Interact` (server, payloads, words), `client/interact/InteractKey` (target, outline, Vanilla+ list), `CorpseEntity.keyLabel/keyUse`, `LootGesture`. Other mods add words and acts through the object share (`jaymospowers:interact`, `jaymoskingdoms:interact`, `jaymospowers:conjures_fire`).
- Built by CI only; not played, and no runServer boot.

## 0.9.10 (2026-12-13): Knocked-down mobs never start or stand up inside a block (#3238)

- Andy's Dec 11 clip (stills read on his PC): a husk dropped out of a half-finished kneel, tipped feet up and sank fully under the grass while its hitbox stood above, then rose head first; later, after a throw, its body sat half inside a one-block step.
- 0.8.70 stopped a mob getting up a hair inside the floor (and falling into it). A mob already sunk into a block from before that, or pushed into a step, was still knocked down from inside the ground, so its ragdoll began inside the block and sank under it; and a body lying against a step could still stand up half inside it.
- Now a knockdown starts the ragdoll from where the mob would stand clear of blocks, and getting up stands it clear: first where it already stood (lifted out of the floor, and on getting up onto what its torso lies on, as the get-up-on-a-step fix does), else onto the top of the block it's in (up to 1.25 blocks over the body's lowest point), else slid up to 0.7 blocks along the ground to the nearest clear spot.
- `ragdoll.MobRagdolls` (`clear`, `free`, used by `knock` and `getUp`). Server side.
- Built in CI only (this machine can't reach Fabric's maven); not played.

## 0.9.11 (2026-12-13): incoming-blow cues: side chevrons and block feedback (#3385)

- **Side chevrons**: a middle blow, the one from the side, shows a chevron pointing to the side it comes from (the side
  the attacker's weapon is on as you see it), on the crosshair or screen-edge cue and in the shape beside the blow's
  star in the world, where it was a flat line. A player's swing forms the chevron of the line it's aimed at as it comes.
  (`IncomingBlowsClient`, `TellShapeParticle`)
- **Block feedback**: when a blow meets your guard its cue shows how for half a second: blocked, the chevron flashes
  steel blue with a ring bursting out; parried, gold; a perfect parry white with a second gold ring; past your guard,
  red as the chevron breaks apart. The edge glow flashes the same colour. (`IncomingBlows.Met`, `Guard`,
  `GuardStanceBlockMixin`)
- The middle guard still stops every blow for wind here, as Andy ruled for Vanilla+ on 2026-12-12.
- Built by the PR checks; not played.

## 0.9.12 (2026-12-13): interact key on right-click - a guard so one click doesn't do two things (#3381)

- **Interact bound to right-click** (the same button as Use): the key works only on what the crosshair is on, never the walk-up pick, and only does what right-click itself doesn't: lighting and snuffing candles and campfires, and picking up items on the ground and lanterns. Doors, chests, stations, rides, trades and bodies are left to right-click, so a tap on a body is the drag, not a drag and a search.
- On right-click the key tells the server the prompt it showed, and nothing happens if that changed (a candle right-click snuffed isn't lit again, a door it opened isn't shut).
- Classes: `client/interact/InteractKey` (`ON_USE`), `interact/Interact.Use.expect`.
- Built by CI only; not played.

## 0.9.13 (2026-12-14): blood that lands, for Kitchen without Powers (Vanilla+) (#3392)

- **Blood on the ground, walls and ceilings** (Andy, on Splattered's blood: "take whatever we dont have"). Kitchen alone had no blood at all; Jaymo's Powers already does all of this in Reason, so with Powers installed none of it runs. A hit throws drops of the victim's blood away from whatever struck it (more for a harder hit; none from skeletons, golems or armour stands), and Kitchen's own blood (hangings, the blood grate, gutting, scavengers, the chopper, gibs in flight) now flies as drops too. Each drop that lands leaves a splat on the side it struck: a blob stretched the way it flew, longer the flatter it hit, with lobes, fingers and flung drops ahead of it. On a wall a heavy splat runs down and drips off the bottom; a stained ceiling drips now and then. Stains dry from fresh to dark brown over 4 minutes and are gone after 6; rain washes them three times as fast; a stain goes when its block changes.
- **Footprints, drips, pools**: anyone who walks through fresh blood leaves 8 footprints after, left and right, fading. A mob below half its health drips, more the more hurt. A fresh body bleeds a pool under it over its first 40 seconds.
- **Setting**: `/kitchenblood normal`, `low` or `off` (kept in `config/jaymoskitchen-blood.txt`), and `/kitchenblood stats`. Low has fewer drops (96, 8 a splat) and stains (512) and draws them less far (32 blocks); it comes on by itself with a shader pack in use or Fast graphics. The gore switch and streamer safe turn it all off.
- **Cost**: the server sends one small packet a splat to players within 48 blocks; everything else is the client's. A client tick moves at most 256 drops (one ray each), looks over 16 stains and, every 2 ticks, the entities within 24 blocks. A frame draws each stain within 48 blocks that faces the camera as one quad (up to 2,047 stains, one batch per picture sheet) and the drops in one batch, and sends at most 2 picture sheets (256x256 each, up to 8) to the graphics card. Drying is a colour on the quad, so it never resends a sheet.
- Classes: `blood.Splat`, `blood.Splatter`, `client.splat.*` (`SplatClient`, `Drops`, `Stains`, `Paint`, `StainSheet`, `Bodies`, `BloodSettings`); `KitchenBlood` sends drops without Powers; `Gib.noFleck` for gib drips; lang part `ground_blood.json`. Our own code, made after Splattered's description (All Rights Reserved; nothing of its code, pictures or sounds copied).
- Not built here (the PR checks are the compile test); not played.

## 0.9.14 (2026-12-14): Raised shields held square before the face (#3396)

- **Shield guards** (Andy, 2026-12-13: the shield clipped through the head in the guard positions): the shield stances' middle and high raised-shield clips (`fiery_<weapon>_shield_{base,move}_guard` and `_guard_high`) are made again from `tools/gen_weapon_stances.py`, the shield turned to face the front as vanilla's block holds it, clear of the head (Powers' note "Bones stay inside the body; raised shields held square before the face" has the details). Not played.

## 0.9.15 (2026-12-14): Guard: quicker, blocks everyone in front, shields stop piercing arrows, big shields held in front (#3401)

- **Quicker guard**: F pressed just after a blow lands raises the guard at once as a plain block (no parry window) instead of the shaky block that held it down; F held through a swing or a flinch raises it the moment it's free, also with no parry window, instead of waiting for F to be pressed again (`pw.combat.Guard.rush`, `Tempo`, `GuardKey`, `GuardKeyClient`).
- **Open-line blows**: in high or low guard a weapon guard stops its own share of a blow on the line it leaves open (as from anyone in front) instead of a tenth; the middle guard still stops every line whole (`GuardStances.blocked`).
- **Shields and arrows**: a raised shield facing the shot now stops piercing arrows and bolts too (`GuardStanceBlockMixin`).
- **Big shields held in front**: the vanilla shield and other big shields stay held up in front in high and low guard instead of moving with the stance; round shields and bucklers still move (`FieryCombatClient.heldInFront`).
- Built by the PR checks; not played.

## 0.9.16 (2026-12-14): dash and roll: the looks Andy picked back (#3403)

- **Roll**: the held roll is the keyed roll again; Fiery Combat's roll clip no longer plays over it.
- **Dodge drawn once**: it was drawn twice a frame (two mixins), which turned and rolled the body twice and sank it.
- **Back and side dashes**: the upright lunge: planted on the feet the way you go, hips dropped, leaning in, guard up,
  head level, no turn. A dash ahead is still the low skid.
- **Acrobatic dashes**: anyone with 20 practice Agility (the backflip's) dashes as the Legends Core's evades, played over
  the dash's 14 ticks. Not in your own first person. Their roll is the keyed one. Your own client shows it once the
  server's word comes back (its Agility is the server's).
- Distances, timing, stamina and evasion are as they were.
- `Dodge.look`, `Dodge.Rolling.look`, `EvadePose.lunge`, `CoreMotionPal`, `FreerunAvatarRendererMixin`.
- Built by the PR checks only; not played.

## 0.9.17 (2026-12-14): interact outline - fades in and out, and lies flat over a downed body (#3417)

- **The interact key's gold outline** now eases in as something becomes the key's, holds for about a second, and fades away; it's softer than before (three quarters strength at most). The "X: ..." prompt beside the crosshair stays as long as it applies. Looking away and back, or walking up to something new, shows the outline again.
- **On a body lying down** the outline fits the body, not the standing hitbox: a limp ragdoll or a corpse by its bones, and someone downed (with Jaymo's Powers) by how they lie, read through the object share key `jaymospowers:lying_box`.
- Classes: `client/interact/InteractKey` (`fade`, `corners`, `FADE_IN`, `FADE_FROM`, `FADE_GONE`, `OUTLINE_ALPHA`, `LYING`).
- Built by CI only; not played.

## 0.9.18 (2026-12-14): HUD zones: the screen edge zone (#3433)

- New `edge` HUD zone (right edge of the screen, middle), kept the same as Powers' and Kingdoms' copies, for the move-learning rings.
- Built by the PR checks; not played.

## 0.9.19 (2026-12-14): Heavy swings and perfect dodges in Vanilla+ (#3436)

- Heavy attacks grunt on release and the first-person view follows the swing. Light swings have a short breath cue (AttackTells, CombatMode, HitWeightClient).
- Evade a hit in the first two ticks of a dodge to hear a rush of air. Strike that attacker within 12 ticks for a 15% damage bonus on one melee hit (Dodge, Guard).
- Fighters slump as their posture weakens and move more smoothly between walking, guarding and recovery (StaggerPose, FieryAnimations).
- Built locally. Camera movement, audio balance and timing still need in-game testing.

## 0.9.20 (2026-12-15): Combat swings leave blocks intact (#3444)

- Entering combat mode stops mining. Clicking or holding attack in combat no longer hits or breaks blocks (CombatModeClient, HeldInputMixin, CombatStance).
- Built locally. In-game behavior remains untested.

## 0.9.21 (2026-12-15): Shift + attack launcher, with a launcher swing per weapon (#3375)

- **Shift + attack launcher** (Andy: "change the launcher to a buffered crouch (shift) + attack, like deepwoken does it, so there is an animated unique launcher attack per weapon"; the picks, Vanilla+ gets the same input as Reason). In combat mode on the ground, Shift and a click within 0.3 s of each other, in either order, throw the launcher at any point of the string, and the string starts over after it. A click that's already swinging turns into the launcher if Shift comes before its blow lands. It shows a yellow star: it goes through a block but can be parried. It can't be held into a heavy. The 6 s wait between launches is as before, and on the wait Shift + attack is a plain blow. Jump is only ever a jump now (the old attack + Jump hold is gone), and Jump still springs you up after your launched foe.
- **A launcher swing per weapon**: dagger, claw, fist (bare hands too), sword, rapier, greatsword, axe, mace, hammer, staff, polearm, polehammer and spear each have their own rising swing. Anything else in hand throws its family's usual swing.
- **The slam** takes the same buffer: Shift and a blow on a juggled foe within 0.3 s of each other, either order.
- Shift at someone helpless is still the execution. Combat mode no longer mines at all (#3444), so the old Shift + click dig with no fight about is gone.
- Classes: `pw.combat.CombatMode` (`Launch`, `launchAsked`, `mayLaunch`, `launcherSwing`; `Held` lost its Jump), `pw.combat.StringMoves` (`LAUNCHER_*`, `launcher`), `pw.mortal.AirCombo` (the slam buffer, `launcherReady`), client `pw.client.combat.CombatModeClient` (the buffer); `CombatLauncherInputMixin` removed. 13 clips `player_animations/launcher_*.json` from `tools/launcher_clips.py`, the same as Reason's.
- Built by the PR checks only (no local build: JDK 25 can't be downloaded in this session); not played.

## 0.9.22 (2026-12-15): Grabbed mobs stay drawn in your hands (#3462)

A grabbed mob no longer disappears from view while you hold it. A limp mob is drawn where its ragdoll hangs, but the game hid it whenever its own hitbox left the screen, even with the body right in front of you (seen in first person, Vanilla+ clip 2026-12-12 01-31-20). It's now hidden only when both its hitbox and its body are off screen.

## 0.9.23 (2026-12-15): the long and hanging guards point at the foe (#3469)

- **Long guard**: raised, every weapon that holds it (all but fists and claws) now stands with the arms out straight before the face and the point at the foe's face. Pole weapons keep the back hand at the hip and run the point out at the face; a shield stays up with the point past it. (Andy, 2026-12-15: "THE HANGING AND LONG GUARD ARE NOT ANIMATED CORRECTLY the point should be extended toward the opponent".)
- **Hanging guard**: swords, rapiers, greatswords, a sword pair and sword and shield now raise the hand by the right temple with the point hanging down and forward at the foe's face.
- The stance clips only had high, middle and low guards, so both forms stood in the middle or high guard's clip. New `_guard_long` and `_guard_hanging` clips (Powers' tools/gen_weapon_stances.py), picked in `pw.client.combat.FieryCombatClient` when the form is held and the stance has one.
- Built; not played.

## 0.9.24 (2026-12-15): the long and hanging guards wait a second on their line (#3472)

- **Guard forms**: with F held, a notch of the wheel down from the low line only takes you into the long guard once you've held the low line for a second, and a notch up from the high line only into the hanging guard once you've held the high line for a second. Notches sooner are dropped, so a fast scroll stops on the low or high line, as a fast scroll down stops on the knee before prone. (Andy, 2026-12-15: "there should be a buffer like the prone drop, so players arent always entering long and hanging guard".)
- How: `GuardLineScroll.FORM_AFTER_TICKS` (20 ticks) from the moment the wheel put you on that line; a line you were already on (from before, or set another way) counts as held long enough.
- Built; not played.

## 0.9.25 (2026-12-15): the interact key's gold outline flashes once, and never round someone you're fighting (#3475)

- **The flash**: the gold outline round what the interact key will work on fades in and out once for each thing. The same thing can only flash again after it's been out of the key's pick for 10 seconds (`InteractKey.AWAY_TICKS`). Your crosshair sliding off and back on it, or its prompt changing (talk to busy), doesn't set it off again. (Andy, 2026-12-15, sparring a guard: "the yellow interact highlight kept appearing".) The cause: when the crosshair left someone, the key had no pick for a tick until its next look, and getting them back started a new fade. It now looks again at once, and keeps each thing's flash (`Flash`, by entity id or block position) instead of one start tick for whatever is shown.
- **Fights**: no outline round someone you're fighting (`InteractKey.fighting`): anyone you hit, or who hit you, in the last 10 seconds (the attack callback, and `InteractBlowsMixin` on the client's damage event, so combat mode's strings and kicks count), plus what other mods report under `FIGHTING`: Powers' fight lock-on and everything living while its combat mode is on, Kingdoms' "busy (fighting you)", and Kitchen's own combat mode and lock-on in Vanilla+ (`KitchenCombatClient`). Their X prompt still shows.
- Built; not played.

## 0.9.26 (2026-12-15): interact key leaves fights alone (#3477)

- **Someone you're fighting** (Andy's pick, 2026-12-15): while the fight is on (your fight's lock-on, a blow between you in the last 10 s, or Kingdoms says they're busy fighting you), they're never the interact key's: no gold outline and no X prompt. With the crosshair on them the key offers nothing, not even what's behind them.
- **Combat mode** (Andy's pick): while it's on, nothing living gets the gold outline; doors, chests, items on the ground and the like still flash. Kitchen's own combat mode (Vanilla+) counts as well as Powers'.
- **Flashes once per thing** for 30 s now (was 10 s): a thing flashes again only after 30 s out of the key's pick.
- Built; not played.

## 0.9.27 (2026-12-15): held long and hanging guard (Vanilla+) (#3489)

- **Held form**: let the guard (F) down in the long or hanging guard and the body keeps the pose. It parries the first melee blow or arrow from the front that would land (the attacker staggers as from any parry), then you drop to the normal stance. A red blow, a yellow one or a gunshot still gets through.
- It ends on sprinting, a dodge or roll, raising the guard again, stepping off the form, putting the weapon away, leaving combat mode or throwing a blow. Walking keeps it. The long guard's point stop works while it's held.
- **Attacking from it**: the string's first blow starts from the held pose instead of the stance's windup; after the string you settle into the normal stance.
- **Veteran mobs** won't swing into a held form facing them, or into the moment after a parry when every blow is turned: they circle for an opening, or answer the held form with a red blow.
- Classes: GuardForms (HELD attachment, lowered, release, facing), Guard (heldParried, countering), AttackTells, IncomingBlows, client FieryCombatClient, StanceMotion, ParryPose.
- Built; not played.

## 0.9.28 (2026-12-16): Put things back on a body from its loot screen (#3506)

- Andy: "you should be able to put items back into corpse inventories". The loot screen takes things now: any pocket takes anything (a player's body: its whole inventory grid), armour goes back on in its own slot and the body is drawn wearing it, anything goes in a mob's hands or a player's body's off hand, and a Kingdoms harness piece goes back in its own place. Shift-click from your inventory puts armour or harness on when its slot is free, the rest in the first pocket (filling a stack of the same first). Only slots that have turned up in a search take things; the Frostborn's fitted pieces and what other mods left on a player's body stay take only. Putting things in plays a pocket or armour sound and never counts as robbing the dead.
- `CorpseLoot.takes`/`canPlaceItem`, pockets grow to the slot used; `CorpseLootMenu.putOn`, `Taken.mayPlace`; `CorpseEntity.lootGiven`; `CorpseHarness.setFits` (public, for Kingdoms).
- Built; not played.

## 0.9.29 (2026-12-16): Kingdoms' guards can look a body over for stolen goods (#3510)

- `CorpseEntity.takeWhere(Predicate)`: takes out of a body's pockets what the test likes, with a rummage and a soft pocket sound (nothing while someone has its loot screen open). Jaymo's Kingdoms calls it by reflection when a guard looks a body over for stolen goods.
- Built; not played.

## 0.9.30 (2026-12-16): Blow lines only for blows at you; the middle line is straight again (#3511)

- Vanilla+ copy of the Powers change: a blow's line shape is sent only to the player it's at (`AttackTells.shape`), and a middle blow shows a straight line again, in the world and on the incoming-blow cue (across the lock mark, midway between the up and down chevrons), with no left and right chevrons.
- Built; not played.

## 0.9.31 (2026-12-16): armour and clothes change cold and heat - plate bites, mail and leather breathe, layers keep you warm (#3512)

- **What each piece is made of** (climate/ArmourKinds): plate, plates in cloth, lined plate, mail, leather, padding, fur and wool, or cloth, from the `armour_kind/<kind>` item tags (vanilla, Fantasy Armor, Immersive Armors, Alex's Mobs and Alex's Caves sorted here; Powers and Kingdoms ship their own), another mod's say (`ArmourKinds.addKindOf`), or a guess for anything unsorted from its put-on sound and what mends it. `armour_kind/none` is never guessed at. The tooltip names the kind.
- **In the cold** plate bites: 0.6 body heat per armour point of plate (a full iron suit is one wool shirt colder), mail and plates in cloth half, growing from nothing in cold air to full at snowy plains and half again more on frozen peaks and in blizzards, half again more soaked. Padding, fur or wool, a warm lining or a `stops_bite` piece on the same part of the body (head, body, legs, feet; hose covers the feet too) stops that part's bite; a lined piece never bites.
- **In the heat** plate holds heat in any warm air (0.3 a point, lined plate too, plates in cloth half); the sun bake only counts plate (mail and plates in cloth half), and a `shades_armour` over-garment halves it. Fixes harness padding and leather baking in the sun as if they were steel. Leather and plain cloth breathe: their warmth isn't stuffy in the heat.
- **Layers**: under-layer + mail or chest piece + over-garment on the body = half a wool shirt more warmth (ArmourKinds.addLayers tells where other mods' pieces sit).
- **Mail breathes** (more mail than plate worn): a warm body cools back a quarter faster and sweats 85% of the water. **Leather sheds rain**: a leather chest piece or jack on top soaks you at half the pace in rain.
- One tip card the first time steel chills you (BodyHeat.STEEL_TOLD, once per character).
- Built; not played.

## 0.9.32 (2026-12-16): plow tills with a Tinkers mattock (#3522)

- A Tinkers mattock (what stone and wooden hoes are now, with Jaymo's Powers) on the plow tills as the hoe its head is like:
  a wooden head as a wooden hoe, any other as a stone one.
- Class: horse/CartEntity.
- Built; not played.

## 0.9.33 (2026-12-16): key clash window - rebind or unbind keys that clash (Vanilla+) (#3460)

- **Key clash window** (Vanilla+ only; Reason uses Powers' own): at a calm moment, a window names a key that does more than one thing for you and each thing on it, with Rebind and Unbind on each row, Keep both and Later. Offered once a session after joining a world, then when something new starts working on a key. Every bound key counts except JEI's and the planned shares (F guard with swap hands and Combo Clash, dodge with Combo Clash's dash).
- `pw.client.KeyClashes`, `pw.client.KeyClashScreen`, started from `KitchenFreerunClient`; keep-both pairs in `config/jaymoskitchen-key-clashes-keep.txt`.
- Built in CI; not played.

## 0.9.34 (2026-12-16): Charred and butchered skeletons left behind (#3537)

- **Vaporized bodies leave charred bones**: a person or animal vaporized by Jaymo's Powers leaves its charred skeleton where it stood, once the unmaking has played. Its gear falls loose. Right click the bones for charcoal, a bone or a pinch of ash, as with a burned-out body.
- **Burned-out animals leave a skeleton too**: cows, pigs, sheep, horses (donkeys and mules), wolves, chickens and deer now leave their charred frame lying on its side when their body burns out, like people already did. Creatures with no skeleton model (spiders, slimes, fish and so on) leave none. Any other death by fire still leaves a body that burns out first.
- **Butchering bares the frame**: finishing one of those animals on the hook, on a butcher block, or by cutting it up on the ground leaves its bare skeleton where the body was (let down to the floor under a hook). Right click it to pick up its frame bones for a bone stand. The usual bones from butchering still drop as before. A town's butcher clears their own away.
- **Rib cage inside gutted animals**: a gutted animal lying loose shows a 3D rib cage in its open belly.
- Classes: `CharredBones` (vaporized, hasSkeleton, butchered, collect, delayed vaporize remains), `AnimalFrame` and `CorpseRenderer` (frame and rib cage drawing), `Dressed` (open ribs), `Wear.FRAME_BIT`, `LivingEntityMixin`.
- Built; not played. The frame's and rib cage's alignment in game, low-end mode and server cost are unchecked.

## 0.9.35 (2026-12-16): key clash window - Keep all, Next clash / Skip all (#3556)

- **More than two on one key**: the key clash window reads "One key, N moves", says "keep them all", and its button is **Keep all** instead of Keep both (Andy, 2026-12-16).
- **Later**: when other clashes are still waiting, Later turns the bottom row into **Next clash** (opens the next one now) and **Skip all** (no more clash windows for the ones waiting; they come back next time you join a world). With nothing else waiting, Later just closes as before.
- KeyClashScreen, KeyClashes (waiting, skipAll); same in the Vanilla+ copy. Built; not played.

## 0.9.36 (2026-12-16): understated hit-line cue round the lock mark (#3558)

- **Incoming blows on your lock**: the five dots that closed in and gathered into a big chevron are gone. A low blow now shows as a thin semicircle under the lock's dot, a high blow as the same over it, and a middle blow (or one whose line isn't known yet) as a short line through it. Same colours as before (white, gold in the perfect-parry window, red heavy, yellow unblockable). It fades in and brightens as the blow comes, blinks when a second blow is close behind, and when the blow meets your guard it flashes steel, gold, white or red and fades (no ring burst, no breaking apart).
- The edge glow, its chevrons and the Web/Chrono lightning for attackers you aren't locked onto are unchanged.
- `IncomingBlowsClient.nearMark` replaces `aroundMark`. Compiles; not played.

## 0.9.37 (2026-12-16): Screen motion - Vanilla+ copies (#3561)

- The key clash window slides in and flashes when it hands over to the next clash, counts the run ("Clash 2 of 4"), names mark keys and unnamed key groups readably (as in Reason).
- Cooking: each new step (the dish picked, the fire, the result) slides in under the header; the wait for the server doesn't.
- Vanilla+ alone has no Settings page: `/screenmotion on|off` turns it on or off there (with Reason, the Settings switch does).
- Built and compiled; not played.

## 0.9.38 (2026-12-17): attack tells (Vanilla+ copy) - no white/gold stars or line dots, mob attack sounds instead of the bell (#3565)

- **Stars**: a light (white) or can't-block (gold) blow no longer shows a star when a mob, NPC or player winds it up; only a heavy blow still shows its red star (Andy, 2026-12-16: "the star attack indicator should be removed everywhere", "just the red star for heavy blows"). Kingdoms' fighters, beasts and bosses tell through the same code, so they lose the white star too.
- **Line dots**: the dots beside a blow that formed a line or chevron are gone on every blow; the small mark round the crosshair (PR #3558) shows the line now.
- **Sound**: no more bell. Each blow warns with its striker's own attack sound (ravager, hoglin, zoglin, iron golem, warden, polar bear), or its idle sound for a mob with none (a zombie's groan), or a player's swing sound for a player. It is pitched high for a light blow, middling for a gold one and low for a heavy one, and pitch and volume are rolled each time. Heavy blows keep the grunt and bass drum (also rolled); gold ones keep a soft drum.
- `AttackTells.warning`/`warn` (new), `AttackTells.glint`/`yellow`, `IncomingBlowsClient.tell`, `MobGoalsAccessor` (getAmbientSound invoker); the line shape sender is removed.
- Compiled; not played.

## 0.9.39 (2026-12-17): New land no longer freezes the server (#3568)

- Ten server-thread looks at the land (water quality and sources, corpses and scavengers, farmhands, olive leaves,
  interactions, spring shallows) now skip a chunk that is still being made, instead of holding the server till it's
  done (`isLoaded` is also true of a chunk still generating). They ask `Loaded.made`.
- Built; not played.

## 0.9.40 (2026-12-17): limb get-ups - hoisted up on tendrils, Octo arms or nanite legs (#3569)

- **Hoisted get-up** (Andy, 2026-12-16): a body getting up that Jaymo's Powers says has limbs of its own (`GetUp.SHARE_LIFTER`: tendrils, Octo arms, nanite legs, rough nanite legs) skips the roll over and the push-up: its limbs plant round it, it's lifted clear (hanging and swaying a moment, arms and legs dangling), swings its feet under, lands in a low crouched perch and stands. Its pace comes with it (half a plain rise down to a quarter), Shift still hurries it, and the ground options can still be picked while the limbs are planting.
- `GetUp.Rise` gains `lift` and `pace` (synced), `hoisted()`, `lifted()`; `GetUp.lifter`; client `HoistPose`; `RisePose.hoist(Entity, float)` tells Powers' limbs where the body is (by reflection). The local player's stand-in rise asks the lifter too and gives way to the server's if they differ.
- Built; not played.

## 0.9.41 (2026-12-17): Gritshell corpses butchered (#3574)

- Gritshell and old turtle corpses are butchered like animals (new entity tag jaymoskitchen:butchered); the gritshell is a big carcass; turtle meat counts as raw meat. The corpse keeps the shell or bare look it died with.
- Compiles; not played.

## 0.9.42 (2026-12-17): looters take the best gear off a player's body (#3575)

- `CorpseEntity.takeFromPlayerBody` / `playerBodyHas`: Kingdoms' looters take up to the 3 best things off a player's body (worn armour drawn off too). Gear taken from a player isn't worn down again when it ends up on a body.
- Built; not played.

## 0.9.43 (2026-12-17): Vanilla+: heavies ragdoll posture-broken fighters; heavy weapons and Might roll for it (#3584)

- Vanilla+ gets the same rules as the main pack. A held heavy always throws a posture-broken fighter limp, the breaking blow included, players too. They stay broken while they lie and get up.
- Heavies, NPCs' and monsters' red blows (where combat mode's fighting counts), and the string's last blow may throw a standing foe limp, by the weapon's heft and the attacker's Might over the target's. Players are thrown a fifth as often. Below 50 Might with no knockback the body drops where it stands.
- The string's last blow pushes like a heavy for whoever has any chance at all against that foe.
- Classes: pw/combat/HeavyBlows, pw/combat/CombatMode.landed, pw/combat/Poise.
- Built; not played.

## 0.9.44 (2026-12-17): body-plan animal skeleton models (#3586)

- Added three generic GeckoLib body-plan skeleton models and pose animations for animals without a dedicated skeleton model (`skeleton_quadruped`, `skeleton_bird`, `skeleton_plain`), reusing `textures/block/skeleton.png` and matching the 7 existing skeletons' Bedrock geometry and animation format (`tools/gen_skeleton_models.py`).
- `skeleton_quadruped`: generic four-legged beast (spine, articulated rib cage, skull with jaw, four pawed legs, tail; poses: `standing`, `grazing`, `sitting`, `alert`).
- `skeleton_bird`: generic bird (skull with tapered beak and jaw, wishbone and keel/breastbone, folded Z-wing bones, two perching legs, short tail; poses: `standing`, `perched`, `pecking`, `spreading`).
- `skeleton_plain`: compact generic vertebrate (skull with jaw, spine, four rib pairs, four simple limbs, short tail; poses: `standing`, `crouching`, `alert`).
- Art and models only (no Java changes; wiring the fallback is left to a follow-up PR). Built Kitchen locally and verified JSON structure and side-view renders; not seen in-game.

## 0.9.45 (2026-12-17): Skeleton stage - bodies rot, get eaten or butchered down to their bones (#3586)

- **Rot leaves bones** (Andy, from the Flesh and Bone video): a body whose rot runs out is no longer just gone. Its skeleton lies where it was, with the last scraps of flesh on it, still wearing what the body wore. A monster's pockets mostly rot as before (1 in 10 survive). A player's things are still left on the ground, and their bones lie beside them. People, humanoid monsters and animals leave bones. Bugs, spiders, fish, small critters, machines and the boneless (squid, slimes, snails) rot away as before. `CharredBones.rotted`.
- **Eaten to the bone**: a body scavengers finish leaves its skeleton, red with scraps, in place of the loose ribs, spine and skull pile. The gut piles, organs and clothing tatters still fall. `CharredBones.eatenBare`, `Gibs.eaten(.., skeletonLeft)`.
- **Bloody bones that bleach**: fresh remains (rot, eaten, butchered) show torn meat in clumps, a rim of dried blood and blood-stained bone (`Wear.SCRAPS`, `Dressed.scraps`). They bleach one step every 4000 ticks, clean in 10 minutes. Animal frames are painted the same way. With Blood Off or streamer safe on they're drawn clean.
- **Bones by size**: a person's skeleton holds 3 to 5 bones, a cow's 4 to 6 and a chicken's 1, scaled by size, with giants giving more (`CharredBones.boneCount`). A tap picks one bone at a time (3 tugs) once its gear is searched off. Sneak and tap on an animal frame nobody has touched takes it whole for the bone stand, as before.
- **Breaking bones**: every blow on remains breaks a bone, and one of 7 or more damage grinds it into 1 to 2 bone meal. A person's skeleton still collapses after 3 blows and comes apart under a crushing blow or a blast, with its skull and limbs as loose parts and its ribs and spine as gore pieces. An animal frame now breaks up after 3 blows too. When the last bone breaks, the remains are gone.
- **Remains last a day**: left unpicked and unbroken, remains (charred ones too) crumble after a full in-game day, leaving what was on them. Before, they rotted away like a body.
- **Zombies rise in their own time** (Andy's pick): a zombie's body gets up at a random time from 5 to 20 minutes, rotting on its full clock until then. The longer it lay, or the more of it was eaten, the weaker it gets up, with up to half its health gone and up to 30% slower. Rotted or eaten far enough to bare most of the bone, it gets up as a skeleton. A dead zombie's bones left by scavengers get up as a skeleton when the zombie would have. `CorpseEntity.riseAt`, `weaken`, `riseAsSkeleton`, `tickRemains`.
- **Every animal has a skeleton**: animals with no skeleton model of their own use one of their body plan's, made by Codex (PR #3589, merged in here): four-legged (fox, goat, llama, bear...), bird (every tagged bird) and plain (narrower than half a block, or simple bodies like a shark). Wildlife and butchered monsters (gritshell) only. Their frames stand on the bone stand and cycle the new poses. `Skeletons.kind(EntityType)`, tag `jaymoskitchen:boneless`.
- Compiled; not played.

## 0.9.46 (2026-12-17): wall stab - drive a blade into a wall to brake a fall (#3611)

- **Wall stab**: falling with a wall in reach (ahead, left or right) and a blade in the main hand, hold right-click or the guard key (F in combat mode) to dig it into the wall. Blades: daggers, claws, swords, rapiers, greatswords, axes, polearms and spears, tridents, pickaxes and hoes; blunt weapons don't bite. Any solid wall bites, ice too, but not glass or leaves.
- **The bite** brakes the fall hard and takes away all the fall so far; then you grind down slowly for as long as you hold. Only what you fall after letting go counts. No Feathers.
- **Wear**: a tenth of the blade's full durability on the bite, then a twentieth every half second; Unbreaking doesn't help. When it runs out the blade breaks in the wall and you drop.
- **Marks**: cracks run down the wall and fade; dirt, sand, gravel, leaves and wool are torn out as the blade passes (where you may build). Chips fly off the blade with the block's own dig sound, and on stone and metal it shrieks and sparks.
- **Ledge**: Jump at a ledge's top lets go and pulls you up, as the ledge grab does. You can look around while dug in.
- Mid-fall by a wall the stab beats the weapon's own right-click move and the guard; in open air they work as before.
- Classes: `freerun/WeaponStab`, `freerun/BladeMarks`, client `freerun/WeaponStabClient`; hooks in `LedgeClient`, `GuardKeyClient`, `BashClient`, `HeldInputMixin`.
- The pose (both hands on the hilt overhead) comes in the next change. Built; not played.

## 0.9.47 (2026-12-17): wall stab pose - both hands on the hilt, free look (#3614)

- **Third person**: both hands on the hilt over the head, the blade driven into the wall, legs hanging with soft knees. It settles in over a few ticks and lets go the same way.
- **Look around**: the body turns half way with your look and the head the rest. Looking along or away from the wall one hand lets go and swings out for balance, and the arm on the wall's side keeps the blade, so turning the other way switches arms (the blade is drawn in that hand, and whatever the off hand held is out of sight meanwhile). The blade turns to point into the wall whichever way you face.
- **First person**: the blade sits up at the top of the view, dug into the wall on the side of the screen the wall is on, and crosses over as you look around; looking away from the wall it's out of sight.
- Classes: client `freerun/WeaponStabPose`, `mixin/WeaponStabFirstPersonMixin`; hooked into `FreerunLivingRendererMixin`, `FreerunModelMixin`, `FreerunAvatarRendererMixin`.
- Built; not played. The arm and blade angles are knobs at the top of `WeaponStabPose` and the mixin.

## 0.9.48 (2026-12-17): ground stab - dig a blade into the ground against a push (#3616)

- **Ground stab**: on your feet with a blade in the main hand (the same ones the wall stab takes), hold right-click or the guard key as a push lands and the blade digs into the ground: you skid only a fifth of the push and stay on your feet.
- **What it stands against**: plain knockback, a heavy's push, shoves, bashes and kicks. A stagger still makes you reel and a ragdoll throw still throws you. A push cut short doesn't slam you into a wall either.
- **Wear**: a twentieth of the blade's full durability per skid, Unbreaking no help; a blade that runs out breaks.
- **Marks**: a scraped line along the ground under the blade that fades over a few seconds, with chips, the block's own dig sound, and sparks and a metal shriek on stone.
- Holding the keys takes nothing from them: the guard and the weapon's own right-click work as before.
- Classes: `combat/GroundStab` (hooked into `WallBang.knocked`), client `combat/GroundStabClient`; marks from `freerun/BladeMarks`. `GroundStab.addBracer` lets other mods' fighters dig in too.
- Built; not played.

## 0.9.49 (2026-12-17): Vanilla+: the blow cue shows a monster's line, at full strength, round the crosshair when the lock is off screen (#3645)

- Vanilla+'s copy of Powers' combat (`pw.combat`) gets the same fix: a mob's blow at you sends its line with the cue (`IncomingBlows.aimed(..., line)`), a feint turns the cue (`IncomingBlows.turned`), and the mark round the lock is 2 pixels thick, at full strength from the start of the wind-up (gold in the parry window), and round the crosshair when the lock's dot is off the screen.
- Built; not played.

## 0.9.50 (2026-12-17): Vanilla+: a raised guard stops a blow from the front on any line; plain monsters pick lines at random (#3648)

- Vanilla+'s copy of Powers' combat (`pw.combat.GuardStances`): a raised guard in the high or low stance now stops all of a blow from the front on any line, as the middle one already did (the line only changes the parry window; the long guard still lets more of a cut round it), and plain monsters pick high, middle or low alike; only veterans (armed and armoured or hardy) aim at the line your stance leaves open.
- Built; not played.

## 0.9.51 (2026-12-17): Corpses tell of landing (#3661)

- A corpse that lands after falling loose (thrown, dropped, off a ledge) tells anyone listening how far it fell and whether it wears armour (`CorpseEntity.landed`): Jaymo's Kingdoms makes it thud for those near (its stealth pick s4).
- Built; not played.

## 0.9.52 (2026-12-17): Bloody showcase - pixel stains for everyone, jet lines, blood in water, writing in blood (#3665)

Andy's picks from the "minecraft but it's BLOODY" video (2026-12-17), ideas only.
- **Stains in the pack too**: Kitchen's block-pixel stains (`client/splat`) now also hold Jaymo's Powers' blood (`StainApi`, which Powers calls by name). They last 10 minutes and dry brown over the first 4; drops of 1.0 or more leave the finest flecks, smaller ones don't.
- **Blocks**: a broken bloody block's blood falls as a few drops that splat again below; a stained door keeps its blood and turns with it as it swings; stains near the player are checked every 2 ticks (`Stains.changed/swung/fall`).
- **Jets** (`Brush.jet`): an artery's drop draws a line along the way it flew; on the floor, meeting a wall, it climbs up to 2 blocks then runs back down in drips.
- **Water** (`Water`): drops and washed-off stains (water over them) make a cloud of 2-4 puffs layered under the surface, drifting with the current for 20-30 s; the water takes a deep red tint that spreads downstream and lasts about 5 minutes.
- **Per-limb splats** (`CorpseImpacts.parts`, from `RagdollBody#impacts`): each part of a body that lands at 3+ blocks/s splats, at most 3 a tick, while the body has blood (Powers decides with Powers; alone, not bled white or bare).
- **Writing in blood** (`blood/BloodWriting`, client `Writing`): with a bottle of blood in hand (aimed at a block it writes instead of being drunk; 160 pixels a bottle) or bloodied bare hands (skinning or gutting, a bare-handed kill, or pressing a bare hand on fresh blood; 96 pixels, 3 minutes), hold use and move the crosshair. Pixels go to players within 48 blocks. Kingdoms is told every 2 s (`setOnWrite`).
- **Settings**: `/kitchenblood amount <0-200>` and `/kitchenblood opacity <30-100>` (Powers' sliders stand in for these in the pack).
- Peeled stains (blood magic, `Brush.erode`) lose pixels from the edge in, small red bits rising off them.
- Cost: stains as before (2047 at most, one quad each); up to 192 water puffs + 400 tinted blocks (2 quads each) in one batch; up to 512 Powers streaks a frame.
- Built (Kitchen, Powers, Kingdoms compile); not played.

## 0.9.53 (2026-12-17): Vanilla+: no swings or item use during the execution camera (#3671)

- Same as Powers' (Andy 2026-12-17): while the execution camera has the view, attack and use read as up and nothing swings, digs, uses, eats or places (`pw/client/HandsOff`, `HandsOffKeysMixin`, `HandsOffActionsMixin`). When it ends, a held button stays dead until you let go, and clicks are swallowed for 2 more seconds. Off with Powers loaded, like the rest of `pw`.
- Built; not played.

## 0.9.54 (2026-12-18): Item crumbs never crash on an empty stack (#3674)

- 26.3 crashes on an item particle built from an empty stack. Cutting boards, block boards, scavengers chewing meat or a pile that's gone, and animals eating food off the ground now skip the crumbs when there's nothing left, instead of crashing.
- Found while fixing the Deck server crash from a villager drinking with an empty hand. Built; not played.

## 0.9.55 (2026-12-18): body menu on a beaten foe (#3675)

- **Interact key**: a body drawn lying downed is no longer "someone you're fighting" (`InteractKey.fighting`), so the interact prompt and body menu show on a foe you just beat or still have locked on.
- Built; not played.

## 0.9.56 (2026-12-18): Rotted-to-bone bodies carry rotten flesh, not fresh meat (#3687)

- **Bones keep rotten meat**: a body that lies until the rot is done and leaves its skeleton (CharredBones.rotted) used to hand its fresh death meat to the bones, so a duck's frame held Raw Duck (Andy's 2026-12-17 clip). Now every meat and fish in its loot, its own or carried, turns to the same number of rotten flesh first (CorpseEntity.rotFlesh, Freshness.flesh). Feathers, hides, bones and gear stay as they were.
- **Monsters' surviving loot too**: the 1-in-10 monster whose pockets survive the rot (no skeleton to leave) drops its meat as rotten flesh as well.
- Built; not played.

## 0.9.57 (2026-12-18): Vanilla+: Particle Core's async particle ticking switched off once per install (#3694)

- **Particle Core** ships in Vanilla+ with `asynchronousTicking = true`. Make Bubbles Pop spawns particles from inside a
  particle's tick, so on Particle Core's spare threads it reached the level's random off the game thread and C2ME logged
  "ThreadLocalRandom accessed from a different thread" until Particle Core turned async off by itself (Andy's
  optimization picks, 2026-12-18, row v1).
- New `client/compat/ParticleCorePreset` (preLaunch, client only): once per install, when
  `config/particle_core_config.toml` exists, it sets `asynchronousTicking = false` and leaves culling and every other
  option alone. Particle Core reads the file after preLaunch, so it counts from that start. Marker
  `config/jaymoskitchen-particle-core-sync-v1`; a player's own later change is never touched.
- Does nothing when Powers is loaded (the main pack sets this from Powers) or when Particle Core isn't installed.
- Built; not played. Reaches Vanilla+ with the next 26.4 Kitchen jar.

## 0.9.58 (2026-12-18): Alt with no direction backdodges (Vanilla+) (#3700)

- Alt with no movement key on the ground is the quick dash back; held, it rolls on back the same way, then prone. Landing rolls still go forward, and backdash then Jump still throws the backflip (`DodgeClient.tryDodge`).
- Built; not played.

## 0.9.59 (2026-12-18): stuck blades - thrown edges and points stick and hinder in Vanilla+ (#3734)

- **Thrown blades stick in Vanilla+ too** (Andy's pick, 2026-12-18): anything with an edge or a point stays in whoever it hurt, from the combat-mode throw, a hold-Q throw with half a charge (Hold Drop to Throw KKP, if installed) or a thrown trident without Loyalty; blunt ones bounce as ever. Hard armour where it lands can turn it to their feet. Arms and legs are spots of their own on bodies shaped like a person's, drawn in the limb.
- **What it does until it's out**: head: dazed, blows go wide, your view swims; arm: weaker, slower blows and a late parry; leg: a limp, no sprinting or dodging; body (no bleeding in Vanilla+): slower and weaker. Each blade adds more.
- **Pull it out** is on the ] wheel (Skills), shown only while something is stuck in you; it hurts but ends the hindrance. Others can still pull it for you with an empty hand. NPCs wrench theirs out once nobody's on them (the undead only once the fight's over; wild animals run off first) and fight with it if their hands are empty.
- `pw/armory/Lodged` (`stickThrown`, `turned`, `biting`, limb `spotFor`, `PullOwn`), new `pw/armory/LodgedHurts`, `pw/mixin/HoldDropLodgeMixin`, `pw/mixin/ThrownTridentLodgeMixin`, `pw/client/mixin/LodgedSprintMixin`, `pw/client/armory/LodgedSway`, `LodgedLayer` limbs, `Guard.timing`, `Dodge.canDodge`, `StaggerFlight.runOff`.
- Built for 26.3 only; the 26.4 Kitchen branch isn't carried over. Not played.

## 0.9.60 (2026-12-18): bare ribcage - a skeleton's ribcage is taken in one hand and tossed, thrown or set down like a head or a limb (#3736)

- **A bare ribcage** (a skeleton's body, or one rotted to the bone, with its skull and all four limbs gone; Andy's picks, 2026-12-18) is taken up in one hand by the spine at once with a right-click, no hold. In hand: tap right-click to toss it a short way, hold and let go to throw it harder (full after 1 s), Shift + right-click to set it down on the block you look at; at the air nothing happens. A butcher block, campfire or horse doesn't take it.
- Only with Jaymo's Powers (its held parts work the same way); Vanilla+ is unchanged.
- `corpse/CorpseEntity` (`bareRibcage`, `oneHanded`, `takeUp`, `tossHold` tap share, pickup hint `message.jaymoskitchen.corpse.ribcage`), client `mixin/MinecraftUseMixin`, `client/corpse/TossHoldClient.startPlain`.
- Built; not played.

## 0.9.61 (2026-12-18): carried bodies - a corpse in your arms is set down with a tap and thrown with a hold (#3737)

- **A corpse in your arms** (Andy's picks, 2026-12-18): tap right-click to set it down on the block you look at (in reach), else in front of you, never dropped; in the air you're told to land first; in the saddle it's slung over the horse as before. Hold right-click and let go to throw it, harder the longer, full at 1 s (under a quarter second is a tap). A butcher block, meat hook, campfire, great spit, butcher villager or horse still takes it with a tap. Vanilla+ gets the same tap and hold; its Shift tap (put down and search) and Shift hold (throw) stay.
- **With Jaymo's Powers, Shift + right-click** opens the body menu on a corpse in your arms: Search (set down in front of you and searched), Set down, Drag instead, Throw. On one you're dragging: Lift, Throw, Let go, as before (it used to be a tap on the body). Dragging with Powers: a tap of right-click lets go, a hold heaves.
- Hints: a carried corpse now says its controls with Powers; the drag hint and Vanilla+'s carry card are updated (no more "right-click the air: drop it").
- `corpse/CorpseEntity` (`setDownTap`, `lookedSpot`, `searchFromArms`, `dragInstead`, `tossHold` plain tap, `heaveHold` tap lets go), `corpse/CorpseMenu` rows, `net/Payloads.HeldMenu`, client `mixin/MinecraftUseMixin`, `client/corpse/CarryCard`.
- Built; not played.

## 0.9.62 (2026-12-18): scrolling past your last guard does nothing (#3773)

- **Guard scroll at the wall**: F + scroll past the last line the weapon has (no hanging or long guard for it) takes the notch and changes and shows nothing (pw GuardLineScroll).
- Built; not played.

## 0.9.63 (2026-12-18): a pair's guard moves both blades on every line (#3776)

- **Dual-wield guard lines**: the pair's clips rebuilt as in Powers: both blades crossed on every line (middle before the chest, high over the brow, low before the thighs), long and hanging with the off blade up by the chest (fiery_dual_*_guard*, parries).
- Built; not played.

## 0.9.64 (2026-12-19): Still corpses rest easy on the server (#3790)

- A body lying still in calm water now floats asleep instead of being nudged awake every tick, so a lake full of corpses no longer costs the server time.
- Sleeping bodies in still water check the water round them once a second instead of every tick; a body in a current, or one that's knocked, reacts at once as before.
- `RigidParts`/`RagdollBody`: a body in water that no current or lava moves counts as settled (`afloat`), so it can sleep; `CorpseEntity.updateFluidInteraction` re-reads the fluid every 20 ticks while asleep and unpushed.
- Built; not played.

## 0.9.65 (2026-12-19): Guard lines follow the wheel at once (#3797)

- A quick scroll through the guard lines no longer snaps the body back a line. Before, the server's answer to each step arrived a step behind and set the guard back to where it had just been, so the hotbar named one line while the body stood in another. Your own steps now stand for a second, until the server has caught up.

Built; not played.

## 0.9.66 (2026-12-19): Vanilla+ combat mode crosshair cleared (#3807)

- In Vanilla+ combat mode the crosshair and vanilla's attack bar under it are gone unless a bow, crossbow or trident is in either hand (`CombatModeClient.crosshairCleared`). The lock dot still shows when locked. Off when Powers is loaded (Kitchen's combat mode never turns on there).
- Built; not played.

## 0.9.67 (2026-12-19): Thrown bodies' boxes keep up; Vanilla+ air combo hangs and tugs (#3810)

- **Limp mob boxes follow the drawn ragdoll**: each client tick a limp, moving mob's box is put where its body is drawn (under the torso, on its lowest point; on the ground the server's step lift is kept) and the game's easing toward its older position is dropped (`ClientRagdolls.followBodies`). Andy's clip had a thrown villager drawn 3.2 blocks from its box, so crosshair, lock-on and the follow-up aimed at empty air.
- **Vanilla+ air combo** gets the same as the main pack: half-second hang at the top of each throw with you held beside it, follow-up spring aimed at the top of the launch, and a juggle blow tugs you to within 1.5 blocks (`pw.mortal.AirCombo`, `pw.client.jump.EnemyStepClient`).
- Built; not played.

## 0.9.68 (2026-12-19): Cooking stations take you again after a dropped connection (#3830)

- Losing the connection (or being kicked) in the chop, roast, stir, sear or smoke screen left that cooking session open on the server, so every station said "station gone" until a restart. The session is now dropped when you leave, like the other cooking sessions already were (`Minigames`, `Sear`, `Smoke` `forget`, disconnect hook in `JaymosKitchen`).
- Built by PR checks; not played.

## 0.9.69 (2026-12-19): Pulling a stuck blade out of yourself no longer loses it if the pull kills you (#3831)

- Vanilla+: the blade now goes to your hand (or pack) before the pull's 2 damage, so a pull that kills you drops it with the rest of your things instead of putting it in a dead player's inventory (`pw/armory/Lodged.pullOwn`).
- Built by PR checks; not played.

## 0.9.70 (2026-12-19): Town butchers try again for a carcass once it's moved (#3843)

- A carcass a butcher once failed to reach (fenced in, out of reach) was skipped by every butcher for the rest of the session, even after you dragged it into the open, and the list of such carcasses only grew. A butcher now skips it only while it still lies where he gave up; moved, it's fetched again. The list is cleared when the body is gone or the server stops (`corpse/Butchers`).
- Built by PR checks; not played.

## 0.9.71 (2026-12-19): NPCs' shoves and kicks at each other look only at mobs (#3846)

- Nothing changes in play. The look a few times a second for NPCs close enough to shove, kick or bash the NPC they're fighting goes over the loaded mobs only, not every entity in every dimension (items, corpses, arrows) (`pw/combat/Bash`, Vanilla+).
- Built by PR checks; not played.

## 0.9.72 (2026-12-19): A lead tied to a body is let go when you leave (#3853)

- A lead tied to a body, waiting for a fence post, is now let go when that player leaves or the server stops, instead of being kept until they next used a lead on a fence (`corpse/Strung`). After a rejoin, tie the lead to the body again before hanging it.
- Built by PR checks; not played.

## 0.9.73 (2026-12-19): Reduced motion stills the cold shiver (#3860)

- **Shivering** (ShiverView): Reduced motion now stops both the view's twitch and its tremble, and the screen shake strength scales the tremble. Before, only the game's FOV Effects and Distortion Effects sliders reached them.
- New MotionPrefs reads Powers' Reduced motion and shake strength in Reason, and Kitchen's own (Video Settings) in Vanilla+.
- Andy's accessibility picks (2026-12-19). Built; not played.

## 0.9.74 (2026-12-19): Vanilla+: a blow you take kicks your view only as much as Damage Tilt allows (#3862)

- **Damage Tilt** (Options, Accessibility): the shake of a blow you take (Impacts) and the flinch kick of your own body (HitReactionsClient) now scale with the game's Damage Tilt slider, so at 0% a hit no longer jerks your view. Shakes from blasts, powers and blows you deal are unchanged.
- Shakes.Shake carries a new hurt flag (sent by Impacts for a blow taken); ScreenShake.damageTilt reads the slider.
- Andy's accessibility picks (2026-12-19). Built; not played.

## 0.9.75 (2026-12-19): Drunk sway follows the Distortion Effects slider (#3863)

- **Drunkenness** (DrunkSway): the view's sway scales with the game's Distortion Effects slider, and stops at 0%. Both packs.
- Andy's accessibility picks (2026-12-19). Built; not played.

## 0.9.76 (2026-12-19): accessibility 1 - violet unblockable cues, parry window marks, subtitles (#3866)

- Andy's Game Accessibility Guidelines picks (2026-12-19), first of three; Vanilla+ gets the parts that apply.
- Unblockable blows are violet, not yellow, their mark two strokes, and they turn gold in the parry window too; every mark is 4 px thick in the window (pw `IncomingBlowsClient`, `AttackTells`).
- The heavy and unblockable warning drums have their own subtitles; combat sounds and the skillet have subtitles. Every Kitchen sound has one now.
- (No Flashes or colour-blind setting here: Kitchen has no settings page.)
- Built; not played.

## 0.9.77 (2026-12-19): Menus and HUD plates follow High Contrast (#3865)

- **High Contrast** (Options, Accessibility): with it on, our menu panels (UiStyle, Ui, KitchenUi) are solid with a white edge instead of see-through, and HUD plates (HudStyle.plate: chips, bars' backs, text plates) are nearly solid with a solid rim: the piece's own colour when ready, mid grey otherwise. With it off nothing changes.
- Andy's accessibility picks (2026-12-19). Built; not played.

## 0.9.78 (2026-12-19): Vanilla+: the execution film can be skipped or turned off (#3867)

- **Skip Film** (a new key in Controls, Backspace) ends the execution camera's film; **Films** (Options, Accessibility: All / Only my own / None) leaves it out with None. The execution itself still happens.
- Kitchen's copy of Powers' FilmPrefs, off with Powers installed (Reason uses Powers' own).
- Andy's accessibility picks (2026-12-19). Built; not played.

## 0.9.79 (2026-12-19): accessibility 2 - hold a key instead of mashing, mouse-button holds, Left Alt only dodges when bound (#3868)

- Andy's Game Accessibility Guidelines picks (2026-12-19), second of three; Vanilla+ gets the same.
- Struggling out of a grapple or an execution takes a held key as steady heaves, four a second (pw `StruggleKeys`).
- The action wheel and the dodge key work when bound to a mouse button (pw `HeldKeys`).
- Left Alt only dodges (and gets up from a ragdoll) while Dodge is bound to it (pw `DodgeClient`, `LimpController`).
- Built; not played.

## 0.9.80 (2026-12-19): accessibility 3 - shot warnings (#3871)

- Andy's Game Accessibility Guidelines picks (2026-12-19), last of three; Vanilla+ gets the shot warnings.
- Whoever has drawn on you (a bow or trident fully drawn, a loaded crossbow) shows a steady white glow at your screen's edge from their side, with one small dot where a blow's chevron would be, until they shoot (pw `ShotWarnings`, `IncomingBlowsClient.shots`).
- (No Blow warning size here: Kitchen has no settings page.)
- Built; not played.

## 0.9.81 (2026-12-19): Vanilla+: the ] wheel can stay open without holding ] (#3874)

- New Wheels button in Options, Accessibility: Hold to open, as before, or Tap to open. With Tap, the ] wheel stays open after you let go of ]; click a slice, tap ] again to take what you point at, or press Escape. A tap of ] still repeats your last pick, so the wheel opens on a short press. Vanilla+'s copy of Powers' Wheels setting; off with Powers installed.
- Built; not played.

## 0.9.82 (2026-12-19): The fight lock's dot glides instead of shaking (#3877)

- Vanilla+ (Andy's picks k4 and o1, 2026-12-19): a fight's lock dot follows the body part it's on with a 35 ms lag (`LockOnClient.STEADY_MS`), all but there in about a tenth of a second, instead of snapping to it each frame, so it doesn't shake with the foe's swings and steps. The hail dot is unchanged. Kitchen has no weapon-side arrows, hurt lines or mouse-turn lock hops, so the rest of the main pack's crosshair picks don't apply here.
- Built; not played.

## 0.9.83 (2026-12-21): Four hearts on an empty stomach; hunger and thirst wait while you're downed (#3938)

- With nothing in your stomach you now have 8 health (4 hearts), not 6. Every meal still adds its own on top.
- Lying downed or out cold (Jaymo's Powers), the hunger bar and the water bar no longer go down; they carry on once you're up. Your meals still wear off as before. Without Powers nobody goes down, so this changes nothing in Vanilla+ on its own.

Classes: stomach.Stomach (STARTING_HEALTH), climate.Thirst (second), mixin.GranularFoodDataMixin (biteByBite).

Not tested in game: only built by the PR checks. Both packs (Reason and Vanilla+).

## 0.9.84 (2026-12-21): Survival difficulty: Easier, Normal and Harder (#3939)

- A new game rule, Survival difficulty (`jaymoskitchen:survival_difficulty`, in Edit Game Rules under Player): 1 Easier, 2 Normal (the default, as before), 3 Harder.
- For players it scales how fast the hunger bar and the water bar go down and how fast the body goes further into cold or heat: half as fast on Easier, one and a half times as fast on Harder. With Jaymo's Powers it also scales bleeding and the odds that a death is final.

Classes: hardcore.SurvivalPreset (new), mixin.SurvivalExhaustionMixin (new), climate.Thirst (second), climate.BodyHeat (second).

Not tested in game: only built by the PR checks. Both packs (Reason and Vanilla+).

## 0.9.85 (2026-12-21): Burning flesh falls off people's bodies down to charred bone (#3940)

- **Flesh burns off**: a burning person's body (players, villagers, illagers, zombies, anything built like a person) loses its flesh one part at a time. The arms and legs go first in a random order, then the head, then the trunk. Burning bits of flesh drop off each part with smoke and a hiss. With Jaymo's Powers, each burned part is drawn as charred bone. Kitchen on its own draws the body whole as it chars.
- **Ends as bones**: once burned through, a person's body isn't left as a flat ashen body. Its ash piles fall around its charred skeleton, which you can pick at as before. People's bodies no longer flatten as they burn. Animals burn as before.
- **No blood from burning bodies**: Kitchen's own blood drops stop while a body burns. Without Powers, a landing body only splats blood if it's missing a part.
- FleshBurn (new), CorpseEntity (burnedOff), CorpseImpacts, KitchenBlood, CorpseRenderer.
- Built; not played.

## 0.9.86 (2026-12-21): A body lying on the ground stays where it came to rest (#3941)

- Andy (Reason, 2026-12-21): "Corpses still drift after hitting the ground and fly off", one body alone.
- A sleeping body looked every 2 seconds for ground gone under it by stepping its physics once. Each of those steps let it settle a hair, often enough to wake it, so it shivered awake and crept on. Replayed off-game on flat ground, 40 bodies woke about 1,250 times in 5 minutes between them and crept up to 0.23 blocks; on hilly ground about 1,500 times and up to 0.87 blocks.
- Now a body lying on the ground only checks whether the blocks around it changed (`PhysicsWorld#worldChanged`, which nothing called) and isn't stepped (`RagdollBody#step`, `RigidParts#worldChanged`). In the same replay none woke or moved once asleep; with the ground dug out from under them, all of them still fell. A body floating in water, sat against a wall or in the point solver still looks the old way.
- The fling itself didn't show in the replay, so a body thrown off by something else isn't covered here.
- All of Kitchen, so Reason and Vanilla+ alike. Built off-game, not played.

## 0.9.87 (2026-12-21): Interact key held on someone keeps going (#3951)

- **Interact key**: kept down on the person it was pressed on, X tells the server every few ticks (`Interact.Hold`), so another mod can carry on what the press began (Kingdoms: working a captive's chain loose). A provider's new fifth slot is the entity hold (`Interact`, `InteractKey`).
- Built; not played.

## 0.9.88 (2026-12-21): torn stumps from Limb by Limb (#3946)

- **Torn stumps** (ported from sh4de0's Limb by Limb, LGPL-3.0-only): a lost arm or leg on anything built like a person
  (`client/gore/torn/TornDraw`, `TornMesh`) now ends in a ragged, stepped tear in the body's own skin: skin torn along a
  wavy edge with flaps, flesh bulging in bundles, the bone sticking out with its marrow and a splinter, strands of sinew,
  lumps on the edge. Sleeves and trouser legs tear somewhere else than the skin. Every tear is its own (seeded by the
  body and the limb); a blade's cut is short and even instead, the bone cut through clean. A headless body gets a torn
  collar with the hole the spine left at its back (a clean chop leaves a level collar with the spine's cut end).
- Skeletons' bone cracks and splinters; golems, slimes, magma, snow, wood, spirits and sap tear the same ragged way in
  what they're made of (`TornKind`). With blood off the ragged shape stays in the skin's own colours, darker inside.
  Streamer safe, and the Kitchen's own gore switch, still draw bodies whole.
- **Vanilla+**: mobs that lost a part now show the stump (cut clean, since every part Severing takes is a blade's), and
  their corpses do too (`TornBodies`). The severed part flies off as the real head, arm or leg in its own skin, its end
  cut clean, and lies a minute (`Gibs#severed`, `Gib#LIMB`, `GibRenderer`), in place of the lump of flesh and bone shard.
- **Corpses** (both packs): a body's lost limbs show their stumps and its neck its collar, torn or cut as they were
  (`CorpseEntity#cleanCuts`, read from the new `jaymoskitchen.clean.<part>` tags beside the missing-part tags).
- How: the limb's box draws its torn stump in its place while the body's model is drawn (`TornCubeMixin`), so whatever
  the body is drawn with tears with it; a second pass of the same model in the torn ends' sheet
  (`textures/entity/gore/torn.png`) draws the insides. Meshes are built once per box, tear, variant, kind and blood
  setting and cached; drawing makes nothing new. A model that can't be read (not a person's, odd-sized boxes, Entity
  Model Features' rebuilt bodies, GeckoLib) is drawn as before. Jaymo's Powers reaches it through `TornBridge`.
- Licence: `LICENSE_limb_by_limb` (the LGPL and the GPL it builds on, and what was taken); each ported file names its
  source and what changed. Limb by Limb's name, mod id and icon aren't used.
- Not built here (no access to Fabric's server) or played: compile checked by the PR's CI only. Not looked at in game:
  how the tears look on each mob, MCA villagers, ragdolled corpses (the bent limb's halves), Sodium/Iris.

## 0.9.89 (2026-12-21): torn-off heads pull out the spine (Limb by Limb) (#3948)

- **The spine comes out with the head** (ported from sh4de0's Limb by Limb, LGPL-3.0-only; `client/gore/torn/Spine`,
  `SpineMesh`, `SpineTuning`, `Spines`): a chain of twelve vertebrae, wider toward the bottom, hangs from the skull's
  socket and swings under its own weight; it bends but never folds like a rope, and lies on what it falls on. The first
  carries shreds of the neck, some others lumps of flesh, and the last ends in torn meat and the cord. As the head flies
  off, the spine slides out of the hole in the neck after it vertebra by vertebra, each one cracking as it comes through;
  the body keeps its torn collar with the spine's hole. With blood on it drips from its torn end a while (a body that
  bleeds); with blood off it's the same shape in the chin's skin, darker (no bone, no red). A skeleton's is bare bone.
  Stone, slime, snow, wood and spirit bodies have none.
- **When**: a head torn off (never a blade's clean chop) pulls it out at `Dismember#SPINE_CHANCE` (0.2). In Vanilla+ every
  head comes off by a blade (`pw.core.Severing`), so it only happens through `Severing#tearHeadWithSpine`, kept for a
  later wave's executions (the head torn off with its spine, the attacker credited with the kill). `Gibs#severed` takes
  clean and spine now.
- **A bone from the spine**: right-click (or the interact key, "Pull out the spine") on a Vanilla+ head with its spine
  (`Gib#interact`) gives a bone, cracks, and the spine is gone for everyone; the head is then as it was before.
- **Drawn from the head as it's drawn**: the skull's socket is read from the pose the head's neck is drawn with
  (`TornDraw#emit` for Powers' heads, `GibRenderer` for Vanilla+'s), and the vertebrae go out in the same pass (the torn
  ends' sheet with blood on, the body's own texture with it off), so the spine never lags the head. Jaymo's Powers says
  which heads have one through `TornBridge#spine`. A head drawn by another pass than the world's (a shadow's) gets none.
- **Cost**: a spine is simulated only while its head is drawn (near and in view) and still moving, at most 8 at once (the
  oldest rest); a settled one rests until its head moves. Each vertebra's mesh is built once and cached, and a frame
  makes nothing new (its nodes and turns are kept in arrays). Its state is the client's, but whether the head has one
  (synced on the head).
- Licence: `LICENSE_limb_by_limb` lists the spine files; each names its Limb by Limb source and what changed.
- Not built here (no access to Fabric's server) or played: compile checked by the PR's CI only. Not looked at in game:
  how it hangs and lies, the crack sounds, the drips, Sodium/Iris and shader shadows, low-end mode (no separate switch).

## 0.9.90 (2026-12-21): armour stands splinter in Vanilla+, a handled severed part lasts longer (#3950)

- **Armour stands lose parts as splintering wood** (Vanilla+; `pw/core/ArmourStands`, `pw/mixin/ArmorStandSplinterMixin`,
  one of the combat mixins, so off with Jaymo's Powers, which does its own): the blow that would break a stand (the game's
  second quick hit, or a creative player's), struck with a blade, takes off the part it lands on at
  `Severing#KILL_CHANCE`, less the armour over it, instead of breaking the stand. The stump is drawn as torn wood
  (`TornKind#of` reads an armour stand as wood) and the part flies off as the stand's own wooden part (`Gibs#severed`, a
  small stand's too), in oak splinters with a wood crack; nothing bleeds (`KitchenBlood` gives armour stands none). A stand
  that shows no arms can't lose them. What the part wore or held drops (helmet, the hand's item, boots with the first
  leg, leggings with the second), and a lost part's slot takes nothing more. Breaking the stand drops what it always has.
- **Severed parts with no blood** (a skeleton's bone, an armour stand's wood) no longer drip red as they fly: they're hard
  pieces now (`Gib#hard`), bouncing and clacking down.
- **A handled severed part lasts longer** (Andy's pick, "A minute, unless someone has moved it"): a severed part lies a
  minute and sinks away as before, but one whose spine a player pulled off lasts 5 minutes (`Gibs#HANDLED_LIMB_LIFE`),
  as Jaymo's Powers' handled parts do. Pulling the spine is the only way Vanilla+ lets a player handle one.
- Licence: `LICENSE_limb_by_limb` notes that these are our own code, written to do what Limb by Limb does.
- Not built here (no access to Fabric's server) or played: compile checked by the PR's CI only.

## 0.9.91 (2026-12-21): heartbeat spurts, bits of flesh and the jolt from Limb by Limb (#3947)

- **The tear** (ported from sh4de0's Limb by Limb, LGPL-3.0-only, `client/gore/blood/`): the moment a part comes off a
  body, the body jolts away from the wound (away from a torn arm, towards a lost leg, back from a lost head) and sways
  back about the hips (`Jolt`, posed in `LivingEntityRendererMixin`), cries out with its own hurt sound and the joint
  cracks and tears (`TearEffects`; vanilla sounds, the tearing left out where the server already played it). The one who
  lost it sees a short red flash (`RedFlash`; never in Vanilla+, where players keep their parts).
- **Bits of flesh** (`FleshBits`): four small lumps (two on the lighter setting) burst out of the tear, bounce, lie about
  for 40 s and fade, and fall on when the block under them is broken. Each leaves a small stain of Kitchen's own where it
  comes to rest. At most 48 about (16 on the lighter setting or Powers' low-end mode), the oldest going first. Gibs stay as
  they were.
- **Heartbeat** (`Heartbeat`): a fresh stump spurts with each heartbeat, weaker each time, then drips, slower and slower,
  as Kitchen's own drops that stain where they land. The server keeps the beat (`blood/Tear`, one small packet a beat):
  in Vanilla+ a stump beats about 4 s; with Jaymo's Powers, Powers beats it from its own bleeding. A stump whose bleeding
  closes stops at once.
- **Blood run** (`BloodRun`): while an arm's stump bleeds, a few rivulets of the body's own blood run down the side of the
  trunk under it, lengthening over 3 s, fading once it stops. Any body drawn with a humanoid model.
- **Settings**: with blood off (`/kitchenblood off`, amount 0, Powers' blood off), streamer safe or the ] wheel's gore
  switched off: no spurts, drips, bits, run or red flash; the jolt, the cry and the crack stay. The lighter setting halves
  the drops and bits.
- Vanilla+: `Severing` sends the tear and starts its stumps' beat.
- New: `blood/Tear` (packet, Vanilla+'s beat clock), `mixin/LivingEntityCryAccessor`, `StainApi#drop`, `#sheet`,
  `#painting` and friends, `StainSheet#ready`. Licence: `LICENSE_limb_by_limb` (the LGPL and the GPL it builds on, and
  what was taken); each ported file names its source and what changed. Limb by Limb's name, mod id and icon aren't used.
- Not built here (no access to Fabric's server) or played: compile checked by the PR's CI only. Not looked at in game:
  the jolt on each mob (GeckoLib mobs don't jolt), where spurts start on lying bodies, how the run sits on MCA villagers,
  Sodium/Iris.

## 0.9.92 (2026-12-21): Limb by Limb handicaps - mobs hop on one leg, crawl on none, drop bows on one arm (#3949)

- **Mobs hop and crawl too** (Andy's pick, both packs). A mob with one leg left goes at half its speed with a weaker
  jump, drawn hopping on the leg it has (a hop a stride, bobbing only while it moves). With no legs it crawls, drawn lying
  as a leg-shot one is (CrawlPose), at a crawl's share of its speed (about a quarter), half that on one arm, nothing on
  none, and never jumps. A mob that lost only one leg no longer crawls forever (the old "a mob that loses a leg crawls
  on"); a legless crawl no longer stacks Slowness IV on top.
- **A bow or crossbow needs both arms.** A skeleton, pillager or any other mob down to one arm drops its bow or crossbow
  (once; a kit that hands it another has it cleared) and fights with its fist: a skeleton's own melee, and vanilla's
  melee goal for one with none of its own (a pillager).
- Arms still bite or kick as before. In Reason, Jaymo's Powers says which parts a mob has lost (a fitted smith's limb
  counts as there) and reworks its mobs on its own checks; in Vanilla+, Kitchen's severing does.
- Ported from sh4de0's Limb by Limb (LGPL-3.0-only): `handicap/Handicaps`, `HandicapTuning`, `MobHandicaps` (licence in
  `LICENSE_limb_by_limb`). Our own: `client/handicap/HopPose` and its mixins (`HopRendererMixin`, `HopModelMixin`),
  the calls from `archery/LegShots` and `pw/core/Severing`.
- Built by CI only; not played.

## 0.9.93 (2026-12-21): guards per weapon, the long guard blocks, new long and low poses (#3954)

- **Each kind of weapon has its own guards** (Andy): a shield holds the middle guard only; light weapons and swords
  (daggers, claws, fist weapons, rapiers, swords, greatswords) the high, middle, low, hanging and long guards; every
  other weapon the high, middle and low guards. F held and the wheel step only through those. Raising a guard starts on
  the middle one, or the nearest one you kept.
- **Choose your own**: the Strings screen (the ] wheel) has a Guards page at the end of its list. Click a guard to add it or take it away (one always stays), Default puts a
  row back. Saved, and kept through death. `GuardSets`.
- **The long guard blocks like the others** (Andy): it used to let 65% of every cut and blunt blow from the front
  through. It stops all of it now, and still parries a thrust sooner and a cut later.
- **Long guard pose** (Andy: as the spear is couched): the hilt before the hip, the point up at the foe's face.
  **Low guard pose** (Andy: kendo's gedan): the hands low in front, the point at the foe's knees. Every weapon's
  stance clips, and the plain pose used where there are none (`tools/gen_weapon_stances.py`, `ParryPose`).
- Every stance now has a long and a hanging clip: claws and fist weapons had neither, and only swords, rapiers and
  pairs hung, so those guards showed the middle or high pose.
- **First-person guards rebuilt** (`GuardHold`): the game turns a blocking weapon itself, and our guard was laid on top
  of that turn, which pointed the blade down out of view. The game's turn is taken out and each of the five guards lies
  where it should: across under the crosshair, across over it, low toward the knees, couched at the face, or hanging. The blade
  eases from one to the next, and a long or hanging guard held after you let F go stays drawn.
- Cost: one small matrix worked out per frame while your own guard is up; nothing per tick.
- Built; not played. The poses were checked by measuring where each points, not in the game.

## 0.9.94 (2026-12-23): Vanilla+: no butchering, an axe chops a carcass for its regular drops (#4001)

- Andy (2026-12-23): "remove the butchering from vanilla+ using an axe on a corpse should now give its regular drops".
- Butchering now runs only beside Jaymo's Powers (`Butchery.on()`, read on both sides like Kitchen's freerun). The main pack is unchanged.
- Kitchen on its own (Vanilla+): an axe (or a knife) chopped into an animal's body 4 times, anywhere and at any size, drops exactly what the animal dropped when it died and the body is gone (`CorpseEntity.chopForDrops`). No rough-job halving, no butcher-block bonus, no hides lost to how it died, no unbled spoilage, no extra bird meat.
- Gone in Vanilla+: meat hooks (nothing hangs, people included), bleeding, skinning, gutting (animals and monsters), cutting big carcasses up piece by piece, cracking small ones with a rock, butcher villagers taking bodies, and the "lay it on a Butcher Block" line on the carry card. Monsters' bodies still open their loot screen as before.
- Built; not played.

## 0.9.95 (2026-12-23): skeletons risen from rotted zombies fight unarmed until they find a weapon (#4008)

- **Fists first**: Andy: a zombie that deteriorates into a skeleton "should not just get bows, they still fight unarmed until they find a weapon". A skeleton that rises from a rotted or eaten-down zombie corpse is tagged `jaymoskitchen.risen_bones`, gets up empty-handed and punches (the game's own skeleton melee goal for an empty hand).
- **Finds a weapon**: new `corpse/RisenBones` goal: with no foe it walks to any weapon it can see on the ground within 16 blocks; in a fight only one within 4 blocks, else it keeps punching. It takes one (blade, axe, spear, mace, trident, bow or crossbow) into its hand, fights with it from then on and drops it when it falls. Goal is given again on load from the tag.
- Built; not played.

## 0.9.96 (2026-12-23): player corpses and catches by character name (#4011)

- A dead player's body is "<character>'s corpse", not the account name's (PlayerCorpses.names, set by Kingdoms to the character name); fish catch tags and fish pots name the angler by display name. Andy: "no mention of player names. only ever the custom".
- Built; not played.

## 0.9.97 (2026-12-23): A body lying where someone downed crawls isn't flung about (#4012)

- Andy (Reason, 2026-12-23, clip 04-10-34 at 13-21 s): "Bodies still glitching when downed". A pillager's body by a wall flipped and hopped on the spot, on and on, while he walked up and gutted it.
- Someone downed (Jaymo's Powers) was solid to every body that touched them, as four low boxes along their length, whether the body lay on top of them or not. A body lying on the ground where someone downed lay, or crawled to, was inside those boxes and was shoved out of them every tick they moved; crawling and turning away from whoever came near, they swept through it and kept flinging it for as long as they moved.
- Now someone downed holds up only a body lying on top of them: its middle above their top when they first meet, kept until it sinks clearly below it (`LevelRagdollWorld#downedUnder`, sharing the heap's kept order, `kept`). A body on the ground beside or under them doesn't feel them, as the one under a heap doesn't feel the one on top.
- Replayed off-game with a pillager's measured body: someone downed turning on the spot or crawling through a lying body moved its parts up to 0.36 blocks a tick and kept 14 of 16 bodies stirring; with the change none moved. A body dropped across someone lying still still rests on them (8 of 8).
- All of Kitchen, so Reason and Vanilla+ alike. Built off-game, not played.

## 0.9.98 (2026-12-23): zombies keep their arms and legs after a burning body's ragdoll (#4013)

- **Limbless zombies fixed**: Andy: "the zombies are shambling at me and floating, they DONT have any limbs, they are torsos" (clip 2026-12-23 04-11-34, MCA zombie villagers drawn as a head and a robe). A ragdoll's bending arms and legs (`ragdoll/LimbSplitter`) remembered whether each limb was hidden when its halves were first made, and set that back whenever the model was drawn whole again. A body burning to the bone has its flesh hidden part by part for each draw, so halves first made on a burning zombie's ragdoll remembered "hidden" for good, and every living zombie that renderer drew after had no arms or legs. Now the splitter only undoes the hiding it did itself.
- Built; not played.

## 0.9.99 (2026-12-23): fishing rods with a line that hangs and swings (#4016)

- Every held rod's line, float and hook (and the bait on it) hang from the rod's tip and swing as you look round, walk,
  jump and land: plain, cane pole, spinning, ledger, metal and netherite, in every view and in anyone's hands. The tighter
  the rod's drag, the less it sways. Nothing changes once the line is cast.
- `pw/client/fishing/RodSwing`, `mixin/{HeldRodModelMixin,RodSwingPreviewMixin}`. Built; not played.

## 0.10.0 (2026-12-23): HUD rail can sit under a top-left minimap (#4017)

- HudZones gets reserveRail (same as the Powers and Kingdoms copies): the top-left rail starts under Ember's Atlas's minimap while it shows there.
- Built; not played.

## 0.10.1 (2026-12-24): the cassowary's egg, the odd fruits and the log snake in the kitchen (#4040)

- Litchi, kiwano and starfruit cook as fruit and a cassowary's egg as an egg. Their plants grow by the tropical season.
- The cassowary counts among the birds, and the log snake among the legless (Kingdoms' `primal-cassowary-snake`).
- Tags only; not played.

## 0.10.2 (2026-12-24): deer breeds: carcasses, hides and bones (#4040)

- Kingdoms' four new deer breeds butcher, leave droppings, scavenge and come to salt licks as Naturalist's deer do; their
  hides count as deer hides and their bones stand as the deer skeleton. Built; not played.

## 0.10.3 (2026-12-24): harpy and Philippine eagles: birds and eggs (#4040)

- Kingdoms' two new eagles leave a bird's carcass, and their eggs cook as eggs. Built; not played.

## 0.10.4 (2026-12-24): Snow play: snowballs, snowmen, angels and snow coats (#4059)

- **Snowballs**: sneak and use an empty hand on snow to scoop it up (bare hands get cold, gloves and gauntlets spare them), throw it, pack it harder, or hold
  use for a harder throw. A ball in each hand throws a quick barrage. Vanilla snowballs coat people in snow too.
- **Rolling**: set a ball down and push it through snow: it grows up to 2 blocks across and leaves a track. A big one hurts
  and knocks people off their feet, but snow never kills. Packed balls smash glass, panes and thin ice.
- **Snowmen and angels**: stack balls into a snowman, dress it, and wake it with a pumpkin. Sneak and look straight up with
  empty hands on snow to lie down and sweep out an angel.
- **Snow coats**: snow sticks to whoever it hits, slows and chills them, and wets them as it melts by a fire or in warm air. A
  face full of snow shakes off with a few turns of the head. Snow in a warm pack melts.
- **Deeper snow**: newly made snowy land has 1 to 7 layers.
- Ported from Snownanigans (Anteryo Mods, MIT, `LICENSE_snownanigans`): `com.jaymoskitchen.snow` and `client.snow`. `SnowHooks`
  leaves freezing solid, balls past 2 blocks, riding snowmen, clashes and avalanches for Cryo (docs/Snownanigans-Plan.md).
- Built, with game tests for the 2 block limit, no freezing and no killing; not played.

## 0.10.5 (2026-12-24): Snow play: what Cryokinesis switches on (#4064)

- With Jaymo's Powers, Cryokinesis' snow ices people over and freezes them solid. Everyone else's snow still only coats.
- Being frozen solid never hurts: the cold stays short of the point where the game's own freezing starts to bite. Someone
  who breaks out is no longer frozen again twenty seconds later; the snow left on them falls away by itself.
- Ice and snow are drawn separately on a body, so Frostbite can show as ice alone.
- `SnowHooks`, `SnowFrost`, `ColdLook`, `BigSnowballEntity`, `SnowNetworking`. Not played.

## 0.10.6 (2026-12-24): Snowballs a Cryokinesis user can hold up, throw and skate into (#4066)

- Kitchen's big snowballs can be held over the head, thrown whole and driven along on ice by someone with Cryokinesis (Jaymo's Powers). A soft giant swallows whoever it meets and rolls on; a packed one knocks them flat.
- Everyone's own balls still stop at 2 blocks across, and no longer count as big enough to start an avalanche.

## 0.10.7 (2026-12-24): Snowmen woken by the cold (#4067)

- With Jaymo's Powers, a Cryokinesis user can wake a snowman, raise one out of the snow, ride it and make it taller. Snowmen woken with a pumpkin are as they were.
- Riding a snowman, tap Sneak to get down.

## 0.10.8 (2026-12-24): Snow clashes with more than snow (#4068)

- With Jaymo's Powers, a Cryokinesis user's big snowball can lock in the air with fireballs, cannonballs, siege stones and ki blasts.
- Falling snow covers old snowball tracks again.

## 0.10.9 (2026-12-24): Snowmen melt, and snow angels by lying down (#4069)

- A built snowman melts slowly where snow wouldn't lie, or beside a strong light.
- A woken snowman that the heat or rain kills sinks into the snow instead of falling apart.
- Lying down on snow by day starts a snow angel. At night you sleep, as before.
- With Jaymo's Kingdoms, a big snowball does no harm between people in the same snowball fight.

## 0.10.10 (2026-12-24): throwing sticks lodge (#4065)

- A thrown throwing stick stays in whatever it hits (`pw/armory/Lodged`), as knives and hatchets do.

## 0.10.11 (2026-12-24): Cold Sweat picks, wave 1 - body-heat rules (#4085)

Andy's Cold Sweat picks (2026-12-24): what Cold Sweat (Mikul, GPL-3.0, with his blessing) has that our body heat
didn't, written afresh on `BodyHeat`. Credit in `docs/PackPage-Credits.md`.
- **Getting used to where you live** (`Acclimation`): time in air that is cold on its own (the place's push past -25)
  eases the cold by up to 12 body heat, reached after about an hour of it (three in-game days); hot air the same for heat.
  It wears off at half speed in mild air and twice as fast in the other extreme. A line when you're fully used to it.
  Kept through death, reset by a new character. Saved on the player (`jaymoskitchen:acclimation`).
- **Hot and cold creatures** (`CreatureHeat#creatures`): blazes, magma cubes and striders warm you; strays, snow golems
  and Kingdoms' frost giants, Snow Widows and the Gaunt chill you. Up to 14 beside them, gone 7 blocks off, halved per
  solid block between, at most 20 in all. Tags `jaymoskitchen:warm_creatures` / `cold_creatures`.
- **Carried items count** (`CreatureHeat#carried`): a lava bucket or magma block anywhere in your inventory (not your
  hands) takes 2 of the cold off per item, ice, snow blocks and powder snow buckets 2 of the heat, up to 8 each way.
  Tags `jaymoskitchen:warms_in_pack` / `cools_in_pack`.
- **Freezing** (`ColdHands`, from freezing down, harder the deeper): mining up to 40% slower, swings up to 20% slower,
  knocked back up to 50% further (`ColdKnockbackMixin`), meals heal up to 70% slower (`Stomach`), and up to half the
  health bar drawn in the game's frozen hearts (`FrozenHeartsMixin`, client).
- **Heatstroke on screen** (`HeatSway`, client): from overheating the view drifts slowly (up to 2.5 degrees) and the
  field of view swells and eases back by up to 3%. Follows Distortion Effects, FOV Effects and the shake strength;
  Reduced motion stops it.
- **Pouring a waterskin** (sneak + use, as before): hot water warms you 20 at once and only damps you; cold water cools
  you 20 at once on top of the soaking.
- **Potions of Warmth and Ice Resistance** (`WeatherPotions`): Warmth (awkward + fire charge) takes 15 off the cold;
  Ice Resistance (awkward + packed ice) holds the cold off as Fire Resistance does the heat. 3:00, 8:00 with redstone,
  splash and lingering as usual. Icons painted by `tools/gen_cold_sweat.py`.
- **Animals in harsh air won't breed** (`HarshBreeding`, in `CrowdedPenMixin`): an animal whose air reads freezing or
  overheating won't take food to breed, unless it's made for it (`jaymoskitchen:cold_hardy`: polar bears, goats, foxes,
  wolves, llamas, rabbits, muskoxen; `heat_hardy`: camels, armadillos, rabbits, llamas, striders). Drops aren't cut.
- **See a hearth's warm air** (`Warmth#showRooms`): holding a hearth's or icebox's fuel near a lit one shows its room,
  10 motes a second per room within 16 blocks (ash warm, snowflakes cool), seen only by you.
- Not built or played in the cloud (no Fabric downloads here); the PR's checks are the compile test.

## 0.10.12 (2026-12-24): Cold Sweat picks, wave 2a - goat fur and hoglin hide armour (#4086)

Andy's Cold Sweat picks (2026-12-24), ported from Cold Sweat by Mikul (GPL-3.0; an unofficial port with his blessing,
`LICENSE_cold_sweat`, art listed in `textures/COLD_SWEAT.txt`).
- **Goat fur** (`ColdSweatGear`): shears on a grown goat take a tuft (it grows back in a day, `jaymoskitchen:goat_fur_back`
  on the goat); a goat that dies drops one. Goat Fur Cap, Parka, Pants and Boots (Cold Sweat's numbers: defence 2/5/4/1,
  durability 10, enchantability 15), crafted like leather armour from goat fur (`#c:furs/goat`). Warm clothes, fur to the
  body-heat rules, freeze-immune like leather.
- **Hoglin hide** (`ColdSweatGear`): Hoglin Headpiece, Tunic, Trousers and Hooves (defence 3/6/5/2, toughness 1.5,
  durability 14, enchantability 25), crafted from leather tanned from a hoglin's hide (the `hide_of` stamp) and mended
  with leather. They keep the sun and the Nether's heat off (cool clothing), leather to the body-heat rules. Cold Sweat's
  own hoglin hide item isn't ported: here a hoglin's hide is tanned.
- **Their looks** (`client/climate/coldsweat`): Cold Sweat's horned cap, fluffed parka and tusked, eared headpiece,
  drawn with Fabric's armour renderer, so Vanilla+ shows them too.
- **Thin animals** (Cold Sweat picks, wave 1's "won't breed" row): an animal that dies in air too cold or hot for its
  kind drops half its loot, rounded down.
- Not built or played in the cloud; the PR's checks are the compile and start-up test.

## 0.10.13 (2026-12-24): Cold Sweat picks, wave 2b - soulspring lamp and soul stalk (#4087)

Andy's Cold Sweat picks (2026-12-24), ported from Cold Sweat by Mikul (GPL-3.0; an unofficial port with his blessing,
`LICENSE_cold_sweat`, art, models and sounds listed in `textures/COLD_SWEAT.txt`).
- **Soul stalk** (`climate/coldsweat/SoulStalkBlock`): a tall, faintly glowing plant on soul sand and soul soil, up to 6
  blocks. It grows faster the hotter the air at its foot (Cold Sweat's 5% a random tick, up to all of it from freezing
  to overheating air); glowstone dust grows it at once. Wild clumps of 2 to 6 grow in the Nether (`SoulStalkFeature`):
  now and then in every Nether land, often in soul sand valleys, laying a rough disk of soul sand where there is none.
- **Soul sprout**: the stalk's seed (from its bud, its top and its sprouting middles). Planted on soul sand it starts a
  bud; eaten (even when full) it gives 3 hunger, puts a fire on you out and cools you as a cool food.
- **Soulspring lamp** (`climate/SoulspringLamp`, `ColdSweatSoul`): gold nugget, iron, heart of the sea and chain. Held
  in either hand in the Nether where the air is hotter than warm, it burns soul fire: you and every player within 5
  blocks have the land's heat pulled down to just under warm (Cold Sweat's 60%). It burns faster the hotter it is.
  Click soul sprouts onto it in your inventory for fuel (4 each, 64 at most), or hit a living thing with it to draw its
  soul (up to 8 fuel, once a creature, not the undead). Its look shows how full it is.
- Not built or played in the cloud; the PR's checks are the compile and start-up test.

## 0.10.14 (2026-12-24): Cold Sweat picks, wave 3 - adaptive clothes (#4088)

- **Adaptive clothes** (`BodyHeat`, item tag `jaymoskitchen:adaptive_clothing`): a piece counts as warm clothing in the
  cold and as cool clothing in the heat, and never feels stuffy. Kingdoms' chameleon molt armour is the first.

## 0.10.15 (2026-12-24): works with the real Tinkers' (#4107)

- Chopping, carts and stuck arrows know the new Tinkers' blocks, mattocks and arrow shafts.
- Built; not played.

## 0.10.16 (2026-12-25): You can join when an update only changed your own side (#4116)

- **Joining**: the server used to turn away any Kitchen version but its own. It now compares a shared version, which moves
  only when an update changed something the server and your game both use. After an update of screens, art, sounds or words
  you can join without updating the server first, and friends can still join with the older one.
- When it does turn you away, the numbers on that screen are the shared versions, so they can be lower than the mod's own.
- `shared_version` in gradle.properties, moved by `tools/release.py`. This update itself still needs the server updated once.

## 0.10.17 (2026-12-25): a zombie that rotted to the bone is marked when it gets up (#4140)

- A dead zombie that rotted or was eaten to the bone somewhere, and still gets up as a zombie, carries the tag `jaymoskitchen.bared`, so Jaymo's Kingdoms can raise it as a Starveling. Without Kingdoms (Vanilla+) nothing changes.
- `CorpseEntity.reanimate`. Built; not played.

## 0.10.18 (2026-12-25): show the yellow interact box only within reach (#3963)

- The gold outline and Interact prompt now recheck your current block or entity reach as you move. Walking away also stops held X actions (InteractKey).
- Build checked. In-game range and fade timing still need a playtest.

## 0.10.19 (2026-12-26): fish live: they come to bread, stay while you're calm, and show at the top (#4222)

Andy: "I dont see fish swimming to bread i'll throw in the water".
- **Food:** food you drop in the water brings the fish within 12 blocks that eat it. They hang under it nose up, each at its
  own side, and nip it away a crumb at a time. Bread, seeds and dough: carp, bream, chub and most small sea fish. Worms and
  maggots: nearly everything. Raw meat: pike, catfish, sharks. A small raw fish: what hunts it. It goes by what each kind
  takes on a hook (`Species.likes`), so the game's own fish and any mod's join in. Only food dropped by hand counts, so a dead
  player's things are safe. Fish round a spot fed in the last three minutes come to a hook half as soon again.
- **Calm:** fish no longer flee everyone within 8 blocks. Running by the water, wading fast, falling in, a boat at speed or a
  hook landing among them scatters them for about a second; walking, sneaking or sitting still doesn't.
- **At the top:** fish gulp (rings on the water, a soft bloop), now and then one leaps, and bottom feeders stir silt and send
  bubbles up. Most at dawn and dusk and before rain. Fish are drawn at their slant, nose up or down.
- Tadpoles keep their own ways. Only within 40 blocks of a player; at most 30 fish feed at once, 6 to a piece, and 4 rings a tick.
- `fishing/life` (after Hands On Fishing by Pocky, MIT), tags `fish_food/*` and `fish_with_own_ways`. Only without Powers (Vanilla+), the same code as Powers'. Built; not played.

## 0.10.20 (2026-12-26): fish learn where they're fed (#4223)

Andy's pick: feed the same spot for several days and those fish stay, grow and stop fearing you.
- After food has been eaten at a spot on 3 different days, fish that eat there belong to it (a few green sparkles, once): they
  keep within 10 blocks, never swim off for good, don't mind running or splashing, and come to anyone at the water holding food
  they eat, nose up. Up to 12 fish a spot.
- Each day they eat there they grow 3%, up to 1.6 times their length. They can be caught like any other.
- A spot left unfed for 8 days is forgotten; the fish it had stay. `fishing/life` `FedSpots`, `HomeGoal`. Only without Powers (Vanilla+). Built; not played.

## 0.10.21 (2026-12-26): big schools show as dark patches on the water (#4224)

Andy's pick: big schools show as dark patches moving under the water.
- Five or more fish of a kind swimming together show from above as a soft dark patch on the water that wavers and follows them,
  fainter the deeper they are (gone past 9 blocks), not drawn with your eyes under the water. Up to 64 blocks off, 12 at most.
- Only drawn: each client works it out from the fish it sees, twice a second. `client/fishing/SchoolShade`. Only without Powers (Vanilla+). Built; not played.

## 0.10.22 (2026-12-26): Fish come to food that has drifted against a bank (#4232)

- Bread thrown in the water mostly drifts in to the bank, and there fish could ignore it for good: each looked for a place on
  one side of it only, which was often inside the bank. They now come to whichever side is open (`fishing/life/FeedGoal`),
  and go round it if it drifts in while they eat. A game test puts bread right at the bank.

## 0.10.23 (2026-12-26): The tackle box (#4231)

- **Tackle box**: a tin with two trays (18 places) for baits, lures, hooks, lines and float dyes. Crafted from two copper
  ingots, a string, two planks and a chest. Use it to open it: the rod you fish with is shown at the top with its bait, hook,
  line and float beside it. Put another there and the old one comes off, nothing spent; shift-click moves tackle onto a
  bare place on the rod and back (`fishing/TackleBox`, `TackleBoxMenu`, client `TackleBoxScreen`).
- A bare hook takes bait from a tackle box you carry when there's none loose in your pack.
- The tackle bench works as before.

## 0.10.24 (2026-12-26): Fish keep off the bank (#4235)

- A leaping fish could come down on the bank of a small pond and die there: it now flies its leap exactly as the game will, and
  only goes where there's water to come down in and water on ahead of that (`LeapGoal`).
- A fish stranded a step or two from the water flops back into it, not on the spot (`StrandedGoal`).

## 0.10.25 (2026-12-26): Bodies no longer fly off when swung and let go, lie their own way, and butchered frames lie on their ragdoll (#4240)

- **Flying bodies** (Andy's clips 2026-12-26: a wolf held out in front and let go landed on a roof, a dragged villager flew
  across the yard): a hand holding a body (dragging it, or holding it out with the scroll wheel) now moves its point no
  faster than a hard arm swing (`RagdollBody#swing`, `HAND_SPEED` 0.45 b/t). Before, turning on the spot swept a body held
  out two blocks ahead round at several blocks a tick. Let go of, no part keeps more than 0.15 b/t of the swing it hung
  in against the whole body (`RagdollBody#release` -> `calmSwing`). The body still moves on as it was moving, or as it's
  heaved or thrown. Blast throws are unchanged. In an offline probe the worst case went from 8.7 b up and 11.6 b away to
  0.3 b up and 3.6 b away (`tools/ragdoll_sim` has a new section for it).
- **Flat corpses**: someone downed and finished, or a body that died lying, used to start in the one stiff laid-out pose
  and stay in it. Now `RagdollBody#slump` lifts each limb and the head off the ground its own way and lets them fall
  (`Corpses#deathBody`, a person's charred skeleton). Each body lies differently, in the same spot (moves under 0.1 b).
- **Animals drawn as the physics lays them**: a dead four-legged animal whose own physics lies on its side now has its legs
  and head drawn where the physics has them. Before, every one used the same laid-out pose (`ClientRagdolls.Track#loose`,
  `RagdollPose.of(... loose)`). If the physics has it propped belly down on its legs, it still gets the old laid-out side
  pose. Roll over from the body menu works as before.
- **Butchered frames have a ragdoll**: an animal's bare frame now starts from the body's own points (or slumps where it
  lies, let down off a hook) (`CorpseEntity#layBones`). It is drawn on that ragdoll: the skeleton model stands as the
  mob's model does, is moved onto the ragdoll, and its legs and neck each turn the way the body's are drawn
  (`AnimalFrame#submitPosed`, `RagdollPose#drawnDirection`). Held, slung, in a cart or nailed up, it's drawn as before.
- Built; `RagdollSimCheck` and `RagdollRealismCheck` all good. Not played: how the posed skeletons look in game is unchecked.

## 0.10.26 (2026-12-26): Follow-up hits land (#4247)

- (Andy, 2026-12-26: "yes", fix it everywhere) Kitchen's fast follow-up blows are no longer swallowed by the pause after a hit: `damageCooldownTime = 0` in place of `setInvulnerableTime(0)`.
- Built; not played.

## 0.10.27 (2026-12-26): others can hang and bleed a body (#4255)

- `Hanging.canHang` and `Hanging.drain`: somebody who isn't a player hangs a body on a meat hook and opens its throat there, for the
  people of Jaymo's Powers' Wroth. Nothing changes in Vanilla+.

## 0.10.28 (2026-12-26): racks others can fill (#4256)

- `DryingRackEntity.stock`: puts dried food on a drying rack or takes it down without a player, for the people of Jaymo's Powers'
  Wroth. Nothing changes in Vanilla+.

## 0.10.29 (2026-12-27): snow, stray cats and patrols no longer make the server wait for new land (#4278)

- Every tick the snow looked for powder snow at each player's feet and head. Over land still being made that stopped the whole server until it was: 15% of the server's time on a test flight into new land. It now skips a player whose land isn't there yet (`SnowFrost.chillInPowderSnow`).
- The game tries a stray cat or a pillager patrol a little way off from a player, on land it takes for loaded while it is still being made: another 5% of the same flight. They're now tried only on land that is made (`SpawnOnMadeLandMixin`).
- Reason and Vanilla+. Built; not played.

## 0.10.30 (2026-12-27): A grabbed mob stays in your hands (#4297)

- **A mob grabbed while standing no longer vanishes.** Its limp body thought it had just moved all the way from the middle of the
  world, and was thrown that far again a tick later (`ragdoll.MobRagdolls`).
- **A teleport onto a body no longer flings it.** Someone teleported beside a limp body counted as running into it at the speed of
  the whole jump. More than 8 blocks in a tick is no longer a kick (`ragdoll.LevelRagdollWorld`).
- Built and game tests; not played.

## 0.10.31 (2026-12-27): Corpses lie still: no more spinning, dancing or creeping bodies (#4298)

- **A dead horse no longer turns round on the spot for ever**, and other bodies no longer shiver without end. The stop at a hip, a
  shoulder or a neck pushed a limb along its rim as well as back, more the further it was swung, and that kept the whole body
  moving (`ragdoll.physics.PhysicsWorld`).
- **A body missing a limb no longer creeps along the ground.** The lost limb was still jointed on as a speck the physics couldn't
  hold; now it's only carried along.
- **Whatever is left is laid to rest.** A body that has gone nowhere for 5 seconds is slowed and put to sleep until something moves
  it, which also spares the server from stepping it.
- Checked in the ragdoll simulator (`tools/ragdoll_sim`, a new check drops 810 bodies) and game tests; not played.

## 0.10.32 (2026-12-27): the pale moon closer to home (#4311)

- Kitchen's copy of the sky (`Solar`) keeps the moon's new distance from home in step with Powers; tides are unchanged.
- Built; not played.

## 0.10.33 (2026-12-27): players keep their feet (#4315)

- Andy: "I'd also like player knockdowns to happen 80% less". A heavy blow, a blast, being run over or a kick at the legs
  floors a player 1 time in 25 (was 1 in 5). A hard landing, an elytra crash and a big snowball, which always did, do 1 time
  in 5. The hurt is the same. Mobs and people go down as before.
- `LivingRagdolls.addFooting`: another mod says how well a player keeps their feet (Powers does, by Might and Solmeri plates).
- Not changed: the fight Kitchen carries for playing without Powers (`pw`), which has its own knockdowns.
- Built; not played.

## 0.10.34 (2026-12-28): Drinking, eating and warming up tick a lesson (#4336)

- With Jaymo's Powers installed, the first time you're thirsty, chilled or too warm, a small lesson says what to do, and ticks as you do it.
- Not tested: nobody has played this yet.

## 0.10.35 (2026-12-28): a big snowball to the head never kills (#4341)

- **Snow**: a head counts double under Jaymo's Powers, which was reckoned after the snow's own limit, so a big ball to the
  head could put down someone already hurt. It leaves the last half heart now, as it always should have (`SnowBlow`, `SnowSparesMixin`).
- Built; not played.

## 0.10.36 (2026-12-28): Shift + right-click lifts a dragged body (#4344)

- Dragging a body: hold right-click to throw it, tap to put it down, Shift + right-click to lift it into your arms (it opened a menu). Two quick clicks are no longer taken for one hold. (`JaymosKitchen`, `MinecraftUseMixin`)
- Built; not played.

## 0.10.37 (2026-12-28): thirst bar follows Auto HUD (#4343)

- **Auto HUD fade**: the thirst drop indicator now fades and hides alongside the vanilla food bar when Auto HUD is installed, and stays up when you're low on water (`ClimateHud`, `kitchen/build.gradle`).
- Built; not played.

## 0.10.38 (2026-12-30): Mobs held by telekinesis hang limp (#4510)

- **Held up**: a mob a power holds in the air hangs from its chest (or its neck) in the real ragdoll, limbs trailing. The hold is a
  spring, lazier the heavier the mob, and dips as it takes the weight. It isn't dragged through blocks. A hold nobody renews lapses
  by itself (`MobRagdolls.hover`, `sink`, `stand`, `hovering`).
- **Dropped**: a mob let go from such a hold is hurt by its fall as anything else is, though it falls limp.
- The spring is from Vis's Halfblade, with permission (`licenses/halfblade`). Checked by `tools/ragdoll_sim`; not played.

## 0.10.39 (2026-12-30): lesson steps for the guided first hour (#4532)

- Boiling water (on a fire, or drawn from a boiled cauldron) and finishing a corpse search now say so as lesson steps
  (`cook.boil`, `body.search`), for Kingdoms' guided first hour.
- Built; not played.

## 0.10.40 (2026-12-30): UI overhaul step 1: the kit (one HUD look) (#4537)

- `HudStyle` is generated from `tools/ui_style/HudStyle.java.txt` (the same kit as Powers and Kingdoms): warm plates with a bronze line and corner ticks, six colours; or the vanilla tooltip look when the player picks it (`config/jaymospowers-hud-look`, written by Powers; with none it follows the texture look, so Vanilla+ without Powers gets ours).
- Jacquard 24 title lettering as the `jaymoskitchen:title` font (OFL 1.1).
- Moved onto the kit: HUD bars, fishing plaque and rope, the perfect-parry gold of the incoming-blow marks (marks unchanged otherwise, Andy 2026-12-30), interact key words.
- Built; not played.

## 0.10.41 (2026-12-31): UI overhaul step 2: one message line for Vanilla+ (#4546)

- Kitchen's own copy of the one message line (`client/hud/MessageLine`, generated from `tools/ui_style/MessageLine.java.txt`) runs when Jaymo's Powers isn't installed (Vanilla+). Every action-bar line shows as one line low in the middle in the kit. The same source updates in place, warnings take over at once, nothing stacks, and old lines drop. Tip-type lines are dropped for 5 s after a blow. With Powers installed, Powers' copy does all of this and Kitchen's stays off.
- The carry card uses the kit's frame and fade.
- Built; not played.

## 0.10.42 (2026-12-31): UI overhaul step 3a: HUD-less play (#4548)

- With Powers, in our HUD style and HUD-less play, Powers' body block shows thirst, warmth (as a word) and soaked, so the thirst drops, bites row, thermometer and wetness glass step aside (Andy's UI overhaul pick l3, 2026-12-30). The heat edges on screen stay.
- The stomach and HudBars' gauges wait for Glance (Caps Lock, in Powers), or a change, while Powers' HUD-less play is on. Kitchen alone (Vanilla+) is unchanged: nothing waits there.
- Built; not played.

## 0.10.43 (2026-12-31): UI overhaul step 4a: menus in the kit (#4550)

- On the Reason look, Kitchen's screens take the HUD kit's look, as Powers' do (Andy's UI overhaul picks k1-k4, 2026-12-30): a warm plate with a bronze line and corner brackets, no stripe, the kit's colours, and titles in the title lettering. Charcoal and Vanilla light stay as they are.
- Built; not played.

## 0.10.44 (2026-12-31): follow Kingdoms' moved trunk saw (#4588)

- Nothing changes in play. `TrunkCompat` looks for Kingdoms' `TrunkSaw` in its new folder, `world/woodland`; update both mods together.
- Built, not played.

## 0.10.45 (2026-12-31): MobRagdolls airborne ground state and AirFight speed steering (#4591)

- **Airborne `onGround` fix** (`MobRagdolls`): `write()` now uses `RagdollBody.landed()` instead of `grounded()` so a ragdolled mob crumpled onto its own limbs in mid-air isn't falsely marked on the ground, and `thrown()` clears `onGround` when launched upward (`vy > 0.05`).
- **In-flight steering** (`MobRagdolls.setSpeed`): lets Jaymo's Powers' `AirFight` steer an already-limp airborne mob's velocity for apex hang, rising spacing, enemy-step dip, and plunge drag without re-tumbling it or resetting its limp timer.
- Built and verified in-game alongside Jaymo's Powers.

## 0.10.46 (2026-12-31): no more smithing table warnings (#4592)

- A smithing table is a crafting table by class, so new land wrote down a crafting grid to be made for each one and the log
  got a warning when there was none: about 12,000 on the server in four days. None is written down now
  (`NoGridOnOtherTablesMixin`). The crafting table keeps its grid as before.
- Tested by Kingdoms' `SpeedTests.smithingTableHasNoGrid`. Not played.

## 0.10.47 (2026-12-31): follow Kingdoms' moved disciplines (#4596)

- Nothing changes in play. `PassiveBlocks` looks for Kingdoms' `Disciplines` in its new folder, `fight/combat`; update both mods together.
- Built, not played.

## 0.10.48 (2026-12-31): follow Kingdoms' moved fighters (#4600)

- Nothing changes in play. Kitchen's combat looks for Kingdoms' `MobShields`, `MobBlocks`, `MobCombat`, `FightSkill` and `NpcMight` in their new folder, `fight/tactics`; update both mods together.
- Built, not played.

## 0.10.49 (2026-12-31): held ragdolls stay held (#4595)

- `MobRagdolls.setSpeed` (Jaymo's Powers' air combos) leaves a gripped or hovering mob alone, and refuses a speed that isn't a finite number.
- `MobRagdolls.held` tells Powers whether a limp mob is in somebody's hold.
- Built; not played.

## 0.10.50 (2027-01-01): follow Kingdoms' moved commandments (#4601)

- Nothing changes in play. `Finishers` looks for Kingdoms' `Commandments` in its new folder, `player/faith`; update both mods together.
- Built, not played.

## 0.10.51 (2027-01-01): bodies rot in one piece: swelling, bursting, drying, bones (#4604)

- **One sequence** (Andy, 2026-12-31, after a Red Dead Redemption 2 clip): a body goes pale and its belly swells, the belly bursts (a quiet squelch) as the first sores open there, the sores spread to the limbs with hands and feet last, what's left dries to hide and shrinks onto the ribs with the skull bare first, then only bones are left. How long a body lasts, when its meat spoils and when the dead get up are unchanged.
- **Dead villagers rot**: MCA draws people as skin, clothes, hair and face layers, and the rot was only painted on a body model it never draws, so they lay fresh until they were a skeleton. Each layer now rots its own way: clothes stain and wear into holes, hair falls out, eyes sink to dark sockets.
- **Bones match the body**: a skeleton left by rot has scraps of dried hide on it. Red scraps are kept for bodies that were eaten or butchered.
- **No swelling** for a body that was cut open, gutted, eaten or burnt, nor with streamer safe on.
- **Eaten bodies** keep the bone that was bared as the rest of them dries.
- `Wear` (swelling, drying, `DRY_BIT`), `Decay`, `CorpseEntity#rotShare`/`#swell`, client `RotPaint`, `Swell`, `McaRot`, `McaLayerRotMixin`.
- Stages looked at in an offline render of the player and cow models; not seen in game. GeckoLib bodies are painted as before and don't change shape.

## 0.10.52 (2027-01-01): ash blows away and piles up; bodies burn flesh, then bone, then to ash (#4610)

- **Ash blows away again** (Andy, 2026-12-31: "make the ash blow away again"): under the open sky a heap loses a layer every three minutes or so, sooner in a gust or rain, in a puff that goes downwind. Under a roof it stays. It reads the wind balloons and airships feel.
- **Ash piles up like stones** ("it should also pile like sticks and stones"): ash falling on ash heaps it higher, up to eight, and the rest slides onto the ground beside. Ash in hand goes on the heap, and an empty hand takes one back. A shovel still gathers it all, and a punch still makes it dust. With its ground gone it's dust too.
- **Flesh burns first, then bone, leaving ash** ("flesh should still burn first, then bone, leaving ash"): a burned body's charred skeleton now goes on burning for 30 seconds in the ash of its flesh, then falls to ash on top of it. Animals with a skeleton burn this way too. They used to shrink to an ashen body first.
- Water or rain puts burning bones out, and they stay to be picked for charcoal, bone and ash. Bodies without a skeleton still shrink to an ashen body.
- `AshPileBlock#pile`, `#wind`; `CharredBones#burn`; `CorpseEntity#bareBones`, `#bonesToAsh`; `AshTests`.
- Built; not played.

## 0.10.53 (2027-01-01): a body thrown down dead starts out lying as it landed (#4614)

- A mob killed by one of Powers' two-body finishers goes limp from how it was lying, instead of standing up to topple over.
- `MobRagdolls#knock`, `Corpses#lyingFrom`.

## 0.10.54 (2027-01-01): follow Kingdoms' moved skills and stats (#4605)

- Nothing changes in play. Kitchen looks for Kingdoms' `Skills`, `Stats` and `ClassTrees` in their new folder, `player/skills`; update both mods together.
- Built, not played.

## 0.10.55 (2027-01-01): ragdolls can be held down (#4608)

- `MobRagdolls.keepDown`: Jaymo's Powers' webs can keep a limp mob on the ground; let go, or thrown, it gets up as ever.
- Built; not played.

## 0.10.56 (2027-01-01): Rice stands on mud again (#4648)

- Rice and sticky rice couldn't be planted on mud, and the rice in every blossom village's paddy washed out as soon as the paddy was built: Minecraft 26.3 took mud and grass out of the tag rice checks. Both now grow on dirt, mud, grass and farmland under one block of water.
- Paddies already standing empty in a world stay empty until somebody plants them.
- Class: `RiceBlock`.

## 0.10.57 (2027-01-01): the server no longer stops for land that isn't made yet (#4644)

- A chimney at the edge of the made land, the soot where someone stands, the cold and heat, and lying down no longer wait for land
  that is still being made; they are looked at again once it is.
- `Soot`, `Climate`, `LieDown`, `Loaded.under`. Type-checked only: not built with Gradle, not played.

## 0.10.58 (2027-01-01): ] wheel: a ring's name and the way back on one line (#4644)

- A ring's name and "Right-click: back" stand side by side on a dark strip over the ring; the second line lay on the ring's edge.
  `pw.client.ActionWheelScreen`, as in Jaymo's Powers.
- Type-checked; not played.

## 0.10.59 (2027-01-01): faults seen in the night's films: the wok, the cooking plate, maggots (#4644)

- Food in a wok or a frying pan lies just under its rim instead of floating above it, and a toss of the wok throws it up, over and
  back in (`StationFood`).
- The cooking plate under the crosshair grows to fit its longest line, and "Burnt" and "Charred" are written in the HUD's red, not
  near black (`HandsHud`, `Readouts`). The tooltips keep their colours.
- A maggot nibbles: the body it eats no longer jerks, slides or throws chunks as it does for a beast. It still eats as much
  (`Scavengers`, `CorpseEntity`).
- Bad water's thirst is told to Powers' body block, which had nothing to show it with (`ClimateHud`).
- The HUD's pieces keep their places on a slow game (`HudZones`).
- Without Powers, the key clash window waits while you ride or are off the ground (`KeyClashes`).
- Type-checked only: not built with Gradle, not played.

## 0.10.60 (2027-01-01): Bosses' loot, and the recipe book (#4644)

- A boss with a death of its own (the Void Blossom, the Night Lich, the Rime Giant and others) drops its loot. It was kept for a body they never leave (`LivingEntityMixin`).
- The recipe book's long lines wrap inside its box, and it names Small Balloon Mushrooms, Giant's Marrow, Legend's Fillet and Wind-Dragon Meat (`RecipeBook`).
- What a film or a talk hides of the screen stays hidden on a slow game too (`HudZones`).
- Type-checked only: not built with Gradle, not played.

## 0.10.61 (2027-01-01): Blades take the arm or leg you aimed at (Kitchen without Powers) (#4655)

- **Cutting limbs off**: a blow aimed at someone's right arm or leg took the left one, and the other way round
  (`Dismember.aimedPart`). It takes the one under your crosshair now, as with Powers.
- A cut limb, and what its hand held, fly off from the side it was on (`Severing.where`), on armour stands too
  (`ArmourStands.where`), and a lock on an arm or leg of somebody without limb hitboxes aims at the right side
  (`LockOnRegions.sideOf`). All four had left and right swapped.
- Game test `LimbSidesTests.kitchensBladesTakeTheLimbLookedAt`; not played.

## 0.10.62 (2027-01-02): Everything that hides you counts (#4664)

- Fixed: quiet hides, hiding spots and a feeding animal's dulled eyes now all count towards how far off you're noticed, where one could cut out the others.

## 0.10.63 (2027-01-02): combat mode stands aside for the Dark Scythe (#4661)

- With the Dark Scythe out, or empty hands in the Suit of Death, clicks are theirs: combat mode is off till it's put away
  (`DarkScytheFight`), and the scythe isn't held as a polearm (`Armed`).
- Built; not played.

## 0.10.64 (2027-01-02): clicks are the giant's while you ride him (#4665)

- On the Dark Scythe giant's shoulder (a move of the Reaper's now) combat mode is off, whatever is in your hand, so he strikes.
- Built; not played.

## 0.10.65 (2027-01-02): Steps, slips and leaps move the player who makes them (#4660)

- **The leap off a mount, a slip back from a low blow, the step in a step blow, a shove from a heavy crit or a spear's point, and a big fish's pull on a metal rod now move a player.** Their own game moves them, and these told everyone but them (`MountLeap`, `Footwork`, `StepBlows`, `CritCue`, `GuardForms`, `FishingReal`, `Tug`).
- Found by AI players filming the pack. Built; what was played again is said in the pull request.
