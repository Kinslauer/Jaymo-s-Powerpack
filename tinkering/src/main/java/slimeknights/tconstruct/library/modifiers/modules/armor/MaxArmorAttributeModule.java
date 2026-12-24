package slimeknights.tconstruct.library.modifiers.modules.armor;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.Setter;
import lombok.experimental.Accessors;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.TooltipFlag;
import org.jetbrains.annotations.ApiStatus.Internal;
import slimeknights.mantle.client.TooltipKey;
import slimeknights.mantle.data.loadable.Loadables;
import slimeknights.mantle.data.loadable.primitive.BooleanLoadable;
import slimeknights.mantle.data.loadable.record.RecordLoadable;
import slimeknights.tconstruct.library.json.LevelingValue;
import slimeknights.tconstruct.library.json.TinkerLoadables;
import slimeknights.tconstruct.library.modifiers.ModifierEntry;
import slimeknights.tconstruct.library.modifiers.hook.armor.EquipmentChangeModifierHook;
import slimeknights.tconstruct.library.modifiers.hook.display.TooltipModifierHook;
import slimeknights.tconstruct.library.modifiers.modules.ModifierModule;
import slimeknights.tconstruct.library.modifiers.modules.behavior.AttributeModule;
import slimeknights.tconstruct.library.modifiers.modules.behavior.AttributeModule.TooltipStyle;
import slimeknights.tconstruct.library.modifiers.modules.technical.MaxArmorLevelModule;
import slimeknights.tconstruct.library.modifiers.modules.util.ModifierCondition;
import slimeknights.tconstruct.library.modifiers.modules.util.ModuleBuilder;
import slimeknights.tconstruct.library.modifiers.util.ModuleWithKey;
import slimeknights.tconstruct.library.module.ModuleHook;
import slimeknights.tconstruct.library.tools.context.EquipmentChangeContext;
import slimeknights.tconstruct.library.tools.stack.ToolStackView;

import javax.annotation.Nullable;
import java.util.List;

/** Module that sets an attribute value on the entity based on the largest level equipped. */
public record MaxArmorAttributeModule(Holder<Attribute> attribute, Operation operation, LevelingValue amount, boolean allowBroken, @Nullable TagKey<Item> heldTag, TooltipStyle tooltipStyle, @Nullable Identifier key, ModifierCondition<ToolStackView> condition) implements EquipmentChangeModifierHook, ModifierModule, MaxArmorLevelModule, TooltipModifierHook {
  public static final RecordLoadable<MaxArmorAttributeModule> LOADER = RecordLoadable.create(
    Loadables.ATTRIBUTE.requiredField("attribute", MaxArmorAttributeModule::attribute),
    TinkerLoadables.OPERATION.requiredField("operation", MaxArmorAttributeModule::operation),
    LevelingValue.LOADABLE.directField(MaxArmorAttributeModule::amount),
    BooleanLoadable.INSTANCE.defaultField("allow_broken", false, MaxArmorAttributeModule::allowBroken),
    Loadables.ITEM_TAG.nullableField("held_tag", MaxArmorAttributeModule::heldTag),
    TooltipStyle.LOADABLE.defaultField("tooltip_style", TooltipStyle.ATTRIBUTE, MaxArmorAttributeModule::tooltipStyle),
    ModuleWithKey.KEY_FIELD, ModifierCondition.TOOL_FIELD,
    MaxArmorAttributeModule::new);

  /** @apiNote Internal constructor, use {@link #builder(Holder, Operation)} */
  @Internal
  public MaxArmorAttributeModule {}

  @Override
  public RecordLoadable<MaxArmorAttributeModule> getLoader() {
    return LOADER;
  }

  @Override
  public List<ModuleHook<?>> getDefaultHooks() {
    return tooltipStyle == TooltipStyle.NONE ? NO_TOOLTIP_HOOKS : TOOLTIP_HOOKS;
  }

  @Override
  public void updateValue(ToolStackView tool, ModifierEntry modifier, EquipmentChangeContext context, float newLevel, float oldLevel) {
    AttributeInstance instance = context.getEntity().getAttribute(attribute);
    if (instance != null) {
      Identifier key = getKey(modifier);
      instance.removeModifier(key);
      float attributeValue = amount.computeForLevel(newLevel);
      if (attributeValue != 0) {
        instance.addTransientModifier(new AttributeModifier(key, attributeValue, operation));
      }
    }
  }

  @Override
  public void addTooltip(ToolStackView tool, ModifierEntry modifier, @Nullable Player player, List<Component> tooltip, TooltipKey tooltipKey, TooltipFlag tooltipFlag) {
    if (MaxArmorLevelModule.shouldAddTooltip(this, tool, modifier, player)) {
      float value = amount.computeForLevel(modifier.getEffectiveLevel());
      if (value != 0) {
        AttributeModule.addTooltip(modifier.getModifier(), attribute, operation, tooltipStyle, value, getKey(modifier), player, tooltip);
      }
    }
  }


  /* Builder */
  
  public static Builder builder(Holder<Attribute> attribute, Operation operation) {
    return new Builder(attribute, operation);
  }

  @Setter
  @Accessors(fluent = true)
  @RequiredArgsConstructor(access = AccessLevel.PRIVATE)
  public static class Builder extends ModuleBuilder.Stack<Builder> implements LevelingValue.Builder<MaxArmorAttributeModule>, ModuleWithKey.Builder<Builder> {
    private final Holder<Attribute> attribute;
    private final Operation operation;
    private Identifier key = null;
    private boolean allowBroken = false;
    @Nullable
    private TagKey<Item> heldTag;
    private TooltipStyle tooltipStyle = TooltipStyle.ATTRIBUTE;

    public Builder allowBroken() {
      this.allowBroken = true;
      return this;
    }

    @Override
    public MaxArmorAttributeModule amount(float flat, float eachLevel) {
      return new MaxArmorAttributeModule(attribute, operation, new LevelingValue(flat, eachLevel), allowBroken, heldTag, tooltipStyle, key, condition);
    }
  }
}
