package slimeknights.tconstruct.tools.logic;

import slimeknights.mantle.network.PacketHelper;
import com.jaymostinkering.neo.common.CommonHooks;
import net.minecraft.world.entity.EntityTypes;
import com.google.common.collect.Lists;
import com.google.common.collect.Multiset;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import net.minecraft.advancements.triggers.CriteriaTriggers;
import net.minecraft.core.Holder;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow.Pickup;
import net.minecraft.world.entity.projectile.hurtingprojectile.AbstractHurtingProjectile;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.HitResult.Type;
import net.minecraft.world.phys.Vec3;
import com.jaymostinkering.neo.bus.EventPriority;
import com.jaymostinkering.neo.bus.SubscribeEvent;
import com.jaymostinkering.neo.fml.common.EventBusSubscriber;
import net.fabricmc.fabric.api.entity.FakePlayer;
import com.jaymostinkering.neo.event.entity.EntityTeleportEvent;
import com.jaymostinkering.neo.event.entity.ProjectileImpactEvent;
import com.jaymostinkering.neo.event.entity.living.LivingDeathEvent;
import com.jaymostinkering.neo.event.entity.living.LivingDropsEvent;
import com.jaymostinkering.neo.event.entity.living.LivingEvent.LivingJumpEvent;
import com.jaymostinkering.neo.event.entity.living.LivingExperienceDropEvent;
import com.jaymostinkering.neo.event.entity.living.LivingFallEvent;
import com.jaymostinkering.neo.event.entity.living.LivingGetProjectileEvent;
import com.jaymostinkering.neo.event.entity.living.LivingKnockBackEvent;
import com.jaymostinkering.neo.event.entity.living.MobEffectEvent;
import com.jaymostinkering.neo.event.entity.player.CriticalHitEvent;
import com.jaymostinkering.neo.event.tick.EntityTickEvent;
import slimeknights.mantle.registration.MantleData;
import slimeknights.mantle.util.CombatHelper;
import slimeknights.mantle.util.RegistryHelper;
import slimeknights.tconstruct.TConstruct;
import slimeknights.tconstruct.common.Sounds;
import slimeknights.tconstruct.common.TinkerDamageTypes;
import slimeknights.tconstruct.common.TinkerTags;
import slimeknights.tconstruct.common.network.TinkerNetwork;
import slimeknights.tconstruct.library.TinkerAttributes;
import slimeknights.tconstruct.library.TinkerData;
import slimeknights.tconstruct.library.TinkerEffects;
import slimeknights.tconstruct.library.json.predicate.TinkerPredicate;
import slimeknights.tconstruct.library.modifiers.Modifier;
import slimeknights.tconstruct.library.modifiers.ModifierEntry;
import slimeknights.tconstruct.library.modifiers.ModifierHooks;
import slimeknights.tconstruct.library.modifiers.entity.ReusableProjectile;
import slimeknights.tconstruct.library.modifiers.hook.build.ConditionalStatModifierHook;
import slimeknights.tconstruct.library.modifiers.hook.interaction.GeneralInteractionModifierHook;
import slimeknights.tconstruct.library.tools.component.ModifierEntries;
import slimeknights.tconstruct.library.tools.component.VolatileFlags;
import slimeknights.tconstruct.library.tools.component.VolatileIntegers;
import slimeknights.tconstruct.library.tools.helper.ModifierUtil;
import slimeknights.tconstruct.library.tools.helper.ToolDamageUtil;
import slimeknights.tconstruct.library.tools.item.ranged.ModifiableBowItem.BallistaFilter;
import slimeknights.tconstruct.library.tools.stack.ToolStack;
import slimeknights.tconstruct.library.tools.stat.ToolStats;
import slimeknights.tconstruct.library.utils.SlimeBounceHandler;
import slimeknights.tconstruct.shared.effect.MagneticEffect;
import slimeknights.tconstruct.tools.modules.ranged.common.RestrictAngleModule;

import java.util.List;

