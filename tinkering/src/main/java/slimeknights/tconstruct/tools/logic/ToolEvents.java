package slimeknights.tconstruct.tools.logic;

import net.minecraft.world.entity.EntityTypes;
import com.google.common.collect.Multiset;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.equipment.Equippable;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.BeehiveBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.CarvedPumpkinBlock;
import net.minecraft.world.level.block.entity.BeehiveBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import com.jaymostinkering.neo.bus.EventPriority;
import com.jaymostinkering.neo.bus.SubscribeEvent;
import com.jaymostinkering.neo.fml.common.EventBusSubscriber;
import com.jaymostinkering.neo.common.util.TriState;
import com.jaymostinkering.neo.event.enchanting.EnchantedBlockLootEvent;
import com.jaymostinkering.neo.event.enchanting.EnchantedEntityLootEvent;
import com.jaymostinkering.neo.event.entity.ProjectileImpactEvent;
import com.jaymostinkering.neo.event.entity.living.LivingAttackEvent;
import com.jaymostinkering.neo.event.entity.living.LivingDamageEvent;
import com.jaymostinkering.neo.event.entity.living.LivingEvent.LivingTickEvent;
import com.jaymostinkering.neo.event.entity.living.LivingEvent.LivingVisibilityEvent;
import com.jaymostinkering.neo.event.entity.living.LivingHurtEvent;
import com.jaymostinkering.neo.event.entity.player.PlayerEvent;
import slimeknights.mantle.data.predicate.damage.DamageSourcePredicate;
import slimeknights.tconstruct.TConstruct;
import slimeknights.tconstruct.common.TinkerDamageTypes;
import slimeknights.tconstruct.common.TinkerTags;
import slimeknights.tconstruct.common.config.Config;
import slimeknights.tconstruct.library.TinkerAttributes;
import slimeknights.tconstruct.library.TinkerData;
import slimeknights.tconstruct.library.TinkerEffects;
import slimeknights.tconstruct.library.events.TinkerToolEvent.ToolHarvestEvent;
import slimeknights.tconstruct.library.json.predicate.EntityTargetPredicate;
import slimeknights.tconstruct.library.modifiers.ModifierEntry;
import slimeknights.tconstruct.library.modifiers.ModifierHooks;
import slimeknights.tconstruct.library.modifiers.ModifierId;
import slimeknights.tconstruct.library.modifiers.hook.armor.ModifyDamageModifierHook;
import slimeknights.tconstruct.library.modifiers.hook.armor.OnAttackedModifierHook;
import slimeknights.tconstruct.library.modifiers.hook.armor.ProtectionModifierHook;
import slimeknights.tconstruct.library.modifiers.hook.combat.EntityLootEnchantmentModifierHook;
import slimeknights.tconstruct.library.modifiers.hook.mining.BreakSpeedContext;
import slimeknights.tconstruct.library.modifiers.hook.ranged.ProjectileHitModifierHook;
import slimeknights.tconstruct.library.module.ModuleHook;
import slimeknights.tconstruct.library.tools.component.ModifierEntries;
import slimeknights.tconstruct.library.tools.context.BlockLootContext;
import slimeknights.tconstruct.library.tools.context.EquipmentContext;
import slimeknights.tconstruct.library.tools.context.EquipmentIterator.EquipmentEntry;
import slimeknights.tconstruct.library.tools.context.ToolAttackContext;
import slimeknights.tconstruct.library.tools.definition.ModifiableArmorMaterial;
import slimeknights.tconstruct.library.tools.definition.module.mining.IsEffectiveToolHook;
import slimeknights.tconstruct.library.tools.helper.ArmorUtil;
import slimeknights.tconstruct.library.tools.helper.ModifierUtil;
import slimeknights.tconstruct.library.tools.helper.ToolDamageUtil;
import slimeknights.tconstruct.library.tools.stack.ToolStack;
import slimeknights.tconstruct.library.tools.stack.ToolStackView;
import slimeknights.tconstruct.library.tools.stat.ToolStats;
import slimeknights.tconstruct.library.utils.BlockSideHitListener;
import slimeknights.tconstruct.tools.TinkerModifiers;

