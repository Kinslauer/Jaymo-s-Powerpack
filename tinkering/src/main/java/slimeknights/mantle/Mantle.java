package slimeknights.mantle;

import slimeknights.mantle.recipe.helper.RecipeLookup;
import com.mojang.serialization.MapCodec;
import net.minecraft.util.Util;
import net.minecraft.core.Registry;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.entity.BlockEntityTypes;
import com.jaymostinkering.neo.bus.IEventBus;
import net.fabricmc.fabric.api.command.v2.ArgumentTypeRegistry;
import net.minecraft.world.level.block.Block;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import com.jaymostinkering.neo.fml.config.ModConfig;
import com.jaymostinkering.neo.fml.common.Subscribers;
import slimeknights.mantle.fluid.MantleFluids;
import com.jaymostinkering.neo.fml.config.ModConfig.Type;
import com.jaymostinkering.neo.fml.event.lifecycle.FMLCommonSetupEvent;
import com.jaymostinkering.neo.common.NeoForge;
import com.jaymostinkering.neo.common.conditions.ICondition;
import com.jaymostinkering.neo.event.entity.player.PlayerInteractEvent;
import com.jaymostinkering.neo.network.event.RegisterPayloadHandlersEvent;
import com.jaymostinkering.neo.registries.NeoForgeRegistries;
import slimeknights.mantle.command.MantleCommand;
import slimeknights.mantle.command.argument.ResourceOrTagKeyArgument;
import slimeknights.mantle.config.Config;
import slimeknights.mantle.data.predicate.block.BlockPredicate;
import slimeknights.mantle.data.predicate.block.BlockPropertiesPredicate;
import slimeknights.mantle.data.predicate.damage.DamageSourcePredicate;
import slimeknights.mantle.data.predicate.damage.DamageTypePredicate;
import slimeknights.mantle.data.predicate.damage.SourceAttackerPredicate;
import slimeknights.mantle.data.predicate.damage.SourceMessagePredicate;
import slimeknights.mantle.data.predicate.entity.BlockAtEntityPredicate;
import slimeknights.mantle.data.predicate.entity.EntityPredicate;
import slimeknights.mantle.data.predicate.entity.HasEnchantmentEntityPredicate;
import slimeknights.mantle.data.predicate.entity.HasMobEffectPredicate;
import slimeknights.mantle.data.predicate.entity.LivingEntityEntityPredicate;
import slimeknights.mantle.data.predicate.entity.LivingEntityPredicate;
import slimeknights.mantle.data.predicate.fluid.FluidPredicate;
import slimeknights.mantle.data.predicate.fluid.FluidTypePredicate;
import slimeknights.mantle.data.predicate.item.ItemPredicate;
import slimeknights.mantle.fluid.transfer.EmptyFluidContainerTransfer;
import slimeknights.mantle.fluid.transfer.EmptyFluidCopyDataTransfer;
import slimeknights.mantle.fluid.transfer.EmptyPotionTransfer;
import slimeknights.mantle.fluid.transfer.FillFluidContainerTransfer;
import slimeknights.mantle.fluid.transfer.FillFluidCopyDataTransfer;
import slimeknights.mantle.fluid.transfer.FluidContainerTransferManager;
import slimeknights.mantle.fluid.transfer.IFluidContainerTransfer;
import slimeknights.mantle.item.book.LecternBookItem;
import slimeknights.mantle.loot.MantleLoot;
import slimeknights.mantle.loot.injection.LootTableInjector;
import slimeknights.mantle.network.MantleNetwork;
import slimeknights.mantle.recipe.MantleRecipes;
import slimeknights.mantle.recipe.condition.TagCombinationCondition;
import slimeknights.mantle.recipe.condition.TagEmptyCondition;
import slimeknights.mantle.recipe.condition.TagFilledCondition;
import slimeknights.mantle.recipe.helper.TagPreference;
import slimeknights.mantle.registration.MantleAttributes;
import slimeknights.mantle.registration.MantleData;
import slimeknights.mantle.registration.RegistrationHelper;


/**
 * Mantle
 *
 * <p>Central mod object for Mantle. On Fabric it is built by Jaymo's Tinkering's mod initializer with the start-up bus.
 *
 * @author Sunstrike <sun@sunstrike.io>
 */
public class Mantle {
  public static final String modId = "mantle";
  public static final Logger logger = LoggerFactory.getLogger("Mantle");
  /** Namespace for common tags, used for easier migration to the future "c" standard */
  public static final String COMMON = "c";

  /* Instance of this mod, used for grabbing prototype fields */
  public static Mantle instance;

