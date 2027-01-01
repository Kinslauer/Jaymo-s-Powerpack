package com.jaymoskingdoms;

import com.jaymoskingdoms.player.skills.ClassTrees;
import com.jaymoskingdoms.player.skills.RangedArts;
import com.jaymoskingdoms.player.skills.SmokeScreen;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.Vec3;

/**
 * A fire Sorcerer's two Mythos nodes (track c2, after Mercenaries &amp; Artificers' Flaming Cascade and Pocket Rocket; our own
 * code), learned only by a Sorcerer of fire ({@link SorcererElements#learnable}):
 * <ul>
 * <li><b>Flame Volley</b>: while it is ready, the class key's tap throws it instead of the sigil (waiting, the tap is the
 * sigil as before): {@link #BOLTS} magma bolts, {@link #BOLT_EVERY} ticks apart, arc onto the nearest foe within
 * {@link #RANGE} blocks, {@link #BOLT_DAMAGE} each; then it waits {@link #WAIT} ticks. With no foe near, the bolts turn
 * and come down on the caster.</li>
 * <li><b>Flame Shot</b>: when a bow, crossbow or gun shot of theirs hits, {@link #SHOT_CHANCE} of the time a flame bolt
 * arcs onto the same foe: {@link #SHOT_DAMAGE} and {@link #SHOT_FIRE_SECONDS} s of fire.</li>
 * </ul>
 */
public final class FireVolleys {
	/** The nodes. */
	public static final String VOLLEY = "sor_flame_volley", SHOT = "sor_flame_shot";
	/** Flame Volley: its bolts, the ticks between them, each one's damage, how near a foe must be, the wait after. */
	static final int BOLTS = 4, BOLT_EVERY = 4, WAIT = 20 * 20;
	static final float BOLT_DAMAGE = 4.0F;
	static final double RANGE = 16.0;
	/** Flame Shot: how often a hit throws one, its damage and burning. */
	static final float SHOT_CHANCE = 0.25F, SHOT_DAMAGE = 4.0F, SHOT_FIRE_SECONDS = 3.0F;
	/** How high over the caster a bolt starts, and how long it flies (ticks a block, at least {@link #FLIGHT_LEAST}). */
	static final double RISE = 1.8, FLIGHT_PER_BLOCK = 0.6;
	static final int FLIGHT_LEAST = 6;
	/** The bolts' colour (magma). */
	static final int MAGMA = 0xFF6A1A;

	/** A bolt in the air: thrown by whom, at whom, landing when, with what. */
	private record Bolt(ServerLevel level, UUID caster, LivingEntity target, long lands, float damage, float fireSeconds) {
	}

	/** A bolt still to be thrown, when. */
	private record Throw(ServerLevel level, UUID caster, LivingEntity target, long at) {
	}

	private static final List<Bolt> FLYING = new ArrayList<>();
	private static final List<Throw> QUEUED = new ArrayList<>();
	private static final Map<UUID, Long> WAITS = new HashMap<>();

