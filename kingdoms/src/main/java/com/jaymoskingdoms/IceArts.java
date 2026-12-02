package com.jaymoskingdoms;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Ice's four arts ({@link SevenArts}, RPG classes patch 8, E19 and E20; the plan's "ice field and frost wraith"):
 * <ul>
 * <li><b>Frost Wave</b>: a wave of frost rolls out ahead; the foes it meets are struck, frozen through and slowed hard, and the
 * still water it crosses skins over with ice.</li>
 * <li><b>Rime Breath</b> (held): a cone of frost from the hand for {@link #BREATH_TICKS}: each breath lays more cold on the
 * foes in it, until they are frozen through and can barely move.</li>
 * <li><b>Ice Field</b> (held): the ground where you look frosts over: foes on it freeze and slow, and still water under it skins
 * over with ice that melts back as frost-walking boots' does.</li>
 * <li><b>Frost Wraith</b> (held): a wraith of ice ({@link ArtSpirit}) at your shoulder throws frost shards at your foes.</li>
 * </ul>
 * Ice is laid only where the caster may build ({@link ArtShapes#frost}).
 */
final class IceArts {
	static final int COLOUR = 0x9EE6FF;

	/** Frost Wave: how far it rolls, how wide each side, how long (ticks), its blow, the freeze (ticks), the slow (ticks), and how wide it skins water. */
	static final double WAVE_REACH = 10.0, WAVE_WIDTH = 2.5, WAVE_FROST = 2.0;
	static final int WAVE_TICKS = 14, WAVE_FREEZE = 160, WAVE_SLOW = 60;
	static final float WAVE_DAMAGE = 4.0F;

	/** Rime Breath: how long it is held, how often it bites (ticks), its reach and width, its blow and the freeze each bite lays. */
	static final int BREATH_TICKS = 20 * 4, BREATH_EVERY = 5, BREATH_FREEZE = 35;
	static final double BREATH_REACH = 7.0, BREATH_COS = 0.8;
	static final float BREATH_DAMAGE = 1.0F;

	/** Ice Field: how far it is set, how wide, how long it is held, how often it bites (ticks), its blow and freeze. */
	static final double FIELD_REACH = 16.0, FIELD_RADIUS = 4.0;
	static final int FIELD_TICKS = 20 * 10, FIELD_EVERY = 10, FIELD_FREEZE = 30;
	static final float FIELD_DAMAGE = 0.75F;

	/** Frost Wraith: how near it keeps, how often it throws (ticks), the shard's speed and flight, its blow and freeze. */
	static final double WRAITH_KEEP = 5.0, SHARD_SPEED = 1.1;
	static final int WRAITH_EVERY = 25, SHARD_FLIGHT = 20, SHARD_FREEZE = 120;
	static final float SHARD_DAMAGE = 3.5F;

	private IceArts() {
	}

	static void register() {
		ArtSpirit.KINDS.put("ice", new ArtSpirit.Kind(COLOUR, WRAITH_KEEP, WRAITH_EVERY, IceArts::wraith));
	}

	static boolean cast(String spell, ServerLevel level, Player caster, float power) {
		return switch (spell) {
			case SevenArts.FROST_WAVE -> wave(level, caster, power);
			case SevenArts.RIME_BREATH -> breath(level, caster, power);
			case SevenArts.ICE_FIELD -> field(level, caster, power);
			case SevenArts.FROST_WRAITH -> ArtSpirit.summon(level, caster, "ice", spell, power);
			default -> false;
		};
	}

	private static boolean wave(ServerLevel level, Player caster, float power) {
		ArtShapes.wave(level, caster, WAVE_REACH, WAVE_WIDTH, WAVE_TICKS, power, COLOUR, (l, c, e, p) -> {
			ArtShapes.chill(l, c, e, WAVE_DAMAGE * p, WAVE_FREEZE);
			e.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, WAVE_SLOW, 1), c);
		}, null, front -> {
			level.sendParticles(ParticleTypes.SNOWFLAKE, front.x, front.y + 0.6, front.z, 24, WAVE_WIDTH * 0.5, 0.5, WAVE_WIDTH * 0.5, 0.03);
			ArtShapes.frost(level, caster, front, WAVE_FROST);
		});
		level.playSound(null, caster.getX(), caster.getY(), caster.getZ(), SoundEvents.POWDER_SNOW_BREAK, SoundSource.PLAYERS, 1.4F, 0.6F);
		return true;
	}

	private static boolean breath(ServerLevel level, Player caster, float power) {
		level.playSound(null, caster.getX(), caster.getY(), caster.getZ(), SoundEvents.PLAYER_HURT_FREEZE, SoundSource.PLAYERS, 0.8F, 0.8F);
		return ArtShapes.hold(level, caster, SevenArts.RIME_BREATH, BREATH_TICKS, power, caster.position(), (h, c, now) -> {
			ArtShapes.drawCone(h.level, c, BREATH_REACH, 0.55, 6, COLOUR);
			Vec3 eye = ArtShapes.hand(c), look = c.getLookAngle();
			Vec3 p = eye.add(look.scale(1.0 + h.level.getRandom().nextDouble() * BREATH_REACH));
			h.level.sendParticles(ParticleTypes.SNOWFLAKE, p.x, p.y, p.z, 3, 0.4, 0.3, 0.4, 0.02);
			if (now % BREATH_EVERY == 0) {
				for (LivingEntity e : ArtShapes.cone(h.level, c, BREATH_REACH, BREATH_COS)) {
					if (ElementArts.foe(c, e)) {
						e.setInvulnerableTime(0);
						ArtShapes.chill(h.level, c, e, BREATH_DAMAGE * h.power, BREATH_FREEZE);
					}
				}
			}
			if (h.age(now) % 20 == 10) {
				ArtShapes.frost(h.level, c, NewSpells.aim(h.level, c, BREATH_REACH), 1.5);
				h.level.playSound(null, c.getX(), c.getY(), c.getZ(), SoundEvents.POWDER_SNOW_STEP, SoundSource.PLAYERS, 0.8F, 1.2F);
			}
		});
	}

	private static boolean field(ServerLevel level, Player caster, float power) {
		Vec3 at = NewSpells.aim(level, caster, FIELD_REACH);
		Fx.ring(level, at.add(0.0, 0.05, 0.0), (float) FIELD_RADIUS, COLOUR);
		ArtShapes.frost(level, caster, at, FIELD_RADIUS);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.GLASS_BREAK, SoundSource.PLAYERS, 1.2F, 0.6F);
		return ArtShapes.hold(level, caster, SevenArts.ICE_FIELD, Math.round(FIELD_TICKS * Math.max(0.5F, power)), power, at, (h, c, now) -> {
			if (h.age(now) % 10 == 0) {
				Fx.pool(h.level, h.at.add(0.0, 0.05, 0.0), (float) FIELD_RADIUS, COLOUR, 12);
			}
			h.level.sendParticles(ParticleTypes.SNOWFLAKE, h.at.x, h.at.y + 0.4, h.at.z, 3, FIELD_RADIUS * 0.5, 0.3, FIELD_RADIUS * 0.5, 0.0);
			if (now % FIELD_EVERY == 0) {
				for (LivingEntity e : ArtShapes.inside(h.level, h.at, FIELD_RADIUS, 2.5)) {
					if (ElementArts.foe(c, e)) {
						e.setInvulnerableTime(0);
						ArtShapes.chill(h.level, c, e, FIELD_DAMAGE * h.power, FIELD_FREEZE);
					}
				}
			}
		});
	}

	/** The Frost Wraith throws a shard of ice at its foe. */
	private static boolean wraith(ArtSpirit spirit, ServerLevel level, Player caller, @Nullable LivingEntity foe) {
		if (foe == null || !spirit.hasLineOfSight(foe)) {
			return false;
		}
		Vec3 from = spirit.getEyePosition();
		Vec3 way = foe.getBoundingBox().getCenter().subtract(from).normalize().scale(SHARD_SPEED);
		float power = spirit.power();
		ArtFlights.fly(level, caller, from, way, 0.0, SHARD_FLIGHT,
			at -> {
				Fx.orb(level, at, 0.15F, COLOUR, 2);
				level.sendParticles(ParticleTypes.SNOWFLAKE, at.x, at.y, at.z, 1, 0.03, 0.03, 0.03, 0.0);
			},
			(target, at) -> {
				Fx.blast(level, at, 0.6F, COLOUR);
				// (what it meets on the way may be no foe of a spirit's: a player, a villager)
				if (!ArtSpirit.mayStrike(caller, target)) {
					return;
				}
				target.setInvulnerableTime(0);
				ArtShapes.chill(level, caller, target, SHARD_DAMAGE * power, SHARD_FREEZE);
				level.playSound(null, at.x, at.y, at.z, SoundEvents.GLASS_BREAK, SoundSource.NEUTRAL, 0.6F, 1.5F);
			},
			at -> Fx.blast(level, at, 0.4F, COLOUR));
		level.playSound(null, spirit.getX(), spirit.getY(), spirit.getZ(), SoundEvents.SNOW_GOLEM_SHOOT, SoundSource.NEUTRAL, 0.7F, 0.8F);
		return true;
	}
}