/** Events to implement modifier specific behaviors, such as those defined by the tinker data keys. General hooks will typically be in {@link ToolEvents} */
@EventBusSubscriber(modid = TConstruct.MOD_ID)
public class ModifierEvents {
  @SubscribeEvent
  static void onKnockback(LivingKnockBackEvent event) {
    // apply crystalbound bonus
    int crystalbound = event.getEntity().getData(TinkerData.KNOCKBACK_ANGLE_RESTRICTION);
    if (crystalbound > 0) {
      RestrictAngleModule.onKnockback(event, crystalbound);
    }
  }

  /** Called on jumping to boost the jump height of the entity */
  @SubscribeEvent
  public static void onLivingJump(LivingJumpEvent event) {
    LivingEntity entity = event.getEntity();
    double boost = entity.getAttributeValue(TinkerAttributes.JUMP_BOOST);
    if (boost > 0) {
      entity.setDeltaMovement(entity.getDeltaMovement().add(0, boost * 0.1, 0));
    }
  }

  /** Prevents effects on the entity */
  @SubscribeEvent
  static void isPotionApplicable(MobEffectEvent.Applicable event) {
    Multiset<Holder<MobEffect>> multiset = event.getEntity().getData(TinkerData.EFFECT_IMMUNITY);
    // only grant immunity if the amount is high enough
    MobEffectInstance effectInstance = event.getEffectInstance();
    if (multiset.count(effectInstance.getEffect()) > effectInstance.getAmplifier()) {
      event.setResult(MobEffectEvent.Applicable.Result.DO_NOT_APPLY);
    }
  }

  /** Causes more gold armor to drop */
  @SubscribeEvent
  static void onLivingDrops(LivingDropsEvent event) {
    DamageSource source = event.getSource();
    if (source != null) {
      float gold = (float) event.getEntity().getAttributeValue(TinkerAttributes.CHRYSOPHILITE);
      if (gold > 0) {
        float extraChance = 0.04f * gold;
        LivingEntity target = event.getEntity();
        // check each slot for gold
        for (EquipmentSlot slot : EquipmentSlot.values()) {
          ItemStack stack = target.getItemBySlot(slot);
          RandomSource random = target.getRandom();
          // if the stack is gold, and it drops, we get it
          // don't have to worry about checking if it already dropped, the stacks are removed on drop
          if (!stack.isEmpty() && !EnchantmentHelper.hasVanishingCurse(stack) && stack.makesPiglinsNeutral(target) && random.nextFloat() < extraChance) {
            // mobs damage items on drop, its kinda weird
            if (stack.isDamageableItem()) {
              stack.setDamageValue(stack.getMaxDamage() - random.nextInt(1 + random.nextInt(Math.max(stack.getMaxDamage() - 3, 1))));
            }
            // remove stack to prevent further drops
            event.getDrops().add(CommonHooks.spawnAtLocation(target, stack));
            target.setItemSlot(slot, ItemStack.EMPTY);
          }
        }
      }
    }
  }

  /** Called when the player dies to store the item in the original inventory */
  @SubscribeEvent
  static void onLivingDeath(LivingDeathEvent event) {
    // if a projectile kills the target, mark the projectile level
    DamageSource source = event.getSource();
    if (source.getDirectEntity() instanceof Projectile projectile) {
      ModifierEntries modifiers = ModifierEntries.get(projectile);
      if (!modifiers.isEmpty()) {
        // copy the experience multiplier from arrow to entity
        // if unset, this serves to prevent experience boosts from the held tool
        event.getEntity().setData(TinkerData.EXPERIENCE_MULTIPLIER, projectile.getData(TinkerData.EXPERIENCE_MULTIPLIER));
      }
    }
    // this is the latest we can add slot markers to the items so we can return them to slots
    LivingEntity entity = event.getEntity();
    if (!entity.level().getGameRules().getBoolean(GameRules.KEEP_INVENTORY) && entity instanceof Player player && !(player instanceof FakePlayer)) {
      // start with the hotbar, must be soulbound or soul belt
      boolean soulBelt = player.getData(TinkerData.SOUL_BELT) > 0;
      Inventory inventory = player.getInventory();
      int hotbarSize = Inventory.getSelectionSize();
      for (int i = 0; i < hotbarSize; i++) {
        ItemStack stack = inventory.getItem(i);
        if (!stack.isEmpty() && (soulBelt || VolatileFlags.hasFlag(stack, VolatileFlags.SOULBOUND))) {
          stack.set(MantleData.SOULBOUND_SLOT, i);
        }
      }
      // rest of the inventory, only check soulbound (no modifier that moves non-soulbound currently)
      // note this includes armor and offhand
      int totalSize = inventory.getContainerSize();
      for (int i = hotbarSize; i < totalSize; i++) {
        ItemStack stack = inventory.getItem(i);
        if (!stack.isEmpty() && VolatileFlags.hasFlag(stack, VolatileFlags.SOULBOUND)) {
          stack.set(MantleData.SOULBOUND_SLOT, i);
        }
      }
    }
  }


