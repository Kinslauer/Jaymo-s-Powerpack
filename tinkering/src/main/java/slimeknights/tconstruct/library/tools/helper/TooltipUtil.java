package slimeknights.tconstruct.library.tools.helper;

import java.util.ArrayList;
import java.util.function.Consumer;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.world.item.enchantment.Enchantment;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import java.util.Optional;
import com.jaymostinkering.neo.common.extensions.IItemExtension;
import net.minecraft.core.Holder;
import com.google.common.collect.Multimap;
import net.minecraft.ChatFormatting;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import com.jaymostinkering.neo.common.ItemAbilities;
import slimeknights.mantle.client.SafeClientAccess;
import slimeknights.mantle.client.TooltipKey;
import slimeknights.tconstruct.TConstruct;
import slimeknights.tconstruct.common.TinkerTags;
import slimeknights.tconstruct.common.config.Config;
import slimeknights.tconstruct.library.TinkerData;
import slimeknights.tconstruct.library.client.materials.MaterialTooltipCache;
import slimeknights.tconstruct.library.materials.MaterialVariant;
import slimeknights.tconstruct.library.materials.stats.IMaterialStats;
import slimeknights.tconstruct.library.materials.stats.MaterialStatsId;
import slimeknights.tconstruct.library.modifiers.ModifierEntry;
import slimeknights.tconstruct.library.modifiers.ModifierHooks;
import slimeknights.tconstruct.library.modifiers.hook.interaction.EntityInteractionModifierHook;
import slimeknights.tconstruct.library.modifiers.util.ModifierTooltip;
import slimeknights.tconstruct.library.tools.component.ToolMaterials;
import slimeknights.tconstruct.library.tools.definition.ToolDefinition;
import slimeknights.tconstruct.library.tools.definition.module.ToolHooks;
import slimeknights.tconstruct.library.tools.definition.module.material.ToolMaterialHook;
import slimeknights.tconstruct.library.tools.definition.module.material.ToolPartsHook;
import slimeknights.tconstruct.library.tools.item.IModifiable;
import slimeknights.tconstruct.library.tools.item.IModifiableDisplay;
import slimeknights.tconstruct.library.tools.item.ITinkerStationDisplay;
import slimeknights.tconstruct.library.tools.part.IToolPart;
import slimeknights.tconstruct.library.tools.stack.ToolStack;
import slimeknights.tconstruct.library.tools.stack.ToolStackView;
import slimeknights.tconstruct.library.tools.stat.ToolStats;
import slimeknights.tconstruct.library.utils.Util;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Set;
import java.util.Map.Entry;
import java.util.UUID;
import java.util.function.BiPredicate;

/** Helper functions for adding tooltips to tools */
public class TooltipUtil {
  /** Translation key for the tool name format string */
  public static final String KEY_FORMAT = TConstruct.makeTranslationKey("item", "tool.format");
  /** Format for a name ID pair */
  public static final String KEY_ID_FORMAT = TConstruct.makeTranslationKey("item", "tool.id_format");

  /** Function to show all attributes in the tooltip */
  public static final BiPredicate<Holder<Attribute>, Operation> SHOW_ALL_ATTRIBUTES = (att, op) -> true;
  /** Function to show all attributes in the tooltip */
  public static final BiPredicate<Holder<Attribute>, Operation> SHOW_MELEE_ATTRIBUTES = (att, op) -> op != Operation.ADD_VALUE || (att != Attributes.ATTACK_DAMAGE && att != Attributes.ATTACK_SPEED && att != Attributes.ARMOR && att != Attributes.ARMOR_TOUGHNESS && att != Attributes.KNOCKBACK_RESISTANCE);
  /** Function to show all attributes in the tooltip */
  public static final BiPredicate<Holder<Attribute>, Operation> SHOW_ARMOR_ATTRIBUTES = (att, op) -> op != Operation.ADD_VALUE || (att != Attributes.ARMOR && att != Attributes.ARMOR_TOUGHNESS && att != Attributes.KNOCKBACK_RESISTANCE);

