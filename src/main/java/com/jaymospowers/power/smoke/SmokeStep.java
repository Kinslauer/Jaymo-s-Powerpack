package com.jaymospowers.power.smoke;

import com.jaymospowers.core.Powers;
import java.util.Set;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Sneak + X, Smoke Step: you come apart in a puff and re-form inside one of your own clouds under the crosshair, up to
 * {@link #RANGE} blocks away, through walls. The first block along your look holding at least {@link #THICK} of your
 * smoke is where you go (somewhere in it, or just above or below, where you fit). Cooldown {@link #COOLDOWN}
 * ({@link #COOLDOWN_MASTERED} with everything unlocked).
 */
public final class SmokeStep {
	static final double RANGE = 32.0;
	/** How thick your smoke must be to step into (a block's worth is 1). */
	static final float THICK = 1.0F;
	static final int COOLDOWN = 120, COOLDOWN_MASTERED = 80;
	/** Smoke left where you stood and where you come out. */
	static final float PUFF_FROM = 3.0F, PUFF_TO = 1.5F;
	/**
	 * Bursts (Andy's pick, 2026-12-02): where you leave and where you arrive, whoever is within {@link #BURST_RADIUS}
	 * blocks is blinded for {@link #BURST_BLIND}. Stepping on again within {@link #CHAIN_TICKS} of arriving, from inside your
	 * smoke, goes even while Step is cooling and costs half the cooldown, so steps chain.
	 */
	static final double BURST_RADIUS = 2.0;
	static final int BURST_BLIND = 40;
	static final int CHAIN_TICKS = 60;
	static final float CHAIN_EXHAUSTION = 0.5F;
	/**
	 * Power parity 7 (Andy's picks, 2026-12-09): locked onto a foe ({@link com.jaymospowers.core.LockOn#target}) within
	 * {@link #FOE_RANGE} blocks and in sight, Sneak + X re-forms you behind it ({@link #FOE_GAP} clear of it), no cloud
	 * needed: same cooldown, chain and bursts. At the top Flourish tier ({@link com.jaymospowers.combat.Flourish#TIERS}) a
	 * step is free: no cooldown and no hunger.
	 */
	static final double FOE_RANGE = 16.0, FOE_GAP = 0.4;

	/** Until when (game time) each player may chain another step. */
	private static final java.util.Map<java.util.UUID, Long> CHAIN = new java.util.HashMap<>();

	private SmokeStep() {
	}

	public static void step(ServerPlayer player) {
		if (!Powers.has(player, SmokePower.INSTANCE) || !player.isAlive() || player.isSpectator() || SmokeVapour.wholly(player)) {
			return;
		}
		ServerLevel level = player.level();
		long now = level.getGameTime();
		boolean free = com.jaymospowers.combat.Flourish.tier(player) >= com.jaymospowers.combat.Flourish.TIERS;
		long left = free ? 0L : SmokePower.state(player).left(SmokeState.STEP, now);
		Long chainUntil = CHAIN.get(player.getUUID());
		boolean chain = left > 0 && chainUntil != null && now <= chainUntil && SmokeAmbush.inOwnSmoke(player, SmokeField.THICK);
		if (left > 0 && !chain) {
			say(player, Component.translatable("message.jaymospowers.smoke_step_wait", (left + 19) / 20));
			return;
		}
		net.minecraft.world.entity.LivingEntity foe = foe(player);
		Vec3 to = foe != null ? behind(level, player, foe) : null;
		if (to == null) {
			to = find(level, player);
		}
		if (to == null) {
			say(player, Component.translatable("message.jaymospowers.smoke_step_none"));
			return;
		}
		Vec3 from = player.position();
		Vec3 mid = from.add(0.0, player.getBbHeight() * 0.5, 0.0);
		SmokeField.puff(level, mid, PUFF_FROM, player);
		level.sendParticles(SmokeParticles.puff(player, ParticleTypes.LARGE_SMOKE), mid.x, mid.y, mid.z, 30, 0.3, 0.6, 0.3, 0.03);
		level.playSound(null, mid.x, mid.y, mid.z, SoundEvents.FIRE_EXTINGUISH, SoundSource.PLAYERS, 0.8F, 0.7F);
		blind(level, player, mid);
		// the body sprays apart into wisps that are drawn across to where it re-forms
		SmokeParticles.stream(level, player, mid, to.add(0.0, player.getBbHeight() * 0.5, 0.0), 28);
		float yaw = player.getYRot();
		if (foe != null && to.distanceToSqr(foe.position()) < 9.0) {
			// behind the foe: facing its back
			Vec3 look = foe.position().subtract(to);
			yaw = (float)(net.minecraft.util.Mth.atan2(look.z, look.x) * net.minecraft.util.Mth.RAD_TO_DEG) - 90.0F;
		}
		player.teleportTo(level, to.x, to.y, to.z, Set.of(), yaw, player.getXRot(), false);
		com.jaymospowers.core.trials.PowerTrials.count(player, "smoke.step", 1);
		player.resetFallDistance();
		SmokeMoves.begin(player, SmokeMoves.STEP);
		Vec3 out = to.add(0.0, player.getBbHeight() * 0.5, 0.0);
		SmokeField.puff(level, out, PUFF_TO, player);
		level.sendParticles(SmokeParticles.puff(player, ParticleTypes.LARGE_SMOKE), out.x, out.y, out.z, 24, 0.3, 0.6, 0.3, 0.02);
		level.playSound(null, out.x, out.y, out.z, SoundEvents.BREEZE_JUMP, SoundSource.PLAYERS, 0.6F, 0.7F);
		blind(level, player, out);
		int cooldown = SmokePower.mastered(player) ? COOLDOWN_MASTERED : COOLDOWN;
		if (!free) {
			SmokePower.cooldown(player, SmokeState.STEP, chain ? cooldown / 2 : cooldown);
		}
		if (chain && !free) {
			player.causeFoodExhaustion(CHAIN_EXHAUSTION);
		}
		CHAIN.put(player.getUUID(), now + CHAIN_TICKS);
	}

	static void forget(ServerPlayer player) {
		CHAIN.remove(player.getUUID());
	}

	/** The burst blinds whoever is right by it. */
	private static void blind(ServerLevel level, ServerPlayer player, Vec3 at) {
		for (net.minecraft.world.entity.LivingEntity living : level.getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class,
			new net.minecraft.world.phys.AABB(at, at).inflate(BURST_RADIUS), e -> e.isAlive() && e != player && !e.isSpectator())) {
			living.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.BLINDNESS, BURST_BLIND, 0), player);
		}
	}

	/** The lock-on target to step behind: alive, a fair foe, within {@link #FOE_RANGE} and in sight; else null. */
	private static net.minecraft.world.entity.@Nullable LivingEntity foe(ServerPlayer player) {
		net.minecraft.world.entity.LivingEntity foe = com.jaymospowers.core.LockOn.target(player);
		if (foe == null || !foe.isAlive() || foe == player || foe instanceof net.minecraft.world.entity.TamableAnimal pet && pet.isOwnedBy(player)
			|| foe instanceof net.minecraft.world.entity.player.Player other && !player.canHarmPlayer(other)
			|| player.distanceTo(foe) > FOE_RANGE || !player.hasLineOfSight(foe)) {
			return null;
		}
		return foe;
	}

	/** Feet position behind {@code foe} (the way it looks) with room to stand; the other side if not; null if neither. */
	private static @Nullable Vec3 behind(ServerLevel level, ServerPlayer player, net.minecraft.world.entity.LivingEntity foe) {
		Vec3 facing = Vec3.directionFromRotation(0.0F, foe.getYHeadRot());
		double off = foe.getBbWidth() * 0.5 + player.getBbWidth() * 0.5 + FOE_GAP;
		for (int side = 0; side < 2; side++) {
			Vec3 spot = foe.position().add(facing.scale(side == 0 ? -off : off));
			if (level.noCollision(player, player.getBoundingBox().move(spot.subtract(player.position())))) {
				return spot;
			}
		}
		return null;
	}

	/** Where to come out: feet position inside the first thick cloud of yours along the look, or null. */
	private static @Nullable Vec3 find(ServerLevel level, ServerPlayer player) {
		Vec3 eye = player.getEyePosition();
		Vec3 look = player.getLookAngle();
		long last = Long.MIN_VALUE;
		for (double t = 1.0; t <= RANGE; t += 0.5) {
			BlockPos pos = BlockPos.containing(eye.add(look.scale(t)));
			if (pos.asLong() == last) {
				continue;
			}
			last = pos.asLong();
			if (SmokeField.density(level, pos) < THICK || SmokeField.owner(level, pos) != player.getId()) {
				continue;
			}
			// stand in it, or with your head in it, or on top of it
			for (int dy : new int[] {0, -1, 1, -2}) {
				Vec3 feet = Vec3.atBottomCenterOf(pos.above(dy));
				if (level.noCollision(player, player.getBoundingBox().move(feet.subtract(player.position())))) {
					return feet;
				}
			}
		}
		return null;
	}

	private static void say(ServerPlayer player, Component message) {
		player.sendOverlayMessage(message.copy().withStyle(ChatFormatting.GRAY));
	}
}
