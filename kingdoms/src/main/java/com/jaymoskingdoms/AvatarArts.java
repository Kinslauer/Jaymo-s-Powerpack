package com.jaymoskingdoms;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Lightning and magma arts from GlitchyTurtle's Avatar Addon (GPL-3.0, see Jaymo's Powers' {@code licenses/avatar-addon}),
 * as Andy picked (2026-12-09). They are {@link SevenArts}' and {@link ElementArts}' arts in every way (bar, scroll, staff,
 * mana); only their workings are here.
 * <ul>
 * <li><b>Lightning Burst</b> (lightning): a short blast of jagged lightning from the hands, {@link #BURST_REACH} blocks
 * ahead, that strikes and throws back whoever is in front and kicks the caster back a step.</li>
 * <li><b>Lightning Sweep</b> (lightning, held {@link #SWEEP_TICKS}): lightning sweeps out ahead
 * ({@link #SWEEP_REACH} blocks); every {@link #SWEEP_EVERY} ticks it strikes the {@link #SWEEP_TARGETS} foes nearest the
 * caster's aim, and the first time each is struck it is stunned.</li>
 * <li><b>Electroshock</b> (lightning): a ring of lightning bursts out {@link #SHOCK_RADIUS} blocks round the caster,
 * striking and stunning every foe in it, and crackles on for two more pulses.</li>
 * <li><b>Magma Surge</b> (fire, and the same art for earth): a ring of molten ground runs out from the caster
 * {@link #SURGE_RADIUS} blocks, a block a tick; whoever it passes under is burnt and thrown up. No block is changed.</li>
 * </ul>
 */
final class AvatarArts {
	public static final String LIGHTNING_BURST = "lightning_burst", LIGHTNING_SWEEP = "lightning_sweep", ELECTROSHOCK = "electroshock",
		MAGMA_SURGE = "magma_surge", EARTH_MAGMA_SURGE = "earth_magma_surge";
	static final int COLOUR = LightningArts.COLOUR, MOLTEN = 0xFF5A14, CHAR = 0x3A1A10;

	/** Lightning Burst: reach, width, blow, shock chance, the throw and the caster's kick back. */
	static final double BURST_REACH = 5.0, BURST_WIDTH = 2.0, BURST_SHOCK = 0.3, BURST_KNOCK = 1.1, BURST_RECOIL = 0.6;
	static final float BURST_DAMAGE = 6.0F;
	/** Lightning Sweep: how long, how often it strikes, how far, how many, the blow, the shock and the stun (ticks). */
	static final int SWEEP_TICKS = 36, SWEEP_EVERY = 8, SWEEP_TARGETS = 3, SWEEP_STUN = 60;
	static final double SWEEP_REACH = 14.0, SWEEP_COS = 0.8, SWEEP_SHOCK = 0.15;
	static final float SWEEP_DAMAGE = 3.0F;
	/** Electroshock: how wide, how many pulses and how far apart (ticks), the blow, the shock and the stun (ticks). */
	static final double SHOCK_RADIUS = 8.0, SHOCK_CHANCE = 0.3;
	static final int SHOCK_PULSES = 3, SHOCK_EVERY = 8, SHOCK_STUN = 40;
	static final float SHOCK_DAMAGE = 5.0F;
	/** Magma Surge: how far the ring runs (a block a tick), its blow, the burn (seconds) and the throw up. */
	static final int SURGE_RADIUS = 10, SURGE_BURN = 4;
	static final float SURGE_DAMAGE = 6.0F;
	static final double SURGE_LIFT = 0.55;

	/** The five, as the art tables take them: {element, level, wait, mana}. */
	static void into(java.util.Map<String, ElementArts.Art> arts) {
		arts.put(LIGHTNING_BURST, new ElementArts.Art("lightning", 4, 20 * 8, 16.0F, Mana.HARM));
		arts.put(LIGHTNING_SWEEP, new ElementArts.Art("lightning", 8, 20 * 16, 24.0F, Mana.HARM));
		arts.put(ELECTROSHOCK, new ElementArts.Art("lightning", 13, 20 * 30, 34.0F, Mana.HARM));
		arts.put(MAGMA_SURGE, new ElementArts.Art("fire", 12, 20 * 25, 30.0F, Mana.HARM));
		arts.put(EARTH_MAGMA_SURGE, new ElementArts.Art("earth", 12, 20 * 25, 30.0F, Mana.HARM));
	}

	/** The held ones. */
	static final Set<String> HELD = Set.of(LIGHTNING_SWEEP);

	private AvatarArts() {
	}

	static boolean ours(String spell) {
		return switch (spell) {
			case LIGHTNING_BURST, LIGHTNING_SWEEP, ELECTROSHOCK, MAGMA_SURGE, EARTH_MAGMA_SURGE -> true;
			default -> false;
		};
	}

	static boolean cast(String spell, ServerLevel level, Player caster, float power) {
		return switch (spell) {
			case LIGHTNING_BURST -> burst(level, caster, power);
			case LIGHTNING_SWEEP -> sweep(level, caster, power);
			case ELECTROSHOCK -> electroshock(level, caster, power);
			case MAGMA_SURGE, EARTH_MAGMA_SURGE -> surge(level, caster, spell, power);
			default -> false;
		};
	}

	/** A jagged run of lightning from {@code from} to {@code to}. */
	static void zigzag(ServerLevel level, Vec3 from, Vec3 to, int points, double jitter) {
		RandomSource random = level.getRandom();
		Vec3 last = from;
		for (int i = 1; i <= points; i++) {
			Vec3 next = from.lerp(to, i / (double) points);
			if (i < points) {
				next = next.add(random.nextGaussian() * jitter, random.nextGaussian() * jitter * 0.6, random.nextGaussian() * jitter);
			}
			Fx.bolt(level, last, next, 0.1F, COLOUR, 4);
			last = next;
		}
	}

	/** Short arcs crackling about a stunned body. */
	static void crackle(ServerLevel level, LivingEntity e) {
		RandomSource random = level.getRandom();
		Vec3 at = e.getBoundingBox().getCenter();
		for (int i = 0; i < 2; i++) {
			Vec3 a = at.add(random.nextGaussian() * 0.5, random.nextGaussian() * 0.6, random.nextGaussian() * 0.5);
			Fx.bolt(level, a, a.add(random.nextGaussian() * 0.6, random.nextGaussian() * 0.6, random.nextGaussian() * 0.6), 0.06F, COLOUR, 3);
		}
	}

	// ---- Lightning Burst -----------------------------------------------------------------------------------------------------

	private static boolean burst(ServerLevel level, Player caster, float power) {
		Vec3 hand = ArtShapes.hand(caster);
		Vec3 look = caster.getLookAngle();
		for (int i = 0; i < 4; i++) {
			Vec3 end = hand.add(look.scale(BURST_REACH * (0.6 + 0.4 * level.getRandom().nextDouble())))
				.add(level.getRandom().nextGaussian() * 0.8, level.getRandom().nextGaussian() * 0.6, level.getRandom().nextGaussian() * 0.8);
			zigzag(level, hand, end, 5, 0.6);
		}
		Fx.blast(level, hand.add(look.scale(1.2)), 1.2F, COLOUR);
		for (LivingEntity e : ArtShapes.cone(level, caster, BURST_REACH, Math.cos(Math.atan(BURST_WIDTH / BURST_REACH)))) {
			if (!ElementArts.foe(caster, e)) {
				continue;
			}
			e.setInvulnerableTime(0);
			ArtShapes.shock(level, caster, e, BURST_DAMAGE * power, BURST_SHOCK);
			ArtShapes.knock(e, ArtShapes.away(caster, e), BURST_KNOCK);
		}
		Vec3 kick = look.multiply(1.0, 0.0, 1.0);
		if (kick.lengthSqr() > 1.0E-4) {
			kick = kick.normalize().scale(-BURST_RECOIL);
			caster.push(kick.x, 0.1, kick.z);
			caster.syncVelocity = true;
		}
		level.playSound(null, caster.getX(), caster.getY(), caster.getZ(), SoundEvents.LIGHTNING_BOLT_IMPACT, SoundSource.PLAYERS, 1.0F, 1.3F);
		return true;
	}

	// ---- Lightning Sweep ------------------------------------------------------------------------------------------------------

	private static boolean sweep(ServerLevel level, Player caster, float power) {
		level.playSound(null, caster.getX(), caster.getY(), caster.getZ(), SoundEvents.TRIDENT_THUNDER.value(), SoundSource.PLAYERS, 0.8F, 1.4F);
		Set<UUID> stunned = new HashSet<>();
		return ArtShapes.hold(level, caster, LIGHTNING_SWEEP, SWEEP_TICKS, power, caster.position(), (h, c, now) -> {
			Vec3 hand = ArtShapes.hand(c);
			Vec3 look = c.getLookAngle();
			if (now % 2 == 0) {
				Vec3 end = hand.add(look.scale(SWEEP_REACH * 0.7)).add(h.level.getRandom().nextGaussian() * 1.5, h.level.getRandom().nextGaussian() * 0.6,
					h.level.getRandom().nextGaussian() * 1.5);
				zigzag(h.level, hand, end, 4, 1.0);
			}
			if (h.age(now) % SWEEP_EVERY != 0) {
				return;
			}
			List<LivingEntity> near = new java.util.ArrayList<>(ArtShapes.cone(h.level, c, SWEEP_REACH, SWEEP_COS));
			near.removeIf(e -> !ElementArts.foe(c, e));
			near.sort(java.util.Comparator.comparingDouble(e -> e.distanceToSqr(c)));
			int struck = 0;
			for (LivingEntity e : near) {
				if (struck++ >= SWEEP_TARGETS) {
					break;
				}
				zigzag(h.level, hand, e.getBoundingBox().getCenter(), 5, 0.5);
				e.setInvulnerableTime(0);
				ArtShapes.shock(h.level, c, e, SWEEP_DAMAGE * h.power, SWEEP_SHOCK);
				if (stunned.add(e.getUUID())) {
					ElementArts.hold(e, c, "spell_engine:stun", SWEEP_STUN);
				}
				crackle(h.level, e);
			}
			if (struck > 0) {
				h.level.playSound(null, c.getX(), c.getY(), c.getZ(), SoundEvents.LIGHTNING_BOLT_IMPACT, SoundSource.PLAYERS, 0.5F, 1.7F);
			}
		});
	}

	// ---- Electroshock ---------------------------------------------------------------------------------------------------------

	private static boolean electroshock(ServerLevel level, Player caster, float power) {
		pulse(level, caster, power, true);
		for (int i = 1; i < SHOCK_PULSES; i++) {
			int pulse = i;
			ErrandScenes.later(level, SHOCK_EVERY * pulse, () -> {
				if (caster.isAlive() && caster.level() == level) {
					pulse(level, caster, power * 0.5F, false);
				}
			});
		}
		level.playSound(null, caster.getX(), caster.getY(), caster.getZ(), SoundEvents.LIGHTNING_BOLT_THUNDER, SoundSource.PLAYERS, 1.0F, 1.6F);
		return true;
	}

	/** One ring of Electroshock: the first strikes and stuns, the others only strike. */
	private static void pulse(ServerLevel level, Player caster, float power, boolean first) {
		Vec3 at = caster.position().add(0.0, 1.0, 0.0);
		RandomSource random = level.getRandom();
		for (int i = 0; i < (first ? 10 : 5); i++) {
			double a = random.nextDouble() * Math.PI * 2.0, r = SHOCK_RADIUS * (0.5 + 0.5 * random.nextDouble());
			zigzag(level, at, at.add(Math.cos(a) * r, random.nextGaussian() * 1.2, Math.sin(a) * r), 4, 0.7);
		}
		Fx.ring(level, caster.position().add(0.0, 0.1, 0.0), (float) SHOCK_RADIUS, COLOUR);
		if (first) {
			Fx.blast(level, at, 2.0F, COLOUR);
		}
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(SHOCK_RADIUS), e -> ElementArts.foe(caster, e)
			&& e.distanceToSqr(caster) <= SHOCK_RADIUS * SHOCK_RADIUS)) {
			e.setInvulnerableTime(0);
			ArtShapes.shock(level, caster, e, SHOCK_DAMAGE * power, SHOCK_CHANCE);
			if (first) {
				ElementArts.hold(e, caster, "spell_engine:stun", SHOCK_STUN);
			}
			crackle(level, e);
		}
	}

	// ---- Magma Surge ----------------------------------------------------------------------------------------------------------

	private static boolean surge(ServerLevel level, Player caster, String spell, float power) {
		Vec3 centre = caster.position();
		Set<UUID> burnt = new HashSet<>();
		Fx.blast(level, centre.add(0.0, 0.5, 0.0), 1.6F, MOLTEN);
		for (int step = 1; step <= SURGE_RADIUS; step++) {
			int r = step;
			ErrandScenes.later(level, step, () -> ring(level, caster, centre, r, power, burnt));
		}
		level.playSound(null, centre.x, centre.y, centre.z, SoundEvents.LAVA_EXTINGUISH, SoundSource.PLAYERS, 1.2F, 0.6F);
		level.playSound(null, centre.x, centre.y, centre.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, 0.8F, 0.6F);
		return true;
	}

	/** The molten ring at {@code r} blocks: the ground glows, and whoever stands on it is burnt and thrown up. */
	private static void ring(ServerLevel level, Player caster, Vec3 centre, int r, float power, Set<UUID> burnt) {
		int spots = Math.max(8, r * 6);
		for (int i = 0; i < spots; i++) {
			double a = i * Math.PI * 2.0 / spots;
			BlockPos column = BlockPos.containing(centre.x + Math.cos(a) * r, centre.y, centre.z + Math.sin(a) * r);
			int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column.getX(), column.getZ());
			if (Math.abs(top - centre.y) > 4) {
				continue;
			}
			Vec3 at = new Vec3(column.getX() + 0.5, top + 0.02, column.getZ() + 0.5);
			if (i % 3 == 0) {
				Fx.scorch(level, at, null, 0.9F, MOLTEN, CHAR, 100);
			}
			level.sendParticles(ParticleTypes.FLAME, at.x, at.y + 0.1, at.z, 1, 0.3, 0.1, 0.3, 0.03);
			if (i % 4 == 0) {
				level.sendParticles(ParticleTypes.LAVA, at.x, at.y + 0.1, at.z, 1, 0.2, 0.0, 0.2, 0.0);
			}
		}
		double inner = r - 1.0, outer = r + 0.5;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(centre, centre).inflate(outer, 3.0, outer), e -> ElementArts.foe(caster, e))) {
			double d = Math.sqrt(e.distanceToSqr(centre.x, e.getY(), centre.z));
			if (d < inner || d > outer || !e.onGround() || !burnt.add(e.getUUID())) {
				continue;
			}
			e.setInvulnerableTime(0);
			ArtShapes.burn(level, caster, e, SURGE_DAMAGE * power, SURGE_BURN);
			Vec3 away = e.position().subtract(centre).multiply(1.0, 0.0, 1.0);
			away = away.lengthSqr() < 1.0E-4 ? Vec3.ZERO : away.normalize().scale(0.3);
			e.setDeltaMovement(e.getDeltaMovement().add(away.x, SURGE_LIFT, away.z));
			e.syncVelocity = true;
		}
	}
}
