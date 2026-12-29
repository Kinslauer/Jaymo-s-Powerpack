package com.jaymospowers.wreaths;

import com.jaymospowers.core.Shakes;
import com.jaymospowers.core.fx.MagicFx;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/**
 * Crimson Wrath, the fire wreath: the worse its wearer is hurt, the harder they hit ({@link #passive}). It won't come off somebody once it
 * has bonded with them, unless Azure Hope is near ({@link SigilWreaths#clings}). Everything it does burns, and never a friend.
 * <ul>
 * <li><b>Cinder Plasma</b>: a gout of white fire at one foe, that goes on eating at them.</li>
 * <li><b>Eruption</b>: fire bursts out all round you.</li>
 * <li><b>Raging Charge</b>: you throw yourself ahead, and burn whoever is in the way.</li>
 * <li><b>Plasma Burst</b>: a ball of it goes off where you look.</li>
 * </ul>
 */
final class WrathWreath implements WreathKit {
	static final String PLASMA = "wreath_wrath_plasma", ERUPTION = "wreath_wrath_eruption", CHARGE = "wreath_wrath_charge", BURST = "wreath_wrath_burst";
	static final int COLOR = SigilWreath.WRATH.color, HOT = 0xFF9A3A;

	// ---- tuning ----
	/** Below this share of their health the wearer is stronger, and below the second stronger still. */
	static final float HURT = 0.65F, DIRE = 0.3F;
	static final double PLASMA_REACH = 32.0, ERUPTION_RADIUS = 7.0, BURST_REACH = 24.0, BURST_RADIUS = 4.0, CHARGE_WIDTH = 1.6;
	static final float PLASMA_DAMAGE = 9.0F, ERUPTION_DAMAGE = 8.0F, CHARGE_DAMAGE = 8.0F, BURST_DAMAGE = 10.0F;
	static final float BURN_SECONDS = 5.0F;
	static final int CHARGE_TICKS = 12;
	static final double CHARGE_SPEED = 1.7;

	private record Charge(long until, float strength, Set<LivingEntity> burnt) {
	}

	private static final Map<ServerPlayer, Charge> CHARGES = new HashMap<>();

	@Override
	public List<String> moves() {
		return List.of(PLASMA, ERUPTION, CHARGE, BURST);
	}

	@Override
	public int cost(String move) {
		return switch (move) {
			case PLASMA -> 28;
			case ERUPTION -> 38;
			case CHARGE -> 26;
			default -> 36;
		};
	}

	@Override
	public void passive(ServerPlayer player, ItemStack wreath, int tick) {
		float left = player.getHealth() / player.getMaxHealth();
		if (left < HURT) {
			// (beside a power of their own, only the first of it)
			WreathWork.give(player, player, MobEffects.STRENGTH, SigilWreaths.BEAT * 2, left < DIRE && SigilWreaths.share(player) >= 1.0F ? 1 : 0);
			WreathWork.motes(player.level(), player, HOT, 2);
		}
	}

	@Override
	public boolean cast(Cast cast, String move) {
		return switch (move) {
			case PLASMA -> plasma(cast);
			case ERUPTION -> eruption(cast);
			case CHARGE -> charge(cast);
			case BURST -> burst(cast);
			default -> false;
		};
	}

	private static DamageSource fire(ServerPlayer by) {
		return by.damageSources().source(DamageTypes.IN_FIRE, by);
	}

	private static boolean burn(ServerLevel level, ServerPlayer by, LivingEntity body, float damage) {
		if (!body.hurtServer(level, fire(by), damage)) {
			return false;
		}
		body.igniteForSeconds(BURN_SECONDS);
		return true;
	}

	private static boolean plasma(Cast cast) {
		ServerPlayer player = cast.player();
		LivingEntity mark = WreathWork.mark(player, PLASMA_REACH);
		if (mark == null) {
			return false;
		}
		ServerLevel level = cast.level();
		Vec3 from = WreathWork.chest(player), to = mark.getBoundingBox().getCenter();
		if (burn(level, player, mark, PLASMA_DAMAGE * cast.strength())) {
			WreathWork.give(mark, player, MobEffects.WITHER, 60, 0);
		}
		MagicFx.beam(level, from, to, 0.22F, COLOR, 9);
		MagicFx.beam(level, from, to, 0.1F, 0xFFF3C4, 7);
		MagicFx.blast(level, to, 1.3F, HOT);
		WreathWork.motes(level, mark, ParticleTypes.LAVA, 5);
		WreathWork.sound(level, from, SoundEvents.FIRECHARGE_USE, 1.0F, 0.7F);
		WreathWork.sound(level, to, SoundEvents.FIRE_EXTINGUISH, 0.6F, 0.6F);
		return true;
	}

	private static boolean eruption(Cast cast) {
		ServerPlayer player = cast.player();
		ServerLevel level = cast.level();
		Vec3 at = player.position();
		for (LivingEntity body : WreathWork.foes(level, player, at.add(0.0, 0.8, 0.0), ERUPTION_RADIUS)) {
			if (burn(level, player, body, ERUPTION_DAMAGE * cast.strength())) {
				WreathWork.push(body, WreathWork.away(at, body, player.getLookAngle()).scale(0.7).add(0.0, 0.3, 0.0));
			}
		}
		erupts(level, at);
		return true;
	}