  /** Tooltip parts hidden when not holding control or shift */
  private static final Set<DataComponentType<?>> DEFAULT_HIDDEN = Set.of(DataComponents.ENCHANTMENTS);
  /** Tooltip parts hidden when holding control or shift */
  private static final Set<DataComponentType<?>> MODIFIER_HIDDEN = Set.of(DataComponents.ENCHANTMENTS, DataComponents.ATTRIBUTE_MODIFIERS);

  private TooltipUtil() {}

  /** Tooltip telling the player to hold shift for more info */
  public static final Component TOOLTIP_HOLD_SHIFT = TConstruct.makeTranslation("tooltip", "hold_shift", TConstruct.makeTranslation("key", "shift").withStyle(ChatFormatting.YELLOW, ChatFormatting.ITALIC));
  /** Tooltip telling the player to hold control for part info */
  public static final Component TOOLTIP_HOLD_CTRL = TConstruct.makeTranslation("tooltip", "hold_ctrl", TConstruct.makeTranslation("key", "ctrl").withStyle(ChatFormatting.AQUA, ChatFormatting.ITALIC));
  /** Tooltip for when tool data is missing */
  private static final Component NO_DATA = TConstruct.makeTranslation("tooltip", "missing_data").withStyle(ChatFormatting.GRAY);
  /** Tooltip for when a tool is uninitialized */
  private static final Component UNINITIALIZED = TConstruct.makeTranslation("tooltip", "uninitialized").withStyle(ChatFormatting.GRAY);
  /** Extra tooltip for multipart tools with no materials */
  private static final Component RANDOM_MATERIALS = TConstruct.makeTranslation("tooltip", "random_materials").withStyle(ChatFormatting.GRAY);

  /**
   * If true, this stack was created for display, so some of the tooltip is suppressed
   * @param stack  Stack to check
   * @return  True if marked display
   */
  public static boolean isDisplay(ItemStack stack) {
    return stack.has(TinkerData.DISPLAY);
  }

  /** Sets the tool name in a way that will not be italic */
  public static void setDisplayName(ItemStack tool, String name) {
    // the item name component is the name without italics, the tool only reads it back when the stack itself sets it
    if (name.isEmpty()) {
      tool.remove(DataComponents.ITEM_NAME);
    } else {
      tool.set(DataComponents.ITEM_NAME, Component.literal(name));
    }
  }

  /** Gets the display name from the given tool */
  public static String getDisplayName(ItemStack tool) {
    Component name = tool.getComponentsPatch().split().added().get(DataComponents.ITEM_NAME);
    if (name != null) {
      return name.getString();
    }
    return "";
  }

  /** Replaces the world argument with the local player */
  public static void addInformation(IModifiableDisplay item, ItemStack stack, @Nullable Level world, Consumer<Component> tooltip, TooltipKey tooltipKey, TooltipFlag tooltipFlag) {
    List<Component> lines = new ArrayList<>();
    addInformation(item, stack, world, lines, tooltipKey, tooltipFlag);
    lines.forEach(tooltip);
  }

  /** Same as the consumer version, for callers that build a list */
  public static void addInformation(IModifiableDisplay item, ItemStack stack, @Nullable Level world, List<Component> tooltip, TooltipKey tooltipKey, TooltipFlag tooltipFlag) {
    Player player = world == null ? null : SafeClientAccess.getPlayer();
    TooltipUtil.addInformation(item, stack, player, tooltip, tooltipKey, tooltipFlag);
  }