	private FireVolleys() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(FireVolleys::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			FLYING.clear();
			QUEUED.clear();
			WAITS.clear();
		});
		ServerLivingEntityEvents.AFTER_DAMAGE.register(FireVolleys::afterDamage);
	}

	public static boolean has(ServerPlayer player, String node) {
		return ClassTrees.has(player, node) > 0 && SorcererElements.learnable(player, node);
	}

	/** The class key's tap for a fire Sorcerer: the volley, if they know it and it's ready. False leaves the tap to the sigil. */
	public static boolean tap(ServerPlayer player, ServerLevel level) {
		if (!has(player, VOLLEY)) {
			return false;
		}
		long now = level.getGameTime();
		if (WAITS.getOrDefault(player.getUUID(), 0L) > now) {
			return false;
		}
		WAITS.put(player.getUUID(), now + WAIT);
		LivingEntity target = nearestFoe(level, player);
		// with no foe near, the bolts turn on the caster
		LivingEntity at = target == null ? player : target;
		for (int i = 0; i < BOLTS; i++) {
			QUEUED.add(new Throw(level, player.getUUID(), at, now + (long) i * BOLT_EVERY));
		}
		level.playSound(null, player.getX(), player.getEyeY(), player.getZ(), SoundEvents.BLAZE_SHOOT, SoundSource.PLAYERS, 1.0F, 0.8F);
		return true;
	}

	/** The nearest foe within {@link #RANGE} that {@code player} can see. */
	private static LivingEntity nearestFoe(ServerLevel level, ServerPlayer player) {
		LivingEntity best = null;
		double bestD = RANGE * RANGE;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(RANGE), e -> e != player && e.isAlive()
			&& !e.isSpectator() && !SmokeScreen.allied(player, e)
			&& (e instanceof Enemy || e instanceof Mob mob && mob.getTarget() != null && SmokeScreen.allied(player, mob.getTarget())))) {
			double d = e.distanceToSqr(player);
			if (d <= bestD && player.hasLineOfSight(e)) {
				best = e;
				bestD = d;
			}
		}
		return best;
	}

	/** A bolt thrown from over {@code caster} onto {@code target}. */
	private static void loose(ServerLevel level, ServerPlayer caster, LivingEntity target, float damage, float fireSeconds) {
		Vec3 from = caster.position().add(level.getRandom().triangle(0.0, 0.8), caster.getBbHeight() + RISE, level.getRandom().triangle(0.0, 0.8));
		Vec3 to = target.getBoundingBox().getCenter();
		int flight = Math.max(FLIGHT_LEAST, (int) (from.distanceTo(to) * FLIGHT_PER_BLOCK));
		Fx.boulder(level, from, to, 0.35F, MAGMA, flight);
		level.sendParticles(ParticleTypes.FLAME, from.x, from.y, from.z, 6, 0.15, 0.15, 0.15, 0.02);
		FLYING.add(new Bolt(level, caster.getUUID(), target, level.getGameTime() + flight, damage, fireSeconds));
	}

	/** Flame Shot: a bow, crossbow or gun shot of a fire Sorcerer's lands. */
	private static void afterDamage(LivingEntity victim, DamageSource source, float base, float taken, boolean blocked) {
		if (blocked || taken <= 0.0F || !(source.getEntity() instanceof ServerPlayer shooter) || victim == shooter
			|| !(victim.level() instanceof ServerLevel level) || !(source.getDirectEntity() instanceof Projectile shot)
			|| !RangedArts.isRangedShot(shot, shooter) || !has(shooter, SHOT) || level.getRandom().nextFloat() >= SHOT_CHANCE) {
			return;
		}
		loose(level, shooter, victim, SHOT_DAMAGE, SHOT_FIRE_SECONDS);
	}

	private static void tick(MinecraftServer server) {
		if (!QUEUED.isEmpty()) {
			List<Throw> due = new ArrayList<>();
			QUEUED.removeIf(t -> {
				if (t.level.getGameTime() >= t.at) {
					due.add(t);
					return true;
				}
				return false;
			});
			for (Throw t : due) {
				ServerPlayer caster = server.getPlayerList().getPlayer(t.caster);
				if (caster != null && caster.isAlive() && t.target.isAlive() && caster.level() == t.level) {
					loose(t.level, caster, t.target, BOLT_DAMAGE, 0.0F);
				}
			}
		}
		if (FLYING.isEmpty()) {
			return;
		}
		List<Bolt> landed = new ArrayList<>();
		FLYING.removeIf(b -> {
			if (b.level.getGameTime() >= b.lands) {
				landed.add(b);
				return true;
			}
			return false;
		});
		for (Bolt b : landed) {
			ServerPlayer caster = server.getPlayerList().getPlayer(b.caster);
			if (caster == null || !b.target.isAlive()) {
				continue;
			}
			Vec3 at = b.target.getBoundingBox().getCenter();
			Fx.blast(b.level, at, 0.8F, MAGMA);
			b.level.sendParticles(ParticleTypes.LAVA, at.x, at.y, at.z, 4, 0.2, 0.2, 0.2, 0.0);
			b.level.playSound(null, at.x, at.y, at.z, SoundEvents.FIRECHARGE_USE, SoundSource.PLAYERS, 0.8F, 1.1F);
			if (b.fireSeconds > 0.0F) {
				b.target.igniteForSeconds(b.fireSeconds);
			}
			b.target.damageCooldownTime = 0;
			b.target.hurtServer(b.level, b.level.damageSources().indirectMagic(caster, caster), b.damage);
		}
	}
}