import java.util.List;
import java.util.Objects;

/**
 * Event subscriber for tool events
 */
@EventBusSubscriber(modid = TConstruct.MOD_ID)
public class ToolEvents {
  @SubscribeEvent
  static void onBreakSpeed(PlayerEvent.BreakSpeed event) {
    Player player = event.getEntity();

    // tool break speed hook
    ItemStack stack = player.getMainHandItem();
    if (stack.is(TinkerTags.Items.HARVEST)) {
      ToolStack tool = ToolStack.from(stack);
      if (!tool.isBroken()) {
        List<ModifierEntry> modifiers = tool.getModifierList();
        if (!modifiers.isEmpty()) {
          // build context
          BreakSpeedContext context = new BreakSpeedContext.Event(
            event,
            BlockSideHitListener.getSideHit(event.getEntity()),
            IsEffectiveToolHook.isEffective(tool, event.getState()),
            BreakSpeedContext.getMiningModifier(event.getEntity())
          );

          // run each modifier hook
          float speed = event.getNewSpeed();
          for (ModifierEntry entry : tool.getModifierList()) {
            speed = entry.getHook(ModifierHooks.BREAK_SPEED).modifyBreakSpeed(tool, entry, context, speed);
            // if any modifier cancels mining, stop right here
            if (speed < 0 || event.isCanceled()) {
              break;
            }
          }
          // update the speed
          event.setNewSpeed(speed);
        }
      }
    }
  }

  @SubscribeEvent
  static void onHarvest(ToolHarvestEvent event) {
    // prevent processing if already processed
    if (event.getAllowHarvest() != TriState.DEFAULT) {
      return;
    }
    BlockState state = event.getState();
    Block block = state.getBlock();
    Level world = event.getWorld();
    BlockPos pos = event.getPos();

    // carve pumpkins
    if (block == Blocks.PUMPKIN) {
      Direction facing = event.getContext().getClickedFace();
      if (facing.getAxis() == Direction.Axis.Y) {
        facing = event.getContext().getHorizontalDirection().getOpposite();
      }
      // carve block
      world.playSound(null, pos, SoundEvents.PUMPKIN_CARVE, SoundSource.BLOCKS, 1.0F, 1.0F);
      world.setBlock(pos, Blocks.CARVED_PUMPKIN.defaultBlockState().setValue(CarvedPumpkinBlock.FACING, facing), 11);
      // spawn seeds
      ItemEntity itemEntity = new ItemEntity(
        world,
        pos.getX() + 0.5D + facing.getStepX() * 0.65D,
        pos.getY() + 0.1D,
        pos.getZ() + 0.5D + facing.getStepZ() * 0.65D,
        new ItemStack(Items.PUMPKIN_SEEDS, 4));
      itemEntity.setDeltaMovement(
        0.05D * facing.getStepX() + world.getRandom().nextDouble() * 0.02D,
        0.05D,
        0.05D * facing.getStepZ() + world.getRandom().nextDouble() * 0.02D);
      world.addFreshEntity(itemEntity);
      event.setAllowHarvest(TriState.TRUE);
    }

    // hives: get the honey
    if (block instanceof BeehiveBlock beehive) {
      int level = state.getValue(BeehiveBlock.HONEY_LEVEL);
      if (level >= 5) {
        // first, spawn the honey
        world.playSound(null, pos, SoundEvents.BEEHIVE_SHEAR, SoundSource.NEUTRAL, 1.0F, 1.0F);
        Block.popResource(world, pos, new ItemStack(Items.HONEYCOMB, 3));

        // if not smoking, make the bees angry
        if (!CampfireBlock.isSmokeyPos(world, pos)) {
          if (beehive.hiveContainsBees(world, pos)) {
            beehive.angerNearbyBees(world, pos);
          }
          beehive.releaseBeesAndResetHoneyLevel(world, state, pos, event.getPlayer(), BeehiveBlockEntity.BeeReleaseStatus.EMERGENCY);
        } else {
          beehive.resetHoneyLevel(world, state, pos);
        }
        event.setAllowHarvest(TriState.TRUE);
      } else {
        event.setAllowHarvest(TriState.FALSE);
      }
    }
  }

