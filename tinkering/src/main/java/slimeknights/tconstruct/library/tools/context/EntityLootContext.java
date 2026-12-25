package slimeknights.tconstruct.library.tools.context;

import lombok.Getter;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;

import javax.annotation.Nullable;

/** Context for {@link slimeknights.tconstruct.library.modifiers.hook.combat.EntityLootEnchantmentModifierHook}. */
@Getter
public class EntityLootContext extends EquipmentContext{
  /** Slot that was used to kill the entity. May be null if the entity was killed by a projectile. */
  @Nullable
  private final EquipmentSlot lootingSlot;
  /** Entity being killed. */
  private final LivingEntity target;
  /** Damage source that killed the entity */
  private final DamageSource damageSource;

  public EntityLootContext(LivingEntity entity, @Nullable EquipmentSlot lootingSlot, LivingEntity target, DamageSource damageSource) {
    super(entity);
    this.lootingSlot = lootingSlot;
    this.target = target;
    this.damageSource = damageSource;
  }
}
