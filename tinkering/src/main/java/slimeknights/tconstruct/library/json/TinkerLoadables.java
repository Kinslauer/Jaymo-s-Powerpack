package slimeknights.tconstruct.library.json;

import net.minecraft.core.component.DataComponentExactPredicate;
import java.util.stream.Stream;
import com.jaymostinkering.neo.common.TierSortingRegistry;
import com.mojang.serialization.Codec;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.stats.StatType;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation;
import net.minecraft.world.item.equipment.ArmorType;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Instrument;
import net.minecraft.world.item.Items;
import com.jaymostinkering.neo.common.Tier;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.world.level.LightLayer;
import com.jaymostinkering.neo.common.EffectCure;
import slimeknights.mantle.client.TooltipKey;
import slimeknights.mantle.data.loadable.Loadable;
import slimeknights.mantle.data.loadable.Loadables;
import slimeknights.mantle.data.loadable.common.CodecLoadable;
import slimeknights.mantle.data.loadable.primitive.EnumLoadable;
import slimeknights.mantle.data.loadable.primitive.StringLoadable;
import slimeknights.mantle.data.loadable.registry.RegistryLoadable;
import slimeknights.tconstruct.library.materials.definition.IMaterial;
import slimeknights.tconstruct.library.materials.definition.MaterialManager;
import slimeknights.tconstruct.library.modifiers.Modifier;
import slimeknights.tconstruct.library.modifiers.ModifierManager;
import slimeknights.tconstruct.library.modifiers.hook.interaction.InteractionSource;
import slimeknights.tconstruct.library.recipe.melting.MeltingRecipeInput.OreRateType;
import slimeknights.tconstruct.library.tools.item.IModifiable;
import slimeknights.tconstruct.library.tools.part.IMaterialItem;
import slimeknights.tconstruct.library.tools.part.IToolPart;
import slimeknights.tconstruct.library.tools.stack.ToolStack;

import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;

public class TinkerLoadables {
  /* Enums */
  public static final StringLoadable<Operation> OPERATION = new EnumLoadable<>(Operation.class);
  public static final StringLoadable<EquipmentSlot> EQUIPMENT_SLOT = new EnumLoadable<>(EquipmentSlot.class);
  public static final Loadable<Set<EquipmentSlot>> EQUIPMENT_SLOT_SET = EQUIPMENT_SLOT.set();
  public static final StringLoadable<ArmorType> ARMOR_SLOT = EnumLoadable.of(ArmorType.HELMET, ArmorType.CHESTPLATE, ArmorType.LEGGINGS, ArmorType.BOOTS);
  public static final StringLoadable<LightLayer> LIGHT_LAYER = new EnumLoadable<>(LightLayer.class);
  public static final StringLoadable<InteractionSource> INTERACTION_SOURCE = new EnumLoadable<>(InteractionSource.class);
  public static final StringLoadable<OreRateType> ORE_RATE_TYPE = new EnumLoadable<>(OreRateType.class);
  public static final StringLoadable<TooltipKey> TOOLTIP_KEY = new EnumLoadable<>(TooltipKey.class);
  public static final StringLoadable<CraftingBookCategory> CRAFTING_BOOK_CATEGORY = new EnumLoadable<>(CraftingBookCategory.class);

  /* Registries */
  public static final StringLoadable<StatType<?>> STAT_TYPE = new RegistryLoadable<>(BuiltInRegistries.STAT_TYPE);
  public static final StringLoadable<Identifier> CUSTOM_STAT = new RegistryLoadable<>(BuiltInRegistries.CUSTOM_STAT);
  public static final StringLoadable<RecipeType<?>> RECIPE_TYPE = new RegistryLoadable<>(BuiltInRegistries.RECIPE_TYPE);

  /* Tag keys */
  public static final StringLoadable<TagKey<Instrument>> INSTRUMENT_TAGS = Loadables.tagKey(Registries.INSTRUMENT);
  public static final StringLoadable<TagKey<Modifier>> MODIFIER_TAGS = Loadables.tagKey(ModifierManager.REGISTRY_KEY);
  public static final StringLoadable<TagKey<IMaterial>> MATERIAL_TAGS = Loadables.tagKey(MaterialManager.REGISTRY_KEY);

  /* Mapped items */
  public static final StringLoadable<IMaterialItem> MATERIAL_ITEM = instance(Loadables.ITEM, IMaterialItem.class, "Expected item to be instance of IMaterialItem");
  /** Material item that maps air to {@link IMaterialItem#EMPTY} */
  public static final StringLoadable<IMaterialItem> OPTIONAL_MATERIAL_ITEM = Loadables.ITEM.mapChecked((item, error) -> {
    if (item == Items.AIR) return IMaterialItem.EMPTY;
    if (item instanceof IMaterialItem material) return material;
    throw error.create("Expected item to be instance of IMaterialItem");
  }, (item, error) -> item.asItem());
  public static final StringLoadable<IModifiable> MODIFIABLE_ITEM = instance(Loadables.ITEM, IModifiable.class, "Expected item to be instance of IModifiable");
  public static final StringLoadable<IToolPart> TOOL_PART_ITEM = instance(Loadables.ITEM, IToolPart.class, "Expected item to be instance of IToolPart");
  public static final StringLoadable<SimpleParticleType> SIMPLE_PARTICLE = instance(Loadables.PARTICLE_TYPE, SimpleParticleType.class, "Expected particle type to be instance of SimpleParticleType");
  public static final StringLoadable<BlockItem> BLOCK_ITEM = instance(Loadables.ITEM, BlockItem.class, "Expected item to be instance of BlockItem");