  /**
   * Full logic for adding tooltip information, other than attributes
   */
  public static void addInformation(IModifiableDisplay item, ItemStack stack, @Nullable Player player, List<Component> tooltip, TooltipKey tooltipKey, TooltipFlag tooltipFlag) {
    // if the display tag is set, just show modifiers
    ToolDefinition definition = item.getToolDefinition();
    if (isDisplay(stack)) {
      ToolStack tool = ToolStack.from(stack);
      addModifierNames(stack, tool, player, tooltip, tooltipFlag);
      // No definition?
    } else if (!definition.isDataLoaded()) {
      tooltip.add(NO_DATA);

      // if not initialized, show no data tooltip on non-standard items
    } else if (!ToolStack.isInitialized(stack)) {
      tooltip.add(UNINITIALIZED);
      if (definition.hasMaterials() && !stack.has(TinkerData.MATERIALS)) {
        tooltip.add(RANDOM_MATERIALS);
      }
    } else {
      switch (tooltipKey) {
        case SHIFT:
          item.getStatInformation(ToolStack.from(stack), player, tooltip, tooltipKey, tooltipFlag);
          break;
        case CONTROL:
          if (definition.hasMaterials()) {
            getComponents(item, stack, tooltip, tooltipFlag);
            break;
          }
          // intentional fallthrough
        default:
          ToolStack tool = ToolStack.from(stack);
          getDefaultInfo(stack, tool, player, tooltip, tooltipFlag);
          break;
      }
    }
  }

  /**
   * Adds modifier names to the tooltip
   * @param stack      Stack instance. If empty, skips adding enchantment names
   * @param tool       Tool instance
   * @param player     Player holding the tool
   * @param tooltips   Tooltip list
   * @param flag       Tooltip flag
   */
  public static void addModifierNames(ItemStack stack, ToolStackView tool, @Nullable Player player, List<Component> tooltips, TooltipFlag flag) {
    RegistryAccess access = player == null ? null : player.level().registryAccess();
    for (ModifierEntry entry : tool.getModifierList()) {
      if (entry.getModifier().shouldDisplay(ModifierTooltip.TOOL)) {
        Component name = entry.getModifier().getDisplayName(tool, entry, access);
        if (flag.isAdvanced() && Config.CLIENT.modifiersIDsInAdvancedTooltips.get()) {
          tooltips.add(Component.translatable(KEY_ID_FORMAT, name, Component.literal(entry.id().toString())).withStyle(ChatFormatting.DARK_GRAY));
        } else {
          tooltips.add(name);
        }
      }
    }
    if (!stack.isEmpty()) {
      // TODO: is this the best place for this, or should we let vanilla run?
      for (Object2IntMap.Entry<Holder<Enchantment>> enchantment : stack.getOrDefault(DataComponents.ENCHANTMENTS, ItemEnchantments.EMPTY).entrySet()) {
        tooltips.add(Enchantment.getFullname(enchantment.getKey(), enchantment.getIntValue()));
      }
    }
  }

  /**
   * Adds information when holding neither control nor shift
   * @param tool      Tool stack instance
   * @param player    Player holding the tool
   * @param tooltips  Tooltip list
   * @param flag      Tooltip flag
   */
  public static void getDefaultInfo(ItemStack stack, ToolStackView tool, @Nullable Player player, List<Component> tooltips, TooltipFlag flag) {
    // shows as broken when broken, hold shift for proper durability
    if (IItemExtension.canBeDepleted(tool.getItem()) && !tool.isUnbreakable() && tool.hasTag(TinkerTags.Items.DURABILITY)) {
      tooltips.add(TooltipBuilder.formatDurability(tool.getCurrentDurability(), tool.getStats().getInt(ToolStats.DURABILITY), true));
    }
    // modifier tooltip
    addModifierNames(stack, tool, player, tooltips, flag);
    tooltips.add(Component.empty());
    tooltips.add(TOOLTIP_HOLD_SHIFT);
    if (tool.getDefinition().hasMaterials()) {
      tooltips.add(TOOLTIP_HOLD_CTRL);
    }
  }

