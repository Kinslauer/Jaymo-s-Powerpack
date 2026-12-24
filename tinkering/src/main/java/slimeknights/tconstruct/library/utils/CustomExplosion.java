package slimeknights.tconstruct.library.utils;

import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ExplosionParticleInfo;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.protocol.game.ClientboundExplodePacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Util;
import net.minecraft.util.random.WeightedList;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.EntityBasedExplosionDamageCalculator;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.ExplosionDamageCalculator;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerExplosion;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import com.jaymostinkering.neo.event.EventHooks;
import slimeknights.tconstruct.library.tools.helper.ToolAttackUtil;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.BiPredicate;
import java.util.function.Predicate;

/**
 * Helper class for more control over explosions.
 * Explosions only run on the server; the client is told through the vanilla explode packet.
 */
public class CustomExplosion implements Explosion {
  /** Size of the hollowed out cube determining the number of rays to cast */
  private static final int RAY_COUNT = 16;
  private static final int MAX_RAY = RAY_COUNT - 1;
  /** Same block particles vanilla uses for its explosions */
  private static final WeightedList<ExplosionParticleInfo> BLOCK_PARTICLES = WeightedList.<ExplosionParticleInfo>builder()
    .add(new ExplosionParticleInfo(ParticleTypes.POOF, 0.5F, 1.0F))
    .add(new ExplosionParticleInfo(ParticleTypes.SMOKE, 1.0F, 1.0F))
    .build();
  /** Default predicate for which entities to match */
  public static final BiPredicate<Entity, Explosion> DEFAULT_ENTITY_PREDICATE = (entity, explosion) -> entity.isAlive() && !entity.ignoreExplosion(explosion) && !entity.isSpectator();

  protected final Level level;
  @Nullable
  protected final Entity source;
  protected final double x, y, z;
  protected final float radius;
  protected final boolean fire;
  protected final BlockInteraction blockInteraction;
  protected final DamageSource damageSource;
  protected final ExplosionDamageCalculator damageCalculator;
  /** Blocks to destroy, filled in by {@link #calculateHitBlocks()} */
  protected final List<BlockPos> toBlow = new ObjectArrayList<>();
  /** Knockback dealt to each player, sent to their client */
  protected final Map<Player, Vec3> hitPlayers = new HashMap<>();

  /** Maximum damage to deal; setting to 7*2*radius will match the vanilla explosion. */
  protected final float damage;
  /** Entity knockback scale. May be 0 to prevent knockback or negative to reverse knockback */
  protected final float knockback;
  /** Determines which entities are affected by this explosion */
  protected final Predicate<Entity> entityPredicate;
  /** If true, explosion damage bypasses the invulnerability time */
  protected final boolean bypassInvulnerableTime;

  public CustomExplosion(Level level, Vec3 location, float radius, @Nullable Entity sourceEntity, @Nullable BiPredicate<Entity,Explosion> entityPredicate, float damage, @Nullable DamageSource damageSource, float knockback, @Nullable ExplosionDamageCalculator damageCalculator, boolean placeFire, BlockInteraction blockInteraction, boolean bypassInvulnerableTime) {
    this.level = level;
    this.source = sourceEntity;
    this.x = location.x;
    this.y = location.y;
    this.z = location.z;
    this.radius = radius;
    this.fire = placeFire;
    this.blockInteraction = blockInteraction;
    this.damageSource = damageSource != null ? damageSource : level.damageSources().explosion(this);
    this.damageCalculator = damageCalculator != null ? damageCalculator : sourceEntity != null ? new EntityBasedExplosionDamageCalculator(sourceEntity) : new ExplosionDamageCalculator();
    BiPredicate<Entity,Explosion> predicate = Objects.requireNonNullElse(entityPredicate, DEFAULT_ENTITY_PREDICATE);
    this.entityPredicate = entity -> predicate.test(entity, this);
    this.damage = damage;
    this.knockback = knockback;
    this.bypassInvulnerableTime = bypassInvulnerableTime;
  }

  public CustomExplosion(Level level, Vec3 location, float radius, @Nullable Entity sourceEntity, @Nullable BiPredicate<Entity,Explosion> entityPredicate, float damage, @Nullable DamageSource damageSource, float knockback, @Nullable ExplosionDamageCalculator damageCalculator, boolean placeFire, BlockInteraction blockInteraction) {
    this(level, location, radius, sourceEntity, entityPredicate ,damage, damageSource, knockback, damageCalculator, placeFire, blockInteraction, false);
  }


  /* Explosion */

  @Override
  public ServerLevel level() {
    return (ServerLevel) level;
  }

  @Override
  public BlockInteraction getBlockInteraction() {
    return blockInteraction;
  }

  @Nullable
  @Override
  public LivingEntity getIndirectSourceEntity() {
    return Explosion.getIndirectSourceEntity(source);
  }

  @Nullable
  @Override
  public Entity getDirectSourceEntity() {
    return source;
  }

