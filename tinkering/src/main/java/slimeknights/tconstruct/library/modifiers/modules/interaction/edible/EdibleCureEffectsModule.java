package slimeknights.tconstruct.library.modifiers.modules.interaction.edible;

import com.jaymostinkering.neo.common.EffectCures;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.level.ItemLike;
import slimeknights.mantle.data.loadable.common.ItemStackLoadable;
import slimeknights.mantle.data.loadable.record.RecordLoadable;
import slimeknights.mantle.data.predicate.IJsonPredicate;
import slimeknights.mantle.data.predicate.entity.LivingEntityPredicate;
import slimeknights.tconstruct.library.modifiers.ModifierEntry;
import slimeknights.tconstruct.library.modifiers.ModifierHooks;
import slimeknights.tconstruct.library.modifiers.hook.interaction.EdibleEffectHook;
import slimeknights.tconstruct.library.modifiers.modules.ModifierModule;
import slimeknights.tconstruct.library.modifiers.modules.util.ModifierCondition;
import slimeknights.tconstruct.library.modifiers.modules.util.ModifierCondition.ConditionalModule;
import slimeknights.tconstruct.library.module.HookProvider;
import slimeknights.tconstruct.library.module.ModuleHook;
import slimeknights.tconstruct.library.tools.stack.ToolStackView;

import java.util.List;

/** Module for making eating a tool remove all effects using an item. */
public record EdibleCureEffectsModule(ItemStackTemplate curativeItem, IJsonPredicate<LivingEntity> holder, ModifierCondition<ToolStackView> condition) implements ModifierModule, EdibleEffectHook, ConditionalModule<ToolStackView> {
  private static final List<ModuleHook<?>> DEFAULT_HOOKS = HookProvider.<EdibleCureEffectsModule>defaultHooks(ModifierHooks.EDIBLE_EFFECT);
  public static final RecordLoadable<EdibleCureEffectsModule> LOADER = RecordLoadable.create(
    ItemStackLoadable.REQUIRED_ITEM_TEMPLATE.requiredField("curative_item", EdibleCureEffectsModule::curativeItem),
    LivingEntityPredicate.LOADER.defaultField("holder", EdibleCureEffectsModule::holder),
    ModifierCondition.TOOL_FIELD, EdibleCureEffectsModule::new);

  public EdibleCureEffectsModule(ItemLike item) {
    this(new ItemStackTemplate(item.asItem()), LivingEntityPredicate.ANY, ModifierCondition.ANY_TOOL);
  }

  @Override
  public RecordLoadable<EdibleCureEffectsModule> getLoader() {
    return LOADER;
  }

  @Override
  public List<ModuleHook<?>> getDefaultHooks() {
    return DEFAULT_HOOKS;
  }

  @Override
  public void onToolEaten(ToolStackView tool, ModifierEntry modifier, Player player, EquipmentSlot eatenSlot, int hunger, float saturation, List<ItemStack> representativeItems) {
    if (condition.matches(tool, modifier) && holder.matches(player)) {
      EffectCures.cure(player, EffectCures.forItem(curativeItem.create()));
    }
  }
}
