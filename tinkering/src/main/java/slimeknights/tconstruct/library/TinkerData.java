package slimeknights.tconstruct.library;

import com.google.common.collect.HashMultiset;
import com.google.common.collect.Multiset;
import com.mojang.serialization.Codec;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.ints.IntImmutableList;
import it.unimi.dsi.fastutil.ints.IntList;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.TextColor;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.util.Unit;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.equipment.trim.ArmorTrim;
import net.minecraft.world.item.component.ItemContainerContents;
import com.jaymostinkering.neo.bus.IEventBus;
import com.jaymostinkering.neo.fml.event.lifecycle.FMLCommonSetupEvent;
import com.jaymostinkering.neo.attachment.AttachmentType;
import com.jaymostinkering.neo.fluids.FluidStack;
import org.jetbrains.annotations.ApiStatus.Internal;
import slimeknights.mantle.network.codec.MantleStreamCodecs;
import slimeknights.mantle.registration.deferred.AttachmentTypeDeferredRegister;
import slimeknights.mantle.registration.deferred.DataComponentTypeDeferredRegister;
import slimeknights.mantle.registration.holder.DeferredAttachment;
import slimeknights.mantle.registration.holder.DeferredDataComponent;
import slimeknights.tconstruct.TConstruct;
import slimeknights.tconstruct.library.fluid.item.FluidComponents;
import slimeknights.tconstruct.library.fluid.item.SimpleFluidContent;
import slimeknights.tconstruct.library.json.AttachmentTypeLoadable;
import slimeknights.tconstruct.library.materials.MaterialVariant;
import slimeknights.tconstruct.library.modifiers.ModifierHolder;
import slimeknights.tconstruct.library.modifiers.ModifierId;
import slimeknights.tconstruct.library.modifiers.data.FloatMultiplier;
import slimeknights.tconstruct.library.modifiers.data.ModifierMaxLevel;
import slimeknights.tconstruct.library.modifiers.hook.interaction.GeneralInteractionModifierHook;
import slimeknights.tconstruct.library.modifiers.modules.combat.ConditionalPowerModule;
import slimeknights.tconstruct.library.modifiers.modules.technical.SlotInChargeModule;
import slimeknights.tconstruct.library.recipe.modifiers.adding.variant.SwappableString;
import slimeknights.tconstruct.library.recipe.worktable.ModifierSetWorktableRecipe;
import slimeknights.tconstruct.library.tools.SlotType;
import slimeknights.tconstruct.library.tools.component.ModifierEntries;
import slimeknights.tconstruct.library.tools.component.ModifierSlots;
import slimeknights.tconstruct.library.tools.component.ResourceMap;
import slimeknights.tconstruct.library.tools.component.SetComponent;
import slimeknights.tconstruct.library.tools.component.SimpleItemContent;
import slimeknights.tconstruct.library.tools.component.StatMultipliers;
import slimeknights.tconstruct.library.tools.component.StatValues;
import slimeknights.tconstruct.library.tools.component.ToolMaterials;
import slimeknights.tconstruct.library.tools.item.ranged.ModifiableBowItem.BallistaFilter;
import slimeknights.tconstruct.library.tools.stack.ToolStack;
import slimeknights.tconstruct.tools.logic.InteractionHandler;
import slimeknights.tconstruct.tools.modules.armor.GoldenAttributeModule;
import slimeknights.tconstruct.tools.modules.durability.OverburnModule;
import slimeknights.tconstruct.tools.modules.ranged.bow.BulkQuiverModule;
import slimeknights.tconstruct.tools.modules.ranged.bow.TrickQuiverModule;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/** Handles registration of data components and data attachments added by Tinkers. */
public class TinkerData {
  private TinkerData() {}

  private static final DataComponentTypeDeferredRegister DATA_COMPONENTS = new DataComponentTypeDeferredRegister(Registries.DATA_COMPONENT_TYPE, TConstruct.MOD_ID);
  private static final AttachmentTypeDeferredRegister ATTACHMENTS = new AttachmentTypeDeferredRegister(TConstruct.MOD_ID);

  @Internal
  public static void register(IEventBus bus) {
    DATA_COMPONENTS.register(bus);
    ATTACHMENTS.register(bus);
    bus.addListener(FMLCommonSetupEvent.class, TinkerData::commonSetup);
  }

