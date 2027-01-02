package com.jaymoskingdoms.starlight.boss;

import com.jaymoskingdoms.bosses.BossBars;
import com.jaymoskingdoms.JaymosKingdoms;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.BossEvent;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A boss ported from Eternal Starlight (MIT, LeoMinecraftModding): our own rewrite of its {@code ESBoss} on 26.3. It
 * runs its moves one at a time through {@link Behaviors} (the move and how far into it are synced, so the model plays
 * the same move), remembers where it first stood, shows its bar through the pack's {@link BossBars} once it's fighting
 * (so posture, legendary resistances and intros take it as a boss), never despawns, can't be pushed or ride, and, beaten,
 * drops its haul from {@code loot_table/starlight/bosses/<name>} and leaves its spawner back where it stood, to wake
 * again after {@link #RESPAWN_TICKS}.
 */
public abstract class StarlightBoss extends Monster {
	/** How long its spawner sleeps after it's beaten before it can wake again (upstream's 30 minutes). */
	public static final int RESPAWN_TICKS = 36000;
	private static final EntityDataAccessor<Integer> STATE = SynchedEntityData.defineId(StarlightBoss.class, EntityDataSerializers.INT);
	private static final EntityDataAccessor<Integer> TICKS = SynchedEntityData.defineId(StarlightBoss.class, EntityDataSerializers.INT);
	private static final EntityDataAccessor<Boolean> ACTIVATED = SynchedEntityData.defineId(StarlightBoss.class, EntityDataSerializers.BOOLEAN);

	private final ServerBossEvent bar;
	/** Who has struck it in this fight (they share its haul). */
	protected final Set<UUID> fighters = new HashSet<>();
	private long home = Long.MIN_VALUE;

	protected StarlightBoss(EntityType<? extends StarlightBoss> type, Level level, BossEvent.BossBarColor color) {
		super(type, level);
		this.bar = new ServerBossEvent(this.getUUID(), this.getDisplayName(), color, BossEvent.BossBarOverlay.NOTCHED_10);
		this.bar.setDarkenScreen(true);
		this.setPersistenceRequired();
		this.xpReward = 50;
	}

	/** Whether it's a great foe, with a bar of its own (what fights beside one isn't). */
	public boolean great() {
		return true;
	}

	/** How much of its bar is full. */
	protected float barShare() {
		return this.getHealth() / this.getMaxHealth();
	}

	/** Its bar has just gone to everyone who should see it. */
	protected void shown(ServerBossEvent bar) {
	}

	/** Its moves. */
	protected abstract Behaviors<? extends StarlightBoss> behaviors();

	/** The spawner it leaves behind when beaten (null: none). */
	protected abstract @Nullable Block spawner();

	/** Its name in the files (loot table, spawner). */
	protected abstract String key();

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		super.defineSynchedData(builder);
		builder.define(STATE, 0);
		builder.define(TICKS, 0);
		builder.define(ACTIVATED, true);
	}

	public int behaviorState() {
		return this.entityData.get(STATE);
	}

	public void setBehaviorState(int state) {
		this.entityData.set(STATE, state);
	}

	public int behaviorTicks() {
		return this.entityData.get(TICKS);
	}

	public void setBehaviorTicks(int ticks) {
		this.entityData.set(TICKS, ticks);
	}

	public boolean activated() {
		return this.entityData.get(ACTIVATED);
	}

	public void setActivated(boolean activated) {
		this.entityData.set(ACTIVATED, activated);
	}

	/** Where it first stood. */
	public Vec3 home() {
		return this.home == Long.MIN_VALUE ? this.position() : Vec3.atBottomCenterOf(BlockPos.of(this.home));
	}

	@Override
	public @Nullable SpawnGroupData finalizeSpawn(ServerLevelAccessor level, DifficultyInstance difficulty, EntitySpawnReason reason,
		@Nullable SpawnGroupData data) {
		this.home = this.blockPosition().asLong();
		return super.finalizeSpawn(level, difficulty, reason, data);
	}

	@Override
	protected void customServerAiStep(ServerLevel level) {
		super.customServerAiStep(level);
		if (this.home == Long.MIN_VALUE) {
			this.home = this.blockPosition().asLong();
		}
		if (this.activated() && this.isAlive() && !this.isNoAi()) {
			this.behaviors().tick();
		} else {
			this.setBehaviorState(0);
			this.setBehaviorTicks(0);
		}
		if (this.activated() && this.great()) {
			this.bar.setName(this.getDisplayName());
			this.bar.setProgress(Math.clamp(this.barShare(), 0.0F, 1.0F));
			BossBars.show(level, this, this.bar);
			this.shown(this.bar);
		} else {
			this.bar.removeAllPlayers();
		}
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
		boolean hurt = super.hurtServer(level, source, amount);
		if (hurt && source.getEntity() instanceof ServerPlayer player) {
			this.fighters.add(player.getUUID());
		}
		return hurt;
	}

	/** Beaten: its haul at its feet, a share for each who fought it. */
	protected void haul(ServerLevel level) {
		ResourceKey<LootTable> key = ResourceKey.create(Registries.LOOT_TABLE, JaymosKingdoms.id("starlight/bosses/" + this.key()));
		LootParams params = new LootParams.Builder(level).withParameter(LootContextParams.ORIGIN, this.position()).create(LootContextParamSets.CHEST);
		LootTable table = level.getServer().reloadableRegistries().getLootTable(key);
		int shares = Math.max(1, this.fighters.size());
		for (int i = 0; i < shares; i++) {
			for (ItemStack stack : table.getRandomItems(params)) {
				this.spawnAtLocation(level, stack);
			}
		}
		this.fighters.clear();
	}

	/** Slain: its spawner back where it stood, asleep. */
	protected void leaveSpawner(ServerLevel level) {
		Block spawner = this.spawner();
		BlockPos at = BlockPos.of(this.home == Long.MIN_VALUE ? this.blockPosition().asLong() : this.home);
		if (spawner != null && (level.getBlockState(at).isAir() || level.getBlockState(at).canBeReplaced())) {
			level.setBlockAndUpdate(at, spawner.defaultBlockState());
			if (level.getBlockEntity(at) instanceof BossSpawnerBlock.Spawner sleeping) {
				sleeping.sleep(RESPAWN_TICKS);
			}
		}
	}

	@Override
	public void die(DamageSource source) {
		super.die(source);
		if (this.level() instanceof ServerLevel level && this.isDeadOrDying()) {
			this.haul(level);
			this.leaveSpawner(level);
		}
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput output) {
		super.addAdditionalSaveData(output);
		output.putLong("starlight_home", this.home);
		output.putBoolean("starlight_activated", this.activated());
	}

	@Override
	protected void readAdditionalSaveData(ValueInput input) {
		super.readAdditionalSaveData(input);
		this.home = input.getLongOr("starlight_home", Long.MIN_VALUE);
		this.setActivated(input.getBooleanOr("starlight_activated", true));
	}

	// ---- helpers its moves share (upstream's BehaviorPhase and ESEntityUtil) ----

	/** Whether its foe is within {@code range} of it, edge to edge. */
	public boolean reaches(double range) {
		LivingEntity target = this.getTarget();
		return target != null && this.distanceTo(target) <= range + this.getBbWidth() / 2.0F + target.getBbWidth() / 2.0F;
	}

	/** As {@link #reaches}, on the level only. */
	public boolean reachesXZ(double range) {
		LivingEntity target = this.getTarget();
		if (target == null) {
			return false;
		}
		double dx = this.getX() - target.getX();
		double dz = this.getZ() - target.getZ();
		return Math.sqrt(dx * dx + dz * dz) <= range + this.getBbWidth() / 2.0F + target.getBbWidth() / 2.0F;
	}

	/** Turns its body, head and eyes straight at a point at once. */
	public void lookNow(Vec3 at) {
		double dx = at.x - this.getX();
		double dy = at.y - this.getEyeY();
		double dz = at.z - this.getZ();
		float yaw = (float) (Mth.atan2(dz, dx) * Mth.RAD_TO_DEG) - 90.0F;
		float pitch = (float) -(Mth.atan2(dy, Math.sqrt(dx * dx + dz * dz)) * Mth.RAD_TO_DEG);
		this.setYRot(yaw);
		this.setYHeadRot(yaw);
		this.yBodyRot = yaw;
		this.setXRot(pitch);
	}

	/** Whether {@code other} stands within {@code maxDiff} degrees of where it faces. */
	public boolean faces(LivingEntity other, float maxDiff) {
		float angle = (float) (Mth.atan2(other.getZ() - this.getZ(), other.getX() - this.getX()) * Mth.RAD_TO_DEG);
		return Mth.degreesDifferenceAbs(angle, this.getYRot() + 90.0F) <= maxDiff
			|| Mth.degreesDifferenceAbs(angle, this.yBodyRot + 90.0F) <= maxDiff;
	}

	/** Strikes its foe within {@code range}, and with {@code others} those set on it that it faces. */
	public List<LivingEntity> strikeable(double range, boolean others, float maxAngle) {
		List<LivingEntity> out = new ArrayList<>();
		LivingEntity target = this.getTarget();
		for (LivingEntity e : this.level().getEntitiesOfClass(LivingEntity.class, this.getBoundingBox().inflate(range), e -> e != this && e.isAlive())) {
			if (e == target || others && e instanceof net.minecraft.world.entity.Mob mob && mob.getTarget() == this && this.faces(e, maxAngle)) {
				out.add(e);
			}
		}
		return out;
	}

	/** Strikes as {@link #strikeable}, each hit then given {@code after}. */
	public void strike(ServerLevel level, double range, boolean others, float maxAngle, java.util.function.Consumer<LivingEntity> after) {
		for (LivingEntity e : this.strikeable(range, others, maxAngle)) {
			if (this.doHurtTarget(level, e)) {
				after.accept(e);
			}
		}
	}

	/** Pushes it by a velocity (synced to the clients). */
	public void shove(Vec3 by) {
		this.addDeltaMovement(by);
		this.needsSync = true;
	}

	/** Pushes another by a velocity (synced to the clients). */
	public static void shove(Entity e, Vec3 by) {
		e.addDeltaMovement(by);
		e.needsSync = true;
		e.syncVelocity = true;
	}

	@Override
	public void stopSeenByPlayer(ServerPlayer player) {
		super.stopSeenByPlayer(player);
		this.bar.removePlayer(player);
	}

	@Override
	public void remove(Entity.RemovalReason reason) {
		super.remove(reason);
		this.bar.removeAllPlayers();
	}

	@Override
	public boolean removeWhenFarAway(double distance) {
		return false;
	}

	@Override
	public boolean isPushable() {
		return false;
	}

	@Override
	protected boolean canRide(Entity vehicle) {
		return false;
	}
}
