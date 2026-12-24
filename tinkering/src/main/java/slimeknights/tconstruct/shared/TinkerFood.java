package slimeknights.tconstruct.shared;

import net.minecraft.world.item.consume_effects.ApplyStatusEffectsConsumeEffect;
import net.minecraft.world.item.component.Consumables;
import net.minecraft.world.item.component.Consumable;
import net.minecraft.world.item.Item;
import java.util.function.Supplier;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.food.FoodProperties;
import slimeknights.tconstruct.library.TinkerEffects;
import slimeknights.tconstruct.shared.block.SlimeType;
import slimeknights.tconstruct.world.block.FoliageType;

@SuppressWarnings("WeakerAccess")
public final class TinkerFood {
  private TinkerFood() {}
  /** Bacon. What more is there to say? */
  public static final Food BACON = Food.builder().nutrition(4).saturationModifier(0.6F).build();

  /** Cheese is used for both the block and the ingot, eating the block returns 3 ingots */
  public static final Food CHEESE = Food.builder().nutrition(3).saturationModifier(0.4F).build();

  /** For the modifier */
  public static final Food JEWELED_APPLE = Food.builder().nutrition(4).saturationModifier(1.2F).effect(() -> new MobEffectInstance(MobEffects.DIG_SPEED, 1200, 0), 1.0F).effect(() -> new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 2400, 0), 1.0F).alwaysEdible().build();

  /* Cake block is set up to take food as a parameter */
  public static final Food EARTH_CAKE = Food.builder().nutrition(1).saturationModifier(0.3f).alwaysEdible().effect(() -> new MobEffectInstance(TinkerEffects.bouncy,       30 * 20, 0), 1.0f).build();
  public static final Food SKY_CAKE   = Food.builder().nutrition(1).saturationModifier(0.2f).alwaysEdible().effect(() -> new MobEffectInstance(TinkerEffects.doubleJump,   30 * 20, 0), 1.0f).build();
  public static final Food ICHOR_CAKE = Food.builder().nutrition(1).saturationModifier(0.3f).alwaysEdible().effect(() -> new MobEffectInstance(TinkerEffects.antigravity,  30 * 20, 0), 1.0f).build();
  public static final Food ENDER_CAKE = Food.builder().nutrition(1).saturationModifier(0.4f).alwaysEdible().effect(() -> new MobEffectInstance(TinkerEffects.returning,    30 * 20, 0), 1.0f).fast().build();
  public static final Food MAGMA_CAKE = Food.builder().nutrition(2).saturationModifier(0.2f).alwaysEdible().effect(() -> new MobEffectInstance(MobEffects.FIRE_RESISTANCE, 30 * 20, 0), 1.0f).build();
  // regen is 50 ticks per half heart, so this heals 3 per slice
  public static final Food BLOOD_CAKE = Food.builder().nutrition(2).saturationModifier(0.2f).alwaysEdible().effect(() -> new MobEffectInstance(MobEffects.REGENERATION, 3 * 50, 0), 1.0f).build();

  public static final Food EARTH_BOTTLE = Food.builder().alwaysEdible().effect(() -> new MobEffectInstance(TinkerEffects.experienced,  120 * 20), 1.0f).effect(() -> new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 120 * 20, 1), 1.0f).build();
  public static final Food SKY_BOTTLE   = Food.builder().alwaysEdible().effect(() -> new MobEffectInstance(TinkerEffects.ricochet,     120 * 20), 1.0f).effect(() -> new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 120 * 20, 1), 1.0f).build();
  public static final Food ICHOR_BOTTLE = Food.builder().alwaysEdible().effect(() -> new MobEffectInstance(MobEffects.LEVITATION,       10 * 20), 1.0f).effect(() -> new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN,  10 * 20, 1), 1.0f).build();
  public static final Food ENDER_BOTTLE = Food.builder().alwaysEdible().effect(() -> new MobEffectInstance(TinkerEffects.enderference,  60 * 20), 1.0f).effect(() -> new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN,  60 * 20, 1), 1.0f).build();
  // 250 is 10 poison damage
  public static final Food VENOM_BOTTLE = Food.builder().alwaysEdible().effect(() -> new MobEffectInstance(MobEffects.DAMAGE_BOOST, 30 * 20), 1.0f).effect(() -> new MobEffectInstance(MobEffects.POISON, 250), 1.0f).build();

  public static final Food MEAT_SOUP = Food.builder().nutrition(8).saturationModifier(0.6f).build();

  /**
   * Gets the cake for the given slime type
   * @param slime  Slime type
   * @return  Cake food
   */
  public static Food getCake(FoliageType slime) {
    return switch (slime) {
      default -> EARTH_CAKE;
      case SKY -> SKY_CAKE;
      case ICHOR -> ICHOR_CAKE;
      case BLOOD -> BLOOD_CAKE;
      case ENDER -> ENDER_CAKE;
    };
  }

  /**
   * Gets the cake for the given slime type
   * @param slime  Slime type
   * @return  Cake food
   */
  public static Food getBottle(SlimeType slime) {
    return switch (slime) {
      default -> EARTH_BOTTLE;
      case SKY -> SKY_BOTTLE;
      case ICHOR -> ICHOR_BOTTLE;
      case ENDER -> ENDER_BOTTLE;
    };
  }

  /**
   * Food values together with the effects eating gives. The game keeps effects on an item's consumable component
   * instead of its food, so cakes and items both read them from here.
   */
  public record Food(FoodProperties properties, List<PossibleEffect> effects, boolean fast) {
    /** Effect that may be given on eating, made fresh for each use */
    public record PossibleEffect(Supplier<MobEffectInstance> effectSupplier, float probability) {
      /** Creates a new instance of the effect */
      public MobEffectInstance effect() {
        return effectSupplier.get();
      }
    }

    public static Builder builder() {
      return new Builder();
    }

    /** If true, the player can eat this while full */
    public boolean canAlwaysEat() {
      return properties.canAlwaysEat();
    }

    /** Builds the consumable component on top of the given base, such as {@link Consumables#defaultFood()} */
    public Consumable consumable(Consumable.Builder base) {
      for (PossibleEffect effect : effects) {
        base.onConsume(new ApplyStatusEffectsConsumeEffect(effect.effect(), effect.probability()));
      }
      if (fast) {
        base.consumeSeconds(0.8F);
      }
      return base.build();
    }

    /** Makes the item with these properties a food that is eaten */
    public Item.Properties food(Item.Properties properties) {
      return properties.food(this.properties, consumable(Consumables.defaultFood()));
    }

    /** Makes the item with these properties a food that is drunk */
    public Item.Properties drink(Item.Properties properties) {
      return properties.food(this.properties, consumable(Consumables.defaultDrink()));
    }

    /** Builder with the methods the game's food builder had before effects moved to the consumable component */
    public static class Builder {
      private final FoodProperties.Builder food = new FoodProperties.Builder();
      private final List<PossibleEffect> effects = new ArrayList<>();
      private boolean fast = false;

      public Builder nutrition(int nutrition) {
        food.nutrition(nutrition);
        return this;
      }

      public Builder saturationModifier(float saturation) {
        food.saturationModifier(saturation);
        return this;
      }

      public Builder alwaysEdible() {
        food.alwaysEdible();
        return this;
      }

      /** Eats in half the usual time */
      public Builder fast() {
        fast = true;
        return this;
      }

      public Builder effect(Supplier<MobEffectInstance> effect, float probability) {
        effects.add(new PossibleEffect(effect, probability));
        return this;
      }

      public Food build() {
        return new Food(food.build(), List.copyOf(effects), fast);
      }
    }
  }
}
