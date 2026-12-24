package slimeknights.tconstruct.library.modifiers;

import net.minecraft.resources.FileToIdConverter;
import net.minecraft.util.ExtraCodecs;
import com.jaymostinkering.neo.resource.ContextAwareReloadListener;
import com.google.common.annotations.VisibleForTesting;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonSyntaxException;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.extern.log4j.Log4j2;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.HolderSet;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.tags.TagKey;
import net.minecraft.tags.TagLoader;
import net.minecraft.util.GsonHelper;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.item.enchantment.Enchantment;
import com.jaymostinkering.neo.bus.Event;
import com.jaymostinkering.neo.bus.IEventBus;
import com.jaymostinkering.neo.fml.ModContainer;
import com.jaymostinkering.neo.fml.ModLoader;
import com.jaymostinkering.neo.fml.event.IModBusEvent;
import com.jaymostinkering.neo.fml.event.lifecycle.FMLCommonSetupEvent;
import com.jaymostinkering.neo.fml.loading.FMLEnvironment;
import com.jaymostinkering.neo.common.NeoForge;
import com.jaymostinkering.neo.common.conditions.ICondition;
import com.jaymostinkering.neo.event.AddReloadListenerEvent;
import com.jaymostinkering.neo.event.OnDatapackSyncEvent;
import org.jetbrains.annotations.ApiStatus.Internal;
import slimeknights.mantle.data.loadable.field.ContextKey;
import slimeknights.mantle.network.PacketHelper;
import slimeknights.mantle.util.JsonHelper;
import slimeknights.mantle.util.typed.TypedMapBuilder;
import slimeknights.tconstruct.TConstruct;
import slimeknights.tconstruct.library.json.JsonRedirect;
import slimeknights.tconstruct.library.modifiers.impl.ComposableModifier;
import slimeknights.tconstruct.library.modifiers.util.ModifierTooltip;
import slimeknights.tconstruct.library.utils.GenericTagUtil;
import slimeknights.tconstruct.library.utils.JsonUtils;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** Modifier registry and JSON loader */
@Log4j2
public class ModifierManager extends SimpleJsonResourceReloadListener<JsonElement> implements ContextAwareReloadListener {
  /** Location of dynamic modifiers */
  public static final String FOLDER = "tinkering/modifiers";
  /** Location of modifier tags */
  public static final String TAG_FOLDER = "tinkering/tags/modifiers";

  public static final Identifier ENCHANTMENT_MAP = TConstruct.getResource("tinkering/enchantments_to_modifiers.json");
  /** Registry key to make tag keys */
  public static final ResourceKey<? extends Registry<Modifier>> REGISTRY_KEY = ResourceKey.createRegistryKey(TConstruct.getResource("modifiers"));

  /** GSON instance for loading dynamic modifiers */
  public static final Gson GSON = (new GsonBuilder()).setPrettyPrinting().disableHtmlEscaping().create();

  /** Singleton instance of the modifier manager */
  public static final ModifierManager INSTANCE = new ModifierManager();

  /** Default modifier to use when a modifier is not found */
  @Getter
  private final Modifier defaultValue;

  /** If true, static modifiers have been registered, so static modifiers can safely be fetched */
  @Getter
  private boolean modifiersRegistered = false;
  /** All modifiers registered directly with the manager */
  @VisibleForTesting
  final Map<ModifierId,Modifier> staticModifiers = new HashMap<>();
  /** Set all modifier types that are expected to load in datapacks */
  private final Set<ModifierId> expectedDynamicModifiers = new HashSet<>();

  /** Modifiers loaded from JSON */
  private Map<ModifierId,Modifier> dynamicModifiers = Map.of();
  /** Modifier tags loaded from JSON */
  private Map<TagKey<Modifier>,List<Modifier>> tags = Map.of();
  /** Map from modifier to tags on the modifier */
  private Map<ModifierId,Set<TagKey<Modifier>>> reverseTags = Map.of();
  /** Map of holder cache, stored as data components */
  private final Map<ModifierId,ModifierHolder> holders = new ConcurrentHashMap<>();