  /** Stores the last slot used to attack, to ensure looting runs from the proper slot. See {@link slimeknights.tconstruct.library.tools.helper.ModifierUtil#getLootingSlot(LivingEntity)} to access. */
  @Internal
  public static final DeferredAttachment<EquipmentSlot> LOOTING_SLOT = ATTACHMENTS.registerType("looting_slot", () -> AttachmentType.builder(e -> EquipmentSlot.MAINHAND));
  /** Stores the position for returning to warp to */
  @Internal
  public static final DeferredAttachment<GlobalPos> RETURNING_TARGET = ATTACHMENTS.registerType("returning_target", () -> AttachmentType.<GlobalPos>builder(e -> {
    throw new UnsupportedOperationException("Returning target does not support #getData. Use #getExistingDataOrNull");
  }).serialize(GlobalPos.CODEC).sync(GlobalPos.STREAM_CODEC));

  // armor data
  /** Caches of max levels for modifiers. Not persistent, updated using {@link slimeknights.tconstruct.library.modifiers.hook.armor.EquipmentChangeModifierHook}. */
  public static final DeferredAttachment<Map<Identifier,ModifierMaxLevel>> MODIFIER_MAX_LEVEL = ATTACHMENTS.registerType("modifier_max_level", () -> AttachmentType.builder(e -> new HashMap<>()));
  /** Cache of max levels combined with a slot to handle running modifier hook for all equipment slot. See {@link SlotInChargeModule}. */
  @Internal
  public static final DeferredAttachment<Map<Identifier,SlotInChargeModule.SlotInCharge>> SLOT_IN_CHARGE = ATTACHMENTS.registerType("slot_in_charge", () -> AttachmentType.builder(e -> new HashMap<>()));
  /** Cache of last seen gold amount across the entire armor set. Used to update gold values in {@link GoldenAttributeModule}. */
  @Internal
  public static final DeferredAttachment<Map<ModifierId,GoldenAttributeModule.TotalGold>> TOTAL_GOLD = ATTACHMENTS.registerType("total_gold", () -> AttachmentType.builder(e -> new HashMap<>()));
  /** Current mob effects with immunity from {@link slimeknights.tconstruct.library.modifiers.modules.armor.EffectImmunityModule}. Count in set determines max level to cancel. */
  public static final DeferredAttachment<Multiset<Holder<MobEffect>>> EFFECT_IMMUNITY = ATTACHMENTS.registerType("effect_immunity", () -> AttachmentType.builder(e -> HashMultiset.create()));
  /** Mob type disguise from {@link slimeknights.tconstruct.library.modifiers.modules.armor.MobDisguiseModule}. Count in set determines visibility distance multiplier. */
  public static final DeferredAttachment<Multiset<EntityType<?>>> DISGUISES = ATTACHMENTS.registerType("disguises", () -> AttachmentType.builder(e -> HashMultiset.create()));
  /** Data stored from {@link InteractionHandler} to track when interactions stated and which slots are interacting for the sake of times during the stop interact hook. */
  @Internal
  public static final DeferredAttachment<Map<EquipmentSlot,InteractionHandler.ArmorInteractData>> ARMOR_INTERACTION = ATTACHMENTS.registerType("armor_interaction", () -> AttachmentType.builder(e -> new EnumMap<>(EquipmentSlot.class)));

  // modifier levels
  /** If 1 or more, causes the offhand to show even when empty. Each source that wishes the offhand to show should add 1 to this. See {@link slimeknights.tconstruct.library.modifiers.modules.behavior.ShowOffhandModule}. */
  public static final DeferredAttachment<Integer> SHOW_EMPTY_OFFHAND = ATTACHMENTS.registerType("show_empty_offhand", () -> AttachmentType.builder(e -> 0));
  /** Level of knockback angle reduction. Used by crystalstrike as a downside for its armor trait. */
  @Internal
  public static final DeferredAttachment<Integer> KNOCKBACK_ANGLE_RESTRICTION = ATTACHMENTS.registerType("knockback_angle_restriction", () -> AttachmentType.builder(e -> 0));
  /** If 1 or more, causes the entire hotbar to be soulbound. Used by the same name modifier. */
  @Internal
  public static final DeferredAttachment<Integer> SOUL_BELT = ATTACHMENTS.registerType("soul_belt", () -> AttachmentType.builder(e -> 0));
  /** Level of magnet to apply on entity tick. Used by the same name modifier. */
  @Internal
  public static final DeferredAttachment<Integer> MAGNET = ATTACHMENTS.registerType("magnet", () -> AttachmentType.builder(e -> 0));


