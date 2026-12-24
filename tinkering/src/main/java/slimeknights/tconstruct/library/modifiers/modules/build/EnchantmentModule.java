package slimeknights.tconstruct.library.modifiers.modules.build;

import com.google.common.collect.ImmutableSet;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.Setter;
import lombok.experimental.Accessors;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.resources.Identifier;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.ApiStatus.Internal;
import slimeknights.mantle.data.loadable.Loadables;
import slimeknights.mantle.data.loadable.field.LoadableField;
import slimeknights.mantle.data.loadable.record.RecordLoadable;
import slimeknights.mantle.data.predicate.IJsonPredicate;
import slimeknights.mantle.data.predicate.block.BlockPredicate;
import slimeknights.mantle.data.predicate.damage.DamageSourcePredicate;
import slimeknights.mantle.data.predicate.entity.EntityPredicate;
import slimeknights.mantle.data.predicate.entity.LivingEntityPredicate;
import slimeknights.tconstruct.library.TinkerData;
import slimeknights.tconstruct.library.json.LevelingInt;
import slimeknights.tconstruct.library.json.TinkerLoadables;
import slimeknights.tconstruct.library.json.predicate.TinkerPredicate;
import slimeknights.tconstruct.library.modifiers.ModifierEntry;
import slimeknights.tconstruct.library.modifiers.ModifierHooks;
import slimeknights.tconstruct.library.modifiers.hook.behavior.EnchantmentModifierHook;
import slimeknights.tconstruct.library.modifiers.hook.combat.EntityLootEnchantmentModifierHook;
import slimeknights.tconstruct.library.modifiers.hook.mining.ArmorBlockLootEnchantmentModifierHook;
import slimeknights.tconstruct.library.modifiers.hook.mining.BlockHarvestModifierHook;
import slimeknights.tconstruct.library.modifiers.hook.mining.BlockLootEnchantmentModifierHook;
import slimeknights.tconstruct.library.modifiers.hook.ranged.ProjectileEnchantmentModifierHook;
import slimeknights.tconstruct.library.modifiers.modules.ModifierModule;
import slimeknights.tconstruct.library.modifiers.modules.util.BooleanPredicate;
import slimeknights.tconstruct.library.modifiers.modules.util.LevelingIntModule;
import slimeknights.tconstruct.library.modifiers.modules.util.ModifierCondition;
import slimeknights.tconstruct.library.modifiers.modules.util.ModifierCondition.ConditionalModule;
import slimeknights.tconstruct.library.modifiers.modules.util.ModuleBuilder;
import slimeknights.tconstruct.library.modifiers.util.ModuleWithKey;
import slimeknights.tconstruct.library.module.HookProvider;
import slimeknights.tconstruct.library.module.ModuleHook;
import slimeknights.tconstruct.library.tools.component.ModifierEntries;
import slimeknights.tconstruct.library.tools.component.SetComponent;
import slimeknights.tconstruct.library.tools.context.BlockLootContext;
import slimeknights.tconstruct.library.tools.context.EntityLootContext;
import slimeknights.tconstruct.library.tools.context.ToolHarvestContext;
import slimeknights.tconstruct.library.tools.stack.ToolStackView;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Set;

/** Modules that add enchantments to a tool. */
public interface EnchantmentModule extends ModifierModule, LevelingIntModule, ConditionalModule<ToolStackView> {
  /* Common fields */
  LoadableField<Holder<Enchantment>,EnchantmentModule> ENCHANTMENT = Loadables.ENCHANTMENT.requiredField("name", EnchantmentModule::enchantment);
  LoadableField<Set<EquipmentSlot>,EnchantmentModule> SLOTS = TinkerLoadables.EQUIPMENT_SLOT_SET.requiredField("slots", EnchantmentModule::slots);
  LoadableField<IJsonPredicate<BlockState>,EnchantmentModule> BLOCK = BlockPredicate.LOADER.defaultField("block", EnchantmentModule::block);
  LoadableField<IJsonPredicate<LivingEntity>,EnchantmentModule> HOLDER = LivingEntityPredicate.LOADER.defaultField("holder", EnchantmentModule::holder);
  LoadableField<IJsonPredicate<LivingEntity>,EnchantmentModule> TARGET = LivingEntityPredicate.LOADER.defaultField("target", EnchantmentModule::target);
  LoadableField<IJsonPredicate<DamageSource>,EnchantmentModule> DAMAGE_SOURCE = DamageSourcePredicate.LOADER.defaultField("damage_source", EnchantmentModule::damageSource);