  /** Entry for a tag holder set */
  record EnchantmentTag(HolderSet.Named<Enchantment> tag, Modifier modifier) {}

  /** List of tag to modifier mappings to try */
  private List<EnchantmentTag> enchantmentTags = List.of();
  /** Mapping from enchantment to modifiers, for conversions */
  private Map<Holder.Reference<Enchantment>,Modifier> enchantmentMap = Map.of();
  /** Set of all modifiers that have an enchantment equivelent */
  private Set<Modifier> enchantmentModifiers = Set.of();

  /** If true, dynamic modifiers have been loaded from datapacks, so its safe to fetch dynamic modifiers */
  @Getter
  boolean dynamicModifiersLoaded = false;

  private ModifierManager() {
    super(ExtraCodecs.JSON, FileToIdConverter.json(FOLDER));
    // create the empty modifier
    defaultValue = new EmptyModifier();
    defaultValue.setId(ModifierId.EMPTY);
    staticModifiers.put(ModifierId.EMPTY, defaultValue);
  }

  @Internal
  public void init(IEventBus bus) {
    bus.addListener(FMLCommonSetupEvent.class, e -> e.enqueueWork(this::fireRegistryEvent));
    NeoForge.EVENT_BUS.addListener(AddReloadListenerEvent.class, e -> e.addListener(this));
    NeoForge.EVENT_BUS.addListener(OnDatapackSyncEvent.class, e -> PacketHelper.syncPackets(e, new UpdateModifiersPacket(this.dynamicModifiers, this.tags, this.enchantmentMap, this.enchantmentTags)));
  }

  /** Fires the modifier registry event */
  private void fireRegistryEvent() {
    ModLoader.runEventGenerator(ModifierRegistrationEvent::new);
    modifiersRegistered = true;
  }

  /** Clears the cache for all holders. */
  private void clearHolderCache() {
    holders.values().forEach(ModifierHolder::clearCache);
  }

