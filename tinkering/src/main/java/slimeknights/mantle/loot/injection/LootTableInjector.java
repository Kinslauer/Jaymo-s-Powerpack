package slimeknights.mantle.loot.injection;

import net.fabricmc.fabric.api.event.registry.DynamicRegistries;
import net.fabricmc.fabric.api.loot.v3.LootTableEvents;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.Registry;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import com.jaymostinkering.neo.bus.IEventBus;
import slimeknights.mantle.Mantle;
import slimeknights.mantle.loot.injection.LootTableInjection.LootPoolInjection;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Class handling injecting additional entries into loot tables */
public enum LootTableInjector {
  INSTANCE;

  /** Registry key */
  public static final ResourceKey<Registry<LootTableInjection>> REGISTRY_KEY = ResourceKey.createRegistryKey(Mantle.getResource("loot_injectors"));
  /** Datapack folder for the injector */
  public static final String FOLDER = "mantle/loot_injectors";

  /** Injections built for each set of loaded registries */
  private final Map<HolderLookup.Provider, Map<Identifier, LootTableInjection>> injections = Collections.synchronizedMap(new WeakHashMap<>());

  /**
   * Initializes the loot table injector: the injections are a datapack registry, so they load before loot tables, and
   * each table gets its injections through Fabric's loot table event.
   */
  public static void init(IEventBus modBus) {
    DynamicRegistries.register(REGISTRY_KEY, LootTableInjection.CODEC);
    LootTableEvents.MODIFY.register((key, builder, source, registries) -> {
      LootTableInjection injection = INSTANCE.injections.computeIfAbsent(registries, INSTANCE::bake).get(key.identifier());
      if (injection != null) {
        Mantle.logger.debug("Injecting into {} pools in the table {}", injection.pools().size(), injection.name());
        for (LootPoolInjection pool : injection.pools()) {
          int index = pool.poolIndex();
          AtomicInteger seen = new AtomicInteger();
          builder.modifyPools(poolBuilder -> {
            if (seen.getAndIncrement() == index) {
              poolBuilder.add(pool.entries());
            }
          });
          if (index < 0 || seen.get() <= index) {
            Mantle.logger.warn("Failed to inject loot into {} pool {}", injection.name(), pool.name());
          }
        }
      }
    });
  }

  /** Merges every loaded injection by the table it targets */
  private Map<Identifier, LootTableInjection> bake(HolderLookup.Provider registries) {
    long time = System.nanoTime();
    Map<Identifier, LootTableInjection.Builder> builders = new HashMap<>();
    int[] loaded = {0};
    registries.lookup(REGISTRY_KEY).ifPresent(lookup -> lookup.listElements().forEach(holder -> {
      LootTableInjection injection = holder.value();
      LootTableInjection.Builder builder = builders.computeIfAbsent(injection.name(), id -> new LootTableInjection.Builder());
      for (LootPoolInjection pool : injection.pools()) {
        builder.addToPool(pool);
      }
      loaded[0]++;
    }));
    Map<Identifier, LootTableInjection> built = builders.entrySet().stream().map(entry -> entry.getValue().build(entry.getKey()))
      .collect(Collectors.toUnmodifiableMap(LootTableInjection::name, Function.identity()));
    Mantle.logger.info("Loaded {} loot table injectors injecting into {} tables in {} ms", loaded[0], built.size(), (System.nanoTime() - time) / 1000000f);
    return built;
  }
}