	/** What's seen and heard of an eruption at {@code at}, whoever's it is. */
	static void erupts(ServerLevel level, Vec3 at) {
		MagicFx.ring(level, at.add(0.0, 0.15, 0.0), (float) ERUPTION_RADIUS, COLOR);
		MagicFx.ring(level, at.add(0.0, 0.3, 0.0), null, (float) ERUPTION_RADIUS * 0.7F, HOT, 18);
		MagicFx.scorch(level, at.add(0.0, 0.03, 0.0), null, (float) ERUPTION_RADIUS * 0.6F, HOT, 0x1A0E0A, 90);
		for (int i = 0; i < 12; i++) {
			double a = Math.PI * i / 6.0;
			level.sendParticles(ParticleTypes.FLAME, at.x + Math.cos(a) * 1.2, at.y + 0.3, at.z + Math.sin(a) * 1.2, 0, Math.cos(a), 0.35, Math.sin(a), 0.45);
		}
		MagicFx.blast(level, at.add(0.0, 1.0, 0.0), 2.6F, HOT);
		Shakes.around(level, at, 14.0, 1.4F);
		WreathWork.sound(level, at, SoundEvents.GENERIC_EXPLODE.value(), 0.8F, 0.9F);
		WreathWork.sound(level, at, SoundEvents.BLAZE_SHOOT, 1.0F, 0.6F);
	}

	private static boolean charge(Cast cast) {
		ServerPlayer player = cast.player();
		Vec3 way = player.getLookAngle();
		// (up a little if they're on the ground and looking along it, so a step doesn't stop them)
		player.setDeltaMovement(way.scale(CHARGE_SPEED).add(0.0, player.onGround() ? 0.22 : 0.0, 0.0));
		player.syncVelocity = true;
		CHARGES.put(player, new Charge(cast.level().getGameTime() + CHARGE_TICKS, cast.strength(), new HashSet<>()));
		MagicFx.ring(cast.level(), WreathWork.chest(player), way, 1.8F, COLOR, 10);
		WreathWork.sound(cast.level(), player.position(), SoundEvents.RAVAGER_ROAR, 0.7F, 1.3F);
		WreathWork.sound(cast.level(), player.position(), SoundEvents.BLAZE_SHOOT, 1.0F, 0.9F);
		return true;
	}

	private static boolean burst(Cast cast) {
		ServerPlayer player = cast.player();
		ServerLevel level = cast.level();
		LivingEntity mark = WreathWork.mark(player, BURST_REACH);
		Vec3 from = WreathWork.chest(player), at = mark == null ? WreathWork.look(player, BURST_REACH) : mark.getBoundingBox().getCenter();
		for (LivingEntity body : WreathWork.foes(level, player, at, BURST_RADIUS)) {
			if (burn(level, player, body, BURST_DAMAGE * cast.strength())) {
				WreathWork.push(body, WreathWork.away(at, body, player.getLookAngle()).scale(0.4).add(0.0, 0.25, 0.0));
			}
		}
		bursts(level, from, at);
		return true;
	}

	/** What's seen and heard of a burst at {@code at}, thrown from {@code from}, whoever's it is. */
	static void bursts(ServerLevel level, Vec3 from, Vec3 at) {
		MagicFx.beam(level, from, at, 0.07F, HOT, 5);
		MagicFx.orb(level, at, 1.0F, 0xFFF3C4, 6);
		MagicFx.blast(level, at, (float) BURST_RADIUS, COLOR, 14);
		level.sendParticles(ParticleTypes.LAVA, at.x, at.y, at.z, 12, 0.8, 0.5, 0.8, 0.0);
		Shakes.around(level, at, 14.0, 1.2F);
		WreathWork.sound(level, at, SoundEvents.GENERIC_EXPLODE.value(), 0.9F, 1.1F);
	}

	/** Every tick: whoever is charging. */
	static void tick() {
		if (!CHARGES.isEmpty()) {
			CHARGES.entrySet().removeIf(e -> !run(e.getKey(), e.getValue()));
		}
	}

	static void clear() {
		CHARGES.clear();
	}

	private static boolean run(ServerPlayer player, Charge charge) {
		ServerLevel level = player.level();
		if (!player.isAlive() || player.isRemoved() || level.getGameTime() >= charge.until) {
			return false;
		}
		for (LivingEntity body : level.getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(CHARGE_WIDTH),
			e -> !charge.burnt.contains(e) && WreathWork.foe(player, e) && WreathWork.fair(player, e))) {
			charge.burnt.add(body);
			if (burn(level, player, body, CHARGE_DAMAGE * charge.strength)) {
				WreathWork.push(body, player.getLookAngle().multiply(0.9, 0.0, 0.9).add(0.0, 0.4, 0.0));
				MagicFx.blast(level, body.getBoundingBox().getCenter(), 1.0F, HOT);
			}
		}
		level.sendParticles(ParticleTypes.FLAME, player.getX(), player.getY(0.5), player.getZ(), 6, 0.3, 0.5, 0.3, 0.02);
		return true;
	}
}