  @Override
  protected void apply(Map<Identifier,JsonElement> splashList, ResourceManager pResourceManager, ProfilerFiller pProfiler) {
    long time = System.nanoTime();

    // prepare contexts
    HolderLookup.Provider registries = getRegistryLookup();
    ICondition.IContext conditionContext = getContext();

    // load modifiers and redirects from JSON
    Map<ModifierId,Modifier> dynamicModifiers = new HashMap<>();
    Map<ModifierId,ModifierId> redirects = new HashMap<>();
    modifierFiles:
    for (Entry<Identifier,JsonElement> entry : splashList.entrySet()) {
      Identifier key = entry.getKey();
      try {
        JsonObject json = GsonHelper.convertToJsonObject(entry.getValue(), key.toString());

        // processed first so a modifier can both conditionally redirect and fallback to a conditional modifier
        if (json.has("redirects")) {
          for (JsonRedirect redirect : JsonHelper.parseList(json, "redirects", JsonRedirect::fromJson)) {
            ICondition redirectCondition = redirect.getCondition();
            if (redirectCondition == null || redirectCondition.test(conditionContext)) {
              ModifierId redirectTarget = ModifierId.create(redirect.getId());
              log.debug("Redirecting modifier {} to {}", key, redirectTarget);
              redirects.put(ModifierId.create(key), redirectTarget);
              continue modifierFiles;
            }
          }
        }

        // check conditions
        if (!JsonHelper.processConditions(json, conditionContext)) {
          continue;
        }

        // fallback to actual modifier
        ModifierId id = ModifierId.create(key);
        Modifier modifier = ComposableModifier.LOADER.deserialize(json, contextBuilder(registries, id).put(ContextKey.CONDITION_CONTEXT, conditionContext).build());
        modifier.setId(id);
        dynamicModifiers.put(id, modifier);
      } catch (JsonSyntaxException e) {
        log.error("Failed to load modifier {}", key, e);
      }
    }

    // add redirects into the modifier map
    Map<ModifierId,Modifier> resolvedRedirects = new HashMap<>(); // handled as a separate map to prevent redirects depending on order (no double redirects)
    for (Entry<ModifierId, ModifierId> redirect : redirects.entrySet()) {
      ModifierId from = redirect.getKey();
      ModifierId to = redirect.getValue();
      // look in the modifiers just read, the field still holds the last reload's
      Modifier target = staticModifiers.get(to);
      if (target == null) {
        target = dynamicModifiers.get(to);
      }
      if (target == null) {
        log.error("Invalid modifier redirect {} as modifier {} does not exist", from, to);
      } else {
        resolvedRedirects.put(from, target);
      }
    }
    // build final dynamic modifier map
    int modifierSize = dynamicModifiers.size();
    dynamicModifiers.putAll(resolvedRedirects);
    this.dynamicModifiers = Map.copyOf(dynamicModifiers);

    // validate required modifiers
    for (ModifierId id : expectedDynamicModifiers) {
      if (!dynamicModifiers.containsKey(id)) {
        log.error("Missing expected modifier '{}'", id);
      }
    }
    for (ModifierId id : staticModifiers.keySet()) {
      if (dynamicModifiers.containsKey(id)) {
        if (FMLEnvironment.production) {
          log.warn("Dynamic modifier {} is replacing static modifier with the same ID. The ability to do this may be removed in a future version, so if this is intentional please open an issue report with reasoning..", id);
        } else {
          log.error("Dynamic modifier {} is replacing static modifier with the same ID. This is likely a bug with your mod, but on the chance its intentional this error does become just a warning at runtime.", id);
        }
      }
    }

    // TODO: this should be set back to false at some point
    dynamicModifiersLoaded = true;
    long timeStep = System.nanoTime();
    log.info("Loaded {} dynamic modifiers and {} modifier redirects in {} ms", modifierSize, redirects.size(), (timeStep - time) / 1000000f);
    time = timeStep;

    // load modifier tags
    TagLoader<Modifier> tagLoader = new TagLoader<>((id, required) -> {
      Modifier modifier = ModifierManager.getValue(ModifierId.create(id));
      // only allow the default modifier if it's explicitly set to empty
      if (modifier == defaultValue && !id.equals(ModifierId.EMPTY.id())) {
        return Optional.empty();
      }
      return Optional.of(modifier);
    }, TAG_FOLDER);
    this.tags = GenericTagUtil.mapLoaderResults(REGISTRY_KEY, tagLoader.build(tagLoader.load(pResourceManager)));
    this.reverseTags = GenericTagUtil.reverseTags(Modifier::id, tags);
    timeStep = System.nanoTime();
    log.info("Loaded {} modifier tags for {} modifiers in {} ms", tags.size(), this.reverseTags.size(), (timeStep - time) / 1000000f);

    // load modifier to enchantment mapping
    HolderLookup.RegistryLookup<Enchantment> enchantmentRegistry = getRegistryLookup().lookupOrThrow(Registries.ENCHANTMENT);

    // TODO: this can probably be a datamap, will be easier to get other mods to support us then
    Map<Holder.Reference<Enchantment>,Modifier> enchantmentMap = new HashMap<>();
    List<EnchantmentTag> enchantmentTags = new ArrayList<>();
    Set<Modifier> enchantmentModifiers = new HashSet<>();
    for (Resource resource : pResourceManager.getResourceStack(ENCHANTMENT_MAP)) {
      JsonObject enchantmentJson = JsonHelper.getJson(resource, ENCHANTMENT_MAP);
      if (enchantmentJson != null) {
        for (Entry<String,JsonElement> entry : enchantmentJson.entrySet()) {
          try {
            // parse the modifier first, its the same in both cases
            String key = entry.getKey();

            // if the modifier ends with a ?, its optional, so suppress errors if missing
            String modifierStr = GsonHelper.convertToString(entry.getValue(), key);
            int length = modifierStr.length();
            boolean optional = modifierStr.charAt(length - 1) == '?';
            if (optional) {
              modifierStr = modifierStr.substring(0, length - 1);
            }
            ModifierId modifierId = ModifierId.LOADABLE.parseString(modifierStr, key);
            Modifier modifier = get(modifierId);
            if (modifier == defaultValue) {
              if (optional) {
                if (JsonUtils.debugLogResourceValues()) {
                  TConstruct.LOG.debug("Skipping unknown optional modifier {} for enchantment {}", modifierId, key);
                }
                continue;
              }
              throw new JsonSyntaxException("Unknown modifier " + modifierId + " for enchantment " + key);
            }

            // if it ends with a ?, its an optional enchantment (tag), so suppress errors on missing
            length = key.length();
            optional = key.charAt(length - 1) == '?';
            if (optional) {
              key = key.substring(0, length - 1);
            }

            // if it starts with #, it's a tag
            if (key.charAt(0) == '#') {
              key = key.substring(1);
              Identifier tagId = Identifier.tryParse(key);
              if (tagId == null) {
                throw new JsonSyntaxException("Invalid enchantment tag ID " + key);
              }
              // ensure the tag exists, error if it does not
              HolderSet.Named<Enchantment> tag = enchantmentRegistry.get(TagKey.create(Registries.ENCHANTMENT, tagId)).orElse(null);
              if (tag == null) {
                if (optional) {
                  TConstruct.LOG.debug("Skipping modifier {} due to unknown optional enchantment tag {}", modifierId, key);
                  continue;
                }
                throw new JsonSyntaxException("Invalid enchantment tag key " + key + " for modifier " + modifierId);
              }
              // skip if the tag is empty (no error) as its not useful then
              if (tag.size() > 0) {
                enchantmentTags.add(new EnchantmentTag(tag, modifier));
                enchantmentModifiers.add(modifier);
              }
            } else {
              Holder.Reference<Enchantment> enchantment = enchantmentRegistry.get(ResourceKey.create(Registries.ENCHANTMENT, Identifier.parse(key))).orElse(null);
              if (enchantment == null) {
                if (optional) {
                  TConstruct.LOG.debug("Skipping modifier {} due to unknown optional enchantment {}", modifierId, key);
                  continue;
                }
                throw new JsonSyntaxException("Invalid enchantment ID " + key + " for modifier " + modifierId);
              }
              enchantmentMap.put(enchantment, modifier);
              enchantmentModifiers.add(modifier);
            }
          } catch (RuntimeException e) {
            log.info("Invalid enchantment to modifier mapping", e);
          }
        }
      }
    }
    this.enchantmentMap = Map.copyOf(enchantmentMap);
    this.enchantmentTags = List.copyOf(enchantmentTags);
    this.enchantmentModifiers = Set.copyOf(enchantmentModifiers);
    log.info("Loaded {} enchantment to modifier mappings for {} modifiers in {} ms", enchantmentMap.size() + enchantmentTags.size(), enchantmentModifiers.size(), (System.nanoTime() - timeStep) / 1000000f);

    clearHolderCache();
    NeoForge.EVENT_BUS.post(new ModifiersLoadedEvent());
  }

