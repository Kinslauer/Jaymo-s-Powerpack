package com.jaymospowers.power.smoke;

import com.jaymospowers.core.AbilityPower;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.throwableitemprojectile.Snowball;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * V, Smoke Bomb: you throw a grey ball (a snowball wearing a firework star, so no new entity), and where it lands it
 * bursts into a cloud of {@link #AMOUNT} ({@link #AMOUNT_MASTERED} mastered) blocks' worth of smoke. Whatever is right
 * by the burst is blinded for a moment.
 * <p>
 * The burst pops (Andy's pick, 2026-12-02): {@link #POP} harm and a shove within {@link #POP_RADIUS} blocks, and for
 * {@link #CLOUD_TICKS} after it anyone with their head in the bomb's smoke (within {@link #CLOUD_RADIUS} blocks of the
 * burst) stays blinded while they're in it, and a second after. Mastered, V is held to cook the bomb (up to
 * {@link #COOK_MAX} ticks): let go and it flies, with up to {@link #COOK_MOST} times the smoke, the pop and the bang.
 */
final class SmokeBomb {
	static final float AMOUNT = 130.0F;
	static final float AMOUNT_MASTERED = 190.0F;
	static final float SPEED = 1.3F;
	/** Blinded within this many blocks of the burst, for this many ticks. */
	static final double BLIND_RADIUS = 2.5;
	static final int BLIND_TICKS = 60;
	/** Corrupted (Choke Bomb): poison on those it blinds, and the smog each coughs out. */
	static final int CHOKE_POISON_TICKS = 100;
	static final float CHOKE_COUGH = 6.0F;
	/** A bomb still flying after this long bursts where it is. */
	static final int FUSE = 100;
	/** The pop: harm and shove (blocks a tick) within this many blocks of the burst. */
	static final float POP = 3.0F;
	static final double POP_RADIUS = 2.0, POP_SHOVE = 0.7, POP_LIFT = 0.25;
	/** The bomb's cloud blinds those in it: for how long after the burst, how far out, how thick, and checked how often. */
	static final int CLOUD_TICKS = 400;
	static final double CLOUD_RADIUS = 9.0;
	static final float CLOUD_THICK = 0.5F;
	static final int CLOUD_EVERY = 10, CLOUD_BLIND = 30;
	/** Mastered cooking: the longest cook (ticks) and what a full cook multiplies the bomb by. */
	static final int COOK_MAX = 40;
	static final float COOK_MOST = 1.6F;

	private static final class Bomb {
		final Snowball ball;
		final UUID owner;
		final float amount;
		final float cook;
		Vec3 last;
		int age;

		Bomb(Snowball ball, UUID owner, float amount, float cook) {
			this.ball = ball;
			this.owner = owner;
			this.amount = amount;
			this.cook = cook;
			this.last = ball.position();
		}
	}

	/** A burst bomb's cloud: where, whose, and until when (game time) it blinds. */
	private record Cloud(ServerLevel level, Vec3 at, UUID owner, long until) {
	}

	private static final List<Bomb> BOMBS = new ArrayList<>();
	private static final List<Cloud> CLOUDS = new ArrayList<>();
	/** Mastered users cooking a bomb (V held), since when (game time). */
	private static final Map<UUID, Long> COOKING = new HashMap<>();

	private SmokeBomb() {
	}

	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(SmokeBomb::tick);
	}

	/** V pressed: a mastered user starts cooking (false: nothing thrown yet); anyone else throws at once. */
	static boolean press(ServerPlayer player) {
		if (!SmokePower.mastered(player)) {
			return throwBomb(player, 1.0F);
		}
		COOKING.put(player.getUUID(), player.level().getGameTime());
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.FIRE_EXTINGUISH, SoundSource.PLAYERS, 0.4F, 1.6F);
		return false;
	}

	/** V let go: a cooked bomb flies (true when one was thrown). */
	static boolean release(ServerPlayer player) {
		Long from = COOKING.remove(player.getUUID());
		if (from == null) {
			return false;
		}
		float share = Math.min(1.0F, (player.level().getGameTime() - from) / (float)COOK_MAX);
		return throwBomb(player, 1.0F + (COOK_MOST - 1.0F) * share);
	}

	static boolean cooking(ServerPlayer player) {
		return COOKING.containsKey(player.getUUID());
	}

	static void forget(ServerPlayer player) {
		COOKING.remove(player.getUUID());
	}

	static boolean throwBomb(ServerPlayer player, float cook) {
		ServerLevel level = player.level();
		ItemStack look = new ItemStack(Items.FIREWORK_STAR);
		Snowball ball = Projectile.spawnProjectileFromRotation((l, owner, stack) -> new Snowball(l, owner, stack), level, look, player, 0.0F, SPEED,
			1.0F);
		SmokeMoves.begin(player, SmokeMoves.BOMB);
		BOMBS.add(new Bomb(ball, player.getUUID(), (SmokePower.mastered(player) ? AMOUNT_MASTERED : AMOUNT) * cook, cook));
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.SNOWBALL_THROW, SoundSource.PLAYERS, 0.6F, 0.5F);
		return true;
	}

	private static void tick(MinecraftServer server) {
		if (!COOKING.isEmpty()) {
			cook(server);
		}
		if (!CLOUDS.isEmpty()) {
			clouds(server);
		}
		if (BOMBS.isEmpty()) {
			return;
		}
		Map<Bomb, Vec3> bursts = new HashMap<>();
		BOMBS.removeIf(bomb -> {
			if (bomb.ball.isRemoved() || ++bomb.age >= FUSE) {
				bursts.put(bomb, bomb.ball.isRemoved() ? bomb.last : bomb.ball.position());
				bomb.ball.discard();
				return true;
			}
			bomb.last = bomb.ball.position();
			return false;
		});
		bursts.forEach(SmokeBomb::burst);
	}

	private static void burst(Bomb bomb, Vec3 at) {
		if (!(bomb.ball.level() instanceof ServerLevel level)) {
			return;
		}
		ServerPlayer owner = level.getServer().getPlayerList().getPlayer(bomb.owner);
		SmokeField.puff(level, at, bomb.amount, owner);
		level.sendParticles(SmokeParticles.puff(owner, ParticleTypes.LARGE_SMOKE), at.x, at.y, at.z, 30, 0.6, 0.6, 0.6, 0.08);
		// it rolls out along the ground in a ring before it rises
		SmokeParticles.ring(level, owner, at.add(0.0, -0.3, 0.0), Math.round(24 * bomb.cook), 0.45 * bomb.cook);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.FIRECHARGE_USE, SoundSource.PLAYERS, 1.0F * bomb.cook, 0.5F);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.FIRE_EXTINGUISH, SoundSource.PLAYERS, 1.2F * bomb.cook, 0.6F);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, 0.35F * bomb.cook, 1.6F);
		com.jaymospowers.core.Shakes.around(level, at, 10.0, 0.4F * bomb.cook);
		pop(level, owner, at, bomb.cook);
		if (owner != null) {
			CLOUDS.add(new Cloud(level, at, owner.getUUID(), level.getGameTime() + CLOUD_TICKS));
		}
		boolean choke = owner != null && com.jaymospowers.core.Fate.isCorrupted(owner);
		com.jaymospowers.core.trials.PowerTrials.reach(owner, "smoke.bomb_many", level.getEntitiesOfClass(net.minecraft.world.entity.Mob.class, new AABB(at, at).inflate(AbilityPower.size(owner, BLIND_RADIUS))).size());
		for (LivingEntity living : level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(AbilityPower.size(owner, BLIND_RADIUS)),
			e -> e.isAlive() && e != owner)) {
			living.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, BLIND_TICKS, 0), owner);
			com.jaymospowers.core.trials.PowerTrials.count(owner, "smoke.bomb", 1);
			if (choke) {
				// Choke Bomb (smog): poisoned, and they cough out smog of their own
				living.addEffect(new MobEffectInstance(MobEffects.POISON, CHOKE_POISON_TICKS, 0), owner);
				SmokeField.puff(level, living.getEyePosition(), CHOKE_COUGH, owner);
			}
		}
	}

	/** The pop: harm and a shove out from the burst (never the thrower). */
	private static void pop(ServerLevel level, ServerPlayer owner, Vec3 at, float cook) {
		double radius = AbilityPower.size(owner, POP_RADIUS) * cook;
		com.jaymospowers.core.fx.MagicFx.shardBurst(level, at, 5, (float)radius, 0.8F, 0x3A3840, 11);
		for (LivingEntity living : level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(radius),
			e -> e.isAlive() && e != owner && !e.isSpectator())) {
			Vec3 away = living.getBoundingBox().getCenter().subtract(at);
			double distance = away.length();
			if (distance > radius) {
				continue;
			}
			float near = (float)(1.0 - 0.5 * distance / radius);
			living.hurtServer(level, owner != null ? owner.damageSources().playerAttack(owner) : level.damageSources().generic(), POP * cook * near);
			Vec3 flat = distance < 1.0E-3 ? Vec3.ZERO : new Vec3(away.x, 0.0, away.z).normalize();
			double resist = 1.0 - living.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.KNOCKBACK_RESISTANCE);
			living.setDeltaMovement(living.getDeltaMovement().add(flat.scale(POP_SHOVE * near * resist * cook)).add(0.0, POP_LIFT * near * resist, 0.0));
			living.syncVelocity = true;
		}
	}

	/** Those with their head in a fresh bomb cloud stay blinded while they're in it. */
	private static void clouds(MinecraftServer server) {
		long now = server.overworld().getGameTime();
		if (now % CLOUD_EVERY != 0) {
			return;
		}
		CLOUDS.removeIf(cloud -> cloud.level.getGameTime() >= cloud.until);
		for (Cloud cloud : CLOUDS) {
			ServerPlayer owner = server.getPlayerList().getPlayer(cloud.owner);
			if (owner == null || owner.level() != cloud.level) {
				continue;
			}
			for (LivingEntity living : cloud.level.getEntitiesOfClass(LivingEntity.class, new AABB(cloud.at, cloud.at).inflate(CLOUD_RADIUS),
				e -> e.isAlive() && e != owner && !e.isSpectator())) {
				long key = net.minecraft.core.BlockPos.containing(living.getEyePosition()).asLong();
				if (SmokeField.ownedDensity(cloud.level, key, owner.getId()) >= CLOUD_THICK) {
					living.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, CLOUD_BLIND, 0, false, false), owner);
				}
			}
		}
	}

	/** A cooking bomb fizzes in the hand. */
	private static void cook(MinecraftServer server) {
		for (UUID id : COOKING.keySet().toArray(new UUID[0])) {
			ServerPlayer player = server.getPlayerList().getPlayer(id);
			if (player == null || !player.isAlive()) {
				COOKING.remove(id);
				continue;
			}
			if (player.tickCount % 4 == 0) {
				Vec3 hand = player.getEyePosition().add(player.getLookAngle().scale(0.5)).add(0.0, -0.4, 0.0);
				player.level().sendParticles(SmokeParticles.puff(player, ParticleTypes.SMOKE), hand.x, hand.y, hand.z, 2, 0.05, 0.05, 0.05, 0.01);
			}
		}
	}

	static void clear() {
		BOMBS.clear();
		CLOUDS.clear();
		COOKING.clear();
	}
}
