package com.jaymospowers.power.ember;

import com.jaymospowers.core.AbilityPower;
import com.jaymospowers.core.AirClash;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.core.Flames;
import com.jaymospowers.core.Loaded;
import com.jaymospowers.core.Powers;
import com.jaymospowers.power.smoke.SmokeField;
import com.jaymospowers.power.smoke.SmokePower;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * (0.14.0) Kindle's fireball ({@link EmberKindle}): let go at full heat and the gathered heat is thrown along the look.
 * It flies straight (no drop) until it meets a block or a creature, then bursts: everything within {@link #RADIUS} is
 * set alight ({@link Flames}) and takes fire damage, but no block is broken (it lights a campfire, a candle or TNT it
 * hits and melts snow and ice, as the flame does). (0.15.65) It starts one fire where it bursts. In water it fizzles out. With the Smoke power,
 * flying into the thrower's own thick smoke (or bursting by it) sets off a flashover ({@link EmberFlashover}).
 * Cooldown {@link #COOLDOWN}. Not an entity: the server moves it and draws it with particles, so nothing is saved.
 */
public final class EmberFireball {
	// ---- tuning ----
	/** Speed (blocks a tick) and how long it flies before it bursts on its own (ticks). */
	static final double SPEED = 1.1;
	static final int LIFE = 40;
	/** The burst's reach (blocks), its damage at the middle (half at the edge) and how long it sets things burning (seconds). */
	static final double RADIUS = 2.5;
	static final float DAMAGE = 6.0F;
	static final int BURN_SECONDS = 5;
	/** Ticks between fireballs. */
	static final int COOLDOWN = 100;

	private static final class Ball {
		final ServerLevel level;
		final ServerPlayer owner;
		Vec3 pos;
		Vec3 velocity;
		int age;
		/** It can lock in the air with a Cryokinesis user's throw. */
		final AirClash.Shot clash = new Locked(this);

		Ball(ServerLevel level, ServerPlayer owner, Vec3 pos, Vec3 velocity) {
			this.level = level;
			this.owner = owner;
			this.pos = pos;
			this.velocity = velocity;
		}
	}

	private static final class Locked extends AirClash.Shot {
		private final Ball ball;

		Locked(Ball ball) {
			super(ball.owner, 1.0);
			this.ball = ball;
		}

		@Override
		protected Vec3 at() {
			return this.ball.pos;
		}

		@Override
		protected void moveTo(Vec3 at) {
			this.ball.pos = at;
		}

		@Override
		protected boolean gone() {
			return !BALLS.contains(this.ball);
		}

		@Override
		protected void breaks() {
			// put out
			BALLS.remove(this.ball);
			Vec3 at = this.ball.pos;
			this.ball.level.sendParticles(ParticleTypes.LARGE_SMOKE, at.x, at.y, at.z, 16, 0.3, 0.3, 0.3, 0.03);
			this.ball.level.playSound(null, at.x, at.y, at.z, SoundEvents.FIRE_EXTINGUISH, SoundSource.PLAYERS, 1.2F, 0.8F);
		}

		@Override
		protected void sent(Vec3 dir) {
			this.ball.velocity = dir.scale(SPEED);
			this.ball.age = 0;
		}
	}

	private static final List<Ball> BALLS = new ArrayList<>();
	/** When each player may throw again (game time). */
	private static final Map<UUID, Long> READY = new HashMap<>();

	private EmberFireball() {
	}

	static void clear() {
		BALLS.clear();
		READY.clear();
	}

	/** Throws a fireball from {@code from} along {@code player}'s look, unless it's cooling down. True if it went. */
	static boolean throwFrom(ServerPlayer player, Vec3 from) {
		ServerLevel level = player.level();
		long now = level.getGameTime();
		Long ready = READY.get(player.getUUID());
		if (ready != null && now < ready && ready - now <= COOLDOWN) {
			return false;
		}
		READY.put(player.getUUID(), now + COOLDOWN);
		BALLS.add(new Ball(level, player, from, player.getViewVector(1.0F).scale(SPEED)));
		level.playSound(null, from.x, from.y, from.z, SoundEvents.BLAZE_SHOOT, SoundSource.PLAYERS, 1.0F, 0.8F);
		level.playSound(null, from.x, from.y, from.z, SoundEvents.FIRECHARGE_USE, SoundSource.PLAYERS, 0.8F, 1.0F);
		return true;
	}

	static void tick(MinecraftServer server) {
		if (BALLS.isEmpty()) {
			return;
		}
		for (Iterator<Ball> it = BALLS.iterator(); it.hasNext();) {
			Ball ball = it.next();
			if (step(ball)) {
				it.remove();
			}
		}
	}

	/** One tick of flight; true once it's gone. */
	private static boolean step(Ball ball) {
		ServerLevel level = ball.level;
		Vec3 from = ball.pos;
		Vec3 to = from.add(ball.velocity);
		if (ball.owner.level() == level && ball.clash.fly(level, from, to)) {
			Vec3 at = ball.pos;
			level.sendParticles(ParticleTypes.FLAME, at.x, at.y, at.z, 5, 0.25, 0.25, 0.25, 0.03);
			level.sendParticles(MagicFx.LIGHT, at.x, at.y, at.z, 1, 0.05, 0.05, 0.05, 0.0);
			return false;
		}
		ball.age++;
		if (!Loaded.made(level, BlockPos.containing(to)) || ball.owner.level() != level) {
			return true;
		}
		if (level.getFluidState(BlockPos.containing(to)).is(FluidTags.WATER)) {
			// into water: it fizzles out
			level.sendParticles(ParticleTypes.CLOUD, to.x, to.y, to.z, 8, 0.2, 0.2, 0.2, 0.05);
			level.playSound(null, to.x, to.y, to.z, SoundEvents.FIRE_EXTINGUISH, SoundSource.PLAYERS, 1.0F, 1.2F);
			return true;
		}
		HitResult wall = level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, ball.owner));
		Vec3 end = wall.getType() == HitResult.Type.MISS ? to : wall.getLocation();
		EntityHitResult hit = ProjectileUtil.getEntityHitResult(ball.owner, from, end, new AABB(from, end).inflate(0.6),
			e -> e != ball.owner && !e.isSpectator() && e.isAlive() && e.isPickable(), from.distanceToSqr(end) + 1.0);
		if (hit != null) {
			burst(ball, hit.getLocation(), null);
			return true;
		}
		if (wall instanceof BlockHitResult block && block.getType() == HitResult.Type.BLOCK) {
			burst(ball, block.getLocation().subtract(ball.velocity.normalize().scale(0.3)), block.getBlockPos());
			return true;
		}
		ball.pos = to;
		// a white-hot ball with a fiery tail
		level.sendParticles(ParticleTypes.FLAME, to.x, to.y, to.z, 4, 0.15, 0.15, 0.15, 0.01);
		level.sendParticles(MagicFx.LIGHT, to.x, to.y, to.z, 1, 0.05, 0.05, 0.05, 0.0);
		level.sendParticles(ParticleTypes.SMOKE, from.x, from.y, from.z, 1, 0.05, 0.05, 0.05, 0.0);
		// through the thrower's own thick smoke: the cloud goes up
		if (Powers.has(ball.owner, SmokePower.INSTANCE)) {
			BlockPos cell = BlockPos.containing(to);
			if (SmokeField.ownedDensity(level, cell.asLong(), ball.owner.getId()) >= EmberKindle.FLASH_LEAST) {
				burst(ball, to, null);
				return true;
			}
		}
		if (ball.age >= LIFE) {
			burst(ball, to, null);
			return true;
		}
		return false;
	}

	/** It bursts at {@code at} (on the block {@code block}, if it hit one): fire and burning round, one fire, no block damage. */
	private static void burst(Ball ball, Vec3 at, BlockPos block) {
		ServerLevel level = ball.level;
		ServerPlayer owner = ball.owner;
		MagicFx.spectacle("A11", level, at, "pierre02/fireball", 0.12F, 20); // A11
		MagicFx.shardBurst(level, at, 6, (float)AbilityPower.size(owner, RADIUS), 0.9F, 0xFF6A1A, 12);
		level.sendParticles(ParticleTypes.EXPLOSION, at.x, at.y, at.z, 1, 0.0, 0.0, 0.0, 0.0);
		level.sendParticles(ParticleTypes.FLAME, at.x, at.y, at.z, 40, AbilityPower.size(owner, RADIUS) * 0.4, AbilityPower.size(owner, RADIUS) * 0.4, AbilityPower.size(owner, RADIUS) * 0.4, 0.06);
		level.sendParticles(ParticleTypes.LAVA, at.x, at.y, at.z, 8, AbilityPower.size(owner, RADIUS) * 0.3, AbilityPower.size(owner, RADIUS) * 0.3, AbilityPower.size(owner, RADIUS) * 0.3, 0.0);
		level.sendParticles(ParticleTypes.LARGE_SMOKE, at.x, at.y, at.z, 10, AbilityPower.size(owner, RADIUS) * 0.3, AbilityPower.size(owner, RADIUS) * 0.3, AbilityPower.size(owner, RADIUS) * 0.3, 0.02);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.FIRECHARGE_USE, SoundSource.PLAYERS, 1.5F, 0.6F);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.BLAZE_SHOOT, SoundSource.PLAYERS, 1.2F, 0.5F);
		Flames.area(level, at, AbilityPower.size(owner, RADIUS), BURN_SECONDS, owner, e -> true);
		// (0.14.0) freezing fog in the burst thaws at once
		SmokeField.thaw(level, at, AbilityPower.size(owner, RADIUS) + 0.5);
		double r2 = AbilityPower.size(owner, RADIUS) * AbilityPower.size(owner, RADIUS);
		for (LivingEntity living : level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(AbilityPower.size(owner, RADIUS)),
			e -> e != owner && e.isAlive() && !e.isSpectator() && e.getBoundingBox().distanceToSqr(at) <= r2)) {
			double share = 1.0 - 0.5 * Math.sqrt(living.getBoundingBox().distanceToSqr(at)) / AbilityPower.size(owner, RADIUS);
			living.hurtServer(level, level.damageSources().source(DamageTypes.IN_FIRE, owner), EmberKindle.seasonal(owner, (float)(DAMAGE * share)));
		}
		if (block != null) {
			EmberKindle.touch(level, block, owner);
		}
		// (0.15.65) Andy: "a single fire started at the point of impact along with the current explosion and impact effects"
		EmberKindle.ignite(level, BlockPos.containing(at));
		if (Powers.has(owner, SmokePower.INSTANCE)) {
			// any of the thrower's own thick smoke in the burst goes up
			int r = (int)Math.ceil(AbilityPower.size(owner, RADIUS));
			BlockPos center = BlockPos.containing(at);
			for (BlockPos pos : BlockPos.betweenClosed(center.offset(-r, -r, -r), center.offset(r, r, r))) {
				if (SmokeField.ownedDensity(level, pos.asLong(), owner.getId()) >= EmberKindle.FLASH_LEAST) {
					EmberFlashover.ignite(level, owner, pos.immutable());
					break;
				}
			}
		}
	}
}