  /** Gets the enchantment for this module */
  Holder<Enchantment> enchantment();

  /** Gets the slots for the module. Will be empty when unused. */
  default Set<EquipmentSlot> slots() {
    return Set.of();
  }

  /** Gets the block predicate, will be {@link BlockPredicate#ANY} when unused. */
  default IJsonPredicate<BlockState> block() {
    return BlockPredicate.ANY;
  }

  /** Gets the holder predicate, will be {@link LivingEntityPredicate#ANY}  when unused. */
  default IJsonPredicate<LivingEntity> holder() {
    return LivingEntityPredicate.ANY;
  }

  /** Gets the holder predicate, will be {@link LivingEntityPredicate#ANY} when unused */
  default IJsonPredicate<LivingEntity> target() {
    return LivingEntityPredicate.ANY;
  }

  /** Gets the holder predicate, will be {@link DamageSourcePredicate#ANY} when unused */
  default IJsonPredicate<DamageSource> damageSource() {
    return DamageSourcePredicate.ANY;
  }


  /**
   * Creates a builder for a constant enchantment
   */
  static Builder builder(Holder<Enchantment> enchantment) {
    return new Builder(enchantment);
  }

  /**
   * Shared builder instance
   */
  @SuppressWarnings("unused") // API
  @Setter
  @Accessors(fluent = true)
  @RequiredArgsConstructor(access = AccessLevel.PRIVATE)
  class Builder extends ModuleBuilder.Stack<Builder> {
    private final Holder<Enchantment> enchantment;
    private LevelingInt level = LevelingInt.LEVEL;
    /** Block predicate for {@link Conditional}, {@link BlockLoot}, and {@link ArmorBlockLoot} */
    private IJsonPredicate<BlockState> block = BlockPredicate.ANY;
    /** Holder predicate for {@link EntityLoot}, {@link ArmorBlockLoot} and {@link Conditional} */
    private IJsonPredicate<LivingEntity> holder = LivingEntityPredicate.ANY;
    /** Target predicate for {@link EntityLoot} and {@link ProjectileLoot} */
    private IJsonPredicate<LivingEntity> target = LivingEntityPredicate.ANY;
    /** Damage source predicate for {@link EntityLoot} and {@link ProjectileLoot} */
    private IJsonPredicate<DamageSource> damageSource = DamageSourcePredicate.ANY;
    /** Applicable slots for {@link EntityLoot} */
    private EquipmentSlot[] slots = EquipmentSlot.values();

    /** Sets the level in the builder */
    public Builder level(LevelingInt level) {
      this.level = level;
      return this;
    }

    /** Builds a module for a constant enchantment */
    public Constant constant() {
      if (block != BlockPredicate.ANY || holder != LivingEntityPredicate.ANY) {
        throw new IllegalStateException("Cannot build a constant enchantment module with block or holder conditions");
      }
      return new Constant(enchantment, level, condition);
    }

    /**
     * Creates a new main hand harvest module. Useful for {@link Enchantments#SILK_TOUCH} which does not fire other hooks.
     * @param key  Key to use for checking conditions, needs to be unique.
     * @return  Module instance
     */
    public Conditional conditional(@Nullable Identifier key) {
      if (target != LivingEntityPredicate.ANY || damageSource != DamageSourcePredicate.ANY) {
        throw new IllegalStateException("Cannot build a block loot enchantment module with target or damage source conditions");
      }
      return new Conditional(enchantment, level, condition, key, block, holder);
    }

    /** Creates a new main hand harvest module using the modifier ID as the key. Useful for {@link Enchantments#SILK_TOUCH} which does not fire other hooks. */
    public Conditional conditional() {
      return conditional(null);
    }

    /** Creates a new block loot module with the entity matching. Useful for {@link Enchantments#FORTUNE}. */
    public BlockLoot blockLoot(IJsonPredicate<Entity> entity) {
      if (target != LivingEntityPredicate.ANY || damageSource != DamageSourcePredicate.ANY) {
        throw new IllegalStateException("Cannot build a armor block loot enchantment module with target or damage source conditions");
      }
      return new BlockLoot(enchantment, level, condition, block, entity);
    }

    /** Creates a new block loot module for any entity. Useful for {@link Enchantments#FORTUNE}. */
    public BlockLoot blockLoot() {
      return blockLoot(EntityPredicate.ANY);
    }