  /* Experience */

  @SubscribeEvent
  static void onExperienceDrop(LivingExperienceDropEvent event) {
    // boost entity experience if they are under the effects of experienced
    LivingEntity entity = event.getEntity();
    double multiplier = 1 + TinkerEffects.getLevel(entity, TinkerEffects.experienced);

    // always add armor boost, unfortunately no good way to stop shield stuff here
    Player player = event.getAttackingPlayer();
    // if the target was killed by an experienced arrow, use that level
    Float projectileBoost = entity.getExistingDataOrNull(TinkerData.EXPERIENCE_MULTIPLIER);
    if (projectileBoost != null) {
      multiplier *= projectileBoost;
    // being -1 means no projectile was involved, so boost by held tool
    } else if (player != null) {
      ToolStack tool = Modifier.getHeldTool(player, ModifierUtil.getLootingSlot(player));
      if (tool != null) {
        multiplier *= ConditionalStatModifierHook.getModifiedStat(tool, player, ToolStats.EXPERIENCE_MULTIPLIER);
      }
    }
    event.setDroppedExperience((int) (event.getDroppedExperience() * multiplier));
  }

  /** Boosts critical hit damage */
  @SubscribeEvent
  static void onCritical(CriticalHitEvent event) {
    // force critical if not already critical and in the air
    LivingEntity living = event.getEntity();

    // critical boost is defined where the base value is 150%, setting smaller amounts can reduce the critical damage
    // this event however is defined in terms of adding or subtracting critical, so just treat it as additive
    Holder<Attribute> attribute = TinkerAttributes.CRITICAL_DAMAGE.get();
    double criticalBoost = living.getAttributeValue(attribute) - attribute.getDefaultValue();
    if (criticalBoost > 0) {
      // make it critical if we meet our simpler conditions, note this does not boost attack damage
      if (!event.isCriticalHit() && TinkerPredicate.AIRBORNE.matches(living)) {
        event.setCriticalHit(true);
      }

      // if we either were or became critical, time to boost
      if (event.isCriticalHit()) {
        // adds +5% critical hit per level
        event.setDamageMultiplier((float) (event.getDamageMultiplier() + criticalBoost));
      }
    }
  }

  @SubscribeEvent
  static void onPotionStart(MobEffectEvent.Added event) {
    MobEffectInstance newEffect = event.getEffectInstance();
    if (!newEffect.isInfiniteDuration() && !newEffect.getCurativeItems().isEmpty()) {
      // use two different stats based on whether the effect is beneficial
      boolean beneficial = newEffect.getEffect().isBeneficial();
      LivingEntity entity = event.getEntity();
      double multiplier = entity.getAttributeValue(beneficial ? TinkerAttributes.GOOD_EFFECT_DURATION : TinkerAttributes.BAD_EFFECT_DURATION);
      if (multiplier != 1) {
        // adjust duration as requested
        newEffect.duration = Math.max(1, (int)(newEffect.getDuration() * multiplier));
      }
    }
  }

