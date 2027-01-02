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
 * Death's four arts ({@link SevenArts}, RPG classes patch 8, E19 and E20; the plan's "grave field"; "Death and blood stay
 * forbidden arts, with corruption and the law"): each cast lays corruption and is a crime where a realm's people see
 * ({@link ForbiddenArts#cast}, through {@link Spellcraft#afterCast}).
 * <ul>
 * <li><b>Dread Wave</b>: a wave of grave-cold rolls out ahead; the foes it meets wither, weaken and slow.</li>
 * <li><b>Soul Siphon</b> (held): a thread of death from the hand to the first foe it meets for {@link #SIPHON_TICKS}: it draws
 * the life out of them and into you.</li>
 * <li><b>Grave Field</b> (held): grave-mist over the ground where you look: the foes in it wither and slow, and a little of what
 * they lose comes to you.</li>
 * <li><b>Grave Shade</b> (held): a shade ({@link ArtSpirit}) at your shoulder drains your foes and feeds you.</li>
 * <li><b>Death's Raiment</b>, its fifth: the Suit of Death and its scythe for a while ({@link DeathsRaiment}).</li>
 * </ul>
 */
final class DeathArts {
	static final int COLOUR = 0x7B44B0, MIST_COLOUR = 0x3A2A48;

	/** Dread Wave: how far it rolls, how wide each side, how long (ticks), its blow and its slow (ticks). */
	static final double WAVE_REACH = 10.0, WAVE_WIDTH = 2.5;
	static final int WAVE_TICKS = 16, WAVE_SLOW = 60;
	static final float WAVE_DAMAGE = 4.0F;

	/** Soul Siphon: how long it is held, how often it draws (ticks), its reach and width, its blow, and how much of it comes back to you. */
	static final int SIPHON_TICKS = 20 * 5, SIPHON_EVERY = 10;
	static final double SIPHON_REACH = 12.0, SIPHON_WIDTH = 0.6;
	static final float SIPHON_DAMAGE = 2.0F, SIPHON_DRINK = 0.5F;

	/** Grave Field: how far it is set, how wide, how long it is held, how often it withers (ticks), its blow, what comes back per foe and at most each time. */
	static final double FIELD_REACH = 16.0, FIELD_RADIUS = 4.0;
	static final int FIELD_TICKS = 20 * 10, FIELD_EVERY = 20;
	static final float FIELD_DAMAGE = 1.5F, FIELD_DRINK = 0.5F, FIELD_DRINK_MOST = 2.0F;

	/** Grave Shade: how near it keeps, how often it drains (ticks), its blow, and how much comes back. */
	static final double SHADE_KEEP = 3.0;
	static final int SHADE_EVERY = 20;
	static final float SHADE_DAMAGE = 3.0F, SHADE_DRINK = 0.5F;

	private DeathArts() {
	}

	static void register() {
		ArtSpirit.KINDS.put("death", new ArtSpirit.Kind(COLOUR, SHADE_KEEP, SHADE_EVERY, DeathArts::shade));
		DeathsRaiment.register();
	}

	static boolean cast(String spell, ServerLevel level, Player caster, float power) {
		return switch (spell) {
			case SevenArts.DREAD_WAVE -> wave(level, caster, power);
			case SevenArts.SOUL_SIPHON -> siphon(level, caster, power);
			case SevenArts.GRAVE_FIELD -> field(level, caster, power);
			case SevenArts.GRAVE_SHADE -> ArtSpirit.summon(level, caster, "death", spell, power);
			case DeathsRaiment.ID -> DeathsRaiment.cast(level, caster);
			default -> false;
		};
	}

	private static boolean wave(ServerLevel level, Player caster, float power) {
		ArtShapes.wave(level, caster, WAVE_REACH, WAVE_WIDTH, WAVE_TICKS, power, COLOUR, (l, c, e, p) -> {
			ArtShapes.wither(l, c, e, WAVE_DAMAGE * p);
			e.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, WAVE_SLOW, 0), c);
		}, null, front -> level.sendParticles(Fx.miasma(MIST_COLOUR, 1.4F), front.x, front.y + 0.5, front.z, 14, WAVE_WIDTH * 0.5, 0.4, WAVE_WIDTH * 0.5, 0.01));
		level.playSound(null, caster.getX(), caster.getY(), caster.getZ(), SoundEvents.WITHER_SHOOT, SoundSource.PLAYERS, 0.8F, 0.6F);
		return true;
	}

	private static boolean siphon(ServerLevel level, Player caster, float power) {
		level.playSound(null, caster.getX(), caster.getY(), caster.getZ(), SoundEvents.SOUL_ESCAPE.value(), SoundSource.PLAYERS, 1.2F, 0.8F);
		return ArtShapes.hold(level, caster, SevenArts.SOUL_SIPHON, SIPHON_TICKS, power, caster.position(), (h, c, now) -> {
			ArtShapes.Ray ray = ArtShapes.ray(h.level, c, SIPHON_REACH, SIPHON_WIDTH, e -> ElementArts.foe(c, e));
			if (now % 2 == 0) {
				// the life runs back along it, from the foe to the hand
				Fx.beam(h.level, ray.tip(), ray.from(), 0.1F, COLOUR, 3);
			}
			if (now % SIPHON_EVERY != 0 || ray.first() == null) {
				return;
			}
			LivingEntity on = ray.first();
			on.damageCooldownTime = 0;
			float dealt = SIPHON_DAMAGE * h.power;
			if (ElementArts.harm(h.level, c, on, dealt)) {
				ArtShapes.drink(c, dealt * SIPHON_DRINK);
			}
			h.level.sendParticles(ParticleTypes.SOUL, on.getX(), on.getY(0.7), on.getZ(), 3, 0.2, 0.3, 0.2, 0.02);
		});
	}

	private static boolean field(ServerLevel level, Player caster, float power) {
		Vec3 at = NewSpells.aim(level, caster, FIELD_REACH);
		Fx.sigil(level, at.add(0.0, 0.05, 0.0), (float) FIELD_RADIUS, COLOUR, 30);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.SCULK_SHRIEKER_SHRIEK, SoundSource.PLAYERS, 0.6F, 0.6F);
		return ArtShapes.hold(level, caster, SevenArts.GRAVE_FIELD, Math.round(FIELD_TICKS * Math.max(0.5F, power)), power, at, (h, c, now) -> {
			if (h.age(now) % 10 == 0) {
				Fx.pool(h.level, h.at.add(0.0, 0.05, 0.0), (float) FIELD_RADIUS, MIST_COLOUR, 12);
			}
			h.level.sendParticles(Fx.miasma(MIST_COLOUR, 1.3F), h.at.x, h.at.y + 0.3, h.at.z, 3, FIELD_RADIUS * 0.5, 0.2, FIELD_RADIUS * 0.5, 0.0);
			if (h.age(now) % FIELD_EVERY != 0) {
				return;
			}
			float drunk = 0.0F;
			for (LivingEntity e : ArtShapes.inside(h.level, h.at, FIELD_RADIUS, 2.5)) {
				if (ElementArts.foe(c, e)) {
					e.damageCooldownTime = 0;
					if (ArtShapes.wither(h.level, c, e, FIELD_DAMAGE * h.power)) {
						drunk += FIELD_DRINK;
					}
					e.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, FIELD_EVERY + 10, 0), c);
				}
			}
			ArtShapes.drink(c, Math.min(FIELD_DRINK_MOST, drunk));
		});
	}

	/** The Grave Shade draws the life out of its foe and into its caller. */
	private static boolean shade(ArtSpirit spirit, ServerLevel level, Player caller, @Nullable LivingEntity foe) {
		if (foe == null || !spirit.hasLineOfSight(foe)) {
			return false;
		}
		Fx.beam(level, foe.getBoundingBox().getCenter(), spirit.getBoundingBox().getCenter(), 0.1F, COLOUR, 8);
		foe.damageCooldownTime = 0;
		float dealt = SHADE_DAMAGE * spirit.power();
		if (ArtShapes.wither(level, caller, foe, dealt)) {
			ArtShapes.drink(caller, dealt * SHADE_DRINK);
		}
		level.sendParticles(ParticleTypes.SOUL, foe.getX(), foe.getY(0.7), foe.getZ(), 4, 0.2, 0.3, 0.2, 0.02);
		level.playSound(null, foe.getX(), foe.getY(), foe.getZ(), SoundEvents.VEX_CHARGE, SoundSource.NEUTRAL, 0.6F, 0.6F);
		return true;
	}
}
