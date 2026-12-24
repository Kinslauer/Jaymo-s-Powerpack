package com.jaymostinkering.dangers;

import com.jaymostinkering.neo.fluids.FluidStack;
import com.jaymostinkering.neo.fluids.capability.IFluidHandler.FluidAction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import slimeknights.tconstruct.library.recipe.FluidValues;
import slimeknights.tconstruct.smeltery.block.entity.controller.HeatingStructureBlockEntity;
import slimeknights.tconstruct.smeltery.block.entity.multiblock.HeatingStructureMultiblock.StructureData;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Dangers of one smeltery or foundry, ticked by its controller every second.
 * <ul>
 * <li>Its walls are hot while it burns fuel ({@link HotWalls}).</li>
 * <li>Rain falling in at the open top makes its fuel burn away faster. A thunderstorm puts the fire out and keeps it out
 * until the storm passes, and the shock of it cracks a brick.</li>
 * <li>Seared bricks crack with use, and cracked ones leak the liquid at the bottom ({@link CrackedBricks}). Scorched
 * bricks have no cracked kind, so a foundry's walls hold.</li>
 * </ul>
 */
public final class SmelteryDangers {
  /** Rain burns this many times the fuel the structure itself uses, on top of it */
  private static final int RAIN_BURN = 2;
  /** How often a structure burns its fuel rate, a second */
  private static final int BURNS_PER_SECOND = 5;
  /** Chance that a finished melt cracks a brick */
  private static final float CRACK_CHANCE = 1 / 400f;
  /** Chance that a cracked brick leaks, each second */
  private static final float LEAK_CHANCE = 1 / 40f;
  /** Amount leaked at once */
  private static final int LEAK_AMOUNT = FluidValues.NUGGET;
  /** Liquids at least this hot drip as lava does, cooler ones as water does */
  private static final int GLOWING_TEMPERATURE = 700;
  /** Seconds between looking the walls over for cracked bricks */
  private static final int SCAN_SECONDS = 10;
  /** How long after a burn a creature is still held in the structure, in ticks */
  private static final int HELD_TICKS = 40;
  private static final String TAG_STORM_CRACKED = "storm_cracked";

  /** Creatures cooking in a structure, and the game time until which they are. Server thread only. */
  private static final Map<Entity,Long> COOKING = new WeakHashMap<>();

  private final HeatingStructureBlockEntity parent;
  /** Cracked bricks as of the last look */
  private final List<BlockPos> cracked = new ArrayList<>();
  /** Structure whose walls were last looked over */
  @Nullable
  private StructureData scanned;
  private int scanTimer = 0;
  /** If true, a storm is keeping the fire out */
  private boolean quenched = false;
  /** If true, the storm that is on already cracked a brick */
  private boolean stormCracked = false;

  public SmelteryDangers(HeatingStructureBlockEntity parent) {
    this.parent = parent;
  }

  /** Registers what isn't part of a structure; called once at start-up */
  public static void init() {
    HotWalls.init();
    CrackedBricks.init();
  }

  /** Called every second by the controller, with its structure if it has one */
  public void tick(ServerLevel level, @Nullable StructureData structure) {
    if (structure == null) {
      stopped(level);
      quenched = false;
      cracked.clear();
      scanned = null;
      return;
    }
    if (structure != scanned || --scanTimer <= 0) {
      scan(level, structure);
    }
    leak(level);
    BlockPos top = getOpenTop(structure);
    boolean raining = level.isRainingAt(top);
    weather(level, structure, raining, raining && level.isThundering());
    if (parent.getFuelModule().hasFuel()) {
      HotWalls.working(level, parent.getBlockPos(), structure);
    } else {
      HotWalls.cooled(level, parent.getBlockPos());
    }
  }

  /** Called when the controller has no structure anymore, or is removed */
  public void stopped(ServerLevel level) {
    HotWalls.cooled(level, parent.getBlockPos());
  }

  /** If true, a storm falling into the structure keeps it from burning */
  public boolean isQuenched() {
    return quenched;
  }


  /* Rain */

  /** The middle of the top layer, which has to be under the open sky for rain to fall in */
  private static BlockPos getOpenTop(StructureData structure) {
    BlockPos min = structure.getMinInside();
    BlockPos max = structure.getMaxInside();
    return new BlockPos((min.getX() + max.getX()) / 2, max.getY(), (min.getZ() + max.getZ()) / 2);
  }