  /** Creates context for modifier parsing */
  public static TypedMapBuilder contextBuilder(HolderLookup.Provider registries, ModifierId modifier) {
    return ContextKey.lookupContext(registries).put(ContextKey.ID, modifier.id()).put(ModifierId.CONTEXT_KEY, modifier).put(ContextKey.DEBUG, "Modifier " + modifier);
  }

  /** Updates the modifiers from the server */
  @Internal
  void updateModifiersFromServer(UpdateModifiersPacket packet) {
    this.dynamicModifiers = packet.getAllModifiers();
    this.dynamicModifiersLoaded = true;
    this.tags = packet.getTags();
    this.reverseTags = GenericTagUtil.reverseTags(Modifier::id, tags);
    this.enchantmentMap = packet.getEnchantmentMap();
    this.enchantmentTags = packet.getEnchantmentTags();
    this.enchantmentModifiers = Stream.concat(enchantmentMap.values().stream(), enchantmentTags.stream().map(EnchantmentTag::modifier)).collect(Collectors.toSet());
    clearHolderCache();
    NeoForge.EVENT_BUS.post(new ModifiersLoadedEvent());
  }


  /* Query the registry */

  /** Fetches a static modifier by ID, only use if you need access to modifiers before the world loads*/
  public Modifier getStatic(ModifierId id) {
    return staticModifiers.getOrDefault(id, defaultValue);
  }

