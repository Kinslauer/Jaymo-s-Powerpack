package com.jaymostinkering.neo.fluids;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import com.jaymostinkering.neo.common.SoundAction;
import com.jaymostinkering.neo.common.SoundActions;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.pathfinder.PathType;
import org.jspecify.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;
import java.util.Map.Entry;
import java.util.concurrent.ConcurrentHashMap;

/**
 * What a fluid is like apart from how it flows: its name, temperature, density, viscosity, light and sounds, as NeoForge's
 * FluidType. Our fluids name their type through {@link BaseFlowingFluid}; the game's own fluids have {@link #WATER},
 * {@link #LAVA} and {@link #EMPTY}; other mods' fluids get a water- or lava-like type from their tags, or one bound with
 * {@link #bind(Fluid, FluidType)}.
 */
public class FluidType {
  /** Millibuckets in a bucket */
  public static final int BUCKET_VOLUME = 1000;

  private static final Map<Fluid, FluidType> BOUND = new ConcurrentHashMap<>();

  private final String descriptionId;
  private final double motionScale;
  private final boolean canPushEntity;
  private final boolean canSwim;
  private final boolean canDrown;
  private final float fallDistanceModifier;
  private final boolean canExtinguish;
  private final boolean canConvertToSource;
  private final boolean supportsBoating;
  private final @Nullable PathType pathType;
  private final @Nullable PathType adjacentPathType;
  private final boolean canHydrate;
  private final int lightLevel;
  private final int density;
  private final int temperature;
  private final int viscosity;
  private final Rarity rarity;
  private final Map<SoundAction, SoundEvent> sounds;

  public FluidType(Properties properties) {
    this.descriptionId = properties.descriptionId;
    this.motionScale = properties.motionScale;
    this.canPushEntity = properties.canPushEntity;
    this.canSwim = properties.canSwim;
    this.canDrown = properties.canDrown;
    this.fallDistanceModifier = properties.fallDistanceModifier;
    this.canExtinguish = properties.canExtinguish;
    this.canConvertToSource = properties.canConvertToSource;
    this.supportsBoating = properties.supportsBoating;
    this.pathType = properties.pathType;
    this.adjacentPathType = properties.adjacentPathType;
    this.canHydrate = properties.canHydrate;
    this.lightLevel = properties.lightLevel;
    this.density = properties.density;
    this.temperature = properties.temperature;
    this.viscosity = properties.viscosity;
    this.rarity = properties.rarity;
    this.sounds = Map.copyOf(properties.sounds);
  }

  /* Vanilla fluids */

  public static final FluidType EMPTY = new FluidType(Properties.create().descriptionId("block.minecraft.air")
    .motionScale(1).canPushEntity(false).canSwim(false).canDrown(false).fallDistanceModifier(1).pathType(null).adjacentPathType(null)
    .density(0).temperature(0).viscosity(0));
  public static final FluidType WATER = new FluidType(Properties.create().descriptionId("block.minecraft.water")
    .fallDistanceModifier(0).canExtinguish(true).canConvertToSource(true).supportsBoating(true).canHydrate(true)
    .sound(SoundActions.BUCKET_FILL, SoundEvents.BUCKET_FILL).sound(SoundActions.BUCKET_EMPTY, SoundEvents.BUCKET_EMPTY)
    .sound(SoundActions.FLUID_VAPORIZE, SoundEvents.FIRE_EXTINGUISH));
  public static final FluidType LAVA = new FluidType(Properties.create().descriptionId("block.minecraft.lava")
    .canSwim(false).canDrown(false).pathType(PathType.LAVA).adjacentPathType(null)
    .sound(SoundActions.BUCKET_FILL, SoundEvents.BUCKET_FILL_LAVA).sound(SoundActions.BUCKET_EMPTY, SoundEvents.BUCKET_EMPTY_LAVA)
    .lightLevel(15).density(3000).viscosity(6000).temperature(1300));

