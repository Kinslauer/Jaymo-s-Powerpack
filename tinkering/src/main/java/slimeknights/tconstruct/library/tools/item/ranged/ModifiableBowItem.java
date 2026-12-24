package slimeknights.tconstruct.library.tools.item.ranged;

import io.netty.buffer.ByteBuf;
import lombok.Getter;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.stats.Stats;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.ByIdMap;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.item.ArrowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ProjectileWeaponItem;
import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.world.level.Level;
import com.jaymostinkering.neo.event.EventHooks;
import slimeknights.mantle.network.codec.MantleStreamCodecs;
import slimeknights.tconstruct.common.Sounds;
import slimeknights.tconstruct.common.TinkerTags;
import slimeknights.tconstruct.library.TinkerData;
import slimeknights.tconstruct.library.modifiers.ModifierEntry;
import slimeknights.tconstruct.library.modifiers.ModifierHooks;
import slimeknights.tconstruct.library.modifiers.hook.build.ConditionalStatModifierHook;
import slimeknights.tconstruct.library.modifiers.hook.interaction.GeneralInteractionModifierHook;
import slimeknights.tconstruct.library.modifiers.hook.ranged.BowAmmoModifierHook;
import slimeknights.tconstruct.library.tools.component.ModifierEntries;
import slimeknights.tconstruct.library.tools.component.SimpleItemContent;
import slimeknights.tconstruct.library.tools.component.VolatileFlags;
import slimeknights.tconstruct.library.tools.definition.ToolDefinition;
import slimeknights.tconstruct.library.tools.helper.ModifierUtil;
import slimeknights.tconstruct.library.tools.helper.ToolDamageUtil;
import slimeknights.tconstruct.library.tools.stack.ToolStack;
import slimeknights.tconstruct.library.tools.stack.ToolStackView;
import slimeknights.tconstruct.library.tools.stat.ToolStats;
import slimeknights.tconstruct.tools.entity.ThrownTool;

import java.util.Locale;
import java.util.function.Predicate;

public class ModifiableBowItem extends ModifiableLauncherItem {
  /** Predicate for checking for ballisa ammo with no arrows in the bow */
  private static final Predicate<ItemStack> BALLISTA_ONLY = stack -> stack.is(TinkerTags.Items.BALLISTA_AMMO);
  /** Predicate for checking for ballisa ammo in the bow */
  private static final Predicate<ItemStack> ARROWS_OR_BALLISTA = stack -> stack.is(ItemTags.ARROWS) || stack.is(TinkerTags.Items.BALLISTA_AMMO);


  /** If true, adds the item data to the drawback model. It's a bit less efficient but produces better models. False will just set a boolean. */
  private final boolean storeDrawingItem;

  public ModifiableBowItem(Properties properties, ToolDefinition toolDefinition, boolean storeDrawingItem) {
    super(properties, toolDefinition);
    this.storeDrawingItem = storeDrawingItem;
  }

  public ModifiableBowItem(Properties properties, ToolDefinition toolDefinition) {
    this(properties, toolDefinition, false);
  }


  /* Properties */

  /** Ammo allowed when firing in ballista mode */
  public Predicate<ItemStack> getSupportedBallistaAmmo() {
    return ARROWS_OR_BALLISTA;
  }

  @Override
  public Predicate<ItemStack> getAllSupportedProjectiles() {
    return ProjectileWeaponItem.ARROW_ONLY;
  }

  @Override
  public int getDefaultProjectileRange() {
    return 15;
  }

  @Override
  public ItemUseAnimation getUseAnimation(ItemStack stack) {
    return ModifierUtil.blockWhileCharging(ToolStack.from(stack), ItemUseAnimation.BOW);
  }


  /* Arrow launching */

  /** Checks if the given tool is a ballista */
  public static boolean isBallista(ToolStackView tool) {
    return tool.hasTag(TinkerTags.Items.BALLISTAS) && VolatileFlags.hasFlag(tool, VolatileFlags.BALLISTA);
  }