  public Mantle(IEventBus modEventBus) {
    ModConfig.register(modId, Type.CLIENT, Config.CLIENT_SPEC);
    ModConfig.register(modId, Type.COMMON, Config.COMMON_SPEC);
    ModConfig.register(modId, Type.SERVER, Config.SERVER_SPEC);

    FluidContainerTransferManager.INSTANCE.init();
    RecipeLookup.synchronizeVanillaBookRecipes();

    instance = this;
    modEventBus.addListener(FMLCommonSetupEvent.class, this::commonSetup);
    modEventBus.addListener(RegisterPayloadHandlersEvent.class, MantleNetwork::registerPackets);
    modEventBus.addListener(Mantle::registerBlockEntityBlocks);
    MantleRecipes.init(modEventBus);
    MantleLoot.init(modEventBus);
    MantleData.init(modEventBus);
    MantleAttributes.init(modEventBus);
    LootTableInjector.init(modEventBus);
    Subscribers.register(MantleEvents.class);
    Subscribers.register(MantleAttributes.class);
    Subscribers.register(MantleFluids.class);
    NeoForge.EVENT_BUS.addListener(PlayerInteractEvent.RightClickBlock.class, LecternBookItem::interactWithBlock);
    registerCodecs();
  }

  private void commonSetup(final FMLCommonSetupEvent event) {
    MantleCommand.init();
    TagPreference.init();
  }

  /** Registers Mantle's load conditions, loader entries, loot modifiers and command argument types */
  private static void registerCodecs() {
    Registry<MapCodec<? extends ICondition>> conditions = NeoForgeRegistries.CONDITION_SERIALIZERS;
    Registry.register(conditions, getResource("tag_empty"), TagEmptyCondition.CODEC);
    Registry.register(conditions, getResource("tag_filled"), TagFilledCondition.CODEC);
    Registry.register(conditions, getResource("tag_combination_filled"), TagCombinationCondition.CODEC);

    // fluid container transfer
    IFluidContainerTransfer.LOADER.register(getResource("fill_item"), FillFluidContainerTransfer.LOADER);
    IFluidContainerTransfer.LOADER.register(getResource("fill_copy_data"), FillFluidCopyDataTransfer.LOADER);
    IFluidContainerTransfer.LOADER.register(getResource("empty_item"), EmptyFluidContainerTransfer.LOADER);
    IFluidContainerTransfer.LOADER.register(getResource("empty_copy_data"), EmptyFluidCopyDataTransfer.LOADER);
    IFluidContainerTransfer.LOADER.register(getResource("empty_potion"), EmptyPotionTransfer.LOADER);

    // predicates
    {
      // block predicates
      BlockPredicate.LOADER.register(getResource("requires_tool"), BlockPredicate.REQUIRES_TOOL.getLoader());
      BlockPredicate.LOADER.register(getResource("blocks_motion"), BlockPredicate.BLOCKS_MOTION.getLoader());
      BlockPredicate.LOADER.register(getResource("can_be_replaced"), BlockPredicate.CAN_BE_REPLACED.getLoader());
      BlockPredicate.LOADER.register(getResource("block_properties"), BlockPropertiesPredicate.LOADER);

      // item predicates
      ItemPredicate.LOADER.register(getResource("has_container"), ItemPredicate.HAS_CONTAINER.getLoader());
      ItemPredicate.LOADER.register(getResource("may_have_transfer"), ItemPredicate.MAY_HAVE_TRANSFER.getLoader());

      // fluid predicates
      FluidPredicate.LOADER.register(getResource("fluid_type"), FluidTypePredicate.LOADER);
      FluidPredicate.LOADER.register(getResource("is_source"), FluidPredicate.SOURCE.getLoader());
      FluidPredicate.LOADER.register(getResource("has_bucket"), FluidPredicate.HAS_BUCKET.getLoader());
      FluidPredicate.LOADER.register(getResource("lighter_than_air"), FluidPredicate.LIGHTER_THAN_AIR.getLoader());

      // entity predicates
      // simple
      EntityPredicate.LOADER.register(getResource("fire_immune"), EntityPredicate.FIRE_IMMUNE.getLoader());
      EntityPredicate.LOADER.register(getResource("can_freeze"), EntityPredicate.CAN_FREEZE.getLoader());
      EntityPredicate.LOADER.register(getResource("on_fire"), EntityPredicate.ON_FIRE.getLoader());
      EntityPredicate.LOADER.register(getResource("is_freezing"), EntityPredicate.IS_FREEZING.getLoader());
      EntityPredicate.LOADER.register(getResource("is_in_powdered_snow"), EntityPredicate.IS_IN_POWDERED_SNOW.getLoader());
      EntityPredicate.LOADER.register(getResource("on_ground"), EntityPredicate.ON_GROUND.getLoader());
      EntityPredicate.LOADER.register(getResource("crouching"), EntityPredicate.CROUCHING.getLoader());
      EntityPredicate.LOADER.register(getResource("sprinting"), EntityPredicate.SPRINTING.getLoader());
      EntityPredicate.LOADER.register(getResource("eyes_in_water"), EntityPredicate.EYES_IN_WATER.getLoader());
      EntityPredicate.LOADER.register(getResource("feet_in_water"), EntityPredicate.FEET_IN_WATER.getLoader());
      EntityPredicate.LOADER.register(getResource("underwater"), EntityPredicate.UNDERWATER.getLoader());
      EntityPredicate.LOADER.register(getResource("raining_at"), EntityPredicate.RAINING.getLoader());
      // living simple
      LivingEntityPredicate.LOADER.register(getResource("water_sensitive"), LivingEntityPredicate.WATER_SENSITIVE.getLoader());
      LivingEntityPredicate.LOADER.register(getResource("blocking"), LivingEntityPredicate.BLOCKING.getLoader());
      LivingEntityPredicate.LOADER.register(getResource("elytra_flying"), LivingEntityPredicate.ELYTRA_FLYING.getLoader());
      // property
      EntityPredicate.LOADER.register(getResource("living"), LivingEntityEntityPredicate.LOADER);
      EntityPredicate.LOADER.register(getResource("block_at_entity"), BlockAtEntityPredicate.LOADER);
      LivingEntityPredicate.LOADER.register(getResource("has_enchantment"), HasEnchantmentEntityPredicate.LOADER);
      LivingEntityPredicate.LOADER.register(getResource("has_effect"), HasMobEffectPredicate.LOADER);

      // damage predicates
      // simple
      DamageSourcePredicate.LOADER.register(getResource("has_entity"), DamageSourcePredicate.HAS_ENTITY.getLoader());
      DamageSourcePredicate.LOADER.register(getResource("is_indirect"), DamageSourcePredicate.IS_INDIRECT.getLoader());
      DamageSourcePredicate.LOADER.register(getResource("can_protect"), DamageSourcePredicate.CAN_PROTECT.getLoader());
      // fields
      DamageSourcePredicate.LOADER.register(getResource("damage_type"), DamageTypePredicate.LOADER);
      DamageSourcePredicate.LOADER.register(getResource("message"), SourceMessagePredicate.LOADER);
      DamageSourcePredicate.LOADER.register(getResource("attacker"), SourceAttackerPredicate.LOADER);
    }

    // command arguments
    ResourceOrTagKeyArgument.Info<?> info = new ResourceOrTagKeyArgument.Info<>();
    ArgumentTypeRegistry.registerArgumentType(getResource("resource_or_tag_key"), RegistrationHelper.genericArgumentType(ResourceOrTagKeyArgument.class), info);

    MantleLoot.registerGlobalLootModifiers();
  }

