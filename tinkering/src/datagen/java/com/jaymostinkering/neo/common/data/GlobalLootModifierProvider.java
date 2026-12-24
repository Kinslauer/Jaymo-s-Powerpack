package com.jaymostinkering.neo.common.data;

import java.util.HashMap;
import com.jaymostinkering.neo.common.conditions.ICondition;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.jaymostinkering.neo.common.loot.IGlobalLootModifier;
import com.mojang.serialization.JsonOps;
import net.minecraft.core.HolderLookup;
import net.minecraft.data.CachedOutput;
import net.minecraft.data.DataProvider;
import net.minecraft.data.PackOutput;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.RegistryOps;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/**
 * Writes global loot modifiers where the loot modifier manager reads them: one file per modifier under
 * {@code data/<mod>/loot_modifiers} and the list of them in {@code data/neoforge/loot_modifiers/global_loot_modifiers.json}.
 */
public abstract class GlobalLootModifierProvider implements DataProvider {
  private final PackOutput output;
  private final CompletableFuture<HolderLookup.Provider> lookupProvider;
  protected final String modId;
  /** Registries, set just before {@link #start()} runs */
  protected HolderLookup.Provider registries;
  private final Map<String, IGlobalLootModifier> modifiers = new LinkedHashMap<>();
  /** Load conditions by modifier name, for the modifiers that have any */
  private final Map<String, List<ICondition>> conditions = new HashMap<>();

  public GlobalLootModifierProvider(PackOutput output, CompletableFuture<HolderLookup.Provider> registries, String modId) {
    this.output = output;
    this.lookupProvider = registries;
    this.modId = modId;
  }

  /** Adds the modifiers */
  protected abstract void start();

  /** Adds a modifier under the given name */
  public void add(String name, IGlobalLootModifier modifier) {
    if (modifiers.put(name, modifier) != null) {
      throw new IllegalStateException("Duplicate loot modifier " + name);
    }
  }

  /** Adds a modifier that only loads when the conditions pass */
  public void add(String name, IGlobalLootModifier modifier, ICondition... conditions) {
    add(name, modifier);
    if (conditions.length > 0) {
      this.conditions.put(name, List.of(conditions));
    }
  }

  @Override
  public CompletableFuture<?> run(CachedOutput cache) {
    return lookupProvider.thenCompose(lookup -> {
      this.registries = lookup;
      start();
      RegistryOps<JsonElement> ops = lookup.createSerializationContext(JsonOps.INSTANCE);
      List<CompletableFuture<?>> futures = new ArrayList<>();
      JsonArray entries = new JsonArray();
      PackOutput.PathProvider paths = output.createPathProvider(PackOutput.Target.DATA_PACK, "loot_modifiers");
      modifiers.forEach((name, modifier) -> {
        Identifier id = Identifier.fromNamespaceAndPath(modId, name);
        entries.add(id.toString());
        JsonElement json = IGlobalLootModifier.DIRECT_CODEC.encodeStart(ops, modifier).getOrThrow(IllegalStateException::new);
        List<ICondition> loadConditions = conditions.get(name);
        if (loadConditions != null) {
          json.getAsJsonObject().add(ICondition.CONDITIONS_KEY, ICondition.LIST_CODEC.encodeStart(ops, loadConditions).getOrThrow(IllegalStateException::new));
        }
        futures.add(DataProvider.saveStable(cache, json, paths.json(id)));
      });
      JsonObject list = new JsonObject();
      list.addProperty("replace", false);
      list.add("entries", entries);
      futures.add(DataProvider.saveStable(cache, list, paths.json(Identifier.fromNamespaceAndPath("neoforge", "global_loot_modifiers"))));
      return CompletableFuture.allOf(futures.toArray(CompletableFuture[]::new));
    });
  }

  @Override
  public String getName() {
    return "Global Loot Modifiers : " + modId;
  }
}
