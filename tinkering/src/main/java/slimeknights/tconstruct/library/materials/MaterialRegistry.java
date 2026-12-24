package slimeknights.tconstruct.library.materials;

import com.google.common.annotations.VisibleForTesting;
import net.minecraft.server.level.ServerPlayer;
import com.jaymostinkering.neo.common.NeoForge;
import com.jaymostinkering.neo.event.AddReloadListenerEvent;
import com.jaymostinkering.neo.event.OnDatapackSyncEvent;
import org.jetbrains.annotations.ApiStatus.Internal;
import slimeknights.mantle.command.argument.TagSource;
import slimeknights.mantle.network.PacketHelper;
import slimeknights.tconstruct.TConstruct;
import slimeknights.tconstruct.library.events.MaterialsLoadedEvent;
import slimeknights.tconstruct.library.materials.definition.IMaterial;
import slimeknights.tconstruct.library.materials.definition.MaterialManager;
import slimeknights.tconstruct.library.materials.definition.UpdateMaterialsPacket;
import slimeknights.tconstruct.library.materials.stats.MaterialStatType;
import slimeknights.tconstruct.library.materials.stats.MaterialStatsId;
import slimeknights.tconstruct.library.materials.stats.MaterialStatsManager;
import slimeknights.tconstruct.library.materials.stats.UpdateMaterialStatsPacket;
import slimeknights.tconstruct.library.materials.traits.MaterialTraitsManager;
import slimeknights.tconstruct.library.materials.traits.UpdateMaterialTraitsPacket;
import slimeknights.tconstruct.shared.command.argument.MaterialTagSource;
import slimeknights.tconstruct.tools.stats.GripMaterialStats;
import slimeknights.tconstruct.tools.stats.HandleMaterialStats;
import slimeknights.tconstruct.tools.stats.HeadMaterialStats;
import slimeknights.tconstruct.tools.stats.LimbMaterialStats;
import slimeknights.tconstruct.tools.stats.PlatingMaterialStats;
import slimeknights.tconstruct.tools.stats.RepairStats;
import slimeknights.tconstruct.tools.stats.SlimeStats;
import slimeknights.tconstruct.tools.stats.StatlessMaterialStats;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

public final class MaterialRegistry {
  /** Internal material stats ID for the sake of adding traits exclusive to melee or harvest materials */
  public static final MaterialStatsId MELEE_HARVEST = MaterialStatsId.create(TConstruct.MOD_ID, "melee_harvest");
  /** Internal material stats ID for the sake of adding traits exclusive to ranged materials */
  public static final MaterialStatsId RANGED = MaterialStatsId.create(TConstruct.MOD_ID, "ranged");
  /** Internal material stats ID for the sake of adding traits exclusive to armor materials */
  public static final MaterialStatsId ARMOR = MaterialStatsId.create(TConstruct.MOD_ID, "armor");
  /** Internal material stats ID for the sake of adding traits exclusive to ammo materials */
  public static final MaterialStatsId AMMO = MaterialStatsId.create(TConstruct.MOD_ID, "ammo");

  static MaterialRegistry INSTANCE;

  /** Map of each stat type to its first material */
  private static final Map<MaterialStatsId,MaterialHolder> FIRST_MATERIALS = new HashMap<>();
  /** Cache of holder instances for each material */
  private static final Map<MaterialId,MaterialHolder> HOLDERS = new ConcurrentHashMap<>();
  /** Cache of material holder list for all visible materials */
  private static List<MaterialHolder> VISIBLE_HOLDERS;
  /** Cache of material holder list for all visible materials */
  private static List<MaterialHolder> ALL_HOLDERS;

  private final MaterialManager materialManager;
  private final MaterialStatsManager materialStatsManager;
  private final MaterialTraitsManager materialTraitsManager;
  private final IMaterialRegistry registry;

  // booleans to keep track of which packets the client has received
  private static boolean materialsLoaded = false;
  private static boolean statsLoaded = false;
  private static boolean traitsLoaded = false;
  /** True if the material registry is fully loaded on the client */
  @VisibleForTesting
  static boolean fullyLoaded = false;

  /**
   * Gets the created instance of the material registry.
   * Only valid after {@link #init()} has been called in {@link TConstruct}, so do not call during mod constructor or static init.
   * Registry events are the recommended time to use {@link IMaterialRegistry#registerStatType(MaterialStatType)}.
   */
  public static IMaterialRegistry getInstance() {
    return INSTANCE.registry;
  }