  /** Tier loadable from the forge tier sorting registry */
  public static final StringLoadable<Tier> TIER = Loadables.RESOURCE_LOCATION.mapChecked((id, error) -> {
    Tier tier = TierSortingRegistry.byName(id);
    if (tier != null) {
      return tier;
    }
    throw error.create("Unknown harvest tier " + id);
  }, (tier, error) -> {
    Identifier id = TierSortingRegistry.getName(tier);
    if (id != null) {
      return id;
    }
    throw error.create("Attempt to serialize unregistered tier " + tier);
  });

  /** Effect cures for potions */
  public static final StringLoadable<EffectCure> EFFECT_CURE = StringLoadable.DEFAULT.map(EffectCure::get, EffectCure::name);
  /** Enchantment lists for block breaking */
  public static final Loadable<ItemEnchantments> ENCHANTMENTS = new CodecLoadable.Registry<>(ItemEnchantments.CODEC, ItemEnchantments.STREAM_CODEC);


  /** {@link Loadables#DATA_COMPONENT_TYPE} for components that can be modified any time. That is, anything not {@link ToolStack#isDisallowed(DataComponentType)}. */
  public static final Loadable<DataComponentType<?>> ALLOWED_COMPONENT = Loadables.DATA_COMPONENT_TYPE.validate((component, error) -> {
    if (ToolStack.isDisallowed(component)) {
      throw error.create("Component " + Loadables.DATA_COMPONENT_TYPE.getString(component) + " cannot be modified directly on tools.");
    }
    return component;
  });
  /** {@link Loadables#DATA_COMPONENTS} for a tool stack direct modification such as in raw data. Validates everything is not {@link ToolStack#isDisallowed(DataComponentType)}. */
  public static final Loadable<DataComponentPatch> ALLOWED_COMPONENTS = validatedComponents(component -> !ToolStack.isDisallowed(component), "cannot be modified directly on tools.");
  /** {@link Loadables#DATA_COMPONENTS} for a tool stack volatile data. Validates everything is {@link ToolStack#isUnrestrictedVolatile(DataComponentType)}. */
  public static final Loadable<DataComponentPatch> VOLATILE_COMPONENTS = validatedComponents(ToolStack::isUnrestrictedVolatile, "cannot be set as part of volatile data.");
  /** Loadable for {@link DataComponentExactPredicate} */
  public static final Loadable<DataComponentExactPredicate> DATA_COMPONENT_PREDICATE = new CodecLoadable.Registry<>(DataComponentExactPredicate.CODEC, DataComponentExactPredicate.STREAM_CODEC);

  /** Loadble requiring the argument to be an instance of the passed class */
  @SuppressWarnings("unchecked")  // The type works when deserializing, so it works when serializing
  public static <B, T> StringLoadable<T> instance(StringLoadable<B> loadable, Class<T> typeClass, String errorMsg) {
    return loadable.mapChecked((base, error) -> {
      if (typeClass.isInstance(base)) {
        return typeClass.cast(base);
      }
      throw error.create(errorMsg);
    }, (t, error) -> (B)t);
  }

  /** Maps {@link DataComponentType} to only match if the type has the passed codec. Works by exact matches. */
  @SuppressWarnings("unchecked")
  public static <T> StringLoadable<DataComponentType<T>> componentWithCodec(Codec<T> codec, String codecName) {
    return Loadables.DATA_COMPONENT_TYPE.mapChecked((type, error) -> {
      if (type.codec() != codec) {
        throw error.create("Expected component type " + Loadables.DATA_COMPONENT_TYPE.getKey(type) + " to be registered with " + codecName + " codec: " + codec + ", was " + codec);
      }
      return (DataComponentType<T>) type;
    }, (type, error) -> type);
  }

  /** Creates a filtered {@link Loadables#DATA_COMPONENTS} */
  private static Loadable<DataComponentPatch> validatedComponents(Predicate<DataComponentType<?>> predicate, String errorMessage) {
    return Loadables.DATA_COMPONENTS.validate((components, error) -> {
      DataComponentPatch.SplitResult split = components.split();
      for (DataComponentType<?> type : Stream.concat(split.added().keySet().stream(), split.removed().stream()).toList()) {
        if (!predicate.test(type)) {
          throw error.create("Component " + Loadables.DATA_COMPONENT_TYPE.getString(type) + ' ' + errorMessage);
        }
      }
      return components;
    });
  }
}
