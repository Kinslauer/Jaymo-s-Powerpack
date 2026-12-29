package com.jaymospowers.past;

import com.jaymospowers.JaymosPowers;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * The moth at the end of worlds: huge, pale and slow, it eats its way through what's left of them in the {@link Guttering}, after whatever's
 * still burning. That's you. Nothing hurts it. It goes where {@link Guttering} sends it, and what it goes through isn't there after.
 */
public final class WorldMoth extends Mob {
	// ---- tuning ----
	/** How far round its mouth it eats (blocks), how often (ticks), how hard it hurts whoever's in it, and how fast it goes and turns. */
	private static final int EATS = 5, EVERY = 4;
	private static final float BITES = 5.0F;
	private static final double SPEED = 0.2, FASTER = 0.34, TURNS = 0.05, FAR = 70.0;
	public static EntityType<WorldMoth> TYPE;

	public WorldMoth(EntityType<? extends WorldMoth> type, Level level) {
		super(type, level);
		this.setNoAi(true);
		this.setNoGravity(true);
		this.setPermanentlyInvulnerable(true);
		this.noPhysics = true;
	}

	static void init() {
		ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, JaymosPowers.id("world_moth"));
		TYPE = Registry.register(BuiltInRegistries.ENTITY_TYPE, key, EntityType.Builder.<WorldMoth>of(WorldMoth::new, MobCategory.MISC)
			.sized(6.0F, 6.0F).fireImmune().clientTrackingRange(16).updateInterval(1).noLootTable().noSave().noSummon().build(key));
		FabricDefaultAttributeRegistry.register(TYPE, Mob.createMobAttributes());
	}

	/** A moment of going after {@code prey}. */
	void after(ServerLevel level, LivingEntity prey) {
		Vec3 to = prey.position().add(0.0, 1.0, 0.0).subtract(this.position());
		double far = to.length(), speed = far > FAR ? FASTER : SPEED;
		Vec3 was = this.getDeltaMovement(), want = far < 0.5 ? Vec3.ZERO : to.scale(speed / far), now = was.add(want.subtract(was).scale(TURNS));
		this.setDeltaMovement(now);
		this.setPos(this.position().add(now));
		if (now.horizontalDistanceSqr() > 1.0E-4) {
			float yaw = (float) Math.toDegrees(Math.atan2(-now.x, now.z));
			this.setYRot(Mth.rotLerp(0.15F, this.getYRot(), yaw));
			this.yBodyRot = this.yHeadRot = this.getYRot();
		}
		if (this.tickCount % EVERY == 0) {
			this.eats(level);
		}
		if (this.tickCount % 24 == 0) {
			level.playSound(null, this.getX(), this.getY(), this.getZ(), SoundEvents.ENDER_DRAGON_FLAP, SoundSource.HOSTILE, 3.0F, 0.4F);
		}
	}

	private void eats(ServerLevel level) {
		BlockPos at = BlockPos.containing(this.position().add(0.0, 1.0, 0.0));
		int many = 0;
		for (BlockPos pos : BlockPos.betweenClosed(at.offset(-EATS, -EATS, -EATS), at.offset(EATS, EATS, EATS))) {
			if (pos.distSqr(at) > EATS * EATS || !level.isLoaded(pos)) {
				continue;
			}
			BlockState state = level.getBlockState(pos);
			if (!state.isAir()) {
				if (many++ % 24 == 0) {
					level.sendParticles(new net.minecraft.core.particles.BlockParticleOption(ParticleTypes.BLOCK, state), pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 6, 0.4, 0.4, 0.4, 0.05);
				}
				level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS);
			}
		}
		if (many > 0) {
			level.playSound(null, this.getX(), this.getY(), this.getZ(), SoundEvents.GRINDSTONE_USE, SoundSource.HOSTILE, 1.6F, 0.4F);
		}
		for (LivingEntity one : level.getEntitiesOfClass(LivingEntity.class, this.getBoundingBox().inflate(1.0), e -> e != this && e.isAlive())) {
			one.hurtServer(level, level.damageSources().mobAttack(this), BITES);
		}
	}

	@Override
	protected void registerGoals() {
	}

	@Override
	public boolean isPushable() {
		return false;
	}

	@Override
	protected void doPush(net.minecraft.world.entity.Entity other) {
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float damage) {
		return false;
	}

	@Override
	public boolean removeWhenFarAway(double far) {
		return false;
	}
}
