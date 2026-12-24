package slimeknights.mantle.item;

import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffectUtil;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.Consumable;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.item.consume_effects.ApplyStatusEffectsConsumeEffect;
import net.minecraft.world.item.consume_effects.ConsumeEffect;
import slimeknights.mantle.util.TranslationHelper;

import java.util.Objects;
import java.util.function.Consumer;

/** Food item that includes food effects in the tooltip and easily overriding the food animation. */
@SuppressWarnings("unused")  // API
public class EdibleItem extends Item {
  private final ItemUseAnimation useAnim;
  public EdibleItem(ItemUseAnimation useAnim, Item.Properties properties) {
    super(properties);
    this.useAnim = useAnim;
    Objects.requireNonNull(components().get(DataComponents.FOOD), "Must set food to make an EdibleItem");
  }

  public EdibleItem(Item.Properties properties) {
    this(ItemUseAnimation.EAT, properties);
  }

  @Override
  public ItemUseAnimation getUseAnimation(ItemStack stack) {
    return useAnim;
  }

  /** Adds the effects eating the stack gives to the tooltip */
  public static void addEffectTooltip(ItemStack stack, TooltipContext context, Consumer<Component> tooltip) {
    Consumable consumable = stack.get(DataComponents.CONSUMABLE);
    if (consumable != null) {
      addEffectTooltip(consumable, context, tooltip);
    }
  }

  /** Adds the effects from the consumable to the tooltip */
  public static void addEffectTooltip(Consumable consumable, TooltipContext context, Consumer<Component> tooltip) {
    float ticksPerSecond = context.tickRate();

    // add effects to the tooltip, code based on potion items
    for (ConsumeEffect consumeEffect : consumable.onConsumeEffects()) {
      if (consumeEffect instanceof ApplyStatusEffectsConsumeEffect applyEffects) {
        for (MobEffectInstance effect : applyEffects.effects()) {
          MutableComponent mutable = Component.translatable(effect.getDescriptionId());
          if (effect.getAmplifier() > 0) {
            mutable = Component.translatable("potion.withAmplifier", mutable, Component.translatable("potion.potency." + effect.getAmplifier()));
          }
          if (effect.getDuration() > ticksPerSecond) {
            mutable = Component.translatable("potion.withDuration", mutable, MobEffectUtil.formatDuration(effect, 1, ticksPerSecond));
          }
          tooltip.accept(mutable.withStyle(effect.getEffect().value().getCategory().getTooltipFormatting()));
        }
      }
    }
  }

  @Override
  public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display, Consumer<Component> tooltip, TooltipFlag flag) {
    TranslationHelper.addOptionalTooltip(stack, tooltip);
    addEffectTooltip(stack, context, tooltip);
  }
}