  @SubscribeEvent(priority = EventPriority.LOW)
  static void livingAttack(LivingAttackEvent event) {
    LivingEntity entity = event.getEntity();
    // client side always returns false, so this should be fine?
    if (entity.level().isClientSide() || entity.isDeadOrDying()) {
      return;
    }
    // I cannot think of a reason to run when invulnerable
    DamageSource source = event.getSource();
    if (!(entity.level() instanceof ServerLevel hurtLevel) || entity.isInvulnerableTo(hurtLevel, source)) {
      return;
    }

    // a lot of counterattack hooks want to detect direct attacks, so save time by calculating once
    boolean isDirectDamage = OnAttackedModifierHook.isDirectDamage(source);

    // determine if there is any modifiable armor, handles the target wearing modifiable armor
    EquipmentContext context = new EquipmentContext(entity);
    float amount = event.getAmount();
    if (context.hasModifiableArmor()) {
      // first we need to determine if any of the four slots want to cancel the event
      for (EquipmentSlot slotType : EquipmentSlot.values()) {
        ToolStackView toolStack = context.getValidTool(slotType);
        if (toolStack != null && !toolStack.isBroken()) {
          for (ModifierEntry entry : toolStack.getModifierList()) {
            if (entry.getHook(ModifierHooks.DAMAGE_BLOCK).isDamageBlocked(toolStack, entry, context, slotType, source, amount)) {
              event.setCanceled(true);
              return;
            }
          }
        }
      }

      // then we need to determine if any want to respond assuming its not canceled
      OnAttackedModifierHook.handleAttack(ModifierHooks.ON_ATTACKED, context, source, amount, isDirectDamage);
    }

    // next, consider the attacker is wearing modifiable armor
    Entity attacker = source.getEntity();
    if (attacker instanceof LivingEntity livingAttacker) {
      context = new EquipmentContext(livingAttacker);
      if (context.hasModifiableArmor()) {
        for (EquipmentSlot slotType : ModifiableArmorMaterial.ARMOR_SLOTS) {
          ToolStackView toolStack = context.getToolInSlot(slotType);
          if (toolStack != null && !toolStack.isBroken()) {
            for (ModifierEntry entry : toolStack.getModifierList()) {
              entry.getHook(ModifierHooks.DAMAGE_DEALT).onDamageDealt(toolStack, entry, context, slotType, entity, source, amount, isDirectDamage);
            }
          }
        }
      }
    }
  }

  /**
   * Determines how much to damage armor based on the given damage to the player
   * @param damage  Amount to damage the player
   * @return  Amount to damage the armor
   */
  private static int getArmorDamage(float damage) {
    damage /= 4;
    if (damage < 1) {
      return 1;
    }
    return (int)damage;
  }

  /** Modifier ID used for the extra correction damage on armor. Needs to be a "real modifier" for the tag so we use protection as a reasonable enough source. */
  private static final ModifierId ARMOR_DAMAGE = ModifierId.create(TConstruct.MOD_ID, "protection");