  // tool data
  /** Timestamp stored from {@link InteractionHandler} to prevent multiple block interactions from happening in the same tick. */
  @Internal
  public static final DeferredAttachment<Integer> LAST_LEFT_CLICK_TICK = ATTACHMENTS.registerType("last_left_click_tick", () -> AttachmentType.builder(e -> 0));
  /** Last hit face from the block break event. Access through {@link slimeknights.tconstruct.library.utils.BlockSideHitListener}. */
  @Internal
  public static final DeferredAttachment<Direction> LAST_HIT_FACE = ATTACHMENTS.registerType("last_hit_face", () -> AttachmentType.builder(e -> Direction.UP));
  /** Last XP from the block break event. Access through {@link slimeknights.tconstruct.library.utils.BlockSideHitListener}. */
  @Internal
  public static final DeferredAttachment<Integer> LAST_BLOCK_XP = ATTACHMENTS.registerType("last_block_xp", () -> AttachmentType.builder(e -> 0));


  /** Multiplier for FOV clientside. See {@link slimeknights.tconstruct.tools.modules.FovModule} */
  public static final DeferredAttachment<FloatMultiplier> FOV_MODIFIER = ATTACHMENTS.registerType("fov_modifier", () -> AttachmentType.builder(e -> new FloatMultiplier()));
  /** FOV modifier that only applies when not disabled in the settings menu */
  public static final DeferredAttachment<FloatMultiplier> SCALED_FOV_MODIFIER = ATTACHMENTS.registerType("scaled_fov_modifier", () -> AttachmentType.builder(e -> new FloatMultiplier()));
  /** Stores the current minimap from {@link slimeknights.tconstruct.tools.modules.armor.MinimapModule} on a player for quick access in the renderer. */
  @Internal
  public static final DeferredAttachment<ItemStack> CURRENT_MINIMAP = ATTACHMENTS.registerType("current_minimap", () -> AttachmentType.builder(e -> ItemStack.EMPTY));
  /** Used in {@link slimeknights.tconstruct.tools.logic.DoubleJumpHandler} to keep track of how many times the player jumped in midair. */
  @Internal
  public static final DeferredAttachment<Integer> JUMPS = ATTACHMENTS.registerType("jumps", () -> AttachmentType.builder(e -> 0).serialize(ExtraCodecs.NON_NEGATIVE_INT).sync(ByteBufCodecs.VAR_INT));

  // projectile data
  /** Stores modifiers on a projectile. Will contain a combination of the launcher and projectile modifiers. For example, modifiable bows and modifiable arrows will combine. */
  public static final DeferredAttachment<ModifierEntries> PROJECTILE_MODIFIERS = ATTACHMENTS.registerType("projectile_modifiers", () -> AttachmentType.builder(e -> ModifierEntries.EMPTY).serialize(ModifierEntries.CODEC).sync(ModifierEntries.STREAM_CODEC));
  /** Stores the current potion on a projectile, typically from arrows. Mirrors {@link DataComponents#POTION_CONTENTS} */
  public static final DeferredAttachment<PotionContents> PROJECTILE_POTION = ATTACHMENTS.registerType("projectile_potion", () -> AttachmentType.builder(e -> PotionContents.EMPTY).serialize(PotionContents.CODEC).sync(PotionContents.STREAM_CODEC));
  /** Stores the current fluid on a projectile as added by modifiers, used in {@link slimeknights.tconstruct.tools.modules.ranged.ammo.SmashingModule}. Note {@link slimeknights.tconstruct.fluids.entity.FluidEffectProjectile} uses its own internal field instead */
  public static final DeferredAttachment<FluidStack> PROJECTILE_FLUID = ATTACHMENTS.registerType("projectile_fluid", () -> AttachmentType.builder(e -> FluidStack.EMPTY).serialize(FluidStack.OPTIONAL_CODEC).sync(FluidStack.OPTIONAL_STREAM_CODEC));
  /** Used in {@link ConditionalPowerModule} to store the power multiplier from the ammo stack. */
  public static final DeferredAttachment<Float> AMMO_POWER_MULTIPLIER = ATTACHMENTS.registerType("ammo_power_multiplier", () -> AttachmentType.builder(e -> 1f).serialize(Codec.FLOAT).sync(ByteBufCodecs.FLOAT));
  /** Used in {@link ConditionalPowerModule} to store the power multiplier from the bow stack. */
  public static final DeferredAttachment<Float> BOW_POWER_MULTIPLIER = ATTACHMENTS.registerType("bow_power_multiplier", () -> AttachmentType.builder(e -> 1f).serialize(Codec.FLOAT).sync(ByteBufCodecs.FLOAT));
  /** Used by {@link ConditionalPowerModule} to track which modifiers have already applied their power, to prevent power from increasing multiple times. */
  public static final DeferredAttachment<Set<ModifierId>> COMPUTED_POWER = ATTACHMENTS.registerType("computed_power", () -> AttachmentType.<Set<ModifierId>>builder(e -> new HashSet<>()).serialize(Codec.list(ModifierId.CODEC).xmap(HashSet::new, List::copyOf)).sync(ByteBufCodecs.collection(HashSet::new, ModifierId.STREAM_CODEC)));
  /** If true, the projectile is the main arrow launched at the crosshair rather than a mutlishot arrow. Used to condition some behaviors such as {@link slimeknights.tconstruct.tools.modifiers.EnderportingModifier} to prevent them triggering multiple times. */
  public static final DeferredAttachment<Boolean> PRIMARY_ARROW = ATTACHMENTS.registerType("primary_arrow", () -> AttachmentType.builder(e -> true).serialize(Codec.BOOL).sync(ByteBufCodecs.BOOL));
  /** Multiplier for experience on an entity death. Set on projectiles by {@link slimeknights.tconstruct.tools.modules.combat.ProjectileExperienceModule}, and copied to entities on death. */
  public static final DeferredAttachment<Float> EXPERIENCE_MULTIPLIER = ATTACHMENTS.registerType("experience_multiplier", () -> AttachmentType.builder(e -> 1f).serialize(ExtraCodecs.POSITIVE_FLOAT).sync(ByteBufCodecs.FLOAT));
  /** Used in {@link slimeknights.tconstruct.tools.modules.ranged.common.ProjectileBounceModule} to keep track of how many times a projectile has bounced so far. */
  public static final DeferredAttachment<Integer> PROJECTILE_BOUNCES = ATTACHMENTS.registerType("projectile_bounces", () -> AttachmentType.builder(e -> 0).serialize(ExtraCodecs.NON_NEGATIVE_INT).sync(ByteBufCodecs.VAR_INT));
  /** Used in {@link slimeknights.tconstruct.tools.modules.ranged.common.RestrictAngleModule} to keep track of the total level between all usages of the module. Not persisted as its only used during projectile launch. */
  @Internal
  public static final DeferredAttachment<Integer> RESTRICT_ANGLE_LEVEL = ATTACHMENTS.registerType("restrict_angle_level", () -> AttachmentType.builder(e -> 0));
  /** Used in {@link slimeknights.tconstruct.tools.modules.ranged.ammo.SmashingModule} to track if any fluid was consumed so we know to break the arrow. */
  @Internal
  public static final DeferredAttachment<Boolean> SMASHING_USED = ATTACHMENTS.registerType("smashing_used", () -> AttachmentType.builder(e -> false).serialize(Codec.BOOL).sync(ByteBufCodecs.BOOL));