  /** Lets vanilla's sign block entities accept the sign blocks registered with {@link RegistrationHelper} */
  private static void registerBlockEntityBlocks() {
    for (Block block : RegistrationHelper.buildSignBlocks()) {
      BlockEntityTypes.SIGN.addValidBlock(block);
    }
    for (Block block : RegistrationHelper.buildHangingSignBlocks()) {
      BlockEntityTypes.HANGING_SIGN.addValidBlock(block);
    }
  }

  /**
   * Gets a resource location for Mantle
   * @param name  Name
   * @return  Resource location instance
   */
  public static Identifier getResource(String name) {
    return Identifier.fromNamespaceAndPath(modId, name);
  }

  /**
   * Gets a resource location for the common namespace, which is "forge" for 1.20 and "c" for 1.21.
   * @param name  Name
   * @return  Resource location instance
   */
  public static Identifier commonResource(String name) {
    return Identifier.fromNamespaceAndPath(COMMON, name);
  }

  /**
   * Makes a translation key for the given name
   * @param base  Base name, such as "block" or "gui"
   * @param name  Object name
   * @return  Translation key
   */
  public static String makeDescriptionId(String base, String name) {
    return Util.makeDescriptionId(base, getResource(name));
  }

  /**
   * Makes a translation text component for the given name
   * @param base  Base name, such as "block" or "gui"
   * @param name  Object name
   * @return  Translation key
   */
  public static MutableComponent makeComponent(String base, String name) {
    return Component.translatable(makeDescriptionId(base, name));
  }

  /**
   * Makes a translation text component for the given name
   * @param base  Base name, such as "block" or "gui"
   * @param name  Object name
   * @param args  Additional arguments to format strings
   * @return  Translation key
   */
  public static MutableComponent makeComponent(String base, String name, Object... args) {
    return Component.translatable(makeDescriptionId(base, name), args);
  }
}
