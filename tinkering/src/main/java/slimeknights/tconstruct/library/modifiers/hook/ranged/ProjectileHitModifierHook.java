package slimeknights.tconstruct.library.modifiers.hook.ranged;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import org.jetbrains.annotations.ApiStatus.OverrideOnly;
import slimeknights.tconstruct.library.modifiers.ModifierEntry;
import slimeknights.tconstruct.library.tools.component.ModifierEntries;

import javax.annotation.Nullable;
import java.util.Collection;

/**
 * Hook fired when an arrow hits an entity
 * @see LauncherHitModifierHook
 */
public interface ProjectileHitModifierHook {
  /**
   * Called when a projectile hits an entity and is not blocked by a shield
   *
   * @param modifiers  Modifiers from the tool firing this arrow
   * @param modifier   Modifier triggering this hook
   * @param projectile Projectile that hit the entity
   * @param hit        Hit result
   * @param attacker   Living entity who fired the projectile, null if non-living or not fired
   * @param target     Living target, will be null if not living
   * @return true if the hit should be canceled, preventing vanilla and other modifiers logic
   * @apiNote This method should not be called directly, instead calling {@link #onProjectileHitEntity(ModifierEntries, ModifierEntry, Projectile, EntityHitResult, LivingEntity, LivingEntity, boolean)}
   */
  @OverrideOnly
  default boolean unblockedProjectileHitEntity(ModifierEntries modifiers, ModifierEntry modifier, Projectile projectile, EntityHitResult hit, @Nullable LivingEntity attacker, @Nullable LivingEntity target) {
    return false;
  }

  /**
   * Called when a projectile hits an entity
   *
   * @param modifiers  Modifiers from the tool firing this arrow
   * @param modifier   Modifier triggering this hook
   * @param projectile Projectile that hit the entity
   * @param hit        Hit result
   * @param attacker   Living entity who fired the projectile, null if non-living or not fired
   * @param target     Living target, will be null if not living
   * @param unblocked  If false, the projectile was blocked with a shield. Some modifiers may wish to run their effects regardless, just keep in mind the projectile is often reusable when blocked.
   * @return true if the hit should be canceled, preventing vanilla and other modifiers logic
   */
  default boolean onProjectileHitEntity(ModifierEntries modifiers, ModifierEntry modifier, Projectile projectile, EntityHitResult hit, @Nullable LivingEntity attacker, @Nullable LivingEntity target, boolean unblocked) {
    return unblocked && unblockedProjectileHitEntity(modifiers, modifier, projectile, hit, attacker, target);
  }

  /**
   * Called when a projectile hits a block.
   *
   * @param modifiers  Modifiers from the tool firing this arrow
   * @param modifier   Modifier triggering this hook
   * @param projectile Projectile that hit the entity
   * @param hit        Hit result
   * @param owner      Living entity who fired the projectile, null if non-living or not fired
   * @return true if the hit should be canceled, preventing vanilla and other modifiers logic
   */
  default boolean onProjectileHitBlock(ModifierEntries modifiers, ModifierEntry modifier, Projectile projectile, BlockHitResult hit, @Nullable LivingEntity owner) {
    return false;
  }

  /** Merger that runs all hooks and returns true if any did */
  record AllMerger(Collection<ProjectileHitModifierHook> modules) implements ProjectileHitModifierHook {
    @Override
    public boolean unblockedProjectileHitEntity(ModifierEntries modifiers, ModifierEntry modifier, Projectile projectile, EntityHitResult hit, @Nullable LivingEntity attacker, @Nullable LivingEntity target) {
      for (ProjectileHitModifierHook module : modules) {
        if (module.unblockedProjectileHitEntity(modifiers, modifier, projectile, hit, attacker, target)) {
          return true;
        }
      }
      return false;
    }

    @Override
    public boolean onProjectileHitEntity(ModifierEntries modifiers, ModifierEntry modifier, Projectile projectile, EntityHitResult hit, @Nullable LivingEntity attacker, @Nullable LivingEntity target, boolean unblocked) {
      for (ProjectileHitModifierHook module : modules) {
        if (module.onProjectileHitEntity(modifiers, modifier, projectile, hit, attacker, target, unblocked)) {
          return true;
        }
      }
      return false;
    }

    @Override
    public boolean onProjectileHitBlock(ModifierEntries modifiers, ModifierEntry modifier, Projectile projectile, BlockHitResult hit, @Nullable LivingEntity owner) {
      for (ProjectileHitModifierHook module : modules) {
        if (module.onProjectileHitBlock(modifiers, modifier, projectile, hit, owner)) {
          return true;
        }
      }
      return false;
    }
  }
}