  /**
   * Lets the weather in at the open top
   * @param raining  If true, rain falls in
   * @param storming If true, it's the downpour of a thunderstorm
   */
  public void weather(ServerLevel level, StructureData structure, boolean raining, boolean storming) {
    quenched = storming;
    if (!storming && stormCracked) {
      stormCracked = false;
      parent.setChangedFast();
    }
    if (raining && parent.getFuelModule().hasFuel()) {
      BlockPos top = getOpenTop(structure);
      if (storming) {
        parent.getFuelModule().decreaseFuel(Integer.MAX_VALUE);
        if (!stormCracked) {
          stormCracked = true;
          crack(level, structure);
        }
      } else {
        parent.getFuelModule().decreaseFuel(parent.getFuelRate() * BURNS_PER_SECOND * RAIN_BURN);
      }
      level.playSound(null, top, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, storming ? 1 : 0.3f, storming ? 0.8f : 1.4f + level.getRandom().nextFloat() * 0.3f);
      level.sendParticles(storming ? ParticleTypes.LARGE_SMOKE : ParticleTypes.CLOUD, top.getX() + 0.5, top.getY() + 1.1, top.getZ() + 0.5, storming ? 12 : 2, 0.35, 0.1, 0.35, 0.02);
    }
  }


  /* Cracks */

  /** Notes the cracked bricks of the structure */
  private void scan(ServerLevel level, StructureData structure) {
    scanned = structure;
    scanTimer = SCAN_SECONDS;
    cracked.clear();
    structure.forEachContained(pos -> {
      if (level.hasChunkAt(pos) && CrackedBricks.isCracked(level.getBlockState(pos))) {
        cracked.add(pos.immutable());
      }
    });
  }

  /** Called when an item finished melting: now and then the heat cracks a brick */
  public void melted() {
    StructureData structure = parent.getStructure();
    if (structure != null && parent.getLevel() instanceof ServerLevel level && level.getRandom().nextFloat() < CRACK_CHANCE) {
      crack(level, structure);
    }
  }

  /**
   * Cracks one of the structure's whole seared bricks
   * @return  True if there was one
   */
  public boolean crack(ServerLevel level, StructureData structure) {
    List<BlockPos> whole = new ArrayList<>();
    structure.forEachContained(pos -> {
      if (level.hasChunkAt(pos) && CrackedBricks.isWhole(level.getBlockState(pos))) {
        whole.add(pos.immutable());
      }
    });
    if (whole.isEmpty()) {
      return false;
    }
    BlockPos pos = whole.get(level.getRandom().nextInt(whole.size()));
    CrackedBricks.crack(level, pos);
    cracked.add(pos);
    return true;
  }

  /** Each cracked brick now and then lets out a little of the liquid at the bottom, which is lost */
  private void leak(ServerLevel level) {
    RandomSource random = level.getRandom();
    for (BlockPos pos : cracked) {
      FluidStack bottom = parent.getTank().getFluidInTank(0);
      if (bottom.isEmpty()) {
        return;
      }
      if (random.nextFloat() < LEAK_CHANCE && level.hasChunkAt(pos) && CrackedBricks.isCracked(level.getBlockState(pos))) {
        boolean glowing = bottom.getFluidType().getTemperature(bottom) >= GLOWING_TEMPERATURE;
        parent.getTank().drain(bottom.copyWithAmount(LEAK_AMOUNT), FluidAction.EXECUTE);
        level.sendParticles(glowing ? ParticleTypes.DRIPPING_LAVA : ParticleTypes.DRIPPING_WATER, pos.getX() + 0.5, pos.getY() + 0.3, pos.getZ() + 0.5, 4, 0.52, 0.3, 0.52, 0);
        if (glowing) {
          level.sendParticles(ParticleTypes.LAVA, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 1, 0.4, 0.2, 0.4, 0);
          level.playSound(null, pos, SoundEvents.LAVA_POP, SoundSource.BLOCKS, 0.4f, 0.8f + random.nextFloat() * 0.3f);
        }
      }
    }
  }


  /* Cooking creatures */

  /** Called as a structure is about to burn a creature inside it */
  public static void cook(Entity entity) {
    COOKING.put(entity, entity.level().getGameTime() + HELD_TICKS);
  }

  /** Checks if the creature is cooking in a smeltery or foundry, so it can't teleport out */
  public static boolean isCooking(Entity entity) {
    Long until = COOKING.get(entity);
    if (until == null) {
      return false;
    }
    if (until < entity.level().getGameTime()) {
      COOKING.remove(entity);
      return false;
    }
    return true;
  }


  /* Saving */

  public void read(CompoundTag nbt) {
    stormCracked = nbt.getBooleanOr(TAG_STORM_CRACKED, false);
  }

  public void write(CompoundTag nbt) {
    if (stormCracked) {
      nbt.putBoolean(TAG_STORM_CRACKED, true);
    }
  }
}
