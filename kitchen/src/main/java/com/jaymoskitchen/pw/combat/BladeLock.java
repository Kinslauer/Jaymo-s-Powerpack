package com.jaymoskitchen.pw.combat;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.phys.Vec3;

/**
 * The blade lock (stylish combat, Andy's pick {@code blade-lock}): "Two players' blows meeting at the same moment lock
 * blades: whoever times the next attack better throws the other off balance." BlowClash's idea for melee, any two players.
 * <ul>
 * <li>Two players' melee blows on each other within {@link #MEET_TICKS} of each other: the second doesn't land, and the
 * two lock where they stand for {@link #LOCK_TICKS}, sparks between them ({@link ClashFx}).</li>
 * <li>Halfway ({@link #CUE_TICKS}) the blades ring. Each one's first attack on the other inside the lock is their throw:
 * whoever throws nearer the ring wins (no throw, no chance). The loser reels off balance ({@link Stagger}) and is shoved
 * back; the winner's next blow is a riposte ({@link Tempo#riposteReady}). Neither throwing, both are pushed apart.</li>
 * <li>Not again for the two of them for {@link #REST_TICKS}.</li>
 * </ul>
 */
public final class BladeLock {
	// ===== the knobs ================================================================================================
	public static final int MEET_TICKS = 4, LOCK_TICKS = 30, CUE_TICKS = 15, REST_TICKS = 80, RIPOSTE_TICKS = 30;
	public static final double SHOVE = 0.9, DRAW_SHOVE = 0.6, SLACK = 0.5;
	// ================================================================================================================

	/** Who last struck whom, and when. */
	private record Blow(UUID at, long tick) {
	}

	private static final class Lock {
		final ServerLevel level;
		final ServerPlayer a, b;
		final Vec3 anchorA, anchorB;
		final long start;
		long throwA = -1, throwB = -1;

		Lock(ServerLevel level, ServerPlayer a, ServerPlayer b, long start) {
			this.level = level;
			this.a = a;
			this.b = b;
			this.anchorA = a.position();
			this.anchorB = b.position();
			this.start = start;
		}

		boolean has(ServerPlayer p) {
			return p == a || p == b;
		}
	}

	private static final Map<UUID, Blow> LAST = new HashMap<>();
	private static final Map<UUID, Lock> LOCKS = new HashMap<>();
	private static final Map<UUID, Long> REST = new HashMap<>();

	private BladeLock() {
	}