  /* Storage */

  /** Stores a fluid and its components without amount. Used in {@link slimeknights.tconstruct.smeltery.item.CopperCanItem} */
  public static final DeferredDataComponent<FluidComponents> FLUID = DATA_COMPONENTS.registerPersistent("fluid", FluidComponents.CODEC, FluidComponents.STREAM_CODEC);
  /** Data component for standard fluid on an item with amount. Stored directly as a fluid stack. See {@link slimeknights.tconstruct.library.tools.capability.fluid.ToolTankHelper} for some utilities. */
  public static final DeferredDataComponent<SimpleFluidContent> TANK = DATA_COMPONENTS.registerPersistent("tank", SimpleFluidContent.CODEC, SimpleFluidContent.STREAM_CODEC);
  /** Data component for energy amount on a tool for the {@link com.jaymostinkering.neo.energy.IEnergyStorage} capability. Not used unless an addon uses those modules. */
  public static final DeferredDataComponent<Integer> ENERGY = DATA_COMPONENTS.registerPersistent("energy", ExtraCodecs.NON_NEGATIVE_INT, ByteBufCodecs.VAR_INT);


  /* Parts and modifiers */
  /** Holds a single modifier on an item. Used for modifier crystals */
  public static final DeferredDataComponent<ModifierHolder> MODIFIER = DATA_COMPONENTS.registerPersistent("modifier", ModifierHolder.CODEC, ModifierHolder.STREAM_CODEC);
  /** Holds a single material on an item. Used for tool parts and other material items */
  public static final DeferredDataComponent<MaterialVariant> MATERIAL = DATA_COMPONENTS.registerPersistent("material", MaterialVariant.CODEC, MaterialVariant.STREAM_CODEC);
  /** Holds a single slot type on an item. Used for the creative slot item */
  public static final DeferredDataComponent<SlotType> SLOT = DATA_COMPONENTS.registerPersistent("modifier_slot", SlotType.CODEC, SlotType.STREAM_CODEC);
  /** Holds a string variant. Used by {@link slimeknights.tconstruct.tools.item.CrystalshotItem} for the texture variants. */
  public static final DeferredDataComponent<String> VARIANT = DATA_COMPONENTS.registerPersistent("variant", ExtraCodecs.NON_EMPTY_STRING, ByteBufCodecs.STRING_UTF8);

