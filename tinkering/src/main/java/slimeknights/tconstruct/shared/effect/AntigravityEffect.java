package slimeknights.tconstruct.shared.effect;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import it.unimi.dsi.fastutil.ints.Int2ObjectArrayMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import lombok.ToString;
import net.minecraft.core.BlockPos;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeMap;
import net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import com.jaymostinkering.neo.bus.EventPriority;
import com.jaymostinkering.neo.bus.SubscribeEvent;
import com.jaymostinkering.neo.fml.common.EventBusSubscriber;
import com.jaymostinkering.neo.event.entity.living.LivingEvent.LivingJumpEvent;
import com.jaymostinkering.neo.event.entity.living.MobEffectEvent;
import slimeknights.tconstruct.TConstruct;
import slimeknights.tconstruct.library.TinkerEffects;

import java.util.function.IntFunction;

/** Logic for handling the antigravity effect */
@EventBusSubscriber(modid = TConstruct.MOD_ID)
public class AntigravityEffect extends MobEffect {
  /** Map of previous tick velocities for affected entities. Working under the assumption there are not many anti-gravity entities */
  private static final Int2ObjectMap<LastVelocity> LAST_VELOCITY = new Int2ObjectArrayMap<>();
  /** Cached constructor as we call this every tick */
  private static final IntFunction<LastVelocity> CONSTRUCTOR = i -> new LastVelocity();

  public AntigravityEffect() {
    super(MobEffectCategory.HARMFUL, 0xff970d);
    this.addAttributeModifier(Attributes.GRAVITY, TConstruct.getResource("anti_gravity"), -2, Operation.ADD_MULTIPLIED_TOTAL);
  }

  @Override
  public boolean shouldApplyEffectTickThisTick(int duration, int amplifier) {
    return true;
  }

  /** Tracks the last velocity for the entity */
  @ToString
  private static class LastVelocity {
    private double lastTick = 0;
    private double twoTicks = 0;

    /** Updates the last velocity */
    void update(double current) {
      twoTicks = lastTick;
      lastTick = current;
    }
  }

  /** Handles movement while under anti-gravity */
  @Override
  public boolean applyEffectTick(ServerLevel serverLevel, LivingEntity living, int amplifier) {
    applyClientEffectTick(living, amplifier);
    return true;
  }

  @Override
  public void applyClientEffectTick(LivingEntity living, int amplifier) {
    // ensure we are actually under the effects of antigrav, might have a double negative
    if (living.getAttributeValue(Attributes.GRAVITY) < 0) {
      Level level = living.level();
      if (!living.level().isClientSide()) {
        // 6100 meters is when it starts becoming hard to breathe, assuming world height is 320
        // really just need some arbitrarily big number to start damaging entities so you don't get entities falling up forever
        if (living.getY() > level.getMaxY() + 5780) {
          living.hurt(level.damageSources().fellOutOfWorld(), 4.0F);
        }
      }

      LastVelocity lastVelocity = LAST_VELOCITY.computeIfAbsent(living.getId(), CONSTRUCTOR);
      if (living.verticalCollision && !living.verticalCollisionBelow) {
        if (lastVelocity.twoTicks > 0.1f) {
          Vec3 velocity = living.getDeltaMovement();
          living.setDeltaMovement(velocity.x, lastVelocity.twoTicks, velocity.z);
          BlockPos above = BlockPos.containing(living.getX(), living.getBoundingBox().maxY + 0.1, living.getZ());
          BlockState hit = level.getBlockState(above);
          float height = (float)(lastVelocity.twoTicks * 10 - living.getAttributeValue(Attributes.SAFE_FALL_DISTANCE));
          if (height > 0.0F) {
            hit.getBlock().fallOn(level, hit, above, living, height);
          }
          // bounce off the ceiling as blocks bounce what lands on them
          double restitution = living.isSuppressingBounce() || hit.is(BlockTags.SUPPRESSES_BOUNCE) ? 0 : hit.getBlock().getBounceRestitution();
          Vec3 hitVelocity = living.getDeltaMovement();
          living.setDeltaMovement(hitVelocity.x, -hitVelocity.y * restitution, hitVelocity.z);
        }
        lastVelocity.update(0);
      } else {
        lastVelocity.update(living.getDeltaMovement().y);
      }

      // handle falling up ladders
      Vec3 velocity = living.getDeltaMovement();
      double y = velocity.y;
      if (living.onClimbable()) {
        // moving forwards or jumping means climb
        if (living.horizontalCollision || living.jumping) {
          y = -0.2;
        }
        // shift means stop moving
        else if (y > 0 && living.isSuppressingSlidingDownLadder() && living instanceof Player) {
          y = 0;
          // otherwise slow descent
        } else if (y > 0.15f) {
          y = 0.15f;
        }
      }
      // handle friction
      float friction = 1f;
      if (living.verticalCollision && !living.verticalCollisionBelow && !living.shouldDiscardFriction()) {
        BlockPos above = BlockPos.containing(living.getX(), living.getBoundingBox().maxY + 0.1, living.getZ());
        friction = level.getBlockState(above).getFriction(level, above, living);
      }
      // update speed based on ladders and friction
      living.setDeltaMovement(velocity.x * friction, y, velocity.z * friction);
    }
  }

  @Override
  public void removeAttributeModifiers(AttributeMap attributeMap) {
    super.removeAttributeModifiers(attributeMap);
  }

  @Override
  public void onMobRemoved(ServerLevel level, LivingEntity living, int amplifier, Entity.RemovalReason reason) {
    super.onMobRemoved(level, living, amplifier, reason);
    LAST_VELOCITY.remove(living.getId());
  }

  /** Handles making the player jump down instead of up */
  @SubscribeEvent
  static void onLivingJump(LivingJumpEvent event) {
    // handles jumping down instead of up
    LivingEntity entity = event.getEntity();
    if (entity.hasEffect(TinkerEffects.antigravity) && entity.getAttributeValue(Attributes.GRAVITY) < 0) {
      Vec3 movement = entity.getDeltaMovement();
      entity.setDeltaMovement(movement.x, -movement.y, movement.z);
    }
  }

  @SubscribeEvent(priority = EventPriority.LOW)
  static void onEffectRemoved(MobEffectEvent.Remove event) {
    if (event.getEffect().equals(TinkerEffects.antigravity)) {
      LAST_VELOCITY.remove(event.getEntity().getId());
    }
  }

  /** Called by controls to jump when the player is affected by negative gravity */
  public static boolean antigravityJump(Player player) {
    // must be on the ground, not swimming, not on a ladder, and have antigravity to jump
    // jump reversal is handled in ModifierEvents to ensure ordering between that and the attribute boost
    if (player.verticalCollision && !player.verticalCollisionBelow && !player.isInWater()
      && player.hasEffect(TinkerEffects.antigravity) && player.getAttributeValue(Attributes.GRAVITY) < 0 && !player.onClimbable()) {
      player.jumpFromGround();
      return true;
    }
    return false;
  }
}