  /**
   * Gets the  default information for the given tool stack
   *
   * @param tool      the tool stack
   * @param tooltip   Tooltip list
   * @param flag      Tooltip flag
   * @return List from the parameter after filling
   */
  public static List<Component> getDefaultStats(ToolStackView tool, @Nullable Player player, List<Component> tooltip, TooltipKey key, TooltipFlag flag) {
    TooltipBuilder builder = new TooltipBuilder(tool, tooltip);
    if (tool.hasTag(TinkerTags.Items.DURABILITY)) {
      builder.addDurability();
    }
    boolean allowMelee = !EntityInteractionModifierHook.meleeDisabled(tool);
    boolean meleePrimary = allowMelee && tool.hasTag(TinkerTags.Items.MELEE_PRIMARY);
    if (meleePrimary) {
      builder.addWithAttribute(ToolStats.ATTACK_DAMAGE, Attributes.ATTACK_DAMAGE);
      builder.add(ToolStats.ATTACK_SPEED);
    }
    if (tool.hasTag(TinkerTags.Items.SWORD)) {
      builder.add(ToolStats.SWEEP_PERCENT);
    }
    if (tool.hasTag(TinkerTags.Items.RANGED)) {
      builder.add(ToolStats.DRAW_SPEED);
      builder.add(ToolStats.VELOCITY);
      if (tool.hasTag(TinkerTags.Items.LAUNCHERS)) {
        builder.add(ToolStats.PROJECTILE_DAMAGE);
      }
      builder.add(ToolStats.ACCURACY);
    }
    if (allowMelee && !meleePrimary && tool.hasTag(TinkerTags.Items.MELEE_WEAPON)) {
      builder.addWithAttribute(ToolStats.ATTACK_DAMAGE, Attributes.ATTACK_DAMAGE);
      builder.add(ToolStats.ATTACK_SPEED);
    }
    if (tool.hasTag(TinkerTags.Items.HARVEST)) {
      if (tool.hasTag(TinkerTags.Items.HARVEST_PRIMARY)) {
        builder.addTier();
      }
      builder.add(ToolStats.MINING_SPEED);
    }
    // slimestaffs and shields are holdable armor, so show armor stats
    if (tool.hasTag(TinkerTags.Items.ARMOR)) {
      builder.addOptional(ToolStats.ARMOR);
      builder.addOptional(ToolStats.ARMOR_TOUGHNESS);
      builder.addOptional(ToolStats.KNOCKBACK_RESISTANCE, 10f);
    }
    if (ModifierUtil.canPerformAction(tool, ItemAbilities.SHIELD_BLOCK)) {
      builder.add(ToolStats.BLOCK_AMOUNT);
      builder.add(ToolStats.BLOCK_ANGLE);
    }

    builder.addAllFreeSlots();
    for (ModifierEntry entry : tool.getModifierList()) {
      entry.getHook(ModifierHooks.TOOLTIP).addTooltip(tool, entry, player, tooltip, key, flag);
    }
    return builder.getTooltips();
  }

  /**
   * Gets the armor information for the given tool stack
   *
   * @param tool      the tool stack
   * @param tooltip   Tooltip list
   * @param flag      Tooltip flag
   * @return List from the parameter after filling
   */
  public static List<Component> getArmorStats(ToolStackView tool, @Nullable Player player, List<Component> tooltip, TooltipKey key, TooltipFlag flag) {
    TooltipBuilder builder = new TooltipBuilder(tool, tooltip);
    if (tool.hasTag(TinkerTags.Items.DURABILITY)) {
      builder.addDurability();
    }
    if (tool.hasTag(TinkerTags.Items.ARMOR)) {
      builder.add(ToolStats.ARMOR);
      builder.addOptional(ToolStats.ARMOR_TOUGHNESS);
      builder.addOptional(ToolStats.KNOCKBACK_RESISTANCE, 10f);
    }
    if (tool.hasTag(TinkerTags.Items.UNARMED)) {
      builder.addWithAttribute(ToolStats.ATTACK_DAMAGE, Attributes.ATTACK_DAMAGE);
    }

    builder.addAllFreeSlots();

    for (ModifierEntry entry : tool.getModifierList()) {
      entry.getHook(ModifierHooks.TOOLTIP).addTooltip(tool, entry, player, tooltip, key, flag);
    }
    return builder.getTooltips();
  }