  @Override
  public float radius() {
    return radius;
  }

  @Override
  public Vec3 center() {
    return new Vec3(x, y, z);
  }

  @Override
  public boolean canTriggerBlocks() {
    if (blockInteraction != BlockInteraction.TRIGGER_BLOCK) {
      return false;
    }
    return source == null || !source.is(EntityTypes.BREEZE_WIND_CHARGE) || level().getGameRules().get(GameRules.MOB_GRIEFING);
  }

  @Override
  public boolean shouldAffectBlocklikeEntities() {
    boolean notWindCharge = source == null || !source.is(EntityTypes.BREEZE_WIND_CHARGE) && !source.is(EntityTypes.WIND_CHARGE);
    return level().getGameRules().get(GameRules.MOB_GRIEFING) ? notWindCharge : blockInteraction.shouldAffectBlocklikeEntities() && notWindCharge;
  }

  /** Checks if this explosion breaks or triggers blocks */
  public boolean interactsWithBlocks() {
    return blockInteraction != BlockInteraction.KEEP;
  }

  /** Blocks this explosion will hit */
  public List<BlockPos> getToBlow() {
    return toBlow;
  }


  /* Logic */

  /** Finds the blocks to hit, then damages and pushes entities. Blocks are not changed until {@link #finalizeExplosion()} */
  public void explode() {
    this.level.gameEvent(this.source, GameEvent.EXPLODE, center());
    calculateHitBlocks();
    damageAndPushEntities();
  }

  /** Calculates the list of blocks to hit; the actual block damage won't happen until {@link #finalizeExplosion()} */
  protected void calculateHitBlocks() {
    // optimization: if we are not interacting with blocks, no need to calculate blocks
    if (!interactsWithBlocks() && !fire) {
      return;
    }

    Set<BlockPos> set = new HashSet<>();
    // loop over a hollowed out 16x cube
    for (int rayX = 0; rayX < RAY_COUNT; rayX++) {
      for (int rayY = 0; rayY < RAY_COUNT; rayY++) {
        for (int rayZ = 0; rayZ < RAY_COUNT; rayZ++) {
          if (rayX == 0 || rayX == MAX_RAY || rayY == 0 || rayY == MAX_RAY || rayZ == 0 || rayZ == MAX_RAY) {
            // determine direction to go, then step in 0.3 unit vector increments
            double stepX = rayX * 2.0 / MAX_RAY - 1;
            double stepY = rayY * 2.0 / MAX_RAY - 1;
            double stepZ = rayZ * 2.0 / MAX_RAY - 1;
            double stepScale = 0.3f / Math.sqrt(stepX * stepX + stepY * stepY + stepZ * stepZ);
            stepX *= stepScale;
            stepY *= stepScale;
            stepZ *= stepScale;

            // keep moving in the direction of the ray until we run out of power; means blocks with high blast resistance shield those with less
            double targetX = this.x;
            double targetY = this.y;
            double targetZ = this.z;
            for (float power = this.radius * (0.7f + level.getRandom().nextFloat() * 0.6f); power > 0; power -= 0.225f) {
              BlockPos target = BlockPos.containing(targetX, targetY, targetZ);
              BlockState block = level.getBlockState(target);
              FluidState fluid = level.getFluidState(target);
              if (!level.isInWorldBounds(target)) {
                break;
              }

              // reduce power based on blast resistance
              Optional<Float> resistance = damageCalculator.getBlockExplosionResistance(this, level, target, block, fluid);
              if (resistance.isPresent()) {
                power -= (resistance.get() + 0.3f) * 0.3f;
              }

              // remove block if power is high enough
              // optimization: skip air if not placing fires to save network traffic
              if ((fire || !block.isAir()) && power > 0 && damageCalculator.shouldBlockExplode(this, level, target, block, power)) {
                set.add(target);
              }

              // vanilla difference - we moved the 0.3 multiplier to the original step variables to avoid needing to compute as often
              targetX += stepX;
              targetY += stepY;
              targetZ += stepZ;
            }
          }
        }
      }
    }
    toBlow.addAll(set);
  }