  // low priority to minimize conflict as we apply reduction as if we are the final change to damage before vanilla
  @SubscribeEvent(priority = EventPriority.LOW)
  static void livingHurt(LivingHurtEvent event) {
    LivingEntity entity = event.getEntity();

    // determine if there is any modifiable armor, if not nothing to do
    DamageSource source = event.getSource();
    EquipmentContext context = new EquipmentContext(entity);
    float vanillaModifier = 0;
    float modifierValue = 0;
    float originalDamage = event.getAmount();

    Entity attacker = source.getEntity();
    if (attacker instanceof LivingEntity living) {
      // boost damage based on monster's melee weapon
      if (Config.COMMON.allowMonsterMeleeModifiers.get() && source.is(TinkerTags.DamageTypes.MODIFIER_WHITELIST) && !living.is(TinkerTags.EntityTypes.DAMAGE_MODIFIER_BLACKLIST)) {
        ItemStack weapon = living.getMainHandItem();
        if (!weapon.isEmpty()) {
            if (weapon.is(TinkerTags.Items.MELEE_WEAPON)) {
              ToolStackView tool = ToolStack.from(weapon);
              // already know the player is null
              ToolAttackContext meleeContext = ToolAttackContext.attacker(living, null).target(entity).applyAttributes().build();
              float baseDamage = originalDamage;
              for (ModifierEntry entry : tool.getModifiers()) {
                  originalDamage = entry.getHook(ModifierHooks.MONSTER_MELEE_DAMAGE).getMeleeDamage(tool, entry, meleeContext, baseDamage, originalDamage);
              }
            }
        } else {// unarmed
          // not consider adding non-chest armor to the unarmed tag
          ItemStack unarmed = living.getItemBySlot(EquipmentSlot.CHEST);
          if (!unarmed.isEmpty() && unarmed.is(TinkerTags.Items.UNARMED)) {
            // get the melee damage attribute
            float damageAttr = (float) entity.getAttributeValue(Attributes.ATTACK_DAMAGE);
            ToolStackView tool = ToolStack.from(unarmed);
            // already know the player is null
            ToolAttackContext meleeContext = ToolAttackContext.attacker(living, null).target(entity).toolAttributes(tool).addBaseDamage(originalDamage - damageAttr).slot(EquipmentSlot.CHEST, InteractionHand.MAIN_HAND).build();
            originalDamage = meleeContext.getBaseDamage();
            float baseDamage = originalDamage;
            for (ModifierEntry entry : tool.getModifiers()) {
              originalDamage = entry.getHook(ModifierHooks.MONSTER_MELEE_DAMAGE).getMeleeDamage(tool, entry, meleeContext, baseDamage, originalDamage);
            }
          }
        }
      }

      // run shulking global damage "boost", its a bit hardcoded Java wise to make it softcoded in JSON
      if (attacker.isCrouching()) {
        double crouchMultiplier = living.getAttributeValue(TinkerAttributes.CROUCH_DAMAGE_MULTIPLIER);
        if (crouchMultiplier != 0) {
          originalDamage *= (float) crouchMultiplier;
        }
      }
    }

    // conducting - boosts damage from fire
    if (source.is(TinkerTags.DamageTypes.FIRE_PROTECTION)) {
      int level = TinkerEffects.getLevel(entity, TinkerEffects.conductive);
      if (level > 0) {
        originalDamage *= (float) Math.pow(2, level);
      }
    }
    // venom - boosts damage from magic
    if (source.is(TinkerTags.DamageTypes.MAGIC_PROTECTION)) {
      int level = TinkerEffects.getLevel(entity, TinkerEffects.venom);
      if (level > 0) {
        originalDamage *= (float) Math.pow(2, level);
      }
    }
    
    // ensure any changes made so far apply, though we may change it again
    event.setAmount(originalDamage);

    // for our own armor, we have boosts from modifiers to consider
    if (context.hasModifiableArmor()) {
      // first, allow modifiers to change the damage being dealt and respond to it happening
      originalDamage = ModifyDamageModifierHook.modifyDamageTaken(ModifierHooks.MODIFY_HURT, context, source, originalDamage, OnAttackedModifierHook.isDirectDamage(source));
      event.setAmount(originalDamage);
      if (originalDamage <= 0) {
        event.setCanceled(true);
        return;
      }

      // remaining logic is reducing damage like vanilla protection
      // fetch vanilla enchant level, assuming its not bypassed in vanilla
      if (DamageSourcePredicate.CAN_PROTECT.matches(source)) {
        modifierValue = vanillaModifier = vanillaProtection(entity, source);
      }

      // next, determine how much tinkers armor wants to change it
      // note that armor modifiers can choose to block "absolute damage" if they wish, currently just starving damage I think
      for (EquipmentEntry entry : context.iterateTools()) {
        ModifierEntry modifier = entry.modifier();
        modifierValue = modifier.getHook(ModifierHooks.PROTECTION).getProtectionModifier(entry.tool(), modifier, context, entry.slot(), source, modifierValue);
      }

      // give slimes a 4x armor boost
      if (entity.is(TinkerTags.EntityTypes.SMALL_ARMOR)) {
        modifierValue *= 4;
      }
    } else if (DamageSourcePredicate.CAN_PROTECT.matches(source) && entity.is(TinkerTags.EntityTypes.SMALL_ARMOR)) {
      vanillaModifier = vanillaProtection(entity, source);
      modifierValue = vanillaModifier * 4;
    }

    // if we changed anything, run our logic. Changing the cap has 2 problematic cases where same value will work:
    // * increased cap and vanilla is over the vanilla cap
    // * decreased cap and vanilla is now under the cap
    // that said, don't actually care about cap unless we have some protection, can use vanilla to simplify logic
    float cap = 20f;
    if (modifierValue > 0) {
      cap = (float) ProtectionModifierHook.getProtectionCap(entity);
    }
    if (vanillaModifier != modifierValue || (cap > 20 && vanillaModifier > 20) || (cap < 20 && vanillaModifier > cap)) {
      // fetch armor and toughness if blockable, passing in 0 to the logic will skip the armor calculations
      float armor = 0, toughness = 0;
      if (!source.is(DamageTypeTags.BYPASSES_ARMOR)) {
        armor = entity.getArmorValue();
        toughness = (float)entity.getAttributeValue(Attributes.ARMOR_TOUGHNESS);
      }

      // set the final dealt damage
      float finalDamage = ArmorUtil.getDamageForEvent(originalDamage, armor, toughness, vanillaModifier, modifierValue, cap);
      event.setAmount(finalDamage);

      // armor is damaged less as a result of our math, so damage the armor based on the difference if there is one
      if (!source.is(DamageTypeTags.BYPASSES_ARMOR)) {
        int damageMissed = getArmorDamage(originalDamage) - getArmorDamage(finalDamage);
        // TODO: is this check sufficient for whether the armor should be damaged? I partly wonder if I need to use reflection to call damageArmor
        if (damageMissed > 0 && entity instanceof Player) {
          for (EquipmentSlot slotType : ModifiableArmorMaterial.ARMOR_SLOTS) {
            // for our own armor, saves effort to damage directly with our utility
            ToolStackView tool = context.getToolInSlot(slotType);
            if (tool != null && entity.getItemBySlot(slotType).canBeHurtBy(source)) {
              // mark this as protection (any valid modifier really would do) so tanned can reduce it to not count it as separate damage
              ToolDamageUtil.damageAnimated(tool, damageMissed, entity, slotType, ARMOR_DAMAGE);
            } else {
              // if not our armor, damage using vanilla like logic
              ItemStack armorStack = entity.getItemBySlot(slotType);
              Equippable equippable = armorStack.get(DataComponents.EQUIPPABLE);
              if (equippable != null && equippable.damageOnHurt() && armorStack.isDamageableItem() && armorStack.canBeHurtBy(source)) {
                armorStack.hurtAndBreak(damageMissed, entity, slotType);
              }
            }
          }
        }
      }
    }
  }