  /** Marker for tools and tool parts to indicate they are for display. Reduces the amount of data in the tooltip related to materials, which are likely render materials. */
  public static final DeferredDataComponent<Unit> DISPLAY = DATA_COMPONENTS.registerUnit("display");

  /* Tool */
  /** Marker used by {@link slimeknights.tconstruct.library.tools.stack.ToolStack} to indicate the tool is actively rebuilding. Suppresses some behaviors such as component verification. */
  @Internal
  public static final DeferredDataComponent<Unit> TOOL_REBUILDING = DATA_COMPONENTS.registerTransient("tool_rebuilding", MantleStreamCodecs.UNIT);
  /** If true, the tool is currently broken and should not perform any actions that require durability. */
  public static final DeferredDataComponent<Unit> BROKEN = DATA_COMPONENTS.registerUnit("broken");
  /** Holds a single material on an item. Used for tool parts and other material items */
  public static final DeferredDataComponent<ToolMaterials> MATERIALS = DATA_COMPONENTS.registerPersistent("materials", ToolMaterials.CODEC, ToolMaterials.STREAM_CODEC);

  // modifier lists
  /** Holds the list of modifiers from recipes, such as upgrades or abilities */
  public static final DeferredDataComponent<ModifierEntries> CRAFTED_MODIFIERS = DATA_COMPONENTS.registerPersistent("crafted_modifiers", ModifierEntries.CODEC, ModifierEntries.STREAM_CODEC);
  /** Holds the combined list of modifiers, including {@link #CRAFTED_MODIFIERS} and traits, sorted by priority. */
  public static final DeferredDataComponent<ModifierEntries> ALL_MODIFIERS = DATA_COMPONENTS.registerPersistent("all_modifiers", ModifierEntries.CODEC, ModifierEntries.STREAM_CODEC);

  // stats
  /** Holds a cache of the current stats for the tool */
  public static final DeferredDataComponent<StatValues> TOOL_STATS = DATA_COMPONENTS.registerPersistent("tool_stats", StatValues.CODEC, StatValues.STREAM_CODEC);
  /** Holds a cache of stat multipliers on the tool */
  public static final DeferredDataComponent<StatMultipliers> STAT_MULTIPLIERS = DATA_COMPONENTS.registerPersistent("stats_multipliers", StatMultipliers.CODEC, StatMultipliers.STREAM_CODEC);

  // slots
  /** Modifier slots on a tool from the tool or modifier data. Will be refreshed whenever modifiers rebuild. Will typically be positive. */
  public static final DeferredDataComponent<ModifierSlots> VOLATILE_SLOTS = DATA_COMPONENTS.registerPersistent("volatile_slots", ModifierSlots.CODEC, ModifierSlots.STREAM_CODEC);
  /** Modifier slots on the tool due to recipes or cheats. Will typically be negative. */
  public static final DeferredDataComponent<ModifierSlots> PERSISTENT_SLOTS = DATA_COMPONENTS.registerPersistent("persistent_slots", ModifierSlots.CODEC, ModifierSlots.STREAM_CODEC);

  // tool usage
  /** Modifier actively being used on the tool, as set in {@link GeneralInteractionModifierHook}. */
  public static final DeferredDataComponent<ModifierId> ACTIVE_MODIFIER = DATA_COMPONENTS.registerPersistent("active_modifier", ModifierId.CODEC, ModifierId.STREAM_CODEC);
  /** Cached draw time for an item actively being used in ticks. Used by {@link slimeknights.tconstruct.library.tools.item.ranged.ModifiableLauncherItem} and {@link GeneralInteractionModifierHook} */
  public static final DeferredDataComponent<Integer> DRAWTIME = DATA_COMPONENTS.registerPersistent("drawtime", ExtraCodecs.NON_NEGATIVE_INT, ByteBufCodecs.VAR_INT);
  /** Current ammo stack in a crossbow. Size determines how many to fire. */
  public static final DeferredDataComponent<SimpleItemContent> CROSSBOW_AMMO = DATA_COMPONENTS.registerPersistent("crossbow_ammo", SimpleItemContent.CODEC, SimpleItemContent.STREAM_CODEC);
  /** Ammo stored while drawing back a bow or crossbow. May be set but empty to indicate we are drawing but are not visually displaying the ammo. */
  public static final DeferredDataComponent<SimpleItemContent> DRAWBACK_AMMO = DATA_COMPONENTS.registerPersistent("drawback_ammo", SimpleItemContent.CODEC, SimpleItemContent.STREAM_CODEC);
  /** Index on the tool that stores the material for the fishing hook. Used by {@link slimeknights.tconstruct.tools.modules.interaction.FishingModule} to set the material for the renderer. */
  public static final DeferredDataComponent<Integer> HOOK_MATERIAL = DATA_COMPONENTS.registerPersistent("hook_material", ExtraCodecs.NON_NEGATIVE_INT, ByteBufCodecs.VAR_INT);