  /** @apiNote Internal method to initialize the material registry. Addons should never call this as it may break the registry state. */
  @Internal
  public static void init() {
    // create registry instance
    INSTANCE = new MaterialRegistry();
    // add event listeners
    NeoForge.EVENT_BUS.addListener(AddReloadListenerEvent.class, INSTANCE::addDataPackListeners);
    NeoForge.EVENT_BUS.addListener(OnDatapackSyncEvent.class, INSTANCE::onDatapackSync);
    // on the client, mark materials not fully loaded when the client logs out.
    // this also runs when starting a world in SP, but its early enough that the player login event will correct the state later (see handleLogin method)
    // TODO: is this still needed? disabled as it runs before the world finishes unloading in SP
    // DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> NeoForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, LoggedOutEvent.class, e -> fullyLoaded = false));
  }

  /**
   * Returns true if the material registry is initialized
   * @return  True when initialized
   */
  public static boolean isFullyLoaded() {
    return INSTANCE != null && fullyLoaded;
  }

  public MaterialRegistry() {
    materialManager = new MaterialManager(() -> {
      materialsLoaded = true;
      VISIBLE_HOLDERS = null;
      ALL_HOLDERS = null;
      checkAllLoaded();
    });
    materialStatsManager = new MaterialStatsManager(() -> {
      statsLoaded = true;
      checkAllLoaded();
    });
    materialTraitsManager = new MaterialTraitsManager(() -> {
      traitsLoaded = true;
      checkAllLoaded();
    });
    registry = new MaterialRegistryImpl(materialManager, materialStatsManager, materialTraitsManager);

    // melee harvest
    registry.registerStatType(HeadMaterialStats.TYPE, MELEE_HARVEST);
    registry.registerStatType(HandleMaterialStats.TYPE, MELEE_HARVEST);
    registry.registerStatType(StatlessMaterialStats.BINDING.getType(), MELEE_HARVEST);
    // ranged
    registry.registerStatType(LimbMaterialStats.TYPE, RANGED);
    registry.registerStatType(GripMaterialStats.TYPE, RANGED);
    registry.registerStatType(StatlessMaterialStats.BOWSTRING.getType(), RANGED);
    // armor
    for (MaterialStatType<?> type : PlatingMaterialStats.TYPES) {
      registry.registerStatType(type, ARMOR);
    }
    registry.registerStatType(StatlessMaterialStats.CUIRASS.getType(), ARMOR);
    registry.registerStatType(StatlessMaterialStats.MAILLE.getType(), ARMOR);
    registry.registerStatType(StatlessMaterialStats.SHIELD_CORE.getType(), ARMOR);
    // slimesuit
    registry.registerStatType(SlimeStats.TYPE, ARMOR);
    registry.registerStatType(RepairStats.SKULL, ARMOR);
    registry.registerStatType(RepairStats.RIBCAGE); // not registered as armor as we want melee/harvest traits to win out
    registry.registerStatType(RepairStats.SHELL, ARMOR);
    registry.registerStatType(RepairStats.LACES, ARMOR);
    // ammo
    registry.registerStatType(StatlessMaterialStats.ARROW_HEAD.getType(), AMMO);
    registry.registerStatType(StatlessMaterialStats.ARROW_SHAFT.getType(), AMMO);
    registry.registerStatType(StatlessMaterialStats.FLETCHING.getType(), AMMO);
    // misc
    registry.registerStatType(StatlessMaterialStats.REPAIR_KIT.getType());
  }

  @VisibleForTesting
  MaterialRegistry(IMaterialRegistry registry) {
    this.registry = registry;
    this.materialManager = null;
    this.materialStatsManager = null;
    this.materialTraitsManager = null;
  }


  /* Networking */

  /**
   * Updates the material list from the server list. Should only be called client side
   * @param packet  Materials packet
   */
  @Internal
  public static void updateMaterialsFromServer(UpdateMaterialsPacket packet) {
    INSTANCE.materialManager.updateMaterialsFromServer(packet.materials(), packet.redirects(), packet.tags());
  }

  /**
   * Updates material stats from the server list. Should only be called client side
   * @param packet  Materials stats packet
   */
  @Internal
  public static void updateMaterialStatsFromServer(UpdateMaterialStatsPacket packet) {
    INSTANCE.materialStatsManager.updateMaterialStatsFromServer(packet.materialToStats());
  }

  /**
   * Updates material traits from the server list. Should only be called client side
   * @param packet  Materials traits packet
   */
  @Internal
  public static void updateMaterialTraitsFromServer(UpdateMaterialTraitsPacket packet) {
    INSTANCE.materialTraitsManager.updateFromServer(packet.materialToTraits());
  }


  /* Materials */

  /**
   * Gets a material by ID
   * @param id  Material ID
   * @return  Material, or IMaterial.UNKNOWN if missing
   */
  public static IMaterial getMaterial(MaterialId id) {
    return getInstance().getMaterial(id);
  }