  /** Vanilla's protection enchantment value for the entity's gear; damage events run on the server */
  private static float vanillaProtection(LivingEntity entity, DamageSource source) {
    return entity.level() instanceof ServerLevel serverLevel ? EnchantmentHelper.getDamageProtection(serverLevel, entity, source) : 0;
  }

  @SubscribeEvent
  static void livingDamage(LivingDamageEvent event) {
    LivingEntity entity = event.getEntity();
    DamageSource source = event.getSource();

    // give modifiers a chance to respond to damage happening
    float amount = event.getAmount();
    EquipmentContext context = new EquipmentContext(entity);
    if (context.hasModifiableArmor()) {
      amount = ModifyDamageModifierHook.modifyDamageTaken(ModifierHooks.MODIFY_DAMAGE, context, source, amount, OnAttackedModifierHook.isDirectDamage(source));
      event.setAmount(amount);
      if (amount <= 0) {
        event.setCanceled(true);
      }
    }

    // for remaining code, ensure amount is not more than they will take
    amount = Math.min(amount, entity.getHealth());

    // apply post hit modifier effects. Done regardless of damage dealt - don't care if absorption took it all
    if (Config.COMMON.allowMonsterMeleeModifiers.get() && source.is(TinkerTags.DamageTypes.MODIFIER_WHITELIST)) {
      Entity attacker = event.getSource().getEntity();
      if (attacker != null && !attacker.is(TinkerTags.EntityTypes.DAMAGE_MODIFIER_BLACKLIST) && attacker instanceof LivingEntity living) {
        ItemStack weapon = living.getMainHandItem();
        if (!weapon.isEmpty()) {
          if (weapon.is(TinkerTags.Items.MELEE_WEAPON)) {
            // already know we are not a player
            ToolStackView tool = ToolStack.from(weapon);
            ToolAttackContext meleeContext = ToolAttackContext.attacker(living, null).target(event.getEntity()).applyAttributes().build();
            for (ModifierEntry entry : tool.getModifiers()) {
              entry.getHook(ModifierHooks.MONSTER_MELEE_HIT).onMonsterMeleeHit(tool, entry, meleeContext, amount);
            }
          }
        } else {// unarmed
          // not consider adding non-chest armor to the unarmed tag
          ItemStack unarmed = living.getItemBySlot(EquipmentSlot.CHEST);
          if (!unarmed.isEmpty() && unarmed.is(TinkerTags.Items.UNARMED)) {
            // already know we are not a player
            ToolStackView tool = ToolStack.from(unarmed);
            ToolAttackContext meleeContext = ToolAttackContext.attacker(living, null).target(event.getEntity()).applyAttributes().addBaseDamage(tool.getStats().get(ToolStats.ATTACK_DAMAGE)).slot(EquipmentSlot.CHEST, InteractionHand.MAIN_HAND).build();
            for (ModifierEntry entry : tool.getModifiers()) {
              entry.getHook(ModifierHooks.MONSTER_MELEE_HIT).onMonsterMeleeHit(tool, entry, meleeContext, amount);
            }
          }
        }
      }
    }

    // when damaging ender dragons, may drop scales - must be player caused explosion, end crystals and TNT are examples
    if (amount >= 2 && Config.COMMON.dropDragonScales.get() && entity.getType() == net.minecraft.world.entity.EntityTypes.ENDER_DRAGON
        && source.is(DamageTypeTags.IS_EXPLOSION) && source.getEntity() != null && source.getEntity().getType() == EntityTypes.PLAYER) {
      // drops up to 1 scale per heart lost, capping at 5 scales
      ModifierUtil.dropItem(entity, new ItemStack(TinkerModifiers.dragonScale.get(), 1 + entity.level().getRandom().nextInt(Math.min(5, (int)(amount / 2)))));
    }
  }