  @Override
  public InteractionResult use(Level level, Player player, InteractionHand hand) {
    ItemStack bow = player.getItemInHand(hand);
    ToolStack tool = ToolStack.from(bow);
    if (tool.isBroken()) {
      return InteractionResult.FAIL;
    }

    // locate ammo as requested by the item properties
    // if we have ballista capabilities, use the broader predicate
    boolean isBallista = isBallista(tool);
    ItemStack ammo = BowAmmoModifierHook.getAmmo(tool, bow, player, isBallista ? getSupportedBallistaAmmo() : getSupportedHeldProjectiles());
    // ask forge if it has any different opinions
    InteractionResult override = EventHooks.onArrowNock(bow, level, player, hand, !ammo.isEmpty());
    //noinspection ConstantValue  its badly annotated
    if (override != null) {
      return override;
    }
    // if no ammo, cannot fire
    // however, we can use a modifier if enabled
    if (!player.getAbilities().instabuild && ammo.isEmpty() && !tool.getModifiers().has(TinkerTags.Modifiers.CHARGE_EMPTY_BOW_WITH_DRAWTIME)) {
      // however, modifiers such as block can trigger for no drawtime
      if (tool.getModifiers().has(TinkerTags.Modifiers.CHARGE_EMPTY_BOW_WITHOUT_DRAWTIME)) {
        player.startUsingItem(hand);
        return InteractionResult.CONSUME;
      }
      return InteractionResult.FAIL;
    }
    GeneralInteractionModifierHook.startDrawing(tool, player, 1);
    // store either ammo or boolean as requested
    if (!ammo.isEmpty()) {
      if (storeDrawingItem) {
        tool.set(TinkerData.DRAWBACK_AMMO, SimpleItemContent.copyOf(ammo));
      } else {
        // empty is enough to get detected by the property override, but won't bother the model
        tool.set(TinkerData.DRAWBACK_AMMO, SimpleItemContent.EMPTY);
      }
      // if its ballista ammo, mark that in NBT
      if (isBallista) {
        BallistaFilter flag;
        if (ammo.is(TinkerTags.Items.BALLISTA_AMMO)) {
          flag = ammo == player.getMainHandItem() || ammo == player.getOffhandItem() ? BallistaFilter.HELD : BallistaFilter.QUIVER;
        } else {
          flag = BallistaFilter.NO_BALLISTA;
        }
        tool.set(TinkerData.BALLISTA_FILTER, flag);
      }
    }
    player.startUsingItem(hand);
    if (!level.isClientSide()) {
      level.playSound(null, player.getX(), player.getY(), player.getZ(), Sounds.LONGBOW_CHARGE.getSound(), SoundSource.PLAYERS, 0.75F, 1.0F);
    }
    return InteractionResult.CONSUME;
  }

