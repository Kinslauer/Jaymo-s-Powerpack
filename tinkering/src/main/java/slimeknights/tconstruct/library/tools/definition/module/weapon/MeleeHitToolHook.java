package slimeknights.tconstruct.library.tools.definition.module.weapon;

import com.jaymostinkering.neo.common.CommonHooks;
import slimeknights.tconstruct.library.tools.context.ToolAttackContext;
import slimeknights.tconstruct.library.tools.definition.module.ToolHooks;
import slimeknights.tconstruct.library.tools.stack.ToolStackView;

import java.util.Collection;

/** Attack logic for a modifiable weapon */
public interface MeleeHitToolHook {
  /**
   * Deals damage using the tool
   * @param tool    Tool instance
   * @param context  Attack context
   * @param damage   Damage to deal
   */
  void afterMeleeHit(ToolStackView tool, ToolAttackContext context, float damage);

  /** Deals damage using the given tool, applying any post damage effects */
  static boolean dealDamage(ToolStackView tool, ToolAttackContext context, float damage) {
    boolean hit = CommonHooks.hurt(context.getTarget(), context.makeDamageSource(), damage);
    if (hit) {
      tool.getHook(ToolHooks.MELEE_HIT).afterMeleeHit(tool, context, damage);
    }
    return hit;
  }

  /** Merger that runs all hooks */
  record AllMerger(Collection<MeleeHitToolHook> hooks) implements MeleeHitToolHook {
    @Override
    public void afterMeleeHit(ToolStackView tool, ToolAttackContext context, float damage) {
      for (MeleeHitToolHook hook : hooks) {
        hook.afterMeleeHit(tool, context, damage);
      }
    }
  }
}