  /** Called the modifier hook when an entity's position changes */
  @SubscribeEvent
  static void livingWalk(LivingTickEvent event) {
    LivingEntity living = event.getEntity();
    // this event runs before vanilla updates prevBlockPos
    BlockPos pos = living.blockPosition();
    if (!living.isSpectator() && !living.level().isClientSide() && living.isAlive() && !Objects.equals(living.lastPos, pos)) {
      ItemStack boots = living.getItemBySlot(EquipmentSlot.FEET);
      if (!boots.isEmpty() && boots.is(TinkerTags.Items.BOOTS)) {
        ToolStack tool = ToolStack.from(boots);
        for (ModifierEntry entry : tool.getModifierList()) {
          entry.getHook(ModifierHooks.BOOT_WALK).onWalk(tool, entry, living, living.lastPos, pos);
        }
      }
    }
  }

  /** Handles visibility effects of mob disguise and projectile protection */
  @SubscribeEvent
  static void livingVisibility(LivingVisibilityEvent event) {
    // always nonnull in vanilla, not sure when it would be nullable but I dont see a need for either modifier
    Entity lookingEntity = event.getLookingEntity();
    if (lookingEntity == null) {
      return;
    }
    // mob disguise
    Multiset<EntityType<?>> disguises = event.getEntity().getData(TinkerData.DISGUISES);
    int count = disguises.count(lookingEntity.getType());
    if (count > 0) {
      // halves the range per level
      event.modifyVisibility(1 / Math.pow(2, count));
    }
  }