  @Override
  public boolean releaseUsing(ItemStack bow, Level level, LivingEntity living, int timeLeft) {
    // call the stop using hook
    ToolStack tool = ToolStack.from(bow);
    int duration = getUseDuration(bow);
    for (ModifierEntry entry : tool.getModifiers()) {
      entry.getHook(ModifierHooks.TOOL_USING).beforeReleaseUsing(tool, entry, living, duration, timeLeft, ModifierEntry.EMPTY);
    }

    // no broken
    if (tool.isBroken()) {
      return false;
    }

    // just not handling vanilla infinity at all, we have our own hooks which someone could use to mimic infinity if they wish with a bit of effort
    Player player = living instanceof Player p ? p : null;
    boolean creative = player != null && player.getAbilities().instabuild;
    // its a little redundant to search for ammo twice, but otherwise we risk shrinking the stack before we know if we can fire
    // also helps blocking, as you can block without ammo
    Predicate<ItemStack> ammoPredicate = switch (tool.getOrDefault(TinkerData.BALLISTA_FILTER, BallistaFilter.UNSET)) {
      case HELD -> null; // main hand comes via an event, we just call the hook for merging
      case QUIVER -> BALLISTA_ONLY;
      case NO_BALLISTA -> getSupportedHeldProjectiles();
      default -> isBallista(tool) ? getSupportedBallistaAmmo() : getSupportedHeldProjectiles();
    };
    ItemStack foundAmmo = BowAmmoModifierHook.getAmmo(tool, bow, living, ammoPredicate);
    boolean hasAmmo = !foundAmmo.isEmpty() || creative && !VolatileFlags.hasFlag(tool, VolatileFlags.SKIP_INVENTORY_AMMO);

    // ask forge its thoughts on shooting
    int chargeTime = duration - timeLeft;
    if (player != null) {
      chargeTime = EventHooks.onArrowLoose(bow, level, player, chargeTime, hasAmmo);
    }

    // no ammo? no charge? nothing to do
    if (!hasAmmo || chargeTime < 0) {
      return false;
    }

    // calculate arrow power
    float charge = GeneralInteractionModifierHook.getToolCharge(tool, chargeTime);
    float velocity = ConditionalStatModifierHook.getModifiedStat(tool, living, ToolStats.VELOCITY);
    float power = charge * velocity;
    if (power < 0.1f) {
      return false;
    }

    // launch the arrow
    if (!level.isClientSide()) {
      int originalSlot = -1;
      int desiredProjectiles = 1;
      // if it's a ballista shot, locate the original slot so we can store it on the entity
      if (foundAmmo.is(TinkerTags.Items.BALLISTA_AMMO)) {
        if (player != null) {
          if (foundAmmo == living.getOffhandItem()) {
            originalSlot = Inventory.SLOT_OFFHAND;
          } else {
            Inventory inventory = player.getInventory();
            // does not use the inventory method as we want instance match, not deep compare
            for (int i = 0; i < Inventory.INVENTORY_SIZE; i++) {
              if (inventory.getItem(i) == foundAmmo) {
                originalSlot = i;
                break;
              }
            }
          }
        }
      } else {
        // TODO: remove multishot logic? or keep it around for addons?
        desiredProjectiles = BowAmmoModifierHook.getDesiredProjectiles(tool);
      }
      // filter ammo based on request from current ballista settings
      ItemStack ammo = BowAmmoModifierHook.consumeAmmo(tool, bow, living, player, ammoPredicate, desiredProjectiles);
      // could only be empty at this point if we are creative, as hasAmmo returned true above
      if (ammo.isEmpty()) {
        ammo = new ItemStack(Items.ARROW);
      }

      // prepare the arrows
      ArrowItem arrowItem = ammo.getItem() instanceof ArrowItem arrow ? arrow : (ArrowItem)Items.ARROW;
      // shenanigans: if the ammo is a melee tool, fire that using the thrown tool projectile
      boolean thrownTool = ammo.is(TinkerTags.Items.BALLISTA_AMMO);
      float waterInertia = 0.6f;
      SoundEvent sound = SoundEvents.ARROW_SHOOT;
      if (thrownTool) {
        sound = SoundEvents.TRIDENT_THROW.value();
        ToolStackView thrown = ToolStack.from(ammo);
        float thrownVelocity = ConditionalStatModifierHook.getModifiedStat(thrown, living, ToolStats.VELOCITY);
        power *= thrownVelocity * ConditionalStatModifierHook.getModifiedStat(thrown, living, ToolStats.DRAW_SPEED) / 1.5f;
        if (ammo.is(TinkerTags.Items.MELEE_WEAPON)) {
          power *= thrown.getStats().get(ToolStats.ATTACK_SPEED);
        }
        velocity *= thrownVelocity;
        waterInertia = ConditionalStatModifierHook.getModifiedStat(thrown, living, ToolStats.WATER_INERTIA);
      }
      float inaccuracy = ModifierUtil.getInaccuracy(tool, living);
      float startAngle = getAngleStart(ammo.getCount());
      int primaryIndex = ammo.getCount() / 2;
      for (int arrowIndex = 0; arrowIndex < ammo.getCount(); arrowIndex++) {
        AbstractArrow arrow;
        if (thrownTool) {
          ThrownTool thrown = new ThrownTool(level, living, ammo, charge, velocity, waterInertia);
          thrown.setOriginalSlot(originalSlot);
          arrow = thrown;
        } else {
          arrow = arrowItem.createArrow(level, ammo, living, bow);
        }
        float angle = startAngle + (10 * arrowIndex);
        arrow.shootFromRotation(living, living.getXRot() + angle, living.getYRot(), 0, power * 3.0F, inaccuracy);
        if (charge == 1.0F) {
          arrow.setCritArrow(true);
        }

        // mark the arrow if it's not the primary for the sake of modifiers using limited resources
        if (arrowIndex != primaryIndex) {
          arrow.setData(TinkerData.PRIMARY_ARROW, false);
        }

        // vanilla arrows have a base damage of 2, cancel that out then add in our base damage to account for custom arrows with higher base damage
        // calculate it just once as all four arrows are the same item, they should have the same damage
        float baseArrowDamage = (float)(arrow.getBaseDamage() - 2 + tool.getStats().get(ToolStats.PROJECTILE_DAMAGE));
        arrow.setBaseDamage(ConditionalStatModifierHook.getModifiedStat(tool, living, ToolStats.PROJECTILE_DAMAGE, baseArrowDamage));

        // just store all modifiers on the tool for simplicity
        ModifierEntries modifiers = tool.getModifiers();
        ModifierEntries.add(arrow, modifiers);

        // if infinite, skip pickup
        if (creative) {
          arrow.pickup = AbstractArrow.Pickup.CREATIVE_ONLY;
        }

        // let modifiers such as fiery and punch set properties
        for (ModifierEntry entry : modifiers.modifiers()) {
          entry.getHook(ModifierHooks.PROJECTILE_LAUNCH).onProjectileShoot(tool, entry, living, ammo, arrow, arrow, arrowIndex == primaryIndex);
        }

        // allow ballista to run a few remaining hooks if present
        if (thrownTool) {
          // know the cast is valid as we created the instance above
          ((ThrownTool) arrow).onRelease(living);
        }

        level.addFreshEntity(arrow);
        level.playSound(null, living.getX(), living.getY(), living.getZ(), sound, SoundSource.PLAYERS, 1.0F, 1.0F / (level.getRandom().nextFloat() * 0.4F + 1.2F) + charge * 0.5F + (angle / 10f));
      }
      int damage = ammo.getCount();
      if (thrownTool) {
        damage *= 3;
      }
      ToolDamageUtil.damageAnimated(tool, damage, living, living.getUsedItemHand());
    }

    // stats and sounds
    if (player != null) {
      player.awardStat(Stats.ITEM_USED.get(this));
    }
    return true;
  }

