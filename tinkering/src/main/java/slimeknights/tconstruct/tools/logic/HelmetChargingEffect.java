package slimeknights.tconstruct.tools.logic;

import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import slimeknights.tconstruct.library.TinkerEffects;
import slimeknights.tconstruct.library.modifiers.hook.interaction.GeneralInteractionModifierHook;
import slimeknights.tconstruct.library.tools.stack.ToolStackView;
import slimeknights.tconstruct.shared.effect.NoMilkEffect;


/** Effect for rendering the charge up when you start using a helmet */
public class HelmetChargingEffect extends NoMilkEffect {
  public HelmetChargingEffect() {
    super(MobEffectCategory.NEUTRAL, -1);
  }


  /* Helpers */

  /** Starts using the helmet with the charge time rendering */
  public static int startUsingHelmet(ToolStackView tool, LivingEntity living, float speedFactor) {
    int time = GeneralInteractionModifierHook.startDrawing(tool, living, speedFactor);
    living.addEffect(new MobEffectInstance(TinkerEffects.helmetCharging, time + 20, 0, true, false, true));
    return time;
  }
}