  /** Gives another mod's fluid a type */
  public static void bind(Fluid fluid, FluidType type) {
    BOUND.put(fluid, type);
  }

  /** Gets the type of any fluid */
  public static FluidType of(Fluid fluid) {
    if (fluid instanceof Holder holder) {
      return holder.getFluidType();
    }
    if (fluid == Fluids.EMPTY) {
      return EMPTY;
    }
    if (fluid == Fluids.WATER || fluid == Fluids.FLOWING_WATER) {
      return WATER;
    }
    if (fluid == Fluids.LAVA || fluid == Fluids.FLOWING_LAVA) {
      return LAVA;
    }
    FluidType bound = BOUND.get(fluid);
    if (bound != null) {
      return bound;
    }
    return fluid.builtInRegistryHolder().is(FluidTags.LAVA) ? LAVA : WATER;
  }

  /** A fluid that knows its own type */
  public interface Holder {
    FluidType getFluidType();
  }

  /* Getters */

  public String getDescriptionId() {
    return descriptionId;
  }

  public String getDescriptionId(FluidStack stack) {
    return getDescriptionId();
  }

  public Component getDescription() {
    return Component.translatable(getDescriptionId());
  }

  public Component getDescription(FluidStack stack) {
    return Component.translatable(getDescriptionId(stack));
  }

  public double motionScale() {
    return motionScale;
  }

  public boolean canPushEntity() {
    return canPushEntity;
  }

  public boolean canSwim() {
    return canSwim;
  }

  /** Whether this entity can drown in the fluid */
  public boolean canDrownIn(net.minecraft.world.entity.LivingEntity entity) {
    return canDrown();
  }

  public boolean canDrown() {
    return canDrown;
  }

  public float getFallDistanceModifier() {
    return fallDistanceModifier;
  }

  public boolean canExtinguish() {
    return canExtinguish;
  }

  public boolean canConvertToSource() {
    return canConvertToSource;
  }

  public boolean supportsBoating() {
    return supportsBoating;
  }

  public @Nullable PathType getBlockPathType() {
    return pathType;
  }

  public @Nullable PathType getAdjacentBlockPathType() {
    return adjacentPathType;
  }

  public boolean canHydrate() {
    return canHydrate;
  }

  public int getLightLevel() {
    return lightLevel;
  }

  public int getLightLevel(FluidStack stack) {
    return getLightLevel();
  }

  public int getDensity() {
    return density;
  }

  public int getDensity(FluidStack stack) {
    return getDensity();
  }

  public int getTemperature() {
    return temperature;
  }

  public int getTemperature(FluidStack stack) {
    return getTemperature();
  }

  public int getViscosity() {
    return viscosity;
  }

  public int getViscosity(FluidStack stack) {
    return getViscosity();
  }

  /** Whether this fluid goes upwards, like a gas */
  public boolean isLighterThanAir() {
    return density <= 0;
  }

  public Rarity getRarity() {
    return rarity;
  }

  public Rarity getRarity(FluidStack stack) {
    return getRarity();
  }

  public @Nullable SoundEvent getSound(SoundAction action) {
    return sounds.get(action);
  }

  public @Nullable SoundEvent getSound(FluidStack stack, SoundAction action) {
    return getSound(action);
  }

  /** Whether placing this fluid somewhere boils it away, as water in the Nether */
  public boolean isVaporizedOnPlacement(Level level, BlockPos pos, FluidStack stack) {
    return this == WATER && level.environmentAttributes().getValue(net.minecraft.world.attribute.EnvironmentAttributes.WATER_EVAPORATES, pos);
  }