  @Override
  protected void onStopUsing(ToolStackView tool, LivingEntity entity, int timeLeft) {
    super.onStopUsing(tool, entity, timeLeft);
    tool.remove(TinkerData.BALLISTA_FILTER);
  }

  /** State of the ballista modifier on the tool. Used for {@link TinkerData#BALLISTA_FILTER} */
  public enum BallistaFilter implements StringRepresentable {
    /** Ballista ammo is not currently set to any state */
    UNSET,
    /** Ballista was found in the main hand or offhand. Used to ensure inventory minimally messes with firing stack. */
    HELD,
    /** Value for when the ballista was found in a modifier hook, such as quiver. */
    QUIVER,
    /** Value for when we support ballistas, but are not actively firing one. */
    NO_BALLISTA;

    @SuppressWarnings("deprecation")
    public static final StringRepresentable.EnumCodec<BallistaFilter> CODEC = StringRepresentable.fromEnum(BallistaFilter::values);
    public static final StreamCodec<ByteBuf, BallistaFilter> STREAM_CODEC = MantleStreamCodecs.enumCodec(BallistaFilter.class, ByIdMap.OutOfBoundsStrategy.CLAMP);

    @Getter
    private final String serializedName = name().toLowerCase(Locale.ROOT);

    /** If true, this is either {@link #UNSET} or {@link #HELD} and we should check both player hands to find the ballista ammo. */
    public boolean checkHand() {
      return this.ordinal() <= 1;
    }
  }
}
