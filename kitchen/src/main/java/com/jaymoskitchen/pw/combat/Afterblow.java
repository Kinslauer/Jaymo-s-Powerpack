package com.jaymoskitchen.pw.combat;

import com.jaymoskitchen.pw.core.LockOn;
import com.jaymoskitchen.pw.core.wounds.Downed;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.ToLongFunction;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import org.jspecify.annotations.Nullable;

/**
 * Afterblows, from Hellish Quart (Andy's pick, 2026-12-12, "For everyone, you included"; the game's idea only): a blow
 * already falling when its thrower is killed or goes down still lands, so both fighters can fall. "Already falling" is
 * inside its last {@link #FALLING_TICKS} ticks before it would have landed; a blow still further off is lost with its
 * thrower, as before.
 * <ul>
 * <li>A player's: their string's blow under way ({@link #clock}, set by the combat mode that throws it) lands on the one
 * they're locked onto, or the nearest in front within reach, as they fall.</li>
 * <li>A mob's wound-up blow ({@link AttackTells}) and a Kingdoms fighter's swing land as theirs would have.</li>
 * </ul>
 */
public final class Afterblow {
	// ===== the knobs ================================================================================================
	/** A blow this many ticks or fewer from landing is already falling. */
	public static final int FALLING_TICKS = 6;
	/** How far past their reach a falling player's blow still finds its foe (blocks). */
	public static final double REACH_SLACK = 0.5;
	// ================================================================================================================

	/** A player's blow under way: when it lands, and how hard (read while they still held their weapon). */
	private record Falling(long landsAt, float damage) {
	}

	/** When each player's string blow under way lands (game time), or below 0 for none: the combat mode's own clock. */
	private static ToLongFunction<ServerPlayer> clock = player -> -1L;
	private static final Map<UUID, Falling> FALLING = new HashMap<>();

	private Afterblow() {
	}

	public static void init() {
		ServerTickEvents.END_SERVER_TICK.register(Afterblow::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> FALLING.remove(handler.player.getUUID()));
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> FALLING.clear());
	}

	/** The combat mode that throws players' blows says when the one under way lands ({@code CombatMode}). */
	public static void clock(ToLongFunction<ServerPlayer> landsAt) {
		clock = landsAt;
	}

	/** Whether a blow landing at {@code landsAt} is already falling at {@code now}. */
	public static boolean falling(long landsAt, long now) {
		return landsAt >= now && landsAt - now <= FALLING_TICKS;
	}

	private static void tick(MinecraftServer server) {
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			UUID id = player.getUUID();
			long now = player.level().getGameTime();
			if (!player.isAlive() || Downed.isDowned(player)) {
				// (the blow as it stood a tick ago: the fall itself may have cut it, and dropped the weapon)
				Falling was = FALLING.remove(id);
				if (was != null && was.landsAt() - now <= FALLING_TICKS && was.landsAt() >= now - 1L) {
					land(player, was.damage());
				}
				continue;
			}
			long landsAt = player.isSpectator() ? -1L : clock.applyAsLong(player);
			if (landsAt >= now) {
				FALLING.put(id, new Falling(landsAt, (float) player.getAttributeValue(Attributes.ATTACK_DAMAGE)));
			} else {
				FALLING.remove(id);
			}
		}
	}

	/** {@code player} fell with a blow falling: it lands on the foe it was coming at. */
	private static void land(ServerPlayer player, float damage) {
		if (!(player.level() instanceof ServerLevel level) || damage <= 0.0F) {
			return;
		}
		LivingEntity foe = foe(player);
		if (foe == null) {
			return;
		}
		foe.hurtServer(level, player.damageSources().playerAttack(player), damage);
		level.playSound(null, foe.getX(), foe.getEyeY(), foe.getZ(), SoundEvents.PLAYER_ATTACK_STRONG, player.getSoundSource(), 0.9F, 0.85F);
	}

	/** A mob fell with a blow falling at {@code target} ({@link AttackTells}): it lands as the blow would have. */
	static void land(ServerLevel level, Mob mob, LivingEntity target) {
		if (!target.isAlive() || target.level() != level || mob.distanceTo(target) > mob.getBbWidth() * 0.5 + target.getBbWidth() * 0.5 + 3.5) {
			return;
		}
		mob.doHurtTarget(level, target);
		level.playSound(null, target.getX(), target.getEyeY(), target.getZ(), SoundEvents.PLAYER_ATTACK_STRONG, mob.getSoundSource(), 0.9F, 0.85F);
	}

	private static @Nullable LivingEntity foe(ServerPlayer player) {
		double reach = player.entityInteractionRange() + REACH_SLACK;
		LivingEntity locked = LockOn.target(player);
		if (locked != null && locked.isAlive() && Math.sqrt(locked.getBoundingBox().distanceToSqr(player.getEyePosition())) <= reach) {
			return locked;
		}
		List<LivingEntity> near = Bash.inFront(player, reach, 60.0);
		LivingEntity best = null;
		double bestSq = Double.MAX_VALUE;
		for (LivingEntity e : near) {
			double sq = e.getBoundingBox().distanceToSqr(player.getEyePosition());
			if (sq < bestSq) {
				best = e;
				bestSq = sq;
			}
		}
		return best;
	}
}
