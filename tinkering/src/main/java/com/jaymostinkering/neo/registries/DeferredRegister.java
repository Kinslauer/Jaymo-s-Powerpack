package com.jaymostinkering.neo.registries;

import com.jaymostinkering.neo.common.crafting.IngredientType;
import com.jaymostinkering.neo.bus.IEventBus;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;

/**
 * Collects registry entries to make later, as NeoForge's DeferredRegister. {@link #register(IEventBus)} queues the
 * register; {@link #registerAll()}, called once at the end of mod init, makes every queued entry in an order that keeps
 * dependencies working (new registries first, then components, attributes, sounds, fluids, blocks, items, then the rest).
 * Each supplier runs with its key noted in {@link PendingIds}, so items and blocks get their id.
 * @param <T> Registry type
 */
public class DeferredRegister<T> {
  private static final List<DeferredRegister<?>> QUEUED = new ArrayList<>();
  private static final List<ResourceKey<? extends Registry<?>>> FIRST = List.of(
    Registries.DATA_COMPONENT_TYPE, Registries.ATTRIBUTE, Registries.SOUND_EVENT, Registries.MOB_EFFECT,
    Registries.FLUID, Registries.BLOCK, Registries.ENTITY_TYPE, Registries.ITEM);

  private final ResourceKey<? extends Registry<T>> registryKey;
  private final String namespace;
  private final Map<DeferredHolder<T, ? extends T>, Supplier<? extends T>> entries = new LinkedHashMap<>();
  private final Collection<DeferredHolder<T, ? extends T>> entriesView = Collections.unmodifiableSet(entries.keySet());
  private final Map<Identifier, Identifier> aliases = new LinkedHashMap<>();
  private boolean registered = false;

  protected DeferredRegister(ResourceKey<? extends Registry<T>> registryKey, String namespace) {
    this.registryKey = Objects.requireNonNull(registryKey);
    this.namespace = Objects.requireNonNull(namespace);
  }

  public static <T> DeferredRegister<T> create(Registry<T> registry, String namespace) {
    return new DeferredRegister<>(registry.key(), namespace);
  }

  public static <T> DeferredRegister<T> create(ResourceKey<? extends Registry<T>> key, String namespace) {
    return new DeferredRegister<>(key, namespace);
  }

  public static <B extends Block> Blocks createBlocks(String namespace) {
    return new Blocks(namespace);
  }

  public static Items createItems(String namespace) {
    return new Items(namespace);
  }

  public static DataComponents createDataComponents(ResourceKey<Registry<DataComponentType<?>>> key, String namespace) {
    return new DataComponents(key, namespace);
  }

  /** Makes the holder for an entry; overridden to give a typed holder */
  protected <I extends T> DeferredHolder<T, I> createHolder(ResourceKey<? extends Registry<T>> registryKey, Identifier key) {
    return DeferredHolder.create(registryKey, key);
  }

  public <I extends T> DeferredHolder<T, I> register(String name, Supplier<? extends I> supplier) {
    return register(name, id -> supplier.get());
  }

  public <I extends T> DeferredHolder<T, I> register(String name, Function<Identifier, ? extends I> function) {
    if (registered) {
      throw new IllegalStateException("Cannot register new entries to DeferredRegister after registration has happened");
    }
    Objects.requireNonNull(name);
    Objects.requireNonNull(function);
    Identifier id = Identifier.fromNamespaceAndPath(namespace, name);
    DeferredHolder<T, I> holder = createHolder(registryKey, id);
    if (entries.putIfAbsent(holder, () -> function.apply(id)) != null) {
      throw new IllegalArgumentException("Duplicate registration " + name);
    }
    return holder;
  }

  /** Makes an old id load as a new one, through Fabric's registry aliases */
  public void addAlias(Identifier from, Identifier to) {
    aliases.put(from, to);
  }

  /** Queues this register to be made by {@link #registerAll()} */
  public void register(IEventBus bus) {
    if (!QUEUED.contains(this)) {
      QUEUED.add(this);
    }
  }

  public Collection<DeferredHolder<T, ? extends T>> getEntries() {
    return entriesView;
  }

  public ResourceKey<? extends Registry<T>> getRegistryKey() {
    return registryKey;
  }

  public Identifier getRegistryName() {
    return registryKey.identifier();
  }

  public String getNamespace() {
    return namespace;
  }

  @SuppressWarnings("unchecked")
  private void makeEntries() {
    if (registered) {
      return;
    }
    registered = true;
    Registry<T> registry = (Registry<T>) BuiltInRegistries.REGISTRY.getValue(registryKey.identifier());
    if (registry == null) {
      throw new IllegalStateException("No registry " + registryKey.identifier() + " for " + namespace);
    }
    for (Map.Entry<DeferredHolder<T, ? extends T>, Supplier<? extends T>> entry : entries.entrySet()) {
      ResourceKey<T> key = entry.getKey().getKey();
      T value = PendingIds.with(key, entry.getValue());
      Registry.register(registry, key, value);
      entry.getKey().bind(false);
      // custom ingredient types only load in recipes once Fabric knows their serializer
      if (value instanceof IngredientType<?> ingredientType) {
        ingredientType.bind(key.identifier());
      }
    }
  }