  /* Modifier data */
  // volatile data
  /** Set of resource locations used for various behavior flags. See {@link slimeknights.tconstruct.library.tools.component.VolatileFlags} */
  public static final DeferredDataComponent<SetComponent<Identifier>> VOLATILE_FLAGS = DATA_COMPONENTS.registerPersistent("volatile_flags", SetComponent.codec(Identifier.CODEC), SetComponent.streamCodec(Identifier.STREAM_CODEC));
  /** Map of resource location to volatile integer. Used in place of modifier levels for some hardcoded interactions. See {@link slimeknights.tconstruct.library.tools.component.VolatileIntegers} */
  public static final DeferredDataComponent<ResourceMap<Integer>> VOLATILE_INTEGER = DATA_COMPONENTS.registerPersistent("volatile_integer", ResourceMap.codec(Codec.INT), ResourceMap.streamCodec(ByteBufCodecs.VAR_INT));
  /** Marker used by {@link slimeknights.tconstruct.library.modifiers.hook.mining.BlockHarvestModifierHook} to mark that we are actively harvesting blocks for the sake of hooks such as enchanting. */
  public static final DeferredDataComponent<Unit> TOOL_HARVESTING = DATA_COMPONENTS.registerTransient("tool_harvesting", MantleStreamCodecs.UNIT);

  // persistent data
  /** Map of modifier ID to variant string. Used for crystalshot variants. */
  public static final DeferredDataComponent<ResourceMap<String>> MODIFIER_STRING = DATA_COMPONENTS.registerPersistent("modifier_string", ResourceMap.codec(SwappableString.VALID_CODEC), ResourceMap.streamCodec(ByteBufCodecs.STRING_UTF8));
  /** Map of modifier ID to {@link MaterialVariant}. Used for embellishments. */
  public static final DeferredDataComponent<ResourceMap<MaterialVariant>> MODIFIER_MATERIAL = DATA_COMPONENTS.registerPersistent("modifier_material", ResourceMap.codec(MaterialVariant.CODEC), ResourceMap.streamCodec(MaterialVariant.STREAM_CODEC));
  /** Map of modifier ID to slot type. Used for rebalanced. */
  public static final DeferredDataComponent<ResourceMap<SlotType>> MODIFIER_SLOT_TYPE = DATA_COMPONENTS.registerPersistent("modifier_slot_type", ResourceMap.codec(SlotType.CODEC), ResourceMap.streamCodec(SlotType.STREAM_CODEC));
  /** Map of modifier ID to capacity bar values. Used on modifiers such as stoneshield to store current amount. */
  public static final DeferredDataComponent<ResourceMap<Integer>> MODIFIER_CAPACITY = DATA_COMPONENTS.registerPersistent("modifier_capacity", ResourceMap.codec(ExtraCodecs.NON_NEGATIVE_INT), ResourceMap.streamCodec(ByteBufCodecs.VAR_INT));
  /** Map of modifier ID to inventory slots. Used in {@link slimeknights.tconstruct.library.tools.capability.inventory.InventoryModule}. */
  public static final DeferredDataComponent<ResourceMap<ItemContainerContents>> MODIFIER_INVENTORY = DATA_COMPONENTS.registerPersistent("modifier_inventory", ResourceMap.codec(ItemContainerContents.CODEC), ResourceMap.streamCodec(ItemContainerContents.STREAM_CODEC));
  /** Map of modifier ID to integer lists for cooking times. This may change frequently, so advised to use a different data component for infrequently changing lists. Used in {@link slimeknights.tconstruct.tools.modules.SmeltingModule} notably. */
  public static final DeferredDataComponent<ResourceMap<IntList>> INVENTORY_TIMES = DATA_COMPONENTS.registerPersistent("inventory_times",
    ResourceMap.codec(Codec.INT_STREAM.xmap(IntImmutableList::toList, IntList::intStream)),
    ResourceMap.streamCodec(ByteBufCodecs.collection(i -> (IntList) new IntArrayList(i), ByteBufCodecs.VAR_INT, 256).map(IntImmutableList::new, Function.identity())));