  /** Implements projectile hit hook */
  @SubscribeEvent
  static void projectileHit(ProjectileImpactEvent event) {
    Projectile projectile = event.getProjectile();
    ModifierEntries modifiers = ModifierEntries.get(projectile);
    if (!modifiers.isEmpty()) {
      HitResult hit = event.getRayTraceResult();
      HitResult.Type type = hit.getType();
      // extract a firing entity as that is a common need
      LivingEntity attacker = projectile.getOwner() instanceof LivingEntity l ? l : null;
      ModuleHook<ProjectileHitModifierHook> hook = projectile.level().isClientSide() ? ModifierHooks.PROJECTILE_HIT_CLIENT : ModifierHooks.PROJECTILE_HIT;
      switch(type) {
        case ENTITY -> {
          EntityHitResult entityHit = (EntityHitResult)hit;
          // cancel all effects on endermen unless we have enderference, endermen like to teleport away
          // yes, hardcoded to enderference, if you need your own enderference for whatever reason, talk to us
          Entity entity = entityHit.getEntity();
          // extract a living target as that is the most common need
          LivingEntity target = EntityTargetPredicate.resolveParent(entity);
          if (TinkerEffects.canHitWithProjectile(target) || modifiers.has(TinkerTags.Modifiers.ENDERFERENCE)) {
            // if its a piercing arrow, skip modifier effects when at the piercing limit, arrow is going to skip the hit
            boolean canBlock = true;
            if (projectile instanceof AbstractArrow arrow) {
              int pierce = arrow.getPierceLevel();
              if (pierce > 0) {
                if (arrow.piercingIgnoreEntityIds != null && arrow.piercingIgnoreEntityIds.size() >= pierce + 1) {
                  return;
                }
                canBlock = false;
              }
            }

            // ensure we are not blocking, that means projectile shouldn't hit
            boolean notBlocked = true;
            if (canBlock && target != null && target.isBlocking()) {
              Vec3 direction = projectile.position().vectorTo(target.position()).normalize();
              direction = new Vec3(direction.x, 0.0D, direction.z);
              if (direction.dot(target.getViewVector(1.0F)) < 0.0D) {
                notBlocked = false;
              }
            }
            for (ModifierEntry entry : modifiers.modifiers()) {
              // TODO 1.21: pass in arrow with projectile to save some instance of checks
              if (entry.getHook(hook).onProjectileHitEntity(modifiers, entry, projectile, entityHit, attacker, target, notBlocked)) {
                // on forge, this means the cancelled entity won't be hit again if its a piercing arrow
                // on neo, they will get processed again next frame. Is this something we need to work around?
                event.setCanceled(true);
                break;
              }
            }
          }
        }
        case BLOCK -> {
          BlockHitResult blockHit = (BlockHitResult)hit;
          for (ModifierEntry entry : modifiers.modifiers()) {
            if (entry.getHook(hook).onProjectileHitBlock(modifiers, entry, projectile, blockHit, attacker)) {
              event.setCanceled(true);
              break;
            }
          }
        }
      }
    }
  }

