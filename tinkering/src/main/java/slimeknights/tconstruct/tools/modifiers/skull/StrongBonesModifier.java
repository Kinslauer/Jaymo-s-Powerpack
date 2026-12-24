package slimeknights.tconstruct.tools.modifiers.skull;

import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import com.jaymostinkering.neo.common.CommonHooks;
import com.jaymostinkering.neo.common.EffectCure;
import com.jaymostinkering.neo.common.NeoForge;
import com.jaymostinkering.neo.event.entity.living.LivingEntityUseItemEvent;
import com.jaymostinkering.neo.fluids.capability.IFluidHandler.FluidAction;
import slimeknights.tconstruct.library.modifiers.fluid.FluidEffect;
import slimeknights.tconstruct.library.modifiers.fluid.FluidEffectContext;
import slimeknights.tconstruct.library.modifiers.impl.SingleLevelModifier;
import slimeknights.tconstruct.library.modifiers.modules.technical.CureOnRemovalModule;
import slimeknights.tconstruct.library.module.ModuleHookMap.Builder;
import slimeknights.tconstruct.library.tools.component.ModifierEntries;
import slimeknights.tconstruct.tools.TinkerModifiers;

// TODO: make JSON?
public class StrongBonesModifier extends SingleLevelModifier {
  private static final EffectCure REMOVE_HELMET = EffectCure.get("remove_helmet");
  public StrongBonesModifier() {
    // TODO: move this out of constructor to generalized logic
    NeoForge.EVENT_BUS.addListener(LivingEntityUseItemEvent.Finish.class, StrongBonesModifier::onItemFinishUse);
  }

  @Override
  protected void registerHooks(Builder hookBuilder) {
    super.registerHooks(hookBuilder);
    hookBuilder.addModule(CureOnRemovalModule.HELMET);
  }

  private static boolean drinkMilk(LivingEntity living, int flat, int eachLevel, FluidAction action) {
    // strong bones has to be the helmet as we use it for curing
    // TODO 1.21: can use the new cure effects to make this work in any slot
    ItemStack helmet = living.getItemBySlot(EquipmentSlot.HEAD);
    boolean didSomething = false;
    int level = ModifierEntries.getLevel(helmet, TinkerModifiers.strongBones.id());
    if (level > 0) {
      MobEffectInstance effect = new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, flat + eachLevel * level);
      effect.getCures().clear();
      effect.getCures().add(REMOVE_HELMET);
      // on simulate, don't apply the effect, just ask if we can apply
      didSomething = action.execute() ? living.addEffect(effect) : CommonHooks.canMobEffectBeApplied(living, effect, null);
      // quick exit on simulate: no more information needed
      if (didSomething && action.simulate()) {
        return true;
      }
    }
    return didSomething;
  }

  /** Called when you finish drinking milk */
  private static void onItemFinishUse(LivingEntityUseItemEvent.Finish event) {
    LivingEntity living = event.getEntity();
    if (event.getItem().getItem() == Items.MILK_BUCKET) {
      drinkMilk(living, 600, 600, FluidAction.EXECUTE);
    }
  }


  /* Spilling effect */

  /** Singleton instance spilling effect */
  public static final FluidEffect<FluidEffectContext.Entity> FLUID_EFFECT = FluidEffect.simple((fluid, scale, context, action) -> {
    LivingEntity target = context.getLivingTarget();
    // while we could scale, doing it flat ensures we don't charge extra
    if (target != null && drinkMilk(target, 0, (int)(20*10 * scale.value()), action)) {
      return scale.value();
    }
    return 0;
  });
}
