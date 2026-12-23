# Ancient Remnants 1.3.1 for 26.3 Fabric (Jaymo's Powers port)

Source: github.com/ObscuriaLithium/ancient-remnants, `master` at 7397579 (1.3.1, for 26.1.x, Architectury-style
common/fabric/neoforge layout), by Obscuria. Official page: https://www.curseforge.com/minecraft/mc-mods/ancient-remnants

Licence: Obscuria Modding License v1.3 (`LICENSE.md`, also in the jar). It does not allow publishing a changed version
without the author's written permission (section 2). Andy asked Obscuria on the Obscuria Discord (his account there is
"Tiv | 417"), and Obscuria agreed on 2026-12-22. The terms are:
- the port ships only inside the Jaymo's Powers modpack. It is never uploaded on its own;
- it keeps its own name, Ancient Remnants, with Obscuria credited and linked. It is not rebranded or monetised;
- the port goes back to Obscuria's repository as a pull request;
- the pack's own changes to how it plays sit in a compatibility layer in our mods (Kingdoms'
  `remnants/AncientRemnantsCompat` and `mixin/remnants/ElderheartGuardMixin`), not in this port.

Andy asked for it on 2026-12-08 ("Port Ancient Remnants to 26.3" thread). Its newest build is 1.3.1 for 26.1.x, and
there is no 26.2 or 26.3 build.

## What changed
- **Build**: one Fabric Loom project (`build.gradle`) compiles upstream's `common/` and `fabric/` folders together. The
  folders keep upstream's layout so the work can go back as a pull request. Minecraft 26.3, loader 0.20.1,
  Fabric API 0.169.0+26.3, Java 25. Upstream's Gradle files for each module, the `neoforge/` module and the NeoForge
  `META-INF/accesstransformer.cfg` are left out.
- **Fragmentum is not needed**. It is Obscuria's library, with no 26.3 build. Its calls are swapped for plain code in
  `dev.obscuria.remnants.port`:
  - `Registrar` and `Deferred*` register straight into the vanilla registries, the synced blessing registry through
    `FabricRegistryBuilder`, and the synced data registry through `DynamicRegistries`.
  - `Easing`/`EasingFunction` are the three curves the mod uses, plus `mergeOut`.
  - `ConfigBuilder`/`ConfigValue` build the same `ancient_remnants-common.toml` with Forge Config API Port's
    `ModConfigSpec`.
  - Commands go through `CommandRegistrationCallback` and the blessing payload through Fabric networking. Client
    registration uses `ModelLayerRegistry`, `EntityRendererRegistry` and `ParticleProviderRegistry`.
  - The config screen reads the registries from the client connection, or else from the built-in ones (was
    `FragmentumProxy`).
- **26.3 API changes**:
  - Structure placements register their `MapCodec` (`StructurePlacementType` is gone), and
    `ConfigurableStructurePlacement` overrides `codec()`.
  - `RegistryFixedCodec` moved to `net.minecraft.core.registries.codec`.
  - `Minecraft.setScreenAndShow`.
  - `submitModel` takes the 26.3 argument list in `ElderheartRenderer`.
  - `Block.playerDestroy` gets `ServerLevel`/`ServerPlayer` in `MixinBlock`.
  - The pillager outpost loot hook looks its extension table up as a `Holder`.
- **26.3 data changes**:
  - In the loot tables, `conditions` became `condition` and `functions` became `modifier`, both with `type`.
  - Processor lists use `"id"` for block states (was `"Name"`).
  - Villager trades give `max_uses` and `xp` as whole numbers.
  - `pack.mcmeta` covers formats 97 to 121.
- **Files from the official jar**: in the git repository, `hunter_monolith/middle.nbt` and
  `oakwood_monument/bottom_3.nbt` are damaged (they fail their gzip check), and `font/header.ttf` and the six
  `textures/gui/config/*.webp` differ from the release. All of them were taken from the official
  `ancient_remnants-fabric-26.1-1.3.1.jar`. Every other asset and data file was checked against that jar, and none
  differ apart from the JSON changes above.
- `fabric.mod.json`:
  - no Fragmentum dependency;
  - needs Forge Config API Port;
  - recommends YACL for the config screen;
  - its description and contributors say it is this pack's 26.3 port, made with Obscuria's permission.
  - its `id` and its `java`, `minecraft` and `fabricloader` needs are written out, not `${...}` placeholders, so
    the pack's `checkPackMods` can read them from source.

## Sending it back to Obscuria
Upstream builds every loader from `common/` and uses Fragmentum throughout. A pull request back would put the
Fragmentum calls back in place of `dev.obscuria.remnants.port` once Fragmentum has a 26.3 build. The 26.3 API and data
fixes above carry over as they are.

## Not checked
- Built, and booted on a dedicated server to Done with no mixin failures.
- `locate` finds its monoliths and monuments.
- Its pillager outpost and research scrap loot tables roll. Whether the outpost extension pool joins the outpost
  chest at run time was not checked.
- Not seen in game: the structures as built, the Elderheart's look (the `submitModel` arguments were mapped by name,
  not compared on screen), the config screen, the blessings, the codex and the trades.
- Easing curves were rebuilt from Fragmentum's current source. They were not compared with the 26.1 build's motion.