  /** Called when an entity lands to handle bouncing */
  @SubscribeEvent
  static void bounceOnFall(LivingFallEvent event) {
    LivingEntity living = event.getEntity();
    // using fall distance as the event distance could be reduced by jump boost
    if (living == null || (living.fallDistance < 3 && living.getDeltaMovement().y > -0.3) || living.fallDistance <= living.getAttributeValue(Attributes.STEP_HEIGHT) - 0.1) {
      return;
    }
    // can the entity bounce?
    if (living.getAttributeValue(TinkerAttributes.BOUNCY) < 1) {
      return;
    }

    // reduced fall damage when crouching
    if (living.isSuppressingBounce()) {
      event.setDamageMultiplier(0.5f);
      return;
    } else {
      event.setDamageMultiplier(0.0f);
    }

    // server players behave differently than non-server players, they have no velocity during the event, so we need to reverse engineer it
    Vec3 motion = living.getDeltaMovement();
    if (living instanceof ServerPlayer) {
      // velocity is lost on server players, but we dont have to defer the bounce
      double gravity = living.getAttributeValue(Attributes.GRAVITY);
      double time = Math.sqrt(living.fallDistance / gravity);
      double velocity = gravity * time;
      living.setDeltaMovement(motion.x / 0.975f, velocity, motion.z / 0.975f);
      living.syncVelocity = true;

      // preserve momentum
      SlimeBounceHandler.addBounceHandler(living);
    } else {
      // for non-players, need to defer the bounce
      // only slow down half as much when bouncing
      float factor = living.fallDistance < 2 ? -0.7f : -0.9f;
      living.setDeltaMovement(motion.x / 0.975f, motion.y * factor, motion.z / 0.975f);
      SlimeBounceHandler.addBounceHandler(living, living.getDeltaMovement());
    }
    // update airborn status
    event.setDistance(0.0F);
    if (!living.level().isClientSide()) {
      living.needsSync = true;
      event.setCanceled(true);
      living.setOnGround(false); // need to be on ground for server to process this event
    }
    living.playSound(Sounds.SLIMY_BOUNCE.getSound(), 1f, 1f);
  }

  @SubscribeEvent
  static void onProjectile(LivingGetProjectileEvent event) {
    // the held projectile method is not stack sensitive, so use this instead
    ItemStack bow = event.getProjectileWeaponItemStack();
    ItemStack ammo = event.getProjectileItemStack();
    // if the bow supports it, and we currently have arrows or nothing, we have a chance to swap the ammo
    // skip if the b
    if (bow.is(TinkerTags.Items.BALLISTAS) && VolatileFlags.hasFlag(bow, VolatileFlags.BALLISTA) && (ammo.isEmpty() || ammo.is(ItemTags.ARROWS))) {
      // check active flag
      BallistaFilter flag = bow.getOrDefault(TinkerData.BALLISTA_FILTER, BallistaFilter.UNSET);

      // if requesting a held ballista or haven't decided, find it in either hand
      if (flag.checkHand()) {
        // try both hands, but don't return the bow itself
        LivingEntity entity = event.getEntity();
        ItemStack check = entity.getOffhandItem();
        if (check != bow && check.is(TinkerTags.Items.BALLISTA_AMMO)) {
          event.setProjectileItemStack(check);
        }
        check = entity.getMainHandItem();
        if (check != bow && check.is(TinkerTags.Items.BALLISTA_AMMO)) {
          event.setProjectileItemStack(check);
        }
        // if requesting a ballista from the quiver, cancel whatever stack we got from inventory
      } else if (flag == BallistaFilter.QUIVER) {
        event.setProjectileItemStack(ItemStack.EMPTY);
      }
    }
  }