  /** Checks if the given static modifier exists */
  public boolean containsStatic(ModifierId id) {
    return staticModifiers.containsKey(id) || expectedDynamicModifiers.contains(id);
  }

  /** Checks if the registry contains the given modifier */
  public boolean contains(ModifierId id) {
    return staticModifiers.containsKey(id) || dynamicModifiers.containsKey(id);
  }

  /** Gets the modifier for the given ID */
  public Modifier get(ModifierId id) {
    // highest priority is static modifiers, cannot be replaced
    Modifier modifier = staticModifiers.get(id);
    if (modifier != null) {
      return modifier;
    }
    // second priority is dynamic modifiers, fallback to the default
    return dynamicModifiers.getOrDefault(id, defaultValue);
  }

  /** Gets a holder for the given ID */
  ModifierHolder getHolder(ModifierId id) {
    if (id.equals(ModifierId.EMPTY)) {
      return ModifierHolder.EMPTY;
    }
    return holders.computeIfAbsent(id, ModifierHolder::new);
  }

  /**
   * Gets the modifier for a given enchantment. Not currently synced to client side
   * @param enchantment  Enchantment
   * @return Closest modifier to the enchantment, or null if no match
   */
  @SuppressWarnings("SuspiciousMethodCalls")  // Holder.Reference is a subclass
  @Nullable
  public Modifier get(Holder<Enchantment> enchantment) {
    // if we saw it before, return the last value
    Modifier modifier = enchantmentMap.get(enchantment);
    if (modifier != null) {
      return modifier;
    }
    // did not find, check the tags
    for (EnchantmentTag mapping : enchantmentTags) {
      if (mapping.tag.contains(enchantment)) {
        return mapping.modifier;
      }
    }
    return null;
  }

  /** Checks if the given modifier has an enchantment equivalent. Only considers cases with actual equivalents, so empty tags are ignored. */
  public boolean hasEnchantment(Modifier modifier) {
    return enchantmentModifiers.contains(modifier);
  }

  /** Gets a stream of all enchantments that match the given modifiers */
  public Stream<Holder<Enchantment>> getEquivalentEnchantments(Predicate<ModifierId> modifiers) {
    return Stream.concat(
      enchantmentMap.entrySet().stream().filter(entry -> modifiers.test(entry.getValue().id())).map(Entry::getKey),
      enchantmentTags.stream().filter(entry -> modifiers.test(entry.modifier.id())).flatMap(entry -> entry.tag.stream())
    ).distinct().sorted(Comparator.comparing((Holder<Enchantment> holder) -> holder.unwrapKey().map(ResourceKey::identifier).orElse(null), Comparator.nullsLast(Comparator.naturalOrder())));
  }

  /** Gets a list of all modifier IDs */
  public Stream<Identifier> getAllLocations() {
    // filter out redirects (redirects are any modifiers where the ID does not match the key
    return Stream.concat(staticModifiers.entrySet().stream(), dynamicModifiers.entrySet().stream())
                 .filter(entry -> entry.getKey().equals(entry.getValue().id()))
                 .map(entry -> entry.getKey().id());
  }

  /** Gets a stream of all modifier values */
  public Stream<Modifier> getAllValues() {
    return Stream.concat(staticModifiers.values().stream(), dynamicModifiers.values().stream()).distinct();
  }


  /* Helpers */

  /** Gets the modifier for the given ID */
  public static Modifier getValue(ModifierId name) {
    return INSTANCE.get(name);
  }


