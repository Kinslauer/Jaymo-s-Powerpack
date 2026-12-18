package com.jaymoskingdoms;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * A bolt thrower's bolt ({@link BoltThrower}): a long iron-headed shaft that flies nearly flat and very fast, runs through
 * up to {@link #PIERCES} people in a line (a little less hard each), and stops in the first block it meets, where it
 * may be pulled out again ({@link #KEPT} of the time it comes away whole). Drawn by its own model. Never saved.
 */
public final class SiegeBolt extends Projectile {
	/** How fast it leaves the channel and how fast it falls (blocks per tick, per tick). */
	static final double SPEED = 3.2, GRAVITY = 0.025;
	static final int MAX_LIFE = 120;
	/** For its first ticks it clears its own engine's frame. */
	static final int GRACE_TICKS = 2;
	/** Its blow, and what's left of it after each one it runs through. */
	static final float DAMAGE = 26.0F, AFTER_EACH = 0.7F;
	static final int PIERCES = 3;
	static final double KNOCKBACK = 0.6;
	/** The chance a bolt that stopped in a block can be had again. */
	static final float KEPT = 0.5F;

	public static EntityType<SiegeBolt> TYPE;

	private int life;
	private float damage = DAMAGE;
	private final Set<UUID> struck = new HashSet<>();

	public SiegeBolt(EntityType<? extends SiegeBolt> type, Level level) {
		super(type, level);
		this.noPhysics = true;
		this.setNoGravity(true);
	}

	static void register() {
		ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, JaymosKingdoms.id("siege_bolt"));
		TYPE = Registry.register(BuiltInRegistries.ENTITY_TYPE, key, EntityType.Builder.<SiegeBolt>of(SiegeBolt::new, MobCategory.MISC)
			.noLootTable()
			.sized(0.3F, 0.3F)
			.clientTrackingRange(8)
			.updateInterval(1)
			.build(key));
	}

	/** A bolt loosed by {@code by} from {@code from} at {@code velocity}. */
	static void shoot(ServerLevel level, LivingEntity by, Vec3 from, Vec3 velocity) {
		SiegeBolt bolt = new SiegeBolt(TYPE, level);
		bolt.setOwner(by);
		bolt.setPos(from);
		bolt.setDeltaMovement(velocity);
		bolt.face(velocity);
		level.addFreshEntity(bolt);
	}

	/** Pointed along {@code move}, for its model. */
	private void face(Vec3 move) {
		double flat = move.horizontalDistance();
		this.setYRot((float)(Mth.atan2(move.x, move.z) * Mth.RAD_TO_DEG));
		this.setXRot((float)(Mth.atan2(move.y, flat) * Mth.RAD_TO_DEG));
		this.yRotO = this.getYRot();
		this.xRotO = this.getXRot();
	}

	/** Whom it hurts: a crew's spares their own side ({@link SiegeTrain#harms}); a player's spares the player and their company. */
	private static boolean harms(LivingEntity by, LivingEntity victim) {
		return by instanceof PathfinderMob mob ? SiegeTrain.harms(mob, victim) : victim != by && !victim.isPassengerOfSameVehicle(by)
			&& !((by instanceof net.minecraft.world.entity.player.Player p) && Company.ownedBy(victim, p));
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
	}

	@Override
	public void tick() {
		super.tick();
		if (!(this.level() instanceof ServerLevel level)) {
			return;
		}
		if (!(this.getOwner() instanceof LivingEntity by) || !by.isAlive() && !(by instanceof Player) || ++this.life > MAX_LIFE) {
			this.discard();
			return;
		}
		Vec3 pos = this.position();
		Vec3 move = this.getDeltaMovement();
		Vec3 next = pos.add(move);
		HitResult hit = this.life <= GRACE_TICKS ? null : level.clip(new ClipContext(pos, next, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
		if (hit != null && hit.getType() != HitResult.Type.MISS) {
			next = hit.getLocation();
		}
		if (this.life > GRACE_TICKS) {
			// everyone it runs through on the way, nearest first, until it has run through its fill
			Vec3 from = pos;
			while (this.struck.size() < PIERCES) {
				EntityHitResult through = ProjectileUtil.getEntityHitResult(level, this, from, next, new AABB(from, next).inflate(0.5),
					e -> e instanceof LivingEntity living && e.isAlive() && !e.isSpectator() && !this.struck.contains(e.getUUID()) && harms(by, living), 0.2F);
				if (through == null || !(through.getEntity() instanceof LivingEntity victim)) {
					break;
				}
				this.strike(level, by, victim, move);
				from = through.getLocation();
			}
			if (this.struck.size() >= PIERCES) {
				this.discard();
				return;
			}
		}
		if (hit != null && hit.getType() != HitResult.Type.MISS) {
			this.stop(level, (BlockHitResult) hit);
			return;
		}
		this.setPos(next);
		Vec3 after = move.add(0.0, -GRAVITY, 0.0);
		this.setDeltaMovement(after);
		this.face(after);
	}

	private void strike(ServerLevel level, LivingEntity by, LivingEntity victim, Vec3 move) {
		this.struck.add(victim.getUUID());
		DamageSource source = this.damageSources().thrown(this, by);
		victim.hurtServer(level, source, this.damage);
		this.damage *= AFTER_EACH;
		Vec3 push = move.normalize().scale(KNOCKBACK);
		victim.push(push.x, 0.15, push.z);
		level.playSound(null, victim.getX(), victim.getY(), victim.getZ(), SoundEvents.TRIDENT_HIT, SoundSource.PLAYERS, 1.0F, 0.6F);
	}

	/** It drives into a block and stays there, to be pulled out (or not). */
	private void stop(ServerLevel level, BlockHitResult hit) {
		BlockPos at = hit.getBlockPos();
		level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, level.getBlockState(at)), hit.getLocation().x, hit.getLocation().y,
			hit.getLocation().z, 10, 0.15, 0.15, 0.15, 0.1);
		level.playSound(null, at, SoundEvents.TRIDENT_HIT_GROUND, SoundSource.PLAYERS, 1.2F, 0.6F);
		if (level.getRandom().nextFloat() < KEPT && SiegeEngines.BOLT != null) {
			Vec3 back = hit.getLocation().subtract(this.getDeltaMovement().normalize().scale(0.4));
			ItemEntity kept = new ItemEntity(level, back.x, back.y, back.z, new ItemStack(SiegeEngines.BOLT));
			kept.setDeltaMovement(Vec3.ZERO);
			level.addFreshEntity(kept);
		}
		this.discard();
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
		return false;
	}

	@Override
	public boolean isPickable() {
		return false;
	}

	@Override
	public boolean shouldBeSaved() {
		return false;
	}

	@Override
	public boolean shouldRenderAtSqrDistance(double distance) {
		return distance < 128.0 * 128.0;
	}
}