  /** Adds the aliases, once every register has made its entries: an alias may point at another mod id's entry */
  @SuppressWarnings("unchecked")
  private void makeAliases() {
    if (aliases.isEmpty()) {
      return;
    }
    Registry<T> registry = (Registry<T>) BuiltInRegistries.REGISTRY.getValue(registryKey.identifier());
    if (registry != null) {
      aliases.forEach(registry::addAlias);
      aliases.clear();
    }
  }

  /** Registers every queued register; called once when the mod initialises */
  public static void registerAll() {
    List<DeferredRegister<?>> sorted = new ArrayList<>(QUEUED);
    sorted.sort(Comparator.comparingInt(DeferredRegister::order));
    for (DeferredRegister<?> register : sorted) {
      register.makeEntries();
    }
    for (DeferredRegister<?> register : sorted) {
      register.makeAliases();
    }
  }

  private int order() {
    int first = FIRST.indexOf(registryKey);
    if (first >= 0) {
      return first;
    }
    // registries of other mods (and ours) that aren't vanilla's come before anything that might use them
    int index = 0;
    for (Identifier id : BuiltInRegistries.REGISTRY.keySet()) {
      if (id.equals(registryKey.identifier())) {
        return Identifier.DEFAULT_NAMESPACE.equals(id.getNamespace()) ? FIRST.size() + index : -100;
      }
      index++;
    }
    return -100;
  }

  /** Blocks, as NeoForge's DeferredRegister.Blocks */
  public static class Blocks extends DeferredRegister<Block> {
    protected Blocks(String namespace) {
      super(Registries.BLOCK, namespace);
    }

    @Override
    protected <I extends Block> DeferredBlock<I> createHolder(ResourceKey<? extends Registry<Block>> registryKey, Identifier key) {
      return DeferredBlock.createBlock(ResourceKey.create(registryKey, key));
    }

    @Override
    @SuppressWarnings("unchecked")
    public <B extends Block> DeferredBlock<B> register(String name, Function<Identifier, ? extends B> function) {
      return (DeferredBlock<B>) super.register(name, function);
    }

    @Override
    @SuppressWarnings("unchecked")
    public <B extends Block> DeferredBlock<B> register(String name, Supplier<? extends B> supplier) {
      return (DeferredBlock<B>) super.register(name, supplier);
    }

    public <B extends Block> DeferredBlock<B> registerBlock(String name, Function<BlockBehaviour.Properties, ? extends B> func, BlockBehaviour.Properties props) {
      return register(name, id -> func.apply(props.setId(ResourceKey.create(Registries.BLOCK, id))));
    }

    public DeferredBlock<Block> registerSimpleBlock(String name, BlockBehaviour.Properties props) {
      return registerBlock(name, Block::new, props);
    }
  }

  /** Items, as NeoForge's DeferredRegister.Items */
  public static class Items extends DeferredRegister<Item> {
    protected Items(String namespace) {
      super(Registries.ITEM, namespace);
    }

    @Override
    protected <I extends Item> DeferredItem<I> createHolder(ResourceKey<? extends Registry<Item>> registryKey, Identifier key) {
      return DeferredItem.createItem(ResourceKey.create(registryKey, key));
    }

    @Override
    @SuppressWarnings("unchecked")
    public <I extends Item> DeferredItem<I> register(String name, Function<Identifier, ? extends I> function) {
      return (DeferredItem<I>) super.register(name, function);
    }

    @Override
    @SuppressWarnings("unchecked")
    public <I extends Item> DeferredItem<I> register(String name, Supplier<? extends I> supplier) {
      return (DeferredItem<I>) super.register(name, supplier);
    }

    public <I extends Item> DeferredItem<I> registerItem(String name, Function<Item.Properties, ? extends I> func, Item.Properties props) {
      return register(name, id -> func.apply(props.setId(ResourceKey.create(Registries.ITEM, id))));
    }

    public DeferredItem<Item> registerSimpleItem(String name, Item.Properties props) {
      return registerItem(name, Item::new, props);
    }

    public DeferredItem<Item> registerSimpleItem(String name) {
      return registerSimpleItem(name, new Item.Properties());
    }

    public DeferredItem<BlockItem> registerSimpleBlockItem(String name, Supplier<? extends Block> block, Item.Properties props) {
      return register(name, id -> new BlockItem(block.get(), props.setId(ResourceKey.create(Registries.ITEM, id)).useBlockDescriptionPrefix()));
    }

    public DeferredItem<BlockItem> registerSimpleBlockItem(DeferredHolder<Block, ?> block) {
      return registerSimpleBlockItem(block.getId().getPath(), block, new Item.Properties());
    }
  }

  /** Data component types, as NeoForge's DeferredRegister.DataComponents */
  public static class DataComponents extends DeferredRegister<DataComponentType<?>> {
    protected DataComponents(ResourceKey<Registry<DataComponentType<?>>> key, String namespace) {
      super(key, namespace);
    }

    public <D> DeferredHolder<DataComponentType<?>, DataComponentType<D>> registerComponentType(String name, UnaryOperator<DataComponentType.Builder<D>> builder) {
      return register(name, () -> builder.apply(DataComponentType.builder()).build());
    }
  }
}