  /* Tags */

  /** Creates a tag key for a modifier */
  public static TagKey<Modifier> getTag(Identifier id) {
    return TagKey.create(REGISTRY_KEY, id);
  }

  /** Gets the set of tags on a modifier */
  public static Stream<TagKey<Modifier>> getTagKeys(ModifierId modifier) {
    return INSTANCE.reverseTags.getOrDefault(modifier, Set.of()).stream();
  }

  /**
   * Checks if the given modifier is in the given tag
   * @return  True if the modifier is in the tag
   */
  public static boolean isInTag(ModifierId modifier, TagKey<Modifier> tag) {
    return INSTANCE.reverseTags.getOrDefault(modifier, Set.of()).contains(tag);
  }

  /**
   * Gets all values contained in the given tag
   * @param tag  Tag instance
   * @return  Contained values, or null if the tag is absent
   */
  @Nullable
  public static List<Modifier> getTagOrNull(TagKey<Modifier> tag) {
    return INSTANCE.tags.get(tag);
  }

  /**
   * Gets all values contained in the given tag
   * @param tag  Tag instance
   * @return  Contained values
   */
  public static List<Modifier> getTagValues(TagKey<Modifier> tag) {
    return INSTANCE.tags.getOrDefault(tag, List.of());
  }

  /** Gets a stream of all tag ID to tag value mappings */
  public static Stream<Entry<TagKey<Modifier>,List<Modifier>>> getAllTags() {
    return INSTANCE.tags.entrySet().stream();
  }


  /* Events */

  /** Event for registering modifiers */
  @RequiredArgsConstructor(access = AccessLevel.PROTECTED)
  public class ModifierRegistrationEvent extends Event implements IModBusEvent {
    /** Container receiving this event */
    private final ModContainer container;

    /** Validates the namespace of the container registering */
    private void checkModNamespace(ModifierId name) {
      // check mod container, should be the active mod
      // don't want mods registering stuff in Tinkers namespace, or Minecraft
      // this mod registers Tinkers' modifiers under the tconstruct namespace
      String activeMod = container.getNamespace();
      if (!name.getNamespace().equals(activeMod) && !name.getNamespace().equals(TConstruct.MOD_ID)) {
        // TODO: neo no longer does this, ditch?
        TConstruct.LOG.warn("Potentially Dangerous alternative prefix for name `{}`, expected `{}`. This could be a intended override, but in most cases indicates a broken mod.", name, activeMod);
      }
    }

    /**
     * Registers a static modifier with the manager. Static modifiers cannot be configured by datapacks, so its generally encouraged to use dynamic modifiers
     * @param name      Modifier name
     * @param modifier  Modifier instance
     */
    public void registerStatic(ModifierId name, Modifier modifier) {
      checkModNamespace(name);

      // should not include under both types
      if (expectedDynamicModifiers.contains(name)) {
        throw new IllegalArgumentException(name + " is already expected as a dynamic modifier");
      }

      // set the name and register it
      modifier.setId(name);
      Modifier existing = staticModifiers.putIfAbsent(name, modifier);
      if (existing != null) {
        throw new IllegalArgumentException("Attempting to register a duplicate static modifier, this is not supported. Original value " + existing);
      }
    }

    /**
     * Registers that the given modifier is expected to be loaded in datapacks
     * @param name  Modifier name
     */
    public void registerExpected(ModifierId name) {
      checkModNamespace(name);

      // should not include under both types
      if (staticModifiers.containsKey(name)) {
        throw new IllegalArgumentException(name + " is already registered as a static modifier");
      }
      // register it
      expectedDynamicModifiers.add(name);
    }
  }

  /** Event fired when modifiers reload */
  public static class ModifiersLoadedEvent extends Event {}

  /** Class for the empty modifier instance, mods should not need to extend this class */
  private static class EmptyModifier extends Modifier {
    @Override
    public boolean shouldDisplay(ModifierTooltip context) {
      return false;
    }
  }
}
