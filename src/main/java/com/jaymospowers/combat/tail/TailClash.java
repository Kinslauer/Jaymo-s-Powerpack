package com.jaymospowers.combat.tail;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.combat.StringPicks;
import com.jaymospowers.combat.Vulnerable;
import com.jaymospowers.compat.BetterCombatClash;
import com.jaymospowers.compat.ClashMoveSet;
import com.jaymospowers.compat.ComboClashCompat;
import com.jaymospowers.core.HitStop;
import com.jaymospowers.core.wounds.Bleeding;
import com.jaymospowers.core.wounds.BodyPart;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * (Andy's tail fighting picks, 2026-12-14: tail moves "only as blows you place in your strings") A tail move picked into
 * a place of the string being fought just now ({@link StringPicks#tailPicked}) is thrown by the tail at that blow: the
 * body plays the move's clip, the tail its swing ({@link TailStrike}), and as it lands the move does what it does
 * ({@link #struck}). Asked before every other set, so a tail pick wins its place whatever else would throw it.
 * <ul>
 * <li>Low sweep: trips what it hits, and the foes round you in the ring are caught too.</li>
 * <li>Lash: reaches past arm's length and drives them back.</li>
 * <li>Braced kick: launches them.</li>
 * <li>Scorpion stab: a finisher on a floored foe, much harder there; it bleeds them with a blade tip or a stinger.</li>
 * <li>Coil grab: pulls them in and trips them toward you.</li>
 * <li>Throw (long tails): flings them over you onto their back.</li>
 * </ul>
 * A light tail hits for less and a heavy one harder and further ({@link TailFighters#weight}); a Kitsune's extra tails
 * add to the sweep and the lash; a cutting tail (the Cogtail's blade, a stinger) can open a wound with any of them; and a
 * Great Ape's tail breaks the soft blocks round what it hits. Each landing teaches the move to tailed fighters watching
 * ({@link TailMoves#landed}).
 */
public final class TailClash {
	/** A held (heavy) tail blow strikes this much harder; a stab on a foe still standing this much softer, on a floored one this much harder. */
	static final float HELD_SHARE = 1.4F, STAB_STANDING = 0.6F, STAB_FLOORED = 1.8F;
	/** What each tail past the first adds to a sweep or lash. */
	static final float EXTRA_TAIL = 0.35F;
	/** The ring the low sweep catches round you (blocks), and the lash's reach past Combo Clash's own. */
	static final double SWEEP_RING = 2.6, LASH_REACH = 5.0, LASH_PAST = 3.0;
	/** How hard the lash drives them back, the braced kick launches them (along, up), the coil pulls, the throw flings (along, up). */
	static final double LASH_PUSH = 0.7, BRACE_ALONG = 0.8, BRACE_UP = 0.55, COIL_PULL = 0.55, THROW_ALONG = 1.1, THROW_UP = 0.65;
	/** How long the sweep, coil and throw put them down (ticks), and their chance to (players keep their feet more often). */
	static final int DOWN_TICKS = 40;
	static final float TRIP_CHANCE = 0.6F, TRIP_CHANCE_PLAYER = 0.35F, COIL_CHANCE = 0.75F, COIL_CHANCE_PLAYER = 0.5F;
	/** A cutting tail's chance to open a wound with a blow that isn't the stab. */
	static final float CUT_CHANCE = 0.3F;
	/** The hit stop on a tail blow (ticks): light, heavy. */
	static final int STOP_LIGHT = 2, STOP_HEAVY = 4;

	/** Each player's tail blow under way: the move and their tail. */
	private static final Map<UUID, Strike> STRIKES = new HashMap<>();

	private record Strike(TailMove move, int bits) {
	}

	public static final ClashMoveSet SET = new ClashMoveSet() {
		@Override
		public int swing(ServerPlayer player, Blow blow) {
			TailMove move = StringPicks.tailPicked(player, ComboClashCompat.blowNumber(player), blow.fourth());
			if (move == null) {
				STRIKES.remove(player.getUUID());
				return ComboClashCompat.NOT_OURS;
			}
			int bits = TailFighters.tail(player);
			STRIKES.put(player.getUUID(), new Strike(move, bits));
			BetterCombatClash.play(player, JaymosPowers.MOD_ID + ":" + move.clip, blow.impact(), TailFighters.reach(bits));
			TailStrike.start(player, move, blow.drawTicks(), player.getRandom().nextBoolean());
			whoosh(player, bits);
			return blow.outOfDash() && player.onGround() ? ComboClashCompat.LUNGE : ComboClashCompat.THROWN;
		}

		@Override
		public void cancelled(ServerPlayer player) {
			STRIKES.remove(player.getUUID());
			player.removeAttached(TailStrike.STRIKE);
		}

		@Override
		public void reach(ServerPlayer player) {
			Strike strike = STRIKES.get(player.getUUID());
			if (strike == null || !(player.level() instanceof ServerLevel level)) {
				return;
			}
			if (strike.move == TailMove.SWEEP) {
				// the ring: everyone round you but the one in front (Combo Clash's own hit has them)
				Vec3 facing = Vec3.directionFromRotation(0.0F, player.getYRot());
				for (LivingEntity foe : level.getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(SWEEP_RING, 0.5, SWEEP_RING),
					e -> foe(player, e))) {
					Vec3 to = foe.position().subtract(player.position()).multiply(1.0, 0.0, 1.0);
					if (to.lengthSqr() > SWEEP_RING * SWEEP_RING || to.lengthSqr() > 1.0E-4 && to.normalize().dot(facing) > 0.7) {
						continue;
					}
					hurt(player, foe, strike, false);
				}
			} else if (strike.move == TailMove.LASH) {
				// past arm's length: the foe locked on, else the nearest in front, out to the lash's reach
				LivingEntity far = com.jaymospowers.core.LockOn.target(player);
				if (far == null) {
					Vec3 facing = player.getLookAngle();
					double best = Double.MAX_VALUE;
					for (LivingEntity foe : level.getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(LASH_REACH),
						e -> foe(player, e))) {
						Vec3 to = foe.getEyePosition().subtract(player.getEyePosition());
						double d = to.lengthSqr();
						if (d < best && to.normalize().dot(facing) > 0.85) {
							best = d;
							far = foe;
						}
					}
				}
				double gap = far == null ? 0.0 : far.distanceTo(player);
				if (far != null && gap > LASH_PAST && gap <= LASH_REACH + (TailFighters.heavy(strike.bits) ? 0.6 : 0.0) && player.hasLineOfSight(far)) {
					hurt(player, far, strike, false);
				}
			}
		}

		@Override
		public float damage(ServerPlayer player, LivingEntity target, int variant, float damage, boolean held) {
			Strike strike = STRIKES.get(player.getUUID());
			return strike == null ? damage : hit(strike.move, strike.bits, target) * (held ? HELD_SHARE : 1.0F);
		}

		@Override
		public void landed(ServerPlayer player, LivingEntity target, int variant, float damage) {
			Strike strike = STRIKES.get(player.getUUID());
			if (strike != null) {
				struck(player, target, strike.move, strike.bits);
			}
		}
	};

	private TailClash() {
	}

	public static void init() {
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> STRIKES.remove(handler.player.getUUID()));
	}

	/** Whether {@code e} is a foe {@code player}'s tail can catch. */
	private static boolean foe(Player player, LivingEntity e) {
		return e != player && e.isAlive() && !e.isSpectator() && !e.isAlliedTo(player) && !(e instanceof Player p && (p.isCreative() || !player.canHarmPlayer(p)));
	}

	/** A tail blow struck outside Combo Clash's own hit (the sweep's ring, the lash's reach). */
	private static void hurt(ServerPlayer player, LivingEntity foe, Strike strike, boolean held) {
		if (foe.hurtServer((ServerLevel)player.level(), player.damageSources().playerAttack(player), hit(strike.move, strike.bits, foe) * (held ? HELD_SHARE : 1.0F))) {
			struck(player, foe, strike.move, strike.bits);
		}
	}

	/** A tail move's damage from a tail of {@code bits} on {@code target}. */
	static float hit(TailMove move, int bits, LivingEntity target) {
		float hit = move.hit * TailFighters.weight(bits);
		if (move == TailMove.SWEEP || move == TailMove.LASH) {
			hit *= 1.0F + EXTRA_TAIL * (TailFighters.count(bits) - 1);
		} else if (move == TailMove.STAB) {
			hit *= Vulnerable.floored(target) ? STAB_FLOORED : STAB_STANDING;
		}
		return hit;
	}

	/** The tail's swing sound, lower for a heavy tail. */
	static void whoosh(LivingEntity by, int bits) {
		by.level().playSound(null, by.getX(), by.getY(), by.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, by.getSoundSource(), 0.5F,
			TailFighters.heavy(bits) ? 0.7F : 1.2F + by.getRandom().nextFloat() * 0.2F);
		if ((bits & TailFighters.BLADE) != 0) {
			// the spring blade snapping out of the tip
			by.level().playSound(null, by.getX(), by.getY(), by.getZ(), SoundEvents.CHAIN_HIT, by.getSoundSource(), 0.4F, 1.6F);
		}
	}

	/** {@code by}'s tail move {@code move} landed on {@code target}: what it does. Players' and everyone else's. */
	public static void struck(LivingEntity by, LivingEntity target, TailMove move, int bits) {
		if (!(by.level() instanceof ServerLevel level)) {
			return;
		}
		boolean heavy = TailFighters.heavy(bits);
		double push = heavy ? TailFighters.HEAVY_PUSH : 1.0;
		Vec3 away = target.position().subtract(by.position()).multiply(1.0, 0.0, 1.0);
		Vec3 dir = away.lengthSqr() > 1.0E-4 ? away.normalize() : Vec3.directionFromRotation(0.0F, by.getYRot());
		boolean player = target instanceof Player;
		switch (move) {
			case SWEEP -> TailPassives.trip(target, player ? TRIP_CHANCE_PLAYER : TRIP_CHANCE, DOWN_TICKS);
			case LASH -> target.push(dir.x * LASH_PUSH * push, 0.1, dir.z * LASH_PUSH * push);
			case BRACE -> target.push(dir.x * BRACE_ALONG * push, BRACE_UP * push, dir.z * BRACE_ALONG * push);
			case COIL -> {
				target.push(-dir.x * COIL_PULL, 0.05, -dir.z * COIL_PULL);
				TailPassives.trip(target, player ? COIL_CHANCE_PLAYER : COIL_CHANCE, DOWN_TICKS);
			}
			case THROW -> {
				// up and over the thrower, onto the far side
				target.push(-dir.x * THROW_ALONG * push, THROW_UP, -dir.z * THROW_ALONG * push);
				TailPassives.trip(target, 1.0F, DOWN_TICKS);
			}
			default -> {
			}
		}
		target.needsSync = true;
		if (TailFighters.cuts(bits) && (move == TailMove.STAB || by.getRandom().nextFloat() < CUT_CHANCE)) {
			Bleeding.openStruck(target, move == TailMove.SWEEP || move == TailMove.COIL ? (by.getRandom().nextBoolean() ? BodyPart.LEFT_LEG : BodyPart.RIGHT_LEG)
				: BodyPart.BODY, false);
		}
		if ((bits & TailFighters.BREAKS) != 0) {
			com.jaymospowers.power.zfighter.ApeBreak.tailHit(by, target, level);
		}
		HitStop.hit(by, target, heavy ? STOP_HEAVY : STOP_LIGHT);
		level.playSound(null, target.getX(), target.getY(), target.getZ(), heavy ? SoundEvents.PLAYER_ATTACK_KNOCKBACK : SoundEvents.PLAYER_ATTACK_STRONG,
			SoundSource.PLAYERS, 0.6F, heavy ? 0.8F : 1.2F);
		level.sendParticles(ParticleTypes.SWEEP_ATTACK, target.getX(), target.getY(0.4), target.getZ(), 1, 0.0, 0.0, 0.0, 0.0);
		TailMoves.landed(by, move);
	}

	/** The move {@code player}'s tail blow under way is, or null. Server. */
	public static @Nullable TailMove under(ServerPlayer player) {
		Strike strike = STRIKES.get(player.getUUID());
		return strike == null ? null : strike.move;
	}
}