  /**
   * Applies the looting bonus for modifiers.
   * High priority as we overwrite looting values from vanilla in a couple cases, but mod effects that globally boost looting (like Mantle) should still boost us.
   */
  @SubscribeEvent(priority = EventPriority.HIGH)
  static void onEntityLootEnchantment(EnchantedEntityLootEvent event) {
    // must be an attacker with our tool
    DamageSource damageSource = event.getDamageSource();
    LivingEntity target = event.getEntity();
    Holder<Enchantment> enchantment = event.getEnchantment();

    // bleeding kills use the level of the effect
    if (damageSource.is(TinkerDamageTypes.BLEEDING)) {
      // bleeding only cares about looting
      if (enchantment.is(Enchantments.LOOTING)) {
        event.setEnchantmentLevel(Math.max(0, TinkerEffects.getAmplifier(target, TinkerEffects.bleeding)));
      }
      return;
    }

    // otherwise, use the proper tool
    int level = event.getEnchantmentLevel();
    boolean wasProjectile = false;
    if (damageSource.getDirectEntity() instanceof Projectile projectile) {
      ModifierEntries modifiers = ModifierEntries.get(projectile);
      // no modifiers mean its not a projectile we fired, so just defer to dumb vanilla behavior of whatever looting
      if (!modifiers.isEmpty()) {
        wasProjectile = true;
        // reset level to 0, don't care about the main tool
        for (ModifierEntry entry : modifiers) {
          level = entry.getHook(ModifierHooks.PROJECTILE_ENCHANTMENT).projectileEnchantmentLevel(projectile, modifiers, entry, target, damageSource, enchantment, level);
        }
      }
    }
    // not an arrow? means the held tool is to blame
    Entity source = damageSource.getEntity();
    if (source instanceof LivingEntity holder) {
      // determine who is in charge of the looting, assuming it's not already claimed by the projectile
      EquipmentSlot slotType = null;
      // the base looting level is handled by a constant enchantment module
      // but that only works if it's in the main hand, correct it for being in another slot
      if (!wasProjectile) {
        slotType = ModifierUtil.getLootingSlot(holder);
        ItemStack held = holder.getItemBySlot(slotType);
        if (held.is(TinkerTags.Items.MODIFIABLE) && slotType != EquipmentSlot.MAINHAND) {
          level = EnchantmentHelper.getItemEnchantmentLevel(enchantment, held);
        }
      }

      // iterate the context for conditional levels
      level = EntityLootEnchantmentModifierHook.getEnchantmentLevel(holder, slotType, target, damageSource, enchantment, level);
    }
    // update the level, may be from equipment or projectiles
    // on the chance neither ran, this should result in no change
    event.setEnchantmentLevel(Math.max(0, level));
  }

  /** Applies the fortune bonus for modifiers */
  @SubscribeEvent
  static void onBlockLootEnchantment(EnchantedBlockLootEvent event) {
    ItemStack stack = event.getTool();
    LevelAccessor world = event.getLevel();
    BlockPos pos = event.getPos();
    BlockState state = event.getState();
    Entity entity = event.getEntity();
    Holder<Enchantment> enchantment = event.getEnchantment();
    int level = event.getEnchantmentLevel();
    // start by running the tool hook - separate as we may not have an entity
    if (!stack.isEmpty() && stack.is(TinkerTags.Items.MODIFIABLE)) {
      ToolStackView tool = ToolStack.from(stack);
      for (ModifierEntry entry : tool.getModifiers()) {
        level = entry.getHook(ModifierHooks.BLOCK_LOOT_ENCHANTMENT).lootEnchantmentLevel(tool, entry, world, pos, state, entity, enchantment, level);
      }
    }
    // if the entity is living, run the entity hook
    if (entity instanceof LivingEntity holder) {
      BlockLootContext context = new BlockLootContext(stack, pos, state, holder);
      for (EquipmentSlot slot : EquipmentSlot.values()) {
        ToolStackView tool = context.getToolInSlot(slot);
        if (tool != null) {
          for (ModifierEntry entry : tool.getModifiers()) {
            level = entry.getHook(ModifierHooks.ARMOR_BLOCK_LOOT_ENCHANTMENT).lootEnchantmentLevel(tool, entry, context, slot, enchantment, level);
          }
        }
      }
    }
    // update the event level - ensure non-negative
    event.setEnchantmentLevel(Math.max(0, level));
  }
}
