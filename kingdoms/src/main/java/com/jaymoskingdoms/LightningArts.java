package com.jaymoskingdoms;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Lightning's four arts ({@link SevenArts}, RPG classes patch 8, E19 and E20; the plan's "chain storm and storm hawk"):
 * <ul>
 * <li><b>Thunder Roll</b>: a crack of thunder rolls out ahead; the foes it meets are struck, may be shocked, are thrown back and
 * stunned a moment.</li>
 * <li><b>Arc Beam</b> (held): a crackling beam from the hand for {@link #BEAM_TICKS}; the first foe it meets is struck every
 * half second, and the lightning leaps from it to {@link #ARC_LEAPS} more near it.</li>
 * <li><b>Chain Storm</b> (held): a small storm over where you look; every second a bolt falls on a foe under it and leaps on to
 * another. It is the storm's lightning, not the sky's: it sets nothing alight.</li>
 * <li><b>Storm Hawk</b> (held): a hawk of lightning ({@link ArtSpirit}) at your shoulder stoops on your foes in a flash.</li>
 * </ul>
 * Each strike may shock (the storm's {@code StormShock}), and a shocked foe takes more; a Stormborn takes none.
 */
final class LightningArts {
	static final int COLOUR = 0xFFE45A, CLOUD_COLOUR = 0x4A4A5E;

	/** Thunder Roll: how far it rolls, how wide each side, how long (ticks), its blow, its shock chance, the throw and the stun (ticks). */
	static final double ROLL_REACH = 9.0, ROLL_WIDTH = 2.5, ROLL_KNOCK = 0.9, ROLL_SHOCK = 0.25;
	static final int ROLL_TICKS = 10, ROLL_STUN = 10;
	static final float ROLL_DAMAGE = 4.0F;

	/** Arc Beam: how long it is held, how often it strikes (ticks), its reach and width, its blow and shock, how many it leaps to, how far, and how much of the blow they take. */
	static final int BEAM_TICKS = 20 * 4, BEAM_EVERY = 10, ARC_LEAPS = 2;
	static final double BEAM_REACH = 14.0, BEAM_WIDTH = 0.6, BEAM_SHOCK = 0.1, ARC_RANGE = 5.0;
	static final float BEAM_DAMAGE = 2.5F, ARC_SHARE = 0.6F;

	/** Chain Storm: how far it is set, how wide, how high the cloud, how long it is held, how often a bolt falls (ticks), its blow and shock, and how far it leaps on. */
	static final double STORM_REACH = 18.0, STORM_RADIUS = 5.0, STORM_HEIGHT = 6.0, STORM_SHOCK = 0.2, STORM_LEAP = 4.0;
	static final int STORM_TICKS = 20 * 10, STORM_EVERY = 20;
	static final float STORM_DAMAGE = 5.0F;

	/** Storm Hawk: how near it keeps, how often it stoops (ticks), its blow and shock, and the leap on. */
	static final double HAWK_KEEP = 3.0, HAWK_SHOCK = 0.25;
	static final int HAWK_EVERY = 30;
	static final float HAWK_DAMAGE = 5.0F;

	private LightningArts() {
	}

	static void register() {
		ArtSpirit.KINDS.put("lightning", new ArtSpirit.Kind(COLOUR, HAWK_KEEP, HAWK_EVERY, LightningArts::hawk));
	}

	static boolean cast(String spell, ServerLevel level, Player caster, float power) {
		return switch (spell) {
			case SevenArts.THUNDER_ROLL -> roll(level, caster, power);
			case SevenArts.ARC_BEAM -> beam(level, caster, power);
			case SevenArts.CHAIN_STORM -> storm(level, caster, power);
			case SevenArts.STORM_HAWK -> ArtSpirit.summon(level, caster, "lightning", spell, power);
			default -> false;
		};
	}

	/** The lightning leaps from {@code from} to up to {@code leaps} more of {@code caster}'s foes within {@code range}, each struck for {@code amount}. */
	static void leap(ServerLevel level, Player caster, LivingEntity from, int leaps, double range, float amount, double shock) {
		leap(level, caster, from, leaps, range, amount, shock, false);
	}

	/** As above; from a spirit's blow ({@code spirit}), only to those a spirit may strike ({@link ArtSpirit#mayStrike}: never a player or a villager). */
	static void leap(ServerLevel level, Player caster, LivingEntity from, int leaps, double range, float amount, double shock, boolean spirit) {
		Set<UUID> struck = new HashSet<>();
		struck.add(from.getUUID());
		LivingEntity at = from;
		for (int i = 0; i < leaps; i++) {
			LivingEntity next = null;
			double best = range * range;
			for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, at.getBoundingBox().inflate(range), e -> !struck.contains(e.getUUID())
				&& (spirit ? ArtSpirit.mayStrike(caster, e) : ElementArts.foe(caster, e)))) {
				double d = e.distanceToSqr(at);
				if (d < best) {
					best = d;
					next = e;
				}
			}
			if (next == null) {
				return;
			}
			Fx.bolt(level, at.getBoundingBox().getCenter(), next.getBoundingBox().getCenter(), 0.12F, COLOUR, 5);
			next.setInvulnerableTime(0);
			ArtShapes.shock(level, caster, next, amount, shock);
			struck.add(next.getUUID());
			at = next;
		}
	}

	private static boolean roll(ServerLevel level, Player caster, float power) {
		ArtShapes.wave(level, caster, ROLL_REACH, ROLL_WIDTH, ROLL_TICKS, power, COLOUR, (l, c, e, p) -> {
			ArtShapes.shock(l, c, e, ROLL_DAMAGE * p, ROLL_SHOCK);
			ArtShapes.knock(e, ArtShapes.away(c, e), ROLL_KNOCK);
			ElementArts.hold(e, c, "spell_engine:stun", ROLL_STUN);
		}, null, front -> level.sendParticles(Fx.CRACKLE, front.x, front.y + 0.8, front.z, 16, ROLL_WIDTH * 0.5, 0.5, ROLL_WIDTH * 0.5, 0.2));
		level.playSound(null, caster.getX(), caster.getY(), caster.getZ(), SoundEvents.LIGHTNING_BOLT_THUNDER, SoundSource.PLAYERS, 0.8F, 1.4F);
		return true;
	}

	private static boolean beam(ServerLevel level, Player caster, float power) {
		level.playSound(null, caster.getX(), caster.getY(), caster.getZ(), SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 0.8F, 1.8F);
		return ArtShapes.hold(level, caster, SevenArts.ARC_BEAM, BEAM_TICKS, power, caster.position(), (h, c, now) -> {
			ArtShapes.Ray ray = ArtShapes.ray(h.level, c, BEAM_REACH, BEAM_WIDTH, e -> ElementArts.foe(c, e));
			if (now % 2 == 0) {
				Fx.bolt(h.level, ray.from(), ray.tip(), 0.1F, COLOUR, 3);
			}
			if (now % BEAM_EVERY == 0 && ray.first() != null) {
				LivingEntity first = ray.first();
				first.setInvulnerableTime(0);
				ArtShapes.shock(h.level, c, first, BEAM_DAMAGE * h.power, BEAM_SHOCK);
				leap(h.level, c, first, ARC_LEAPS, ARC_RANGE, BEAM_DAMAGE * ARC_SHARE * h.power, BEAM_SHOCK * 0.5);
				h.level.playSound(null, first.getX(), first.getY(), first.getZ(), SoundEvents.LIGHTNING_BOLT_IMPACT, SoundSource.PLAYERS, 0.4F, 1.8F);
			}
		});
	}

	private static boolean storm(ServerLevel level, Player caster, float power) {
		Vec3 at = NewSpells.aim(level, caster, STORM_REACH);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.LIGHTNING_BOLT_THUNDER, SoundSource.PLAYERS, 0.6F, 0.8F);
		return ArtShapes.hold(level, caster, SevenArts.CHAIN_STORM, Math.round(STORM_TICKS * Math.max(0.5F, power)), power, at, (h, c, now) -> {
			Vec3 sky = h.at.add(0.0, STORM_HEIGHT, 0.0);
			if (h.age(now) % 10 == 0) {
				Fx.pool(h.level, sky, (float) STORM_RADIUS, CLOUD_COLOUR, 12);
				h.level.sendParticles(net.minecraft.core.particles.ParticleTypes.CLOUD, sky.x, sky.y, sky.z, 8, STORM_RADIUS * 0.4, 0.2, STORM_RADIUS * 0.4, 0.0);
			}
			if (now % 4 == 0) {
				h.level.sendParticles(Fx.CRACKLE, sky.x, sky.y - 0.3, sky.z, 3, STORM_RADIUS * 0.4, 0.1, STORM_RADIUS * 0.4, 0.1);
			}
			if (h.age(now) % STORM_EVERY != STORM_EVERY - 1) {
				return;
			}
			List<LivingEntity> under = new ArrayList<>();
			for (LivingEntity e : ArtShapes.inside(h.level, h.at, STORM_RADIUS, STORM_HEIGHT)) {
				if (ElementArts.foe(c, e)) {
					under.add(e);
				}
			}
			if (under.isEmpty()) {
				return;
			}
			LivingEntity struck = under.get(h.level.getRandom().nextInt(under.size()));
			Vec3 to = struck.getBoundingBox().getCenter();
			Fx.bolt(h.level, new Vec3(to.x, sky.y, to.z), to, 0.18F, COLOUR, 6);
			struck.setInvulnerableTime(0);
			ArtShapes.shock(h.level, c, struck, STORM_DAMAGE * h.power, STORM_SHOCK);
			leap(h.level, c, struck, 1, STORM_LEAP, STORM_DAMAGE * ARC_SHARE * h.power, STORM_SHOCK * 0.5);
			h.level.playSound(null, to.x, to.y, to.z, SoundEvents.LIGHTNING_BOLT_IMPACT, SoundSource.PLAYERS, 1.0F, 1.2F);
		});
	}

	/** The Storm Hawk stoops on its foe: a flash from it to the foe, and on to one more. */
	private static boolean hawk(ArtSpirit spirit, ServerLevel level, Player caller, @Nullable LivingEntity foe) {
		if (foe == null || !spirit.hasLineOfSight(foe)) {
			return false;
		}
		Fx.bolt(level, spirit.getBoundingBox().getCenter(), foe.getBoundingBox().getCenter(), 0.14F, COLOUR, 5);
		foe.setInvulnerableTime(0);
		ArtShapes.shock(level, caller, foe, HAWK_DAMAGE * spirit.power(), HAWK_SHOCK);
		leap(level, caller, foe, 1, STORM_LEAP, HAWK_DAMAGE * ARC_SHARE * spirit.power(), HAWK_SHOCK * 0.5, true);
		level.playSound(null, foe.getX(), foe.getY(), foe.getZ(), SoundEvents.LIGHTNING_BOLT_IMPACT, SoundSource.NEUTRAL, 0.7F, 1.6F);
		return true;
	}
}
