package com.jaymospowers.power.zfighter.incursion;

import com.jaymospowers.tinkering.Tinkering;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * One of a falling world's bombers ({@link Raids}): it flies straight over what it was sent at, {@link RaidBomb bombs} falling
 * from it all the way across, and off again. Anything that hurts a creature hurts it, ki and arrows too, and shot down it
 * comes apart in the air. Ported from Incursions: Colliding Worlds 1.6.2 ({@code Bomber}, davit), with their leave.
 */
public class RaidBomber extends Mob {
	// ---- tuning ----
	private static final double HULL = 40.0;
	/** A bomb this often (ticks) while within this of what it was sent at (blocks). */
	private static final int BOMB_EVERY = 6;
	private static final double CARPET = 46.0;
	/** Shot down: the blast, and what falls out of it. */
	private static final float BURST = 3.0F;
	private static final int IRON_LEAST = 4, IRON_MORE = 6;
	/** What shooting one down counts for toward the prize. */
	private static final float DEED = 0.05F;

	private Vec3 aim = Vec3.ZERO, heading = Vec3.ZERO;
	private int life = 400;

	public RaidBomber(EntityType<? extends RaidBomber> type, Level level) {
		super(type, level);
		this.setNoGravity(true);
		this.noPhysics = true;
	}

	static AttributeSupplier.Builder createAttributes() {
		return Mob.createMobAttributes().add(Attributes.MAX_HEALTH, HULL).add(Attributes.KNOCKBACK_RESISTANCE, 1.0);
	}

	static void send(ServerLevel level, Vec3 from, Vec3 heading, Vec3 aim, int life) {
		RaidBomber bomber = new RaidBomber(Raids.BOMBER, level);
		bomber.aim = aim;
		bomber.heading = heading;
		bomber.life = life;
		float yaw = (float)Math.toDegrees(Math.atan2(-heading.x, heading.z));
		bomber.snapTo(from.x, from.y, from.z, yaw, 0.0F);
		bomber.yBodyRot = bomber.yHeadRot = yaw;
		level.addFreshEntity(bomber);
	}

	@Override
	protected void registerGoals() {
	}

	/** Straight on, whatever is in the way. */
	@Override
	public void travel(Vec3 input) {
		this.setDeltaMovement(this.heading);
		this.move(MoverType.SELF, this.heading);
	}

	@Override
	public void tick() {
		super.tick();
		if (!(this.level() instanceof ServerLevel level)) {
			this.level().addParticle(ParticleTypes.CAMPFIRE_COSY_SMOKE, this.getX(), this.getY() + 1.0, this.getZ(), 0.0, 0.0, 0.0);
			return;
		}
		if (this.isRemoved()) {
			return;
		}
		if (this.life-- <= 0) {
			this.discard();
			return;
		}
		if (this.tickCount % 10 == 1) {
			level.playSound(null, this.getX(), this.getY(), this.getZ(), SoundEvents.ELYTRA_FLYING, SoundSource.HOSTILE, 5.0F, 0.5F);
		}
		if (this.tickCount % BOMB_EVERY == 0 && Math.hypot(this.getX() - this.aim.x, this.getZ() - this.aim.z) < CARPET) {
			RaidBomb.drop(level, this.position().add((this.random.nextDouble() - 0.5) * 3.0, -0.6, (this.random.nextDouble() - 0.5) * 3.0), this.heading.scale(0.35));
		}
	}

	/** Shot down: it comes apart where it is, with no body left to fall. */
	@Override
	public void die(DamageSource source) {
		if (!(this.level() instanceof ServerLevel level) || this.isRemoved()) {
			return;
		}
		Vec3 at = this.position();
		Entity by = source.getEntity();
		this.spawnAtLocation(level, new ItemStack(Items.IRON_INGOT, IRON_LEAST + this.random.nextInt(IRON_MORE)));
		this.spawnAtLocation(level, new ItemStack(Tinkering.STAR_METAL_INGOT));
		this.discard();
		level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, true, false, at.x, at.y, at.z, 3, 1.0, 1.0, 1.0, 0.0);
		level.explode(null, at.x, at.y, at.z, BURST, Level.ExplosionInteraction.MOB);
		Blows.remember(level.getServer(), Incursion.on(level).target(), by instanceof ServerPlayer player ? player : null, DEED);
	}

	@Override
	public void checkDespawn() {
	}

	@Override
	public boolean isPushable() {
		return false;
	}

	@Override
	protected SoundEvent getHurtSound(DamageSource source) {
		return SoundEvents.IRON_GOLEM_DAMAGE;
	}

	@Override
	public boolean shouldRenderAtSqrDistance(double distance) {
		return distance < 400.0 * 400.0;
	}
}
