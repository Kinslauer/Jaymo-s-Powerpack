package com.jaymostinkering.neo.event.entity.living;

import com.jaymostinkering.neo.bus.ICancellableEvent;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.level.ServerLevelAccessor;
import org.jetbrains.annotations.Nullable;

/**
 * Posted on the server when a mob that was readied for spawning ({@code Mob.finalizeSpawn}) joins the level, as
 * NeoForge's FinalizeSpawnEvent. Unlike NeoForge, this goes out after the readying, so listeners see the mob's natural
 * gear and may replace it; cancelling does nothing.
 */
public class FinalizeSpawnEvent extends LivingEvent implements ICancellableEvent {
  private final ServerLevelAccessor level;
  private final DifficultyInstance difficulty;
  private final EntitySpawnReason spawnType;
  @Nullable
  private final SpawnGroupData spawnData;

  public FinalizeSpawnEvent(Mob mob, ServerLevelAccessor level, DifficultyInstance difficulty, EntitySpawnReason spawnType, @Nullable SpawnGroupData spawnData) {
    super(mob);
    this.level = level;
    this.difficulty = difficulty;
    this.spawnType = spawnType;
    this.spawnData = spawnData;
  }

  @Override
  public Mob getEntity() {
    return (Mob) super.getEntity();
  }

  public ServerLevelAccessor getLevel() {
    return level;
  }

  public DifficultyInstance getDifficulty() {
    return difficulty;
  }

  public EntitySpawnReason getSpawnType() {
    return spawnType;
  }

  @Nullable
  public SpawnGroupData getSpawnData() {
    return spawnData;
  }

  /** Mobs keep their pending event here between being readied and joining the level */
  public interface Pending {
    @Nullable
    FinalizeSpawnEvent jaymostinkering$takePendingFinalize();
  }
}