  /**
   * Gets all currently registered materials
   * @return  Collection of all materials
   * @deprecated use {@link #getVisibleMaterials()} or {@link IMaterialRegistry#getVisibleMaterials()}
   */
  @Deprecated(forRemoval = true)
  public static Collection<IMaterial> getMaterials() {
    return INSTANCE.registry.getVisibleMaterials();
  }

  /**
   * Gets all currently registered non-hidden materials as {@link MaterialHolder}.
   * @return  Collection of all materials
   */
  public static Collection<MaterialHolder> getVisibleMaterials() {
    if (VISIBLE_HOLDERS == null) {
      VISIBLE_HOLDERS = INSTANCE.registry.getVisibleMaterials().stream().map(mat -> getHolder(mat.getId())).toList();
    }
    return VISIBLE_HOLDERS;
  }

  /**
   * Gets all currently registered non-hidden materials as {@link MaterialHolder}.
   * @return  Collection of all materials
   */
  public static Collection<MaterialHolder> getAllMaterials() {
    if (ALL_HOLDERS == null) {
      ALL_HOLDERS = INSTANCE.registry.getAllMaterials().stream().map(mat -> getHolder(mat.getId())).toList();
    }
    return ALL_HOLDERS;
  }

  /** Gets the tag source for materials for use in commands. Generally better to use methods from {@link IMaterialRegistry} for addons for the sake of tests */
  public static TagSource<IMaterial> getTagSource() {
    return new MaterialTagSource(INSTANCE.materialManager);
  }


  /* Stats */

  /** Loads the first material of a stat type */
  private static final Function<MaterialStatsId,MaterialHolder> FIRST_LOADER = statsId -> {
    for (MaterialHolder holder : getVisibleMaterials()) {
      if (!holder.get().isHidden() && holder.hasStats(statsId)) {
        return holder;
      }
    }
    return MaterialHolder.UNKNOWN;
  };

  /** Gets the first material with the given stat type */
  public static MaterialHolder firstWithStatType(MaterialStatsId id) {
    return FIRST_MATERIALS.computeIfAbsent(id, FIRST_LOADER);
  }

  /** Gets a material holder for the given ID */
  public static MaterialHolder getHolder(MaterialId id) {
    // ensure the instance exists as that will be cached inside many material holders
    if (INSTANCE == null) {
      throw new IllegalStateException("Attempting to fetch a material holder before the material registry is created");
    }
    if (id.equals(MaterialId.UNKNOWN)) {
      return MaterialHolder.UNKNOWN;
    }
    return HOLDERS.computeIfAbsent(id, MaterialHolder::new);
  }



  /* Loading */

  /** Checks if all three material types have loaded, running callbacks if they have */
  private static void checkAllLoaded() {
    if (materialsLoaded && statsLoaded && traitsLoaded) {
      materialsLoaded = false;
      statsLoaded = false;
      traitsLoaded = false;
      fullyLoaded = true;
      FIRST_MATERIALS.clear();
      HOLDERS.values().forEach(MaterialHolder::clearCache);
      NeoForge.EVENT_BUS.post(new MaterialsLoadedEvent());
    } else {
      fullyLoaded = false;
    }
  }

  /* Reloading */

  /** Adds the managers as datapack listeners */
  private void addDataPackListeners(final AddReloadListenerEvent event) {
    event.addListener(materialManager);
    materialManager.setConditionContext(event.getConditionContext());
    event.addListener(materialStatsManager);
    event.addListener(materialTraitsManager);
  }

  /** Called when the player logs in to send packets */
  private void onDatapackSync(OnDatapackSyncEvent event) {
    PacketHelper.syncPackets(event, materialManager.getUpdatePacket(), materialStatsManager.getUpdatePacket(), materialTraitsManager.getUpdatePacket());
    // on an integrated server, the material registries have a single instance on both the client and the server thread
    // this means syncing is unneeded, and has the side effect of recreating all the material instances (which can lead to unexpected behavior)
    // as a result, integrated servers just mark fullyLoaded as true without syncing anything, side effect is listeners may run twice on single player

    // on a dedicated server, the client is running a separate game instance, this is where we send packets, plus fully loaded should already be true
    // this event is not fired when connecting to a server
    boolean isMemory = false;
    ServerPlayer targetedPlayer = event.getPlayer();
    if (targetedPlayer != null) {
      isMemory = targetedPlayer.connection.getConnection().isMemoryConnection();
    } else {
      // send to all players
      for (ServerPlayer player : event.getPlayerList().getPlayers()) {
        if (player.connection.getConnection().isMemoryConnection()) {
          isMemory = true;
          break;
        }
      }
    }
    if (isMemory) {
      fullyLoaded = true;
      NeoForge.EVENT_BUS.post(new MaterialsLoadedEvent());
    }
  }
}