	public static void init() {
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> {
			if (!(entity instanceof ServerPlayer victim) || !source.is(DamageTypes.PLAYER_ATTACK) || !(source.getDirectEntity() instanceof ServerPlayer by)
				|| by == victim || !Fights.ours(by) || !Fights.ours(victim)) {
				return true;
			}
			return !blow(by, victim);
		});
		AttackEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
			if (level.isClientSide() || !(player instanceof ServerPlayer by)) {
				return InteractionResult.PASS;
			}
			Lock lock = LOCKS.get(by.getUUID());
			if (lock == null) {
				return InteractionResult.PASS;
			}
			// in the lock, an attack is your throw (once), and lands on nobody
			long now = lock.level.getGameTime();
			if (by == lock.a && lock.throwA < 0) {
				lock.throwA = now;
			} else if (by == lock.b && lock.throwB < 0) {
				lock.throwB = now;
			}
			return InteractionResult.FAIL;
		});
		ServerTickEvents.END_SERVER_TICK.register(BladeLock::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			LAST.clear();
			LOCKS.clear();
			REST.clear();
		});
	}

	/** Whether {@code player} is locked in a blade lock just now (server). */
	public static boolean locked(ServerPlayer player) {
		return LOCKS.containsKey(player.getUUID());
	}

	/** {@code by} struck {@code victim}: true when it meets a blow of theirs and locks (this one doesn't land). */
	private static boolean blow(ServerPlayer by, ServerPlayer victim) {
		ServerLevel level = by.level();
		long now = level.getGameTime();
		if (LOCKS.containsKey(by.getUUID()) || LOCKS.containsKey(victim.getUUID())) {
			// nothing lands in a lock
			return true;
		}
		Blow theirs = LAST.get(victim.getUUID());
		LAST.put(by.getUUID(), new Blow(victim.getUUID(), now));
		if (theirs == null || !theirs.at().equals(by.getUUID()) || now - theirs.tick() > MEET_TICKS
			|| now < REST.getOrDefault(by.getUUID(), 0L) || now < REST.getOrDefault(victim.getUUID(), 0L)) {
			return false;
		}
		Lock lock = new Lock(level, by, victim, now);
		LOCKS.put(by.getUUID(), lock);
		LOCKS.put(victim.getUUID(), lock);
		LAST.remove(by.getUUID());
		LAST.remove(victim.getUUID());
		Vec3 mid = mid(by, victim);
		ClashFx.sparks(level, mid, victim.position().subtract(by.position()), ClashFx.CLASH_SPARKS, ClashFx.CLASH_SCALE);
		level.playSound(null, mid.x, mid.y, mid.z, SoundEvents.ANVIL_LAND, SoundSource.PLAYERS, 0.5F, 1.6F);
		for (ServerPlayer p : new ServerPlayer[] {by, victim}) {
			p.sendOverlayMessage(Component.translatable("message.jaymoskitchen.blade_lock").withStyle(ChatFormatting.GOLD));
		}
		return true;
	}

	private static Vec3 mid(ServerPlayer a, ServerPlayer b) {
		return a.getEyePosition().add(b.getEyePosition()).scale(0.5).add(0.0, -0.3, 0.0);
	}

	private static void tick(MinecraftServer server) {
		if (LOCKS.isEmpty()) {
			return;
		}
		java.util.Set<Lock> seen = new java.util.HashSet<>();
		for (Iterator<Map.Entry<UUID, Lock>> it = LOCKS.entrySet().iterator(); it.hasNext();) {
			Lock lock = it.next().getValue();
			if (!seen.add(lock)) {
				continue;
			}
			long now = lock.level.getGameTime();
			long t = now - lock.start;
			boolean gone = !lock.a.isAlive() || !lock.b.isAlive() || lock.a.level() != lock.level || lock.b.level() != lock.level
				|| lock.a.isRemoved() || lock.b.isRemoved();
			if (!gone && t < LOCK_TICKS && (lock.throwA < 0 || lock.throwB < 0)) {
				hold(lock.a, lock.anchorA);
				hold(lock.b, lock.anchorB);
				Vec3 mid = mid(lock.a, lock.b);
				if (t % 5 == 0) {
					ClashFx.sparks(lock.level, mid, null, 6, 0.8F);
				}
				if (t == CUE_TICKS) {
					lock.level.playSound(null, mid.x, mid.y, mid.z, SoundEvents.ANVIL_USE, SoundSource.PLAYERS, 0.7F, 1.9F);
					ClashFx.sparks(lock.level, mid, null, ClashFx.PARRY_SPARKS, 1.0F);
				}
				continue;
			}
		}
		for (Lock lock : seen) {
			long now = lock.level.getGameTime();
			boolean gone = !lock.a.isAlive() || !lock.b.isAlive() || lock.a.level() != lock.level || lock.b.level() != lock.level
				|| lock.a.isRemoved() || lock.b.isRemoved();
			if (gone || now - lock.start >= LOCK_TICKS || lock.throwA >= 0 && lock.throwB >= 0) {
				end(lock, gone);
			}
		}
	}

	/** Rooted where the lock caught them (the client moves its player: put back only once they've drifted). */
	private static void hold(ServerPlayer player, Vec3 anchor) {
		if (player.position().distanceToSqr(anchor) > SLACK * SLACK) {
			player.teleportTo(anchor.x, anchor.y, anchor.z);
		}
	}

	private static void end(Lock lock, boolean gone) {
		LOCKS.remove(lock.a.getUUID());
		LOCKS.remove(lock.b.getUUID());
		long now = lock.level.getGameTime();
		REST.put(lock.a.getUUID(), now + REST_TICKS);
		REST.put(lock.b.getUUID(), now + REST_TICKS);
		if (gone) {
			return;
		}
		long cue = lock.start + CUE_TICKS;
		long offA = lock.throwA < 0 ? Long.MAX_VALUE : Math.abs(lock.throwA - cue);
		long offB = lock.throwB < 0 ? Long.MAX_VALUE : Math.abs(lock.throwB - cue);
		Vec3 mid = mid(lock.a, lock.b);
		if (offA == offB) {
			// neither (or both alike): pushed apart
			shove(lock.a, lock.b, DRAW_SHOVE);
			shove(lock.b, lock.a, DRAW_SHOVE);
			lock.level.playSound(null, mid.x, mid.y, mid.z, SoundEvents.SHIELD_BLOCK.value(), SoundSource.PLAYERS, 0.9F, 0.8F);
			return;
		}
		ServerPlayer winner = offA < offB ? lock.a : lock.b, loser = winner == lock.a ? lock.b : lock.a;
		Stagger.stagger(lock.level, loser, winner, winner.position(), 1.0F, 0);
		shove(loser, winner, SHOVE);
		Tempo.riposteReady(winner, RIPOSTE_TICKS);
		ClashFx.sparks(lock.level, mid, loser.position().subtract(winner.position()), ClashFx.CLASH_SPARKS, ClashFx.CLASH_SCALE);
		lock.level.playSound(null, mid.x, mid.y, mid.z, SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.PLAYERS, 1.2F, 0.7F);
		winner.sendOverlayMessage(Component.translatable("message.jaymoskitchen.blade_lock.won").withStyle(ChatFormatting.GOLD));
		loser.sendOverlayMessage(Component.translatable("message.jaymoskitchen.blade_lock.lost").withStyle(ChatFormatting.GRAY));
	}

	private static void shove(ServerPlayer who, ServerPlayer from, double by) {
		Vec3 away = who.position().subtract(from.position()).multiply(1.0, 0.0, 1.0);
		away = away.lengthSqr() < 1.0E-4 ? Vec3.ZERO : away.normalize().scale(by);
		who.setDeltaMovement(away.x, 0.25, away.z);
		who.syncVelocity = true;
	}
}