  // transient data
  /** Set of resource locations used for temporary behavior flags in some modifiers. Not persisted on the tool during NBT serialization. */
  public static final DeferredDataComponent<SetComponent<Identifier>> TRANSIENT_FLAGS = DATA_COMPONENTS.registerTransient("transient_flags", SetComponent.streamCodec(Identifier.STREAM_CODEC));


  // modifier sets
  /** Modifiers in this set will be hidden from {@link slimeknights.tconstruct.library.client.model.tools.ToolModel} */
  public static final DeferredDataComponent<SetComponent<ModifierId>> INVISIBLE_MODIFIERS = DATA_COMPONENTS.registerPersistent("invisible_modifiers", ModifierSetWorktableRecipe.MODIFIER_SET_CODEC, ModifierSetWorktableRecipe.MODIFIER_SET_STREAM_CODEC);
  /** Modifiers in this set will use right click for interactions instead of their default left click. */
  public static final DeferredDataComponent<SetComponent<ModifierId>> INTERACT_MODIFIERS = DATA_COMPONENTS.registerPersistent("interact_modifiers", ModifierSetWorktableRecipe.MODIFIER_SET_CODEC, ModifierSetWorktableRecipe.MODIFIER_SET_STREAM_CODEC);
  /** Modifiers in this set will use left click for interactions instead of their default right click. */
  public static final DeferredDataComponent<SetComponent<ModifierId>> ATTACK_MODIFIERS = DATA_COMPONENTS.registerPersistent("attack_modifiers", ModifierSetWorktableRecipe.MODIFIER_SET_CODEC, ModifierSetWorktableRecipe.MODIFIER_SET_STREAM_CODEC);

