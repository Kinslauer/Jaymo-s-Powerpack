package slimeknights.tconstruct.library.client.model;

import com.jaymostinkering.neo.common.ItemAbilities;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.world.item.Items;
import slimeknights.tconstruct.TConstruct;
import slimeknights.tconstruct.library.TinkerData;
import slimeknights.tconstruct.library.tools.component.SimpleItemContent;
import slimeknights.tconstruct.library.tools.helper.ToolDamageUtil;

import javax.annotation.Nullable;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Properties for tinker tools, numbers read from a stack that {@link slimeknights.tconstruct.library.client.model.tools.ToolOverridesModel}
 * picks a model by. Unlike the properties this replaces they are not tied to an item: any item may use any property.
 */
public class TinkerItemProperties {
  /** Function to get a number from a stack as it is drawn */
  @FunctionalInterface
  public interface Property {
    float get(ItemStack stack, @Nullable ClientLevel level, @Nullable LivingEntity holder, int seed);
  }

  /** All registered properties */
  private static final Map<Identifier, Property> PROPERTIES = new ConcurrentHashMap<>();

  /** ID for broken property */
  private static final Identifier BROKEN_ID = TConstruct.getResource("broken");
  /** Property declaring broken */
  private static final Property BROKEN = (stack, level, entity, seed) -> ToolDamageUtil.isBroken(stack) ? 1 : 0;

  /** ID for ammo property */
  private static final Identifier AMMO_ID = TConstruct.getResource("ammo");
  /** Int declaring ammo type */
  private static final Property AMMO = (stack, level, entity, seed) -> {
    SimpleItemContent ammo = stack.getOrDefault(TinkerData.CROSSBOW_AMMO, SimpleItemContent.EMPTY);
    if (!ammo.isEmpty()) {
      // no sense having two keys for ammo, just set 1 for arrow, 2 for fireworks
      return ammo.is(Items.FIREWORK_ROCKET) ? 2 : 1;
    }
    return 0;
  };

  /** ID for the pulling property */
  private static final Identifier CHARGING_ID = TConstruct.getResource("charging");
  /** Boolean indicating the bow is pulling */
  private static final Property CHARGING = (stack, level, holder, seed) -> {
    if (holder != null && holder.isUsingItem() && holder.getUseItem() == stack) {
      ItemUseAnimation anim = stack.getUseAnimation();
      if (anim == ItemUseAnimation.BLOCK) {
        return stack.has(TinkerData.DRAWBACK_AMMO) ? 2.5f : 2;
      }
      // TODO 1.21: space this out a bit more
      if (anim == ItemUseAnimation.TRIDENT) {
        // shouldn't need to worry about arrows on spearing, everything supporting arrows uses just bow or block
        return 1.75f;
      }
      if (anim != ItemUseAnimation.EAT && anim != ItemUseAnimation.DRINK) {
        return stack.has(TinkerData.DRAWBACK_AMMO) ? 1.5f : 1;
      }
    }
    return 0;
  };
  /** ID for the pull property */
  private static final Identifier CHARGE_ID = TConstruct.getResource("charge");
  /** Property for bow pull amount */
  private static final Property CHARGE = (stack, level, holder, seed) -> {
    if (holder == null || holder.getUseItem() != stack) {
      return 0.0F;
    }
    int drawtime = stack.getOrDefault(TinkerData.DRAWTIME, 0);
    return drawtime <= 0 ? 0 : (float)(stack.getUseDuration(holder) - holder.getUseItemRemainingTicks()) / drawtime;
  };
  /** ID for the cast fishing rods */
  private static final Identifier CAST_ID = TConstruct.getResource("cast");
  /** Property for casting a fishing rod */
  private static final Property CAST = (stack, level, holder, seed) -> {
    // must be a fishing rod, and the player must be fishing
    // does player check first since its the fastest, avoids NBT parsing
    if (holder instanceof Player player && player.fishing != null && stack.canPerformAction(ItemAbilities.FISHING_ROD_CAST)) {
      // must be in a hand, but if both hands have fishing rods, must be the one in the main hand
      ItemStack mainhand = holder.getMainHandItem();
      if (mainhand == stack || holder.getOffhandItem() == stack && !mainhand.canPerformAction(ItemAbilities.FISHING_ROD_CAST)) {
        return 1;
      }
    }
    return 0;
  };

  static {
    register(BROKEN_ID, BROKEN);
    register(AMMO_ID, AMMO);
    register(CHARGING_ID, CHARGING);
    register(CHARGE_ID, CHARGE);
    register(CAST_ID, CAST);
  }

  /** Registers a property for item models to use */
  public static void register(Identifier id, Property property) {
    PROPERTIES.put(id, property);
  }

  /** Gets a property by ID, null if there is no such property */
  @Nullable
  public static Property get(Identifier id) {
    return PROPERTIES.get(id);
  }
}
