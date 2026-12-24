package slimeknights.tconstruct.tools.modules.combat;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import slimeknights.mantle.data.loadable.record.RecordLoadable;
import slimeknights.tconstruct.library.TinkerData;
import slimeknights.tconstruct.library.json.LevelingValue;
import slimeknights.tconstruct.library.modifiers.ModifierEntry;
import slimeknights.tconstruct.library.modifiers.ModifierHooks;
import slimeknights.tconstruct.library.modifiers.hook.ranged.ProjectileShootModifierHook;
import slimeknights.tconstruct.library.modifiers.modules.ModifierModule;
import slimeknights.tconstruct.library.modifiers.modules.util.ModifierCondition;
import slimeknights.tconstruct.library.module.HookProvider;
import slimeknights.tconstruct.library.module.ModuleHook;
import slimeknights.tconstruct.library.tools.stack.ToolStackView;

import javax.annotation.Nullable;
import java.util.List;

/** Module setting {@link TinkerData#EXPERIENCE_MULTIPLIER} on projectiles. */
public record ProjectileExperienceModule(LevelingValue value, ModifierCondition<ToolStackView> condition) implements ProjectileShootModifierHook, ModifierModule, ModifierCondition.ConditionalModule<ToolStackView> {
  private static final List<ModuleHook<?>> DEFAULT_HOOKS = HookProvider.<ProjectileExperienceModule>defaultHooks(ModifierHooks.PROJECTILE_LAUNCH, ModifierHooks.PROJECTILE_SHOT, ModifierHooks.PROJECTILE_THROWN);
  // TODO: is there a way to turn this into a more general module?
  public static final RecordLoadable<ProjectileExperienceModule> LOADER = RecordLoadable.create(LevelingValue.LOADABLE.directField(ProjectileExperienceModule::value), ModifierCondition.TOOL_FIELD, ProjectileExperienceModule::new);

  public ProjectileExperienceModule(LevelingValue value) {
    this(value, ModifierCondition.ANY_TOOL);
  }

  @Override
  public RecordLoadable<ProjectileExperienceModule> getLoader() {
    return LOADER;
  }

  @Override
  public List<ModuleHook<?>> getDefaultHooks() {
    return DEFAULT_HOOKS;
  }

  @Override
  public void onProjectileShoot(ToolStackView tool, ModifierEntry modifier, @Nullable LivingEntity shooter, ItemStack ammo, Projectile projectile, @Nullable AbstractArrow arrow, boolean primary) {
    projectile.setData(TinkerData.EXPERIENCE_MULTIPLIER, projectile.getData(TinkerData.EXPERIENCE_MULTIPLIER) + value.compute(modifier));
  }
}