  /**
   * Gets the ammo information for the given tool stack
   *
   * @param tool      the tool stack
   * @param tooltip   Tooltip list
   * @param flag      Tooltip flag
   * @return List from the parameter after filling
   */
  public static List<Component> getAmmoStats(ToolStackView tool, @Nullable Player player, List<Component> tooltip, TooltipKey key, TooltipFlag flag) {
    TooltipBuilder builder = new TooltipBuilder(tool, tooltip);
    builder.add(ToolStats.PROJECTILE_DAMAGE);
    builder.add(ToolStats.VELOCITY);
    builder.add(ToolStats.ACCURACY);
    builder.addAllFreeSlots();
    for (ModifierEntry entry : tool.getModifierList()) {
      entry.getHook(ModifierHooks.TOOLTIP).addTooltip(tool, entry, player, tooltip, key, flag);
    }
    return builder.getTooltips();
  }


  /**
   * Gets the tooltip of the components list of a tool
   * @param item      Modifiable item instance
   * @param stack     Item stack being displayed
   * @param tooltips  List of tooltips
   * @param flag      Tooltip flag, if advanced will show material IDs
   */
  public static void getComponents(IModifiable item, ItemStack stack, List<Component> tooltips, TooltipFlag flag) {
    // no components, nothing to do
    ToolDefinition definition = item.getToolDefinition();
    ToolMaterialHook hook = definition.getHook(ToolHooks.TOOL_MATERIALS);
    List<MaterialStatsId> components = hook.getStatTypes(definition);
    if (components.isEmpty()) {
      return;
    }
    // no materials is bad
    ToolMaterials materials = ToolStack.from(stack).getMaterials();
    if (materials.isEmpty()) {
      tooltips.add(NO_DATA);
      return;
    }
    // wrong number is bad
    if (materials.size() < components.size()) {
      return;
    }
    // start by displaying all tool parts
    int max = components.size() - 1;
    List<IToolPart> parts = ToolPartsHook.parts(item.getToolDefinition());
    int partCount = parts.size();
    for (int i = 0; i <= max; i++) {
      MaterialVariant material = materials.get(i);
      // display tool parts as the tool part name, nicer to work with
      Component componentName;
      if (i < partCount) {
        componentName = parts.get(i).withMaterialForDisplay(material).getHoverName();
      } else {
        componentName = Component.translatable(KEY_FORMAT, MaterialTooltipCache.getDisplayName(material.id()), Component.translatable(Util.makeTranslationKey("stat", components.get(i).id())));
      }
      // underline it and color it with the material name
      tooltips.add(componentName.copy().withStyle(ChatFormatting.UNDERLINE).withStyle(style -> style.withColor(MaterialTooltipCache.getColor(material.id()))));
      // material IDs on advanced
      if (flag.isAdvanced()) {
        tooltips.add((Component.literal(material.toString())).withStyle(ChatFormatting.DARK_GRAY));
      }
      // material stats
      float scale = hook.scaleStats(definition, i);
      IMaterialStats stats = material.getStats(components.get(i));
      if (stats != null) {
        tooltips.addAll(stats.getLocalizedInfo(scale));
      }
      if (i != max) {
        tooltips.add(Component.empty());
      }
    }
  }