    /** Creates a new entity loot module with the given slot matching. Useful for {@link Enchantments#FORTUNE}. */
    public ArmorBlockLoot armorBlockLoot() {
      if (target != LivingEntityPredicate.ANY || damageSource != DamageSourcePredicate.ANY) {
        throw new IllegalStateException("Cannot build a armor block loot enchantment module with target or damage source conditions");
      }
      return new ArmorBlockLoot(enchantment, level, condition, ImmutableSet.copyOf(slots), block, holder);
    }

    /** Creates a new entity loot module with the given slot matching. Useful for {@link Enchantments#LOOTING}. */
    public EntityLoot entityLoot(BooleanPredicate matchSlot) {
      if (block != BlockPredicate.ANY) {
        throw new IllegalStateException("Cannot build a entity loot enchantment module with block conditions");
      }
      return new EntityLoot(enchantment, level, condition, ImmutableSet.copyOf(slots), holder, target, damageSource, matchSlot);
    }

    /** Creates a new projectile loot module with the entity predicate. Useful for {@link Enchantments#LOOTING}. */
    public ProjectileLoot projectileLoot(IJsonPredicate<Entity> projectile) {
      if (block != BlockPredicate.ANY || holder != LivingEntityPredicate.ANY) {
        throw new IllegalStateException("Cannot build a projectile loot enchantment module with block or holder conditions");
      }
      return new ProjectileLoot(enchantment, level, projectile, target, damageSource);
    }

    /** Creates a new projectile loot module. Useful for {@link Enchantments#LOOTING}. */
    public ProjectileLoot projectileLoot() {
      return projectileLoot(EntityPredicate.ANY);
    }
  }

  /** Implementation of a simple constant enchantment for the current tool */
  @Accessors(fluent = true)
  @Getter
  @RequiredArgsConstructor(access = AccessLevel.PROTECTED)
  class Constant implements EnchantmentModule, EnchantmentModifierHook {
    private static final List<ModuleHook<?>> DEFAULT_HOOKS = HookProvider.<Constant>defaultHooks(ModifierHooks.ENCHANTMENTS);
    public static final RecordLoadable<Constant> LOADER = RecordLoadable.create(ENCHANTMENT, LevelingIntModule.FIELD, ModifierCondition.TOOL_FIELD, Constant::new);
    private final Holder<Enchantment> enchantment;
    private final LevelingInt level;
    private final ModifierCondition<ToolStackView> condition;

    @Override
    public int updateEnchantmentLevel(ToolStackView tool, ModifierEntry modifier, Holder<Enchantment> enchantment, int level) {
      if (enchantment.equals(this.enchantment()) && condition().matches(tool, modifier)) {
        level += getLevel(modifier);
      }
      return level;
    }

    @Override
    public void updateEnchantments(ToolStackView tool, ModifierEntry modifier, HolderLookup.RegistryLookup<Enchantment> lookup, ItemEnchantments.Mutable enchantments) {
      if (condition().matches(tool, modifier)) {
        EnchantmentModifierHook.addEnchantment(enchantments, this.enchantment(), getLevel(modifier));
      }
    }

    @Override
    public List<ModuleHook<?>> getDefaultHooks() {
      return DEFAULT_HOOKS;
    }

    @Override
    public RecordLoadable<Constant> getLoader() {
      return LOADER;
    }
  }

  /** Enchantment module that can condition on the block mined or the entity mining. Works on any harvest enchantment including silktouch. */
  record Conditional(Holder<Enchantment> enchantment, LevelingInt level, ModifierCondition<ToolStackView> condition, @Nullable Identifier key, IJsonPredicate<BlockState> block, IJsonPredicate<LivingEntity> holder) implements EnchantmentModule, EnchantmentModifierHook, BlockHarvestModifierHook, ModuleWithKey {
    private static final List<ModuleHook<?>> DEFAULT_HOOKS = HookProvider.<Conditional>defaultHooks(ModifierHooks.ENCHANTMENTS, ModifierHooks.BLOCK_HARVEST);
    public static final RecordLoadable<Conditional> LOADER = RecordLoadable.create(ENCHANTMENT, LevelingIntModule.FIELD, ModifierCondition.TOOL_FIELD, KEY_FIELD, BLOCK, HOLDER, Conditional::new);

    /** @apiNote use {@link Builder#conditional(Identifier)} */
    @Internal
    public Conditional {}

