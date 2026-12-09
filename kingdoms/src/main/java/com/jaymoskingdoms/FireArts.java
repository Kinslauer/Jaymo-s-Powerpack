package com.jaymoskingdoms;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Fire's four arts ({@link SevenArts}, RPG classes patch 8, E19 and E20; the plan's "fire wave and fire spirit"):
 * <ul>
 * <li><b>Fire Wave</b>: a wall of flame rolls out ahead {@link #WAVE_REACH} blocks; the foes it meets are struck, set alight and
 * thrown back, and it lights a few real fires along its way.</li>
 * <li><b>Flame Breath</b> (held): a cone of flame from the hand for {@link #BREATH_TICKS}: foes in it burn, and now and then it
 * lights the ground it plays on.</li>
 * <li><b>Ember Field</b> (held): the ground where you look smoulders for {@link #FIELD_TICKS}: foes standing on it burn, and a
 * few real fires catch at its edge.</li>
 * <li><b>Fire Spirit</b> (held): a spirit of flame ({@link ArtSpirit}) at your shoulder throws embers at your foes.</li>
 * <li><b>Rain of Fire</b>, fire's ultimate: its own class, {@link RainOfFire}.</li>
 * </ul>
 * Every real fire is set only where the caster may build and the game lets fire spread, never in a realm's settlement
 * ({@link ArtShapes#kindle}); the forest fires take it from there.
 */
final class FireArts {
	static final int COLOUR = 0xFF7A1A;

	/** Fire Wave: how far it rolls, how wide each side, how long (ticks), its blow, the burn (seconds), the throw, and the most real fires it lights. */
	static final double WAVE_REACH = 10.0, WAVE_WIDTH = 2.5, WAVE_KNOCK = 0.6;
	static final int WAVE_TICKS = 14, WAVE_BURN = 4, WAVE_FIRES = 4;
	static final float WAVE_DAMAGE = 5.0F, WAVE_KINDLE = 0.25F;

	/** Flame Breath: how long it is held, how often it burns (ticks), its reach and width (the cosine of the half angle), its blow and burn, and the chance each second it lights where it plays. */
	static final int BREATH_TICKS = 20 * 4, BREATH_EVERY = 5, BREATH_BURN = 3;
	static final double BREATH_REACH = 6.0, BREATH_COS = 0.82;
	static final float BREATH_DAMAGE = 1.5F, BREATH_KINDLE = 0.35F;

	/** Ember Field: how far it is set, how wide, how long it is held, how often it burns (ticks), its blow, and the real fires at its edge. */
	static final double FIELD_REACH = 16.0, FIELD_RADIUS = 3.5;
	static final int FIELD_TICKS = 20 * 10, FIELD_EVERY = 10, FIELD_FIRES = 3, FIELD_BURN = 3;
	static final float FIELD_DAMAGE = 1.5F, FIELD_KINDLE = 0.2F;

	/** Fire Spirit: how near it keeps to its foe, how often it throws (ticks), the ember's speed and flight, its blow and burn. */
	static final double SPIRIT_KEEP = 5.0, EMBER_SPEED = 1.0;
	static final int SPIRIT_EVERY = 20, EMBER_FLIGHT = 20, EMBER_BURN = 3;
	static final float EMBER_DAMAGE = 4.0F;

	private FireArts() {
	}

	static void register() {
		ArtSpirit.KINDS.put("fire", new ArtSpirit.Kind(COLOUR, SPIRIT_KEEP, SPIRIT_EVERY, FireArts::spirit));
		RainOfFire.register();
	}

	static boolean cast(String spell, ServerLevel level, Player caster, float power) {
		return switch (spell) {
			case SevenArts.FIRE_WAVE -> wave(level, caster, power);
			case SevenArts.FLAME_BREATH -> breath(level, caster, power);
			case SevenArts.EMBER_FIELD -> field(level, caster, power);
			case SevenArts.FIRE_SPIRIT -> ArtSpirit.summon(level, caster, "fire", spell, power);
			case RainOfFire.ID -> RainOfFire.cast(level, caster, power);
			default -> false;
		};
	}

	private static boolean wave(ServerLevel level, Player caster, float power) {
		int[] lit = {0};
		ArtShapes.wave(level, caster, WAVE_REACH, WAVE_WIDTH, WAVE_TICKS, power, COLOUR, (l, c, e, p) -> {
			ArtShapes.burn(l, c, e, WAVE_DAMAGE * p, WAVE_BURN);
			ArtShapes.knock(e, ArtShapes.away(c, e), WAVE_KNOCK);
		}, null, front -> {
			level.sendParticles(ParticleTypes.FLAME, front.x, front.y + 0.6, front.z, 24, WAVE_WIDTH * 0.5, 0.5, WAVE_WIDTH * 0.5, 0.03);
			if (lit[0] < WAVE_FIRES) {
				lit[0] += ArtShapes.kindle(level, caster, front, WAVE_WIDTH, WAVE_FIRES - lit[0], WAVE_KINDLE);
			}
		});
		// (Avatar Addon fire look) a sweeping arc of flame from the hands as the wave sets off
		Vec3 look = caster.getLookAngle().multiply(1.0, 0.0, 1.0);
		if (look.lengthSqr() > 1.0E-4) {
			look = look.normalize();
			Vec3 side = new Vec3(-look.z, 0.0, look.x);
			Vec3 hand = ArtShapes.hand(caster);
			Fx.stroke(level, hand.add(side.scale(-WAVE_WIDTH * 0.6)).add(look), hand.add(side.scale(WAVE_WIDTH * 0.6)).add(look), 0.35F, COLOUR);
			Fx.blast(level, hand.add(look.scale(1.2)), 0.8F, COLOUR);
		}
		level.playSound(null, caster.getX(), caster.getY(), caster.getZ(), SoundEvents.BLAZE_SHOOT, SoundSource.PLAYERS, 1.3F, 0.6F);
		return true;
	}

	private static boolean breath(ServerLevel level, Player caster, float power) {
		level.playSound(null, caster.getX(), caster.getY(), caster.getZ(), SoundEvents.FIRECHARGE_USE, SoundSource.PLAYERS, 1.0F, 0.8F);
		return ArtShapes.hold(level, caster, SevenArts.FLAME_BREATH, BREATH_TICKS, power, caster.position(), (h, c, now) -> {
			ArtShapes.drawCone(h.level, c, BREATH_REACH, 0.6, 5, COLOUR);
			Vec3 eye = ArtShapes.hand(c), look = c.getLookAngle();
			for (int i = 0; i < 4; i++) {
				Vec3 p = eye.add(look.scale(1.0 + h.level.getRandom().nextDouble() * BREATH_REACH));
				h.level.sendParticles(ParticleTypes.FLAME, p.x, p.y, p.z, 1, 0.3, 0.3, 0.3, 0.02);
			}
			if (now % BREATH_EVERY == 0) {
				for (LivingEntity e : ArtShapes.cone(h.level, c, BREATH_REACH, BREATH_COS)) {
					if (ElementArts.foe(c, e)) {
						e.setInvulnerableTime(0);
						ArtShapes.burn(h.level, c, e, BREATH_DAMAGE * h.power, BREATH_BURN);
					}
				}
			}
			// once a second, at BREATH_KINDLE's chance, one fire where it plays
			if (h.age(now) % 20 == 10 && h.level.getRandom().nextFloat() < BREATH_KINDLE) {
				ArtShapes.kindle(h.level, c, NewSpells.aim(h.level, c, BREATH_REACH), 1.0, 1, 0.5F);
			}
			if (h.age(now) % 20 == 10) {
				h.level.playSound(null, c.getX(), c.getY(), c.getZ(), SoundEvents.BLAZE_BURN, SoundSource.PLAYERS, 0.8F, 1.0F);
			}
		});
	}

	private static boolean field(ServerLevel level, Player caster, float power) {
		Vec3 at = NewSpells.aim(level, caster, FIELD_REACH);
		Fx.ring(level, at.add(0.0, 0.05, 0.0), (float) FIELD_RADIUS, COLOUR);
		ArtShapes.kindle(level, caster, at, FIELD_RADIUS, FIELD_FIRES, FIELD_KINDLE);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.FIRECHARGE_USE, SoundSource.PLAYERS, 1.2F, 0.6F);
		return ArtShapes.hold(level, caster, SevenArts.EMBER_FIELD, Math.round(FIELD_TICKS * Math.max(0.5F, power)), power, at, (h, c, now) -> {
			if (h.age(now) % 10 == 0) {
				Fx.pool(h.level, h.at.add(0.0, 0.05, 0.0), (float) FIELD_RADIUS, COLOUR, 12);
			}
			h.level.sendParticles(ParticleTypes.FLAME, h.at.x, h.at.y + 0.2, h.at.z, 3, FIELD_RADIUS * 0.5, 0.1, FIELD_RADIUS * 0.5, 0.01);
			if (now % 5 == 0) {
				h.level.sendParticles(ParticleTypes.LAVA, h.at.x, h.at.y + 0.1, h.at.z, 1, FIELD_RADIUS * 0.4, 0.0, FIELD_RADIUS * 0.4, 0.0);
			}
			if (now % FIELD_EVERY == 0) {
				for (LivingEntity e : ArtShapes.inside(h.level, h.at, FIELD_RADIUS, 2.5)) {
					if (ElementArts.foe(c, e)) {
						e.setInvulnerableTime(0);
						ArtShapes.burn(h.level, c, e, FIELD_DAMAGE * h.power, FIELD_BURN);
					}
				}
			}
		});
	}

	/** The Fire Spirit throws an ember at its foe. */
	private static boolean spirit(ArtSpirit spirit, ServerLevel level, Player caller, @Nullable LivingEntity foe) {
		if (foe == null || !spirit.hasLineOfSight(foe)) {
			return false;
		}
		Vec3 from = spirit.getEyePosition();
		Vec3 way = foe.getBoundingBox().getCenter().subtract(from).normalize().scale(EMBER_SPEED);
		float power = spirit.power();
		ArtFlights.fly(level, caller, from, way, 0.0, EMBER_FLIGHT,
			at -> {
				Fx.orb(level, at, 0.18F, COLOUR, 2);
				level.sendParticles(ParticleTypes.FLAME, at.x, at.y, at.z, 1, 0.03, 0.03, 0.03, 0.0);
			},
			(target, at) -> {
				Fx.blast(level, at, 0.6F, COLOUR);
				// (what it meets on the way may be no foe of a spirit's: a player, a villager)
				if (!ArtSpirit.mayStrike(caller, target)) {
					return;
				}
				target.setInvulnerableTime(0);
				ArtShapes.burn(level, caller, target, EMBER_DAMAGE * power, EMBER_BURN);
			},
			at -> Fx.blast(level, at, 0.4F, COLOUR));
		level.playSound(null, spirit.getX(), spirit.getY(), spirit.getZ(), SoundEvents.BLAZE_SHOOT, SoundSource.NEUTRAL, 0.6F, 1.4F);
		return true;
	}
}
