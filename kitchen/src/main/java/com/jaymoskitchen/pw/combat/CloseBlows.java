package com.jaymoskitchen.pw.combat;

import com.jaymoskitchen.pw.core.LockOn;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Close blows from Hellish Quart (Andy's picks, 2026-12-12; the game's ideas only, nothing of its code or art): a blow of
 * the string thrown with the foe inside arm's length ({@link #CLOSE_GAP}) and a weapon in hand is a knee, an elbow and a
 * pommel strike in turn ({@link Move}) instead of the weapon's swing. The finisher stays the weapon's, and so does a lunge.
 * Each lands for a share of the blow ({@link Move#share}) and does a thing of its own as it lands: the knee drives the wind
 * out (a short daze, {@link #KNEE_DAZE}), the elbow turns the head aside ({@link #ELBOW_TURN}), and the pommel rocks the
 * foe back ({@link #POMMEL_KNOCK}) and dazes it ({@link #POMMEL_DAZE}).
 */
public final class CloseBlows {
	// ===== the knobs ================================================================================================
	/** The gap between the two bodies (blocks) inside which the string's blows are close blows. */
	public static final double CLOSE_GAP = 0.8;
	/** How far the close blows reach (blocks), for the swing's warning. */
	public static final double REACH = 2.0;
	/** Where the close blows' clips peak ({@code tools/combat_animations.py}: tick 6 of 15). */
	public static final float PEAK = 0.4F;
	/** Ticks the knee dazes, and the pommel. */
	public static final int KNEE_DAZE = 12, POMMEL_DAZE = 20;
	/** How hard the elbow turns the foe aside, and the pommel knocks it back. */
	public static final double ELBOW_TURN = 0.35, POMMEL_KNOCK = 0.55;
	/** A close blow's effect waits this long for its blow to land (ticks; a held blow waits longer). */
	public static final int LAND_WITHIN = 60;
	// ================================================================================================================

	/** The close blows, in the order the string throws them. */
	public enum Move {
		KNEE("knee_strike", 0.7F), ELBOW("elbow_strike", 0.75F), POMMEL("pommel_strike", 0.85F);

		/** Its clip ({@code player_animations/<clip>.json}). */
		public final String clip;
		/** Its share of the blow's damage. */
		public final float share;

		Move(String clip, float share) {
			this.clip = clip;
			this.share = share;
		}
	}

	/** A close blow on its way: what it is, at whom, and until when it may land. */
	private record Pending(Move move, UUID target, long until) {
	}

	private static final Map<UUID, Pending> PENDING = new HashMap<>();

	private CloseBlows() {
	}

	public static void init() {
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> landed(entity, source));
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> PENDING.remove(handler.player.getUUID()));
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> PENDING.clear());
	}

	/**
	 * The close blow {@code player}'s {@code blow}th blow of the string (from 1) is, or null: the finisher, a lunge, no
	 * weapon in hand, or no foe inside arm's length.
	 */
	public static @Nullable Move take(ServerPlayer player, int blow, boolean finisher, boolean lunge) {
		PENDING.remove(player.getUUID());
		WeaponKind kind = WeaponKind.of(player.getMainHandItem());
		if (finisher || lunge || kind == null || kind == WeaponKind.FIST || kind == WeaponKind.CLAW) {
			return null;
		}
		LivingEntity foe = foe(player);
		if (foe == null) {
			return null;
		}
		Move move = Move.values()[Math.floorMod(blow - 1, Move.values().length)];
		PENDING.put(player.getUUID(), new Pending(move, foe.getUUID(), player.level().getGameTime() + LAND_WITHIN));
		return move;
	}

	/** The foe inside arm's length of {@code player}: the one locked on, else the nearest in front. */
	private static @Nullable LivingEntity foe(ServerPlayer player) {
		LivingEntity locked = LockOn.target(player);
		if (locked != null) {
			return close(player, locked) ? locked : null;
		}
		Vec3 facing = Vec3.directionFromRotation(0.0F, player.getYRot());
		AABB around = player.getBoundingBox().inflate(CLOSE_GAP + 1.0, 0.5, CLOSE_GAP + 1.0);
		LivingEntity best = null;
		double bestGap = Double.MAX_VALUE;
		for (LivingEntity other : player.level().getEntitiesOfClass(LivingEntity.class, around,
			e -> e != player && e.isAlive() && !e.isSpectator() && !e.isAlliedTo(player))) {
			Vec3 to = new Vec3(other.getX() - player.getX(), 0.0, other.getZ() - player.getZ());
			if (to.lengthSqr() > 1.0E-4 && to.normalize().dot(facing) < 0.5) {
				continue;
			}
			double gap = gap(player, other);
			if (gap <= CLOSE_GAP && gap < bestGap) {
				best = other;
				bestGap = gap;
			}
		}
		return best;
	}

	private static boolean close(LivingEntity a, LivingEntity b) {
		return Math.abs(a.getY() - b.getY()) < 1.5 && gap(a, b) <= CLOSE_GAP;
	}

	/** The flat gap between two bodies (blocks). */
	private static double gap(LivingEntity a, LivingEntity b) {
		double flat = Math.hypot(a.getX() - b.getX(), a.getZ() - b.getZ());
		return flat - (a.getBbWidth() + b.getBbWidth()) / 2.0;
	}

	/** A close blow landed: its own effect on the foe. */
	private static void landed(LivingEntity entity, DamageSource source) {
		if (!(source.getEntity() instanceof ServerPlayer player) || source.getDirectEntity() != player
			|| !(entity.level() instanceof ServerLevel level)) {
			return;
		}
		Pending pending = PENDING.get(player.getUUID());
		if (pending == null || !pending.target().equals(entity.getUUID())) {
			return;
		}
		PENDING.remove(player.getUUID());
		if (level.getGameTime() > pending.until() || !entity.isAlive()) {
			return;
		}
		Vec3 away = new Vec3(entity.getX() - player.getX(), 0.0, entity.getZ() - player.getZ());
		away = away.lengthSqr() < 1.0E-4 ? Vec3.directionFromRotation(0.0F, player.getYRot()) : away.normalize();
		switch (pending.move()) {
			case KNEE -> {
				Tempo.daze(entity, KNEE_DAZE);
				level.playSound(null, entity.getX(), entity.getY() + 0.8, entity.getZ(), SoundEvents.PLAYER_ATTACK_KNOCKBACK, player.getSoundSource(), 0.8F, 0.7F);
			}
			case ELBOW -> {
				Vec3 aside = new Vec3(away.z, 0.0, -away.x);
				entity.push(aside.x * ELBOW_TURN, 0.0, aside.z * ELBOW_TURN);
				entity.needsSync = true;
				level.playSound(null, entity.getX(), entity.getEyeY(), entity.getZ(), SoundEvents.PLAYER_ATTACK_STRONG, player.getSoundSource(), 0.7F, 1.2F);
			}
			case POMMEL -> {
				Tempo.daze(entity, POMMEL_DAZE);
				entity.push(away.x * POMMEL_KNOCK, 0.1, away.z * POMMEL_KNOCK);
				entity.needsSync = true;
				level.playSound(null, entity.getX(), entity.getEyeY(), entity.getZ(), SoundEvents.ANVIL_LAND, player.getSoundSource(), 0.25F, 1.8F);
			}
		}
	}
}
