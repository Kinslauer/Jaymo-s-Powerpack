package slimeknights.tconstruct.library.json.variable.melee;

import net.minecraft.world.entity.LivingEntity;
import com.jaymostinkering.neo.common.conditions.ICondition;
import slimeknights.mantle.data.loadable.mapping.ConditionalLoadable.ConditionalObject;
import slimeknights.mantle.data.loadable.record.RecordLoadable;
import slimeknights.tconstruct.library.tools.context.ToolAttackContext;
import slimeknights.tconstruct.library.tools.stack.ToolStackView;
import slimeknights.tconstruct.library.utils.Util;

import javax.annotation.Nullable;

/**
 * Datagen helper for making conditional {@link MeleeVariable}.
 * @param ifTrue      Variable to use if all conditions are true.
 * @param ifFalse     Variable to use if any condition is false.
 * @param conditions  Conditions to evaluate.
 */
@SuppressWarnings("unused") // API
public record LoadConditionMeleeVariable(MeleeVariable ifTrue, MeleeVariable ifFalse, ICondition... conditions) implements MeleeVariable, ConditionalObject<MeleeVariable> {
  @Override
  public float getValue(ToolStackView tool, @Nullable ToolAttackContext context, @Nullable LivingEntity attacker) {
    return (Util.testConditions(conditions) ? ifTrue : ifFalse).getValue(tool, context, attacker);
  }

  @Override
  public RecordLoadable<? extends MeleeVariable> getLoader() {
    return MeleeVariable.LOADER.getConditionalLoader();
  }
}
