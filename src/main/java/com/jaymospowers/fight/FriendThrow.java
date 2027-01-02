package com.jaymospowers.fight;

import com.jaymospowers.core.wounds.Downed;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Throwing a friend at a foe (Andy's pick from Integrated Superheroes' fastball, our own code). A player who crouches as
 * your grapple ({@link Seize}) reaches them is <b>willing</b>: taken up, not struggling (they can still mash Sneak to get
 * down). Thrown from the hold (Sneak + use, as any throw), they fly {@link #SPEED} times as far as anyone else would, the
 * fall and the walls don't hurt them, and the first creature they reach in flight takes their weight as a heavy blow
 * ({@link #BLOW} plus {@link #BLOW_SPEED} for each block a tick they're flying), credited to them, and is knocked on
 * along their flight. A Z Fighter's or a Solmeri's fists throw harder, so their friends hit harder.
 */
public final class FriendThrow {
	/** A friend flies this many times as fast as another body would (and never past {@link #CAP} blocks a tick). */
	static final double SPEED = 1.5, CAP = 2.4;
	/** Ticks a thrown friend's flight counts for, and how much longer the fall and the walls don't hurt them. */
	static final int FLIGHT = 40, SAFE = 60;
	/** The blow: its floor, what each block a tick adds, and the knock it gives (a share of the flight). */
	static final float BLOW = 5.0F, BLOW_SPEED = 5.0F;
	static final double KNOCK = 0.8;

	private record Flight(UUID by, long from) {
	}

	/** Friends held willing (by their UUID), thrown friends in flight, and when each stops being safe from the landing. */
	private static final Set<UUID> WILLING = new HashSet<>();
	private static final Map<ServerPlayer, Flight> FLYING = new HashMap<>();
	private static final Map<UUID, Long> SAFE_UNTIL = new HashMap<>();

	private FriendThrow() {
	}

	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(FriendThrow::tick);
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> {
			Long until = SAFE_UNTIL.get(entity.getUUID());
			if (until == null || !(entity.level() instanceof ServerLevel level) || level.getGameTime() > until) {
				return true;
			}
			return !(source.is(DamageTypes.FALL) || source.is(DamageTypes.FLY_INTO_WALL));
		});
	}

	/** Whether {@code foe} offers themselves to be thrown: another player, crouching, not down and not in creative. */
	static boolean willing(ServerPlayer holder, LivingEntity foe) {
		return foe instanceof ServerPlayer friend && friend != holder && friend.isShiftKeyDown() && !friend.isCreative()
			&& !friend.isSpectator() && !Downed.isDowned(friend);
	}

	/** Taken up willing. */
	static void taken(LivingEntity friend) {
		WILLING.add(friend.getUUID());
	}

	static boolean isWilling(LivingEntity foe) {
		return WILLING.contains(foe.getUUID());
	}

	/** Let go of, thrown or not. */
	static void dropped(UUID friend) {
		WILLING.remove(friend);
	}

	/** How fast a friend is thrown, from what anyone else would be. */
	static double speed(double base) {
		return Math.min(CAP, base * SPEED);
	}

	/** Thrown: from now on, the first creature they reach takes the blow. */
	static void thrown(ServerPlayer holder, LivingEntity friend) {
		WILLING.remove(friend.getUUID());
		if (!(friend instanceof ServerPlayer player)) {
			return;
		}
		long now = player.level().getGameTime();
		FLYING.put(player, new Flight(holder.getUUID(), now));
		SAFE_UNTIL.put(player.getUUID(), now + FLIGHT + SAFE);
		player.resetFallDistance();
	}

	private static void tick(MinecraftServer server) {
		for (Iterator<Map.Entry<ServerPlayer, Flight>> it = FLYING.entrySet().iterator(); it.hasNext();) {
			Map.Entry<ServerPlayer, Flight> e = it.next();
			ServerPlayer friend = e.getKey();
			Flight flight = e.getValue();
			ServerLevel level = friend.level();
			if (friend.isRemoved() || !friend.isAlive() || level.getGameTime() - flight.from() > FLIGHT) {
				it.remove();
				continue;
			}
			friend.resetFallDistance();
			// how fast they're going, from where they were (a player's motion lives on their own client)
			Vec3 moved = friend.position().subtract(friend.xo, friend.yo, friend.zo);
			double speed = moved.length();
			if (level.getGameTime() - flight.from() > 2 && speed < 0.15) {
				// landed, or stopped short
				it.remove();
				continue;
			}
			AABB reach = friend.getBoundingBox().expandTowards(moved).inflate(0.4);
			LivingEntity hit = null;
			for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, reach, t -> t.isAlive() && !t.isSpectator() && t != friend
				&& !t.getUUID().equals(flight.by()) && !(t instanceof Player p && !friend.canHarmPlayer(p)))) {
				hit = target;
				break;
			}
			if (hit == null) {
				continue;
			}
			float blow = BLOW + BLOW_SPEED * (float)speed;
			hit.hurtServer(level, friend.damageSources().playerAttack(friend), blow);
			Vec3 knock = moved.normalize().scale(KNOCK * Math.max(1.0, speed));
			hit.push(knock.x, 0.25, knock.z);
			hit.needsSync = true;
			level.sendParticles(ParticleTypes.EXPLOSION, hit.getX(), hit.getY(0.5), hit.getZ(), 1, 0.0, 0.0, 0.0, 0.0);
			level.sendParticles(ParticleTypes.CLOUD, hit.getX(), hit.getY(0.5), hit.getZ(), 14, 0.4, 0.4, 0.4, 0.1);
			level.playSound(null, hit.getX(), hit.getY(), hit.getZ(), SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.PLAYERS, 1.2F, 0.6F);
			level.playSound(null, hit.getX(), hit.getY(), hit.getZ(), SoundEvents.MACE_SMASH_GROUND, SoundSource.PLAYERS, 0.9F, 0.9F);
			com.jaymospowers.core.Shakes.around(level, hit.position(), 12.0, 0.5F);
			// they hit and drop: the flight is over
			friend.setDeltaMovement(friend.getDeltaMovement().scale(0.2));
			friend.needsSync = true;
			friend.syncVelocity = true;
			it.remove();
		}
		if (server.getTickCount() % 200 == 0) {
			long now = server.overworld().getGameTime();
			SAFE_UNTIL.values().removeIf(until -> until < now);
		}
	}
}
