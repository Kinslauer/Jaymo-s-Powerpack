package com.jaymostinkering.neo.common.loot;

import com.google.gson.JsonParseException;
import com.jaymostinkering.neo.common.conditions.LookupConditionContext;
import com.jaymostinkering.neo.common.conditions.ICondition;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceKey;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import com.mojang.serialization.JsonOps;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.fabricmc.fabric.api.loot.v3.LootTableEvents;
import net.fabricmc.fabric.api.resource.v1.ResourceLoader;
import net.minecraft.core.HolderLookup;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.RegistryOps;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.PreparableReloadListener;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.item.ItemStack;
import org.slf4j.Logger;

import java.io.Reader;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;

/**
 * Loads global loot modifiers the way NeoForge does: {@code data/neoforge/loot_modifiers/global_loot_modifiers.json}
 * lists ids (merged across packs unless one says {@code "replace": true}), and each id names
 * {@code data/<namespace>/loot_modifiers/<path>.json}. They run on every loot table's drops through Fabric's loot event.
 */
public final class LootModifierManager implements PreparableReloadListener {
  private static final Logger LOGGER = LogUtils.getLogger();
  public static final LootModifierManager INSTANCE = new LootModifierManager();
  private static final Identifier LIST = Identifier.fromNamespaceAndPath("neoforge", "loot_modifiers/global_loot_modifiers.json");

  private Map<Identifier, IGlobalLootModifier> modifiers = Map.of();

  private LootModifierManager() {}

  public static void init() {
    Registry.register(BuiltInRegistries.LOOT_CONDITION_TYPE, Identifier.fromNamespaceAndPath("neoforge", "loot_table_id"), LootTableIdCondition.MAP_CODEC);
    Registry.register(BuiltInRegistries.LOOT_CONDITION_TYPE, Identifier.fromNamespaceAndPath("neoforge", "can_item_perform_ability"), CanItemPerformAbility.MAP_CODEC);
    ResourceLoader.get(PackType.SERVER_DATA).registerReloadListener(Identifier.fromNamespaceAndPath("jaymostinkering", "loot_modifiers"), INSTANCE);
    LootTableEvents.MODIFY_DROPS.register((table, context, drops) -> {
      if (INSTANCE.modifiers.isEmpty()) {
        return;
      }
      ObjectArrayList<ItemStack> loot = new ObjectArrayList<>(drops);
      LootTableIdCondition.setQueried(table.unwrapKey().map(ResourceKey::identifier).orElse(null));
      try {
        for (IGlobalLootModifier modifier : INSTANCE.modifiers.values()) {
          loot = modifier.apply(loot, context);
        }
      } finally {
        LootTableIdCondition.setQueried(null);
      }
      drops.clear();
      drops.addAll(loot);
    });
  }

  /** All loaded modifiers by id */
  public Map<Identifier, IGlobalLootModifier> getAllLootMods() {
    return modifiers;
  }

  @Override
  public CompletableFuture<Void> reload(SharedState state, Executor taskExecutor, PreparationBarrier barrier, Executor reloadExecutor) {
    ResourceManager manager = state.resourceManager();
    HolderLookup.Provider registries = state.get(ResourceLoader.REGISTRY_LOOKUP_KEY);
    return CompletableFuture.supplyAsync(() -> load(manager, registries), taskExecutor)
      .thenCompose(barrier::wait)
      .thenAcceptAsync(loaded -> modifiers = loaded, reloadExecutor);
  }

  private static Map<Identifier, IGlobalLootModifier> load(ResourceManager manager, HolderLookup.Provider registries) {
    List<Identifier> ids = new ArrayList<>();
    for (Resource resource : manager.getResourceStack(LIST)) {
      try (Reader reader = resource.openAsReader()) {
        JsonObject json = JsonParser.parseReader(reader).getAsJsonObject();
        if (json.has("replace") && json.get("replace").getAsBoolean()) {
          ids.clear();
        }
        for (JsonElement entry : json.getAsJsonArray("entries")) {
          Identifier id = Identifier.parse(entry.getAsString());
          ids.remove(id);
          ids.add(id);
        }
      } catch (Exception e) {
        LOGGER.error("Couldn't read global loot modifier list from {}", resource.sourcePackId(), e);
      }
    }
    RegistryOps<JsonElement> ops = registries.createSerializationContext(JsonOps.INSTANCE);
    Map<Identifier, IGlobalLootModifier> loaded = new LinkedHashMap<>();
    for (Identifier id : ids) {
      Identifier file = id.withPath(path -> "loot_modifiers/" + path + ".json");
      manager.getResource(file).ifPresentOrElse(resource -> {
        try (Reader reader = resource.openAsReader()) {
          JsonElement json = JsonParser.parseReader(reader);
          // load conditions, as on NeoForge: a modifier for another mod's ore names tags that only exist beside that mod
          if (json.isJsonObject() && json.getAsJsonObject().has(ICondition.CONDITIONS_KEY)) {
            JsonElement conditions = json.getAsJsonObject().remove(ICondition.CONDITIONS_KEY);
            List<ICondition> parsed = ICondition.LIST_CODEC.parse(ops, conditions).getOrThrow(JsonParseException::new);
            if (!ICondition.conditionsMatched(parsed, new LookupConditionContext(registries))) {
              return;
            }
          }
          IGlobalLootModifier.DIRECT_CODEC.parse(ops, json)
            .ifSuccess(modifier -> loaded.put(id, modifier))
            .ifError(error -> LOGGER.error("Couldn't parse loot modifier {}: {}", id, error.message()));
        } catch (Exception e) {
          LOGGER.error("Couldn't read loot modifier {}", id, e);
        }
      }, () -> LOGGER.warn("Global loot modifier list names {} but there is no {}", id, file));
    }
    return loaded;
  }
}