  /** Shows the fluid boiling away: a hiss and a puff of smoke */
  public void onVaporize(@Nullable Player player, Level level, BlockPos pos, FluidStack stack) {
    SoundEvent sound = getSound(stack, SoundActions.FLUID_VAPORIZE);
    level.playSound(player, pos, sound != null ? sound : SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.5F, 2.6F + (level.getRandom().nextFloat() - level.getRandom().nextFloat()) * 0.8F);
    for (int i = 0; i < 8; i++) {
      level.addAlwaysVisibleParticle(ParticleTypes.LARGE_SMOKE, pos.getX() + Math.random(), pos.getY() + Math.random(), pos.getZ() + Math.random(), 0.0D, 0.0D, 0.0D);
    }
  }

  /** Gets the filled bucket for a stack of this fluid, or empty if it has none */
  public ItemStack getBucket(FluidStack stack) {
    var bucket = stack.getFluid().getBucket();
    return bucket == Items.AIR ? ItemStack.EMPTY : new ItemStack(bucket);
  }

  @Override
  public String toString() {
    return "FluidType[" + descriptionId + "]";
  }

  /** Settings for a fluid type, as NeoForge's FluidType.Properties */
  public static final class Properties {
    private String descriptionId;
    private double motionScale = 0.014;
    private boolean canPushEntity = true;
    private boolean canSwim = true;
    private boolean canDrown = true;
    private float fallDistanceModifier = 0.5F;
    private boolean canExtinguish = false;
    private boolean canConvertToSource = false;
    private boolean supportsBoating = false;
    private @Nullable PathType pathType = PathType.WATER;
    private @Nullable PathType adjacentPathType = PathType.WATER_BORDER;
    private boolean canHydrate = false;
    private int lightLevel = 0;
    private int density = 1000;
    private int temperature = 300;
    private int viscosity = 1000;
    private Rarity rarity = Rarity.COMMON;
    private final Map<SoundAction, SoundEvent> sounds = new HashMap<>();

    private Properties() {}

    public static Properties create() {
      return new Properties();
    }

    public Properties descriptionId(String descriptionId) { this.descriptionId = descriptionId; return this; }
    public Properties motionScale(double motionScale) { this.motionScale = motionScale; return this; }
    public Properties canPushEntity(boolean canPushEntity) { this.canPushEntity = canPushEntity; return this; }
    public Properties canSwim(boolean canSwim) { this.canSwim = canSwim; return this; }
    public Properties canDrown(boolean canDrown) { this.canDrown = canDrown; return this; }
    public Properties fallDistanceModifier(float fallDistanceModifier) { this.fallDistanceModifier = fallDistanceModifier; return this; }
    public Properties canExtinguish(boolean canExtinguish) { this.canExtinguish = canExtinguish; return this; }
    public Properties canConvertToSource(boolean canConvertToSource) { this.canConvertToSource = canConvertToSource; return this; }
    public Properties supportsBoating(boolean supportsBoating) { this.supportsBoating = supportsBoating; return this; }
    public Properties pathType(@Nullable PathType pathType) { this.pathType = pathType; return this; }
    public Properties adjacentPathType(@Nullable PathType adjacentPathType) { this.adjacentPathType = adjacentPathType; return this; }
    public Properties canHydrate(boolean canHydrate) { this.canHydrate = canHydrate; return this; }
    public Properties lightLevel(int lightLevel) { this.lightLevel = lightLevel; return this; }
    public Properties density(int density) { this.density = density; return this; }
    public Properties temperature(int temperature) { this.temperature = temperature; return this; }
    public Properties viscosity(int viscosity) { this.viscosity = viscosity; return this; }
    public Properties rarity(Rarity rarity) { this.rarity = rarity; return this; }
    public Properties sound(SoundAction action, SoundEvent sound) { this.sounds.put(action, sound); return this; }

    /** Copies another set of sounds in */
    public Properties sounds(Map<SoundAction, SoundEvent> sounds) {
      for (Entry<SoundAction, SoundEvent> entry : sounds.entrySet()) {
        sound(entry.getKey(), entry.getValue());
      }
      return this;
    }
  }
}