  // modifier specific data
  /** Marker used by {@link slimeknights.tconstruct.library.modifiers.modules.behavior.InfinityModule} to inform bows that the ammo stack is infinite. */
  @Internal
  public static final DeferredDataComponent<Unit> INFINITY = DATA_COMPONENTS.registerTransient("infinity", MantleStreamCodecs.UNIT);
  /** Marker used by {@link slimeknights.tconstruct.tools.modules.interaction.sling.SlingKnockbackModule} to mark that the melee attack is from the module */
  public static final DeferredDataComponent<Unit> SLING_KNOCKBACK = DATA_COMPONENTS.registerTransient("sling_knockback", MantleStreamCodecs.UNIT);
  /** Last fluid level for {@link slimeknights.tconstruct.tools.modules.ranged.ammo.SmashingModule} to prevent fluid dupes. */
  @Internal
  public static final DeferredDataComponent<Float> SMASHING_VALIDATION = DATA_COMPONENTS.registerPersistent("smashing_validation", ExtraCodecs.POSITIVE_FLOAT, ByteBufCodecs.FLOAT);
 /** Keeps track of the source of ammo for ballista. */
 @Internal
  public static final DeferredDataComponent<BallistaFilter> BALLISTA_FILTER = DATA_COMPONENTS.registerPersistent("ballista_filter", BallistaFilter.CODEC, BallistaFilter.STREAM_CODEC);
  /** Index of the selected slot in {@link slimeknights.tconstruct.tools.modules.armor.SleevesModule}. If unset, represents 0. If set to the max slot count, means disabled. */
  @Internal
  public static final DeferredDataComponent<Integer> SLEEVES_SLOT = DATA_COMPONENTS.registerPersistent("sleeves_slot", ExtraCodecs.NON_NEGATIVE_INT, ByteBufCodecs.VAR_INT);
  /** Index of the selected slot in {@link slimeknights.tconstruct.tools.modules.armor.MinimapModule}. If unset, represents 0. If set to the max slot count, means disabled. */
  @Internal
  public static final DeferredDataComponent<Integer> MINIMAP_SLOT = DATA_COMPONENTS.registerPersistent("minimap_slot", ExtraCodecs.NON_NEGATIVE_INT, ByteBufCodecs.VAR_INT);
  /** Index of the selected slot in {@link TrickQuiverModule}. If unset, represents 0. If set to the max slot count, means disabled. */
  @Internal
  public static final DeferredDataComponent<Integer> TRICK_QUIVER_SLOT = DATA_COMPONENTS.registerPersistent("trick_quiver_slot", ExtraCodecs.NON_NEGATIVE_INT, ByteBufCodecs.VAR_INT);
  /** Index of the last used slot in {@link BulkQuiverModule}. If unset, 0 will be used. */
  @Internal
  public static final DeferredDataComponent<Integer> BULK_QUIVER_SLOT = DATA_COMPONENTS.registerTransient("bulk_quiver_slot", ByteBufCodecs.VAR_INT);
  /** Current fuel in {@link OverburnModule} */
  @Internal
  public static final DeferredDataComponent<OverburnModule.FuelInfo> OVERBURN_FUEL = DATA_COMPONENTS.registerPersistent("overburn_fuel", OverburnModule.FuelInfo.CODEC, OverburnModule.FuelInfo.STREAM_CODEC);
  /** Time when {@link slimeknights.tconstruct.tools.modules.interaction.SpittingModule} is fully charged. */
  @Internal
  public static final DeferredDataComponent<Integer> SPITTING_TIME = DATA_COMPONENTS.registerTransient("spitting_time", ByteBufCodecs.VAR_INT);
  /** Used by {@link slimeknights.tconstruct.tools.modules.interaction.SlurpingModule} to track charging time. On armor, keeps track of the time when the module is fully charged. On held tools, presence determines whether slurping is valid when not the main modifier. */
  @Internal
  public static final DeferredDataComponent<Integer> SLURPING_TIME = DATA_COMPONENTS.registerTransient("slurping_time", ByteBufCodecs.VAR_INT);
  // cosmetic
  /** Like {@link DataComponents#DYED_COLOR}, but doesn't show in the tooltip. */
  public static final DeferredDataComponent<TextColor> DYE = DATA_COMPONENTS.registerPersistent("dye", TextColor.CODEC, ByteBufCodecs.VAR_INT.map(TextColor::fromRgb, TextColor::getValue));
  /** Same as {@link DataComponents#TRIM}, but not used by the vanilla armor model. Allows us more control over trim rendering including fallbacks. */
  @Internal
  public static final DeferredDataComponent<ArmorTrim> TRIM = DATA_COMPONENTS.registerPersistent("trim", ArmorTrim.CODEC, ArmorTrim.STREAM_CODEC);
  /** Internal component used to hide the trim pattern from tooltips in {@link slimeknights.tconstruct.tools.recipe.ArmorTrimRecipe}. */
  @Internal
  public static final DeferredDataComponent<Unit> HIDE_TRIM_PATTERN = DATA_COMPONENTS.registerTransient("hide_trim_pattern", MantleStreamCodecs.UNIT);
  // creative
  /** Modifier slots added through {@link slimeknights.tconstruct.tools.modifiers.creative.CreativeSlotModifier}. */
  @Internal
  public static final DeferredDataComponent<ModifierSlots> CREATIVE_SLOTS = DATA_COMPONENTS.registerPersistent("creative_slots", ModifierSlots.CODEC, ModifierSlots.STREAM_CODEC);
  /** Stat bonuses added through {@link slimeknights.tconstruct.tools.modifiers.creative.StatOverrideModifier}. */
  @Internal
  public static final DeferredDataComponent<StatValues> CREATIVE_STATS = DATA_COMPONENTS.registerPersistent("creative_stats", StatValues.CODEC, StatValues.STREAM_CODEC);
  /** Stat multipliers added through {@link slimeknights.tconstruct.tools.modifiers.creative.StatOverrideModifier}. */
  @Internal
  public static final DeferredDataComponent<StatMultipliers> CREATIVE_MULTIPLIERS = DATA_COMPONENTS.registerPersistent("creative_multipliers", StatMultipliers.CODEC, StatMultipliers.STREAM_CODEC);


  /** Handle any extra setup with data */
  private static void commonSetup(FMLCommonSetupEvent event) {
    // tool stack restrictions
    ToolStack.registerRestricted(DataComponents.DAMAGE);
    ToolStack.registerRestricted(
      TOOL_REBUILDING, BROKEN, MATERIALS,
      TOOL_STATS, STAT_MULTIPLIERS,
      PERSISTENT_SLOTS, VOLATILE_SLOTS, VOLATILE_FLAGS, TinkerData.VOLATILE_INTEGER,
      CRAFTED_MODIFIERS, ALL_MODIFIERS
    );
    // volatile data - these will be rebuilt, but we clear them anyway to prevent them being accessed during rebuild
    ToolStack.registerVolatile(TOOL_STATS, STAT_MULTIPLIERS, VOLATILE_SLOTS, VOLATILE_FLAGS, VOLATILE_INTEGER, ALL_MODIFIERS, HOOK_MATERIAL);
    // vanilla components - this only affects tool stacks so no harm marking it with our system
    ToolStack.registerVolatile(DataComponents.RARITY);

    // register attachments with the loadable
    AttachmentTypeLoadable.INTEGERS.register(KNOCKBACK_ANGLE_RESTRICTION.value());
    AttachmentTypeLoadable.INTEGERS.register(SOUL_BELT.value());
    AttachmentTypeLoadable.INTEGERS.register(MAGNET.value());
  }
}