  /** Called to run the logic for damaging and blasting back entities in range */
  protected void damageAndPushEntities() {
    // skip running if we disabled both damage and knockback as there is nothing left to do
    if (damage <= 0 && knockback == 0) {
      return;
    }

    float diameter = this.radius * 2;
    // small behavior change: we filter the list of entities on fetch, meaning the event gets the filtered list
    List<Entity> list = this.level.getEntities(
      this.source,
      new AABB(Math.floor(this.x - diameter - 1),
               Math.floor(this.y - diameter - 1),
               Math.floor(this.z - diameter - 1),
               Math.floor(this.x + diameter + 1),
               Math.floor(this.y + diameter + 1),
               Math.floor(this.z + diameter + 1)),
      entityPredicate);
    EventHooks.onExplosionDetonate(this.level, this, list, diameter);

    // start pushing entities
    // this logic is for the most part identical to vanilla, except taking better advantage of vec3
    Vec3 center = center();
    for (Entity entity : list) {
      Vec3 dir = entity.position().subtract(center);
      double length = dir.length();
      double distance = length / diameter;
      if (distance <= 1) {
        // non-TNT uses eye height for explosion direction
        if (!(entity instanceof PrimedTnt)) {
          dir = dir.add(0, entity.getEyeY() - entity.getY(), 0);
          length = dir.length();
        }
        // vanilla change: a bit of tolerance on the length check to match normalize
        if (length > 1.0E-4D) {
          double strength = (1 - distance) * ServerExplosion.getSeenPercent(center, entity);
          if (damage > 0 && this.damageCalculator.shouldDamageEntity(this, entity)) {
            // vanilla change: instead of multiplying the damage by 7, we make that a parameter, which can be 0 for no damage
            int toDeal = (int) ((strength * strength + strength) / 2 * damage + 1);
            if (bypassInvulnerableTime) {
              ToolAttackUtil.hurtNoInvulnerableTime(entity, damageSource, toDeal);
            } else {
              entity.hurtServer(level(), damageSource, toDeal);
            }
          }

          // apply attribute to reduce knockback
          if (knockback != 0) {
            double adjustedStrength = strength * knockback;
            if (entity instanceof LivingEntity living) {
              adjustedStrength *= (1 - living.getAttributeValue(Attributes.EXPLOSION_KNOCKBACK_RESISTANCE));
            }
            Vec3 velocity = EventHooks.getExplosionKnockback(this.level, this, entity, dir.scale(adjustedStrength / length));
            entity.pushFromExplosion(velocity);
            if (entity instanceof Player player) {
              if (!player.isSpectator() && (!player.isCreative() || !player.getAbilities().flying)) {
                hitPlayers.put(player, velocity);
              }
            }
          }
          entity.onExplosionHit(this.source);
        }
      }
    }
  }

  /** Breaks or triggers the blocks found by {@link #calculateHitBlocks()}, then places fire if set */
  public void finalizeExplosion() {
    ServerLevel server = level();
    if (interactsWithBlocks()) {
      List<StackCollector> stacks = new ArrayList<>();
      List<BlockPos> shuffled = new ObjectArrayList<>(toBlow);
      Util.shuffle(shuffled, server.getRandom());
      for (BlockPos pos : shuffled) {
        server.getBlockState(pos).onExplosionHit(server, pos, this, (stack, position) -> addOrAppendStack(stacks, stack, position));
      }
      for (StackCollector stack : stacks) {
        Block.popResource(server, stack.pos, stack.stack);
      }
    }
    if (fire) {
      for (BlockPos pos : toBlow) {
        if (server.getRandom().nextInt(3) == 0 && server.getBlockState(pos).isAir() && server.getBlockState(pos.below()).isSolidRender()) {
          server.setBlockAndUpdate(pos, BaseFireBlock.getState(server, pos));
        }
      }
    }
  }

  /** Runs the logic on the server, syncing to the client. Based on ServerLevel#explode */
  public void handleServer() {
    if (level instanceof ServerLevel && !EventHooks.onExplosionStart(level, this)) {
      explode();
      finalizeExplosion();
      syncToClient();
    }
  }

  /** Tells nearby clients to play the explosion and apply player knockback */
  public void syncToClient() {
    if (level instanceof ServerLevel server) {
      Vec3 center = center();
      boolean small = radius < 2 || !interactsWithBlocks();
      Holder<SoundEvent> sound = SoundEvents.GENERIC_EXPLODE;
      for (ServerPlayer player : server.players()) {
        if (player.distanceToSqr(center) < 4096.0D) {
          player.connection.send(new ClientboundExplodePacket(
            center, radius, toBlow.size(), Optional.ofNullable(hitPlayers.get(player)),
            small ? ParticleTypes.EXPLOSION : ParticleTypes.EXPLOSION_EMITTER, sound, BLOCK_PARTICLES,
            source == null || !source.isSilent()));
        }
      }
    }
  }

  private static void addOrAppendStack(List<StackCollector> stacks, ItemStack stack, BlockPos pos) {
    for (StackCollector collector : stacks) {
      collector.tryMerge(stack);
      if (stack.isEmpty()) {
        return;
      }
    }
    stacks.add(new StackCollector(pos, stack));
  }

  /** Merges drops at one spot, as vanilla explosions do */
  private static class StackCollector {
    private final BlockPos pos;
    private ItemStack stack;

    private StackCollector(BlockPos pos, ItemStack stack) {
      this.pos = pos;
      this.stack = stack;
    }

    private void tryMerge(ItemStack input) {
      if (ItemEntity.areMergable(this.stack, input)) {
        this.stack = ItemEntity.merge(this.stack, input, 16);
      }
    }
  }
}