  @SubscribeEvent(priority = EventPriority.LOW) // lower priority so general modifier hook runs first
  static void projectileImpact(ProjectileImpactEvent event) {
    Entity entity = event.getEntity();
    Level level = entity.level();
    Projectile projectile = event.getProjectile();
    HitResult hit = event.getRayTraceResult();
    if (hit.getType() == Type.ENTITY && ((EntityHitResult) hit).getEntity() instanceof LivingEntity target) {
      // reflecting //
      // handle blacklist for projectiles
      if (!level.isClientSide() && !RegistryHelper.contains(TinkerTags.EntityTypes.REFLECTING_BLACKLIST, projectile.getType()) && target != projectile.getOwner() && target.isUsingItem()) {
        ItemStack stack = target.getUseItem();
        // living entity must be using one of our shields
        if (stack.is(TinkerTags.Items.SHIELDS)) {
          ToolStack tool = ToolStack.from(stack);
          // make sure we actually have the modifier
          int reflectingTime = VolatileIntegers.get(tool, VolatileIntegers.REFLECTING);
          if (reflectingTime > 0) {
            ModifierEntry activeModifier = GeneralInteractionModifierHook.getActiveModifier(tool);
            if (activeModifier != ModifierEntry.EMPTY) {
              GeneralInteractionModifierHook hook = activeModifier.getHook(ModifierHooks.GENERAL_INTERACT);
              int time = hook.getUseDuration(tool, activeModifier) - target.getUseItemRemainingTicks();
              // must be blocking, started blocking within the last 2*level seconds, and be within the block angle
              if (hook.getUseAction(tool, activeModifier) == ItemUseAnimation.BLOCK
                && (time >= 5 && time < reflectingTime)
                && InteractionHandler.canBlock(target, projectile.position(), tool)) {

                // time to actually reflect, this code is strongly based on code from the Parry mod
                // take ownership of the projectile so it counts as a player kill, except in the case of fishing bobbers
                if (!RegistryHelper.contains(TinkerTags.EntityTypes.REFLECTING_PRESERVE_OWNER, projectile.getType())) {
                  // arrows are dumb and mutate their pickup status when owner is set, so disagree and set it back
                  if (projectile instanceof AbstractArrow arrow) {
                    Pickup pickup = arrow.pickup;
                    arrow.setOwner(target);
                    arrow.pickup = pickup;
                  } else {
                    projectile.setOwner(target);
                  }
                  projectile.leftOwner = true;
                }

                Vec3 reboundAngle = target.getLookAngle();
                // use the shield accuracy and velocity stats when reflecting
                float velocity = ConditionalStatModifierHook.getModifiedStat(tool, target, ToolStats.VELOCITY) * 1.1f;
                projectile.shoot(reboundAngle.x, reboundAngle.y, reboundAngle.z, velocity, ModifierUtil.getInaccuracy(tool, target));
                if (projectile instanceof AbstractHurtingProjectile hurting) {
                  hurting.xPower = reboundAngle.x * 0.1;
                  hurting.yPower = reboundAngle.y * 0.1;
                  hurting.zPower = reboundAngle.z * 0.1;
                }
                if (target.getType() == EntityTypes.PLAYER) {
                  PacketHelper.sendVanillaPacket(target, new ClientboundSetEntityMotionPacket(projectile));
                }
                level.playSound(null, target.blockPosition(), SoundEvents.SHIELD_BLOCK.value(), SoundSource.PLAYERS, 1.0F, 1.5F + level.getRandom().nextFloat() * 0.4F);
                event.setCanceled(true);
                // damage the shield, and stop using it if needed
                if (ToolDamageUtil.damageAnimated(tool, 3, target, target.getUsedItemHand())) {
                  target.stopUsingItem();
                  entity.playSound(SoundEvents.SHIELD_BREAK.value(), 0.8F, 0.8F + entity.level().getRandom().nextFloat() * 0.4F);
                }
              }
            }
          }
        }
      }

      // enderference //
      // TODO: this is a lot of code to make enderference work. A mixin would likely be better and provide better compatability
      // endermen are hardcoded to not take arrow damage, so disagree by reimplementing arrow damage right here
      // blacklist lets us not run on tridents or thrown tools. Former does not work with enderference, latter does so internally
      EntityType<?> projectileType = projectile.getType();
      if (TinkerEffects.needsEnderferenceOverride(target) && !projectileType.is(TinkerTags.EntityTypes.ENDERFERENCE_ARROW_BLACKLIST) && projectile instanceof AbstractArrow arrow) {
        // first, give up if we reached pierce capacity, and ensure list are created
        int pierce = arrow.getPierceLevel();
        if (pierce > 0) {
          if (arrow.piercingIgnoreEntityIds == null) {
            arrow.piercingIgnoreEntityIds = new IntOpenHashSet(5);
          }
          if (arrow.piercedAndKilledEntities == null) {
            arrow.piercedAndKilledEntities = Lists.newArrayListWithCapacity(5);
          }
          if (arrow.piercingIgnoreEntityIds.size() >= pierce + 1) {
            ReusableProjectile.discard(projectile);
            event.setCanceled(true);
            return;
          }
          arrow.piercingIgnoreEntityIds.add(target.getId());
        }

        // calculate damage, bonus on crit
        int damage = Mth.ceil(Mth.clamp(arrow.getDeltaMovement().length() * arrow.baseDamage, 0.0D, Integer.MAX_VALUE));
        if (arrow.isCritArrow()) {
          damage = (int) Math.min(target.getRandom().nextInt(damage / 2 + 2) + (long) damage, Integer.MAX_VALUE);
        }

        // create damage source, don't use projectile sources as that makes endermen ignore it
        Entity owner = arrow.getOwner();
        DamageSource damageSource = CombatHelper.damageSource(TinkerDamageTypes.MELEE_ARROW, projectile, owner);
        LivingEntity livingOwner = ModifierUtil.asLiving(owner);
        if (livingOwner != null) {
          livingOwner.setLastHurtMob(target);
        }

        // handle fire
        int remainingFire = target.getRemainingFireTicks();
        if (arrow.isOnFire()) {
          target.igniteForSeconds(5);
        }

        // hurt the enderman
        if (CommonHooks.hurt(target, damageSource, (float) damage)) {
          if (!level.isClientSide() && pierce <= 0) {
            target.setArrowCount(target.getArrowCount() + 1);
          }

          // knockback from punch
          int knockback = arrow.getKnockback();
          if (knockback > 0) {
            Vec3 knockbackVec = arrow.getDeltaMovement().multiply(1.0D, 0.0D, 1.0D).normalize().scale(knockback * 0.6D);
            if (knockbackVec.lengthSqr() > 0.0D) {
              target.push(knockbackVec.x, 0.1D, knockbackVec.z);
            }
          }

          if (!level.isClientSide() && livingOwner != null) {
            EnchantmentHelper.doPostHurtEffects(target, livingOwner);
            EnchantmentHelper.doPostDamageEffects(livingOwner, target);
          }

          arrow.doPostHurtEffects(target);

          if (!target.isAlive() && arrow.piercedAndKilledEntities != null) {
            arrow.piercedAndKilledEntities.add(target);
          }

          if (!level.isClientSide() && arrow.shotFromCrossbow() && owner instanceof ServerPlayer player) {
            if (arrow.piercedAndKilledEntities != null) {
              CriteriaTriggers.KILLED_BY_CROSSBOW.trigger(player, arrow.piercedAndKilledEntities);
            } else if (!target.isAlive()) {
              CriteriaTriggers.KILLED_BY_CROSSBOW.trigger(player, List.of(target));
            }
          }

          arrow.playSound(arrow.soundEvent, 1.0F, 1.2F / (target.getRandom().nextFloat() * 0.2F + 0.9F));
          if (pierce <= 0) {
            ReusableProjectile.discard(projectile);
          }
        } else {
          // reset fire and drop the arrow
          target.setRemainingFireTicks(remainingFire);
          arrow.setDeltaMovement(arrow.getDeltaMovement().scale(-0.1D));
          arrow.setYRot(arrow.getYRot() + 180.0F);
          arrow.yRotO += 180.0F;
          if (!level.isClientSide() && arrow.getDeltaMovement().lengthSqr() < 1.0E-7D) {
            if (arrow.pickup == AbstractArrow.Pickup.ALLOWED) {
              arrow.spawnAtLocation(arrow.getPickupItem(), 0.1F);
            }

            ReusableProjectile.discard(projectile);
          }
        }
        // cancel event so arrow does not bounce
        event.setCanceled(true);
      }
    }
  }

  @SubscribeEvent
  static void onTeleport(EntityTeleportEvent event) {
    if (event.getEntity() instanceof LivingEntity living && living.hasEffect(TinkerEffects.enderference)) {
      event.setCanceled(true);
    }
  }

  /** Called to perform the magnet for armor */
  @SubscribeEvent
  static void onLivingTick(EntityTickEvent.Post event) {
    Entity entity = event.getEntity();
    if (!entity.isSpectator() && (entity.tickCount & 1) == 0) {
      int level = entity.getData(TinkerData.MAGNET);
      if (level > 0) {
        MagneticEffect.applyMagnet(entity, level - 1);
      }
    }
  }
}
