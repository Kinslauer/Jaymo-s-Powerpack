package com.jaymospowers.power.nanite.nest;

import java.util.List;
import com.jaymospowers.power.nanite.NanoSounds;
import net.minecraft.core.BlockPos;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ambient.AmbientCreature;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A Glimmer: an old nanite nest's firefly: a tiny glowing bug of cubes, drifting about over the moss at night in loose flocks
 * (they keep near each other, and turn away from you if you run at them). Amethyst; one in twenty gold, one in a hundred
 * rose. A glass bottle on one catches it in a Glimmer Jar (of its color).
 */
public class Glimmer extends AmbientCreature {
	public static final int AMETHYST = 0;
	public static final int GOLD = 1;
	public static final int ROSE = 2;
	private static final EntityDataAccessor<Integer> VARIANT = SynchedEntityData.defineId(Glimmer.class, EntityDataSerializers.INT);

	private @Nullable Vec3 goal;

	public Glimmer(final EntityType<? extends Glimmer> type, final Level level) {
		super(type, level);
		this.setNoGravity(true);
	}

	public static AttributeSupplier.Builder createAttributes() {
		return Mob.createMobAttributes().add(Attributes.MAX_HEALTH, 2.0).add(Attributes.FLYING_SPEED, 0.3);
	}

	/** None come into the world on their own (an old nest's moss brings them out, see NaniteNest): only an egg or a spawner's. */
	public static boolean canSpawn(final EntityType<Glimmer> type, final LevelAccessor level, final EntitySpawnReason reason, final BlockPos pos,
		final RandomSource random) {
		return reason == EntitySpawnReason.SPAWNER || reason == EntitySpawnReason.SPAWN_ITEM_USE;
	}

	@Override
	protected void defineSynchedData(final SynchedEntityData.Builder builder) {
		super.defineSynchedData(builder);
		builder.define(VARIANT, AMETHYST);
	}

	public int variant() {
		return this.entityData.get(VARIANT);
	}

	/** Its color (AMETHYST, GOLD or ROSE): set on one let out of a jar, which kept it. */
	public void setVariant(final int variant) {
		this.entityData.set(VARIANT, Math.clamp(variant, AMETHYST, ROSE));
	}

	@Override
	public @Nullable SpawnGroupData finalizeSpawn(final ServerLevelAccessor level, final DifficultyInstance difficulty, final EntitySpawnReason reason,
		final @Nullable SpawnGroupData group) {
		final float roll = level.getRandom().nextFloat();
		this.entityData.set(VARIANT, roll < 0.01F ? ROSE : roll < 0.06F ? GOLD : AMETHYST);
		return super.finalizeSpawn(level, difficulty, reason, group);
	}

	@Override
	protected void addAdditionalSaveData(final ValueOutput output) {
		super.addAdditionalSaveData(output);
		output.putInt("variant", this.variant());
	}

	@Override
	protected void readAdditionalSaveData(final ValueInput input) {
		super.readAdditionalSaveData(input);
		this.entityData.set(VARIANT, Math.clamp(input.getIntOr("variant", AMETHYST), AMETHYST, ROSE));
	}

	@Override
	public boolean isPushable() {
		return false;
	}

	@Override
	protected void doPush(final net.minecraft.world.entity.Entity entity) {
	}

	@Override
	protected void pushEntities() {
	}

	@Override
	public boolean isIgnoringBlockTriggers() {
		return true;
	}

	@Override
	protected void checkFallDamage(final double y, final boolean onGround, final net.minecraft.world.level.block.state.BlockState onState, final BlockPos pos) {
	}

	@Override
	public void tick() {
		super.tick();
		// (a gentle bob as it hangs in the air)
		this.setDeltaMovement(this.getDeltaMovement().multiply(1.0, 0.9, 1.0).add(0.0, Math.sin(this.tickCount * 0.12 + this.getId()) * 0.002, 0.0));
	}

	@Override
	protected void customServerAiStep(final ServerLevel level) {
		super.customServerAiStep(level);
		final Vec3 here = this.position();
		// somewhere new now and then: near where it is, 1 to 5 blocks over the ground, toward the others of its flock
		if (this.goal == null || this.random.nextInt(40) == 0 || this.goal.distanceToSqr(here) < 1.0) {
			Vec3 flock = Vec3.ZERO;
			final List<Glimmer> near = level.getEntitiesOfClass(Glimmer.class, this.getBoundingBox().inflate(8.0), other -> other != this);
			for (Glimmer other : near) {
				flock = flock.add(other.position().subtract(here));
			}
			if (!near.isEmpty()) {
				flock = flock.scale(0.5 / near.size());
			}
			final double x = here.x + this.random.nextInt(9) - 4 + flock.x;
			final double z = here.z + this.random.nextInt(9) - 4 + flock.z;
			// (let out under a roof, it stays about where it is)
			final int ground = level.canSeeSky(this.blockPosition()) ? level.getHeight(Heightmap.Types.MOTION_BLOCKING, Mth.floor(x), Mth.floor(z)) : this.getBlockY() - 2;
			this.goal = new Vec3(x, ground + 1.0 + this.random.nextDouble() * 4.0, z);
		}
		// away from anyone running at it
		final Player near = level.getNearestPlayer(this, 5.0);
		if (near != null && near.isSprinting() && !near.isSpectator()) {
			final Vec3 away = here.subtract(near.position()).normalize();
			this.goal = here.add(away.scale(6.0)).add(0.0, 1.5, 0.0);
		}
		final Vec3 to = this.goal.subtract(here);
		final Vec3 move = this.getDeltaMovement();
		final double speed = 0.12;
		final Vec3 want = to.lengthSqr() > 1.0E-4 ? to.normalize().scale(speed) : Vec3.ZERO;
		this.setDeltaMovement(move.add(want.subtract(move).scale(0.06)));
		if (move.horizontalDistanceSqr() > 1.0E-5) {
			this.setYRot((float) (Mth.atan2(move.z, move.x) * Mth.RAD_TO_DEG) - 90.0F);
		}
	}

	@Override
	protected InteractionResult mobInteract(final Player player, final InteractionHand hand) {
		final ItemStack held = player.getItemInHand(hand);
		if (held.is(Items.GLASS_BOTTLE) && this.isAlive()) {
			// caught: a Glimmer Jar
			this.playSound(SoundEvents.BOTTLE_FILL, 1.0F, 1.4F);
			if (!this.level().isClientSide()) {
				held.consume(1, player);
				final ItemStack jar = GlimmerJarBlock.jar(GlimmerJarBlock.Color.of(this.variant()));
				if (!player.getInventory().add(jar)) {
					player.spawnAtLocation((ServerLevel) this.level(), jar);
				}
				this.discard();
			}
			return InteractionResult.SUCCESS;
		}
		return super.mobInteract(player, hand);
	}

	@Override
	protected @Nullable SoundEvent getAmbientSound() {
		return this.random.nextInt(3) == 0 ? NanoSounds.GLIMMER_CHIME : null;
	}

	@Override
	protected SoundEvent getHurtSound(final DamageSource source) {
		return NanoSounds.GLIMMER_HURT;
	}

	@Override
	protected SoundEvent getDeathSound() {
		return NanoSounds.GLIMMER_DEATH;
	}

	@Override
	protected float getSoundVolume() {
		return 0.35F;
	}

	@Override
	public SoundSource getSoundSource() {
		return SoundSource.AMBIENT;
	}

	@Override
	public int getAmbientSoundInterval() {
		return 160;
	}
}