    @Override
    public void startHarvest(ToolStackView tool, ModifierEntry modifier, ToolHarvestContext context) {
      if (condition.matches(tool, modifier) && block.matches(context.getState()) && holder.matches(context.getLiving())) {
        SetComponent.add(tool, TinkerData.TRANSIENT_FLAGS, getKey(modifier));
      }
      BlockHarvestModifierHook.super.startHarvest(tool, modifier, context);
    }

    @Override
    public void finishHarvest(ToolStackView tool, ModifierEntry modifier, ToolHarvestContext context, int harvested) {
      SetComponent.remove(tool, TinkerData.TRANSIENT_FLAGS, getKey(modifier));
    }

    @Override
    public int updateEnchantmentLevel(ToolStackView tool, ModifierEntry modifier, Holder<Enchantment> enchantment, int level) {
      if (enchantment.equals(this.enchantment) && SetComponent.get(tool, TinkerData.TRANSIENT_FLAGS).contains(getKey(modifier))) {
        level += getLevel(modifier);
      }
      return level;
    }

    @Override
    public void updateEnchantments(ToolStackView tool, ModifierEntry modifier, HolderLookup.RegistryLookup<Enchantment> lookup, ItemEnchantments.Mutable enchantments) {
      if (SetComponent.get(tool, TinkerData.TRANSIENT_FLAGS).contains(getKey(modifier))) {
        EnchantmentModifierHook.addEnchantment(enchantments, this.enchantment, getLevel(modifier));
      }
    }

    @Override
    public List<ModuleHook<?>> getDefaultHooks() {
      return DEFAULT_HOOKS;
    }

    @Override
    public RecordLoadable<Conditional> getLoader() {
      return LOADER;
    }
  }

  /** Runs during {@link com.jaymostinkering.neo.event.enchanting.EnchantedBlockLootEvent} regardless of whether an entity is present to modify enchantments like fortune. */
  record BlockLoot(Holder<Enchantment> enchantment, LevelingInt level, ModifierCondition<ToolStackView> condition, IJsonPredicate<BlockState> block, IJsonPredicate<Entity> entity) implements EnchantmentModule, BlockLootEnchantmentModifierHook {
    private static final List<ModuleHook<?>> DEFAULT_HOOKS = HookProvider.<BlockLoot>defaultHooks(ModifierHooks.BLOCK_LOOT_ENCHANTMENT);
    public static final RecordLoadable<BlockLoot> LOADER = RecordLoadable.create(ENCHANTMENT, LevelingIntModule.FIELD, ModifierCondition.TOOL_FIELD, BLOCK, EntityPredicate.LOADER.defaultField("entity", BlockLoot::entity), BlockLoot::new);

    @Override
    public RecordLoadable<BlockLoot> getLoader() {
      return LOADER;
    }

    @Override
    public List<ModuleHook<?>> getDefaultHooks() {
      return DEFAULT_HOOKS;
    }

    @Override
    public int lootEnchantmentLevel(ToolStackView tool, ModifierEntry modifier, LevelAccessor world, BlockPos pos, BlockState state, @Nullable Entity entity, Holder<Enchantment> enchantment, int level) {
      if (this.enchantment.equals(enchantment) && this.condition.matches(tool, modifier) && TinkerPredicate.matchesEntity(this.entity, entity) && this.block.matches(state)) {
        level += getLevel(modifier);
      }
      return level;
    }
  }

  /** Runs during {@link com.jaymostinkering.neo.event.enchanting.EnchantedBlockLootEvent} if there is a living entity to modify enchantments like fortune. */
  record ArmorBlockLoot(Holder<Enchantment> enchantment, LevelingInt level, ModifierCondition<ToolStackView> condition, Set<EquipmentSlot> slots, IJsonPredicate<BlockState> block, IJsonPredicate<LivingEntity> holder) implements EnchantmentModule, ArmorBlockLootEnchantmentModifierHook {
    private static final List<ModuleHook<?>> DEFAULT_HOOKS = HookProvider.<ArmorBlockLoot>defaultHooks(ModifierHooks.ARMOR_BLOCK_LOOT_ENCHANTMENT);
    public static final RecordLoadable<ArmorBlockLoot> LOADER = RecordLoadable.create(ENCHANTMENT, LevelingIntModule.FIELD, ModifierCondition.TOOL_FIELD, SLOTS, BLOCK, HOLDER, ArmorBlockLoot::new);

    @Override
    public RecordLoadable<ArmorBlockLoot> getLoader() {
      return LOADER;
    }

    @Override
    public List<ModuleHook<?>> getDefaultHooks() {
      return DEFAULT_HOOKS;
    }

