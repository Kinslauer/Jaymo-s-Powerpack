package com.jaymoskitchen.ragdoll;

import java.util.Map;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The blows of a player's ground options ({@link GetUp#choose}), the same ones a downed NPC has in Jaymo's Powers
 * ({@code DownedFight}), worked out here with the game's own damage so they hold in both packs:
 * <ul>
 * <li>the rising low kick, at the shins: it can take a foe's legs out from under them (Kitchen's ragdoll, as often as any
 * sweep floors them), else it slows them a moment;</li>
 * <li>the rising middle kick: a shove back, and into a raised shield it knocks the shield aside;</li>
 * <li>the spring kick, the strongest: it throws a foe back and up, but into a raised shield it leaves you wide open
 * (slowed to a crawl a while);</li>
 * <li>up behind the guard: blows from the front are turned aside as you rise;</li>
 * <li>staying down, the toe kick from the floor at whoever's over you ({@link #floorKick}): a shove that can sweep them, but
 * into a raised shield it leaves you open a moment.</li>
 * </ul>
 */
public final class RiseMoves {
	/** Reach (blocks, from the player) of the low and middle kicks, the spring kick, and the toe kick from the floor. */
	static final double KICK_REACH = 2.6, SPRING_REACH = 3.0, FLOOR_REACH = 2.4;
	/** How far off the way a kick goes a foe may stand and still be kicked (degrees either side). */
	static final float KICK_CONE = 55.0F;
	/** Damage: the low kick, the middle kick, the spring kick, the toe kick. */
	static final float LOW_DAMAGE = 3.0F, MID_DAMAGE = 4.0F, SPRING_DAMAGE = 6.0F, FLOOR_DAMAGE = 2.5F;
	/** The shove (blocks a tick) and lift of the middle kick, the spring kick and the toe kick. */
	static final double MID_SHOVE = 0.6, MID_LIFT = 0.1, SPRING_SHOVE = 0.9, SPRING_LIFT = 0.35, FLOOR_SHOVE = 0.45, FLOOR_LIFT = 0.1;
	/** A kicked foe whose legs weren't taken: slowed this long (ticks). A shield knocked aside by the middle kick: down this long. */
	static final int LEGS_TICKS = 20, SHIELD_TICKS = 60;
	/** Left open (ticks, slowed hard) when the spring kick or the toe kick meets a raised shield. */
	static final int SPRING_PUNISH = 45, FLOOR_PUNISH = 30;
	/** Ticks between toe kicks from the floor. */
	public static final int FLOOR_GAP = 20;
	/** Up behind the guard, a blow from within this much of the way you face (degrees either side) is turned aside. */
	static final float GUARD_ARC = 75.0F;

	/** When each player last kicked from the floor (game time). */
	private static final Map<Player, Long> LAST_FLOOR_KICK = new WeakHashMap<>();

	private RiseMoves() {
	}

	public static void register() {
		ServerPlayNetworking.registerGlobalReceiver(RagdollNet.Choose.TYPE,
			(payload, ctx) -> GetUp.choose(ctx.player(), payload.option(), payload.way()));
		ServerPlayNetworking.registerGlobalReceiver(RagdollNet.FloorKick.TYPE,
			(payload, ctx) -> floorKick(ctx.player(), payload.way()));
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> {
			if (!(entity instanceof Player player)) {
				return true;
			}
			GetUp.Rise rise = GetUp.of(player);
			if (rise == null || rise.option() != GetUp.GUARD) {
				return true;
			}
			Vec3 from = source.getSourcePosition();
			if (from == null || !within(player.position(), rise.way(), from, GUARD_ARC)) {
				return true;
			}
			// up behind the guard: turned aside
			player.level().playSound(null, player.getX(), player.getY() + 0.8, player.getZ(), SoundEvents.SHIELD_BLOCK.value(),
				SoundSource.PLAYERS, 0.9F, 1.0F);
			return false;
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> LAST_FLOOR_KICK.clear());
	}

