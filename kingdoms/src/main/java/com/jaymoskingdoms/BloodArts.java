package com.jaymoskingdoms;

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
 * Blood's four arts ({@link SevenArts}, RPG classes patch 8, E19 and E20; the plan's "blood tide"; "Death and blood stay forbidden
 * arts, with corruption and the law"). Each cast lays corruption and is a crime where a realm's people see
 * ({@link ForbiddenArts#cast}), and each is paid in blood, not mana, as the Hemomancer's keys are ({@link SevenArts#BLOOD_COST},
 * {@link Hemomancy#pay}). What has no blood (the undead, golems) takes the blow but never bleeds ({@link ArtShapes#bloodless}).
 * <ul>
 * <li><b>Blood Tide</b>: a red tide rolls out ahead; the foes it meets are struck and opened to bleed, and some of it runs back
 * into you.</li>
 * <li><b>Blood Draw</b> (held): a red thread from the hand to the first foe it meets for {@link #DRAW_TICKS}: it opens them and
 * draws their blood back into you.</li>
 * <li><b>Blood Mire</b> (held): a pool of blood where you look: the foes in it are mired, struck and opened to bleed, and you
 * drink from them.</li>
 * <li><b>Blood Fiend</b> (held): a fiend of blood ({@link ArtSpirit}) rakes your foes and feeds you what it spills.</li>
 * </ul>
 */
final class BloodArts {
	static final int COLOUR = 0xB01820;

	/** Blood Tide: how far it rolls, how wide each side, how long (ticks), its blow, its bleeding (seconds), what each foe gives back and at most. */
	static final double TIDE_REACH = 10.0, TIDE_WIDTH = 2.5;
	static final int TIDE_TICKS = 14, TIDE_BLEED = 4;
	static final float TIDE_DAMAGE = 4.0F, TIDE_DRINK = 1.0F, TIDE_DRINK_MOST = 4.0F;

	/** Blood Draw: how long it is held, how often it draws (ticks), its reach and width, its blow, its first bleeding (seconds), and how much comes back. */
	static final int DRAW_TICKS = 20 * 4, DRAW_EVERY = 10, DRAW_BLEED = 3;
	static final double DRAW_REACH = 10.0, DRAW_WIDTH = 0.6;
	static final float DRAW_DAMAGE = 2.0F, DRAW_DRINK = 0.4F;

	/** Blood Mire: how far it is set, how wide, how long it is held, how often it bites and opens wounds (ticks), its blow, bleeding (seconds), what each foe gives back and at most. */
	static final double MIRE_REACH = 16.0, MIRE_RADIUS = 3.5;
	static final int MIRE_TICKS = 20 * 10, MIRE_EVERY = 20, MIRE_OPEN = 40, MIRE_BLEED = 2;
	static final float MIRE_DAMAGE = 1.0F, MIRE_DRINK = 0.5F, MIRE_DRINK_MOST = 2.0F;

	/** Blood Fiend: how near it keeps (it fights close), how often it rakes (ticks), its blow, its bleeding (seconds) and what it feeds you. */
	static final double FIEND_KEEP = 1.2, FIEND_REACH = 2.5;
	static final int FIEND_EVERY = 20, FIEND_BLEED = 3;
	static final float FIEND_DAMAGE = 4.0F, FIEND_DRINK = 1.0F;

	private BloodArts() {
	}

	static void register() {
		ArtSpirit.KINDS.put("blood", new ArtSpirit.Kind(COLOUR, FIEND_KEEP, FIEND_EVERY, BloodArts::fiend));
	}

	static boolean cast(String spell, ServerLevel level, Player caster, float power) {
		return switch (spell) {
			case SevenArts.BLOOD_TIDE -> tide(level, caster, power);
			case SevenArts.BLOOD_DRAW -> draw(level, caster, power);
			case SevenArts.BLOOD_MIRE -> mire(level, caster, power);
			case SevenArts.BLOOD_FIEND -> ArtSpirit.summon(level, caster, "blood", spell, power);
			default -> false;
		};
	}

	private static boolean tide(ServerLevel level, Player caster, float power) {
		float[] drunk = {0.0F};
		ArtShapes.wave(level, caster, TIDE_REACH, TIDE_WIDTH, TIDE_TICKS, power, COLOUR, (l, c, e, p) -> {
			if (ArtShapes.cut(l, c, e, TIDE_DAMAGE * p, TIDE_BLEED) && !ArtShapes.bloodless(e) && drunk[0] < TIDE_DRINK_MOST) {
				drunk[0] += TIDE_DRINK;
				ArtShapes.drink(c, TIDE_DRINK);
			}
		}, null, front -> level.sendParticles(Hemomancy.bloodMote(), front.x, front.y + 0.5, front.z, 18, TIDE_WIDTH * 0.5, 0.4, TIDE_WIDTH * 0.5, 0.02));
		level.playSound(null, caster.getX(), caster.getY(), caster.getZ(), SoundEvents.WARDEN_HEARTBEAT, SoundSource.PLAYERS, 1.4F, 0.8F);
		return true;
	}

	private static boolean draw(ServerLevel level, Player caster, float power) {
		level.playSound(null, caster.getX(), caster.getY(), caster.getZ(), SoundEvents.WARDEN_HEARTBEAT, SoundSource.PLAYERS, 1.0F, 1.2F);
		return ArtShapes.hold(level, caster, SevenArts.BLOOD_DRAW, DRAW_TICKS, power, caster.position(), (h, c, now) -> {
			ArtShapes.Ray ray = ArtShapes.ray(h.level, c, DRAW_REACH, DRAW_WIDTH, e -> ElementArts.foe(c, e));
			if (now % 2 == 0) {
				Fx.beam(h.level, ray.tip(), ray.from(), 0.08F, COLOUR, 3);
			}
			if (now % DRAW_EVERY != 0 || ray.first() == null) {
				return;
			}
			LivingEntity on = ray.first();
			on.setInvulnerableTime(0);
			float dealt = DRAW_DAMAGE * h.power;
			// the first touch that bites opens the wound; after that it only draws
			int bleed = h.touched.contains(on.getUUID()) ? 0 : DRAW_BLEED;
			if (ArtShapes.cut(h.level, c, on, dealt, bleed)) {
				h.touched.add(on.getUUID());
				if (!ArtShapes.bloodless(on)) {
					ArtShapes.drink(c, dealt * DRAW_DRINK);
				}
			}
		});
	}

	private static boolean mire(ServerLevel level, Player caster, float power) {
		Vec3 at = NewSpells.aim(level, caster, MIRE_REACH);
		Fx.ring(level, at.add(0.0, 0.05, 0.0), (float) MIRE_RADIUS, COLOUR);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.HONEY_BLOCK_SLIDE, SoundSource.PLAYERS, 1.2F, 0.5F);
		return ArtShapes.hold(level, caster, SevenArts.BLOOD_MIRE, Math.round(MIRE_TICKS * Math.max(0.5F, power)), power, at, (h, c, now) -> {
			if (h.age(now) % 10 == 0) {
				Fx.pool(h.level, h.at.add(0.0, 0.05, 0.0), (float) MIRE_RADIUS, COLOUR, 12);
			}
			if (now % 3 == 0) {
				h.level.sendParticles(Hemomancy.bloodMote(), h.at.x, h.at.y + 0.2, h.at.z, 2, MIRE_RADIUS * 0.5, 0.1, MIRE_RADIUS * 0.5, 0.0);
			}
			long age = h.age(now);
			if (age % MIRE_EVERY != 0) {
				return;
			}
			float drunk = 0.0F;
			for (LivingEntity e : ArtShapes.inside(h.level, h.at, MIRE_RADIUS, 2.5)) {
				if (!ElementArts.foe(c, e)) {
					continue;
				}
				e.setInvulnerableTime(0);
				e.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, MIRE_EVERY + 10, 1), c);
				if (ArtShapes.cut(h.level, c, e, MIRE_DAMAGE * h.power, age % MIRE_OPEN == 0 ? MIRE_BLEED : 0) && !ArtShapes.bloodless(e)) {
					drunk += MIRE_DRINK;
				}
			}
			ArtShapes.drink(c, Math.min(MIRE_DRINK_MOST, drunk));
		});
	}

	/** The Blood Fiend rakes the foe it is on and feeds its caller. */
	private static boolean fiend(ArtSpirit spirit, ServerLevel level, Player caller, @Nullable LivingEntity foe) {
		if (foe == null || spirit.distanceTo(foe) > FIEND_REACH) {
			return false;
		}
		Fx.stroke(level, spirit.getBoundingBox().getCenter(), foe.getBoundingBox().getCenter(), 0.3F, COLOUR);
		foe.setInvulnerableTime(0);
		if (ArtShapes.cut(level, caller, foe, FIEND_DAMAGE * spirit.power(), FIEND_BLEED) && !ArtShapes.bloodless(foe)) {
			ArtShapes.drink(caller, FIEND_DRINK);
			Fx.beam(level, foe.getBoundingBox().getCenter(), caller.getBoundingBox().getCenter(), 0.06F, COLOUR, 6);
		}
		level.playSound(null, foe.getX(), foe.getY(), foe.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.NEUTRAL, 0.7F, 0.7F);
		return true;
	}
}