    @Override
    public int lootEnchantmentLevel(ToolStackView tool, ModifierEntry modifier, BlockLootContext context, EquipmentSlot slot, Holder<Enchantment> enchantment, int level) {
      if (this.enchantment.equals(enchantment) && this.condition.matches(tool, modifier) && this.slots.contains(slot) && this.holder.matches(context.getEntity()) && this.block.matches(context.getState())) {
        level += getLevel(modifier);
      }
      return level;
    }
  }

  /** Enchantment applying during {@link com.jaymostinkering.neo.event.enchanting.EnchantedEntityLootEvent}. */
  record EntityLoot(Holder<Enchantment> enchantment, LevelingInt level, ModifierCondition<ToolStackView> condition, Set<EquipmentSlot> slots, IJsonPredicate<LivingEntity> holder, IJsonPredicate<LivingEntity> target, IJsonPredicate<DamageSource> damageSource, BooleanPredicate matchSlot) implements EnchantmentModule, EntityLootEnchantmentModifierHook {
    private static final List<ModuleHook<?>> DEFAULT_HOOKS = HookProvider.<EntityLoot>defaultHooks(ModifierHooks.ENTITY_LOOT_ENCHANTMENT);
    public static final RecordLoadable<EntityLoot> LOADER = RecordLoadable.create(ENCHANTMENT, LevelingIntModule.FIELD, ModifierCondition.TOOL_FIELD, SLOTS, HOLDER, TARGET, DAMAGE_SOURCE, BooleanPredicate.LOADABLE.defaultField("match_slot", BooleanPredicate.ALWAYS, false, EntityLoot::matchSlot), EntityLoot::new);

    /** @apiNote use {@link Builder#entityLoot(BooleanPredicate)} */
    @Internal
    public EntityLoot {}

    @Override
    public List<ModuleHook<?>> getDefaultHooks() {
      return DEFAULT_HOOKS;
    }

    @Override
    public RecordLoadable<EntityLoot> getLoader() {
      return LOADER;
    }

    @Override
    public int lootEnchantmentLevel(ToolStackView tool, ModifierEntry modifier, EntityLootContext context, EquipmentSlot slot, Holder<Enchantment> enchantment, int level) {
      if (this.enchantment.equals(enchantment) && condition.matches(tool, modifier) && matchSlot.test(slot == context.getLootingSlot()) && slots.contains(slot) && holder.matches(context.getEntity()) && damageSource.matches(context.getDamageSource()) && target.matches(context.getEntity())) {
        level += getLevel(modifier);
      }
      return level;
    }
  }

  /** Enchantment applying during {@link com.jaymostinkering.neo.event.enchanting.EnchantedEntityLootEvent}. */
  record ProjectileLoot(Holder<Enchantment> enchantment, LevelingInt level, IJsonPredicate<Entity> projectile, IJsonPredicate<LivingEntity> target, IJsonPredicate<DamageSource> damageSource) implements EnchantmentModule, ProjectileEnchantmentModifierHook {
    private static final List<ModuleHook<?>> DEFAULT_HOOKS = HookProvider.<ProjectileLoot>defaultHooks(ModifierHooks.PROJECTILE_ENCHANTMENT);
    public static final RecordLoadable<ProjectileLoot> LOADER = RecordLoadable.create(ENCHANTMENT, LevelingIntModule.FIELD, EntityPredicate.LOADER.defaultField("projectile", ProjectileLoot::projectile), TARGET, DAMAGE_SOURCE, ProjectileLoot::new);

    /** @apiNote use {@link Builder#projectileLoot(IJsonPredicate)} */
    @Internal
    public ProjectileLoot {}

    @Override
    public List<ModuleHook<?>> getDefaultHooks() {
      return DEFAULT_HOOKS;
    }

    @Override
    public RecordLoadable<ProjectileLoot> getLoader() {
      return LOADER;
    }

    @Override
    public ModifierCondition<ToolStackView> condition() {
      return ModifierCondition.ANY_TOOL;
    }

    @Override
    public int projectileEnchantmentLevel(Projectile projectile, ModifierEntries modifiers, ModifierEntry modifier, LivingEntity target, DamageSource damageSource, Holder<Enchantment> enchantment, int level) {
      if (this.enchantment.equals(enchantment) && this.projectile.matches(projectile) && this.target.matches(target) && this.damageSource.matches(damageSource)) {
        level += getLevel(modifier);
      }
      return level;
    }
  }
}