	/** A rising kick lands ({@link GetUp.Rise#kickAt}): at the nearest foe the way it goes, if one's in reach. */
	static void kick(ServerLevel level, LivingEntity kicker, GetUp.Rise rise) {
		int option = rise.option();
		double reach = option == GetUp.SPRING ? SPRING_REACH : KICK_REACH;
		LivingEntity foe = foe(level, kicker, rise.way(), reach);
		if (foe == null) {
			level.playSound(null, kicker.getX(), kicker.getY() + 0.5, kicker.getZ(), SoundEvents.PLAYER_ATTACK_NODAMAGE,
				SoundSource.PLAYERS, 0.8F, option == GetUp.SPRING ? 0.8F : 1.1F);
			return;
		}
		if (blocking(foe, kicker)) {
			level.playSound(null, foe.getX(), foe.getY() + 0.5, foe.getZ(), SoundEvents.SHIELD_BLOCK.value(), SoundSource.PLAYERS, 1.0F, 0.9F);
			if (option == GetUp.MID) {
				// the fighters' kick: the shield is knocked aside
				knockShieldAside(foe);
			} else if (option == GetUp.SPRING) {
				kicker.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, SPRING_PUNISH, 4));
			}
			return;
		}
		float damage = option == GetUp.LOW ? LOW_DAMAGE : option == GetUp.MID ? MID_DAMAGE : SPRING_DAMAGE;
		if (!foe.hurtServer(level, damageSource(level, kicker), damage)) {
			return;
		}
		switch (option) {
			case GetUp.LOW -> sweep(foe, kicker);
			case GetUp.MID -> shove(foe, kicker, MID_SHOVE, MID_LIFT);
			default -> shove(foe, kicker, SPRING_SHOVE, SPRING_LIFT);
		}
		level.playSound(null, foe.getX(), foe.getY() + 0.5, foe.getZ(),
			option == GetUp.SPRING ? SoundEvents.PLAYER_ATTACK_STRONG : SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.PLAYERS, 1.0F,
			option == GetUp.SPRING ? 0.8F : 1.0F);
	}

	/**
	 * Staying down, a toe kick from the floor at whoever's over {@code player} the way {@code way}: a shove that can sweep
	 * them. Only while they lie limp, one each {@link #FLOOR_GAP}.
	 */
	static void floorKick(ServerPlayer player, float way) {
		if (!player.isAlive() || !LivingRagdolls.isLimp(player) || !(player.level() instanceof ServerLevel level)) {
			return;
		}
		long now = level.getGameTime();
		Long last = LAST_FLOOR_KICK.get(player);
		if (last != null && now - last < FLOOR_GAP) {
			return;
		}
		LAST_FLOOR_KICK.put(player, now);
		LivingEntity foe = foe(level, player, way, FLOOR_REACH);
		if (foe == null) {
			level.playSound(null, player.getX(), player.getY() + 0.2, player.getZ(), SoundEvents.PLAYER_ATTACK_NODAMAGE,
				SoundSource.PLAYERS, 0.7F, 1.2F);
			return;
		}
		if (blocking(foe, player)) {
			level.playSound(null, foe.getX(), foe.getY() + 0.5, foe.getZ(), SoundEvents.SHIELD_BLOCK.value(), SoundSource.PLAYERS, 1.0F, 0.9F);
			player.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, FLOOR_PUNISH, 4));
			return;
		}
		if (!foe.hurtServer(level, damageSource(level, player), FLOOR_DAMAGE)) {
			return;
		}
		shove(foe, player, FLOOR_SHOVE, FLOOR_LIFT);
		sweep(foe, player);
		level.playSound(null, foe.getX(), foe.getY() + 0.3, foe.getZ(), SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.PLAYERS, 0.9F, 0.8F);
	}

	private static net.minecraft.world.damagesource.DamageSource damageSource(ServerLevel level, LivingEntity kicker) {
		return kicker instanceof Player player ? kicker.damageSources().playerAttack(player) : kicker.damageSources().mobAttack(kicker);
	}

	/** The nearest living thing within {@code reach} of {@code kicker} and {@link #KICK_CONE} of {@code way}, that isn't a friend. */
	private static @Nullable LivingEntity foe(ServerLevel level, LivingEntity kicker, float way, double reach) {
		LivingEntity best = null;
		double bestDist = Double.MAX_VALUE;
		for (LivingEntity near : level.getEntitiesOfClass(LivingEntity.class, kicker.getBoundingBox().inflate(reach, 1.0, reach),
			e -> e != kicker && e.isAlive() && !e.isSpectator() && !kicker.isAlliedTo(e) && e.getVehicle() != kicker)) {
			double dist = Math.sqrt(near.distanceToSqr(kicker.getX(), near.getY(), kicker.getZ())) - near.getBbWidth() * 0.5;
			if (dist > reach || dist >= bestDist || !within(kicker.position(), way, near.position(), KICK_CONE)) {
				continue;
			}
			best = near;
			bestDist = dist;
		}
		return best;
	}

	/** Whether {@code at} lies within {@code arc} degrees either side of {@code way} (a Minecraft yaw) as seen from {@code from}. */
	private static boolean within(Vec3 from, float way, Vec3 at, float arc) {
		double dx = at.x - from.x, dz = at.z - from.z;
		if (dx * dx + dz * dz < 0.25) {
			// on top of them: any way counts
			return true;
		}
		float toward = (float) (Mth.atan2(dz, dx) * Mth.RAD_TO_DEG) - 90.0F;
		return Math.abs(Mth.wrapDegrees(toward - way)) <= arc;
	}

	/** Whether {@code foe} has a shield raised against {@code kicker} (facing them). */
	private static boolean blocking(LivingEntity foe, LivingEntity kicker) {
		if (!foe.isBlocking()) {
			return false;
		}
		Vec3 look = foe.getViewVector(1.0F);
		Vec3 to = kicker.position().subtract(foe.position());
		return look.x * to.x + look.z * to.z > 0.0;
	}

	/** A raised shield knocked aside: lowered, and a player's can't come up again for a while. */
	private static void knockShieldAside(LivingEntity foe) {
		var shield = foe.getUseItem();
		foe.stopUsingItem();
		if (foe instanceof Player player && !shield.isEmpty()) {
			player.getCooldowns().addCooldown(shield, SHIELD_TICKS);
		}
	}

	/** At the legs: floored as often as any sweep floors them (a player 1 in 5, an NPC 1 in 2), else slowed a moment. */
	private static void sweep(LivingEntity foe, LivingEntity kicker) {
		boolean floored = false;
		if (foe instanceof ServerPlayer player) {
			if (!LivingRagdolls.isLimp(player) && player.getRandom().nextFloat() < LivingRagdolls.PLAYER_FLOOR_CHANCE) {
				Vec3 away = away(foe, kicker, 0.25);
				LivingRagdolls.knock(player, away.x, 0.05, away.z);
				floored = true;
			}
		} else if (foe instanceof Mob mob && foe.getRandom().nextFloat() < MobRagdolls.NPC_FLOOR_CHANCE) {
			floored = MobRagdolls.floor(mob, kicker.position());
		}
		if (!floored) {
			foe.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, LEGS_TICKS, 2));
		}
	}

	private static void shove(LivingEntity foe, LivingEntity kicker, double shove, double lift) {
		Vec3 away = away(foe, kicker, shove);
		foe.push(away.x, lift, away.z);
		foe.needsSync = true;
	}

	/** Along the ground from {@code kicker} to {@code foe}, this long. */
	private static Vec3 away(LivingEntity foe, LivingEntity kicker, double length) {
		Vec3 away = foe.position().subtract(kicker.position()).multiply(1.0, 0.0, 1.0);
		return away.lengthSqr() < 1.0E-4 ? Vec3.ZERO : away.normalize().scale(length);
	}
}