  /**
   * Adds attributes to the tooltip
   * @param item           Modifiable item instance
   * @param tool           Tool instance, primary source of info for the tool
   * @param player         Player instance
   * @param tooltip        Tooltip instance
   * @param showAttribute  Predicate to determine whether an attribute should show
   * @param slots          List of slots to display
   */
  public static void addAttributes(ITinkerStationDisplay item, ToolStackView tool, @Nullable Player player, List<Component> tooltip, BiPredicate<Holder<Attribute>, Operation> showAttribute, EquipmentSlot... slots) {
    for (EquipmentSlot slot : slots) {
      Multimap<Holder<Attribute>,AttributeModifier> modifiers = item.getAttributeModifiers(tool, slot);
      if (!modifiers.isEmpty()) {
        if (slots.length > 1) {
          tooltip.add(Component.empty());
          tooltip.add((Component.translatable("item.modifiers." + slot.getName())).withStyle(ChatFormatting.GRAY));
        }

        for (Entry<Holder<Attribute>, AttributeModifier> entry : modifiers.entries()) {
          Holder<Attribute> attribute = entry.getKey();
          AttributeModifier modifier = entry.getValue();
          Operation operation = modifier.operation();
          // allow suppressing specific attributes
          if (!showAttribute.test(attribute, operation)) {
            continue;
          }
          addAttribute(attribute, operation, modifier.amount(), modifier.id(), player, tooltip);
        }
      }
    }
  }

  /**
   * Adds a single attribute to the tooltip
   * @param attribute  Attribute type
   * @param operation  Attribute operationm
   * @param amount     Attribute amount
   * @param id         Attribute modifier ID
   * @param player     Player instance
   * @param tooltip    Tooltip list
   */
  public static void addAttribute(Holder<Attribute> attribute, Operation operation, double amount, @Nullable Identifier id, @Nullable Player player, List<Component> tooltip) {
    // find value
    boolean showEquals = false;
    if (player != null) {
      if (Item.BASE_ATTACK_DAMAGE_ID.equals(id)) {
        amount += player.getAttributeBaseValue(Attributes.ATTACK_DAMAGE);
        showEquals = true;
      } else if (Item.BASE_ATTACK_SPEED_ID.equals(id)) {
        amount += player.getAttributeBaseValue(Attributes.ATTACK_SPEED);
        showEquals = true;
      }
    }
    // some numbers display a bit different
    double displayValue = amount;
    if (operation == Operation.ADD_VALUE) {
      // vanilla multiplies knockback resist by 10 for some odd reason
      if (attribute.equals(Attributes.KNOCKBACK_RESISTANCE)) {
        displayValue *= 10;
      }
    } else {
      // display multiply as percentage
      displayValue *= 100;
    }
    // final tooltip addition
    Component name = Component.translatable(attribute.value().getDescriptionId());
    if (showEquals) {
      tooltip.add(Component.literal(" ")
                           .append(Component.translatable("attribute.modifier.equals." + operation.id(), ItemAttributeModifiers.ATTRIBUTE_MODIFIER_FORMAT.format(displayValue), name))
                           .withStyle(ChatFormatting.DARK_GREEN));
    } else if (amount > 0.0D) {
      tooltip.add((Component.translatable("attribute.modifier.plus." + operation.id(), ItemAttributeModifiers.ATTRIBUTE_MODIFIER_FORMAT.format(displayValue), name))
                    .withStyle(ChatFormatting.BLUE));
    } else if (amount < 0.0D) {
      displayValue *= -1;
      tooltip.add((Component.translatable("attribute.modifier.take." + operation.id(), ItemAttributeModifiers.ATTRIBUTE_MODIFIER_FORMAT.format(displayValue), name))
                    .withStyle(ChatFormatting.RED));
    }
  }

  /** Gets the tooltip parts to hide for the current ctrl+shift combination, used to hide enchantments and modifiers from the tooltip as needed */
  public static Set<DataComponentType<?>> getModifierHiddenParts(ToolDefinition definition) {
    TooltipKey key = SafeClientAccess.getTooltipKey();
    if (key == TooltipKey.SHIFT || (key == TooltipKey.CONTROL && definition.hasMaterials())) {
      return MODIFIER_HIDDEN;
    }
    return DEFAULT_HIDDEN;
  }
}
