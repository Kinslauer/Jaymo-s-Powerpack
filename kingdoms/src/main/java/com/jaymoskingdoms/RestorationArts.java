package com.jaymoskingdoms;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Restoration's four arts ({@link SevenArts}, RPG classes patch 8, E19 and E20; the plan's "mending rain"). The healer's light
 * mends friends and sears the undead; a living foe it only stings ({@link ArtShapes#sear}).
 * <ul>
 * <li><b>Dawn Wave</b>: a wave of light rolls out ahead: the friends it passes are healed and their fire put out, the undead it
 * meets seared and thrown back.</li>
 * <li><b>Dawn Ray</b> (held): a ray of light from the hand for {@link #RAY_TICKS}: it mends the friend it plays on, or sears the
 * foe.</li>
 * <li><b>Mending Rain</b> (held): a golden rain where you look: it heals the friends under it, washes one ill off them now and
 * then, sears the undead and puts out the fires it falls on.</li>
 * <li><b>Dawn Wisp</b> (held): a wisp of light ({@link ArtSpirit}) mends the most hurt friend near you, or sears an undead
 * foe.</li>
 * </ul>
 * Its healing takes the Avatar's chance of an echo ({@link ElementArts#heal}).
 */
final class RestorationArts {
	static final int COLOUR = 0xF2C94C;

	/** Dawn Wave: how far it rolls, how wide each side, how long (ticks), its heal and its searing, and the throw on the undead. */
	static final double WAVE_REACH = 10.0, WAVE_WIDTH = 3.0, WAVE_KNOCK = 0.7;
	static final int WAVE_TICKS = 16;
	static final float WAVE_HEAL = 4.0F, WAVE_SEAR = 4.0F;

	/** Dawn Ray: how long it is held, how often it mends (ticks), its reach and width, the heal and the searing. */
	static final int RAY_TICKS = 20 * 5, RAY_EVERY = 10;
	static final double RAY_REACH = 14.0, RAY_WIDTH = 0.6;
	static final float RAY_HEAL = 1.5F, RAY_SEAR = 2.0F;

	/** Mending Rain: how far it is set, how wide, how high its cloud, how long it is held, how often it heals and washes (ticks), the heal and searing. */
	static final double RAIN_REACH = 20.0, RAIN_RADIUS = 4.5, RAIN_HEIGHT = 5.0;
	static final int RAIN_TICKS = 20 * 12, RAIN_EVERY = 20, RAIN_WASH = 60;
	static final float RAIN_HEAL = 1.5F, RAIN_SEAR = 2.0F;

	/** Dawn Wisp: how near it keeps, how often it works (ticks), how far it looks for a friend, the heal and the searing. */
	static final double WISP_KEEP = 4.0, WISP_REACH = 8.0;
	static final int WISP_EVERY = 40;
	static final float WISP_HEAL = 3.0F, WISP_SEAR = 4.0F;

	private RestorationArts() {
	}

	static void register() {
		ArtSpirit.KINDS.put("restoration", new ArtSpirit.Kind(COLOUR, WISP_KEEP, WISP_EVERY, RestorationArts::wisp));
	}

	static boolean cast(String spell, ServerLevel level, Player caster, float power) {
		return switch (spell) {
			case SevenArts.DAWN_WAVE -> wave(level, caster, power);
			case SevenArts.DAWN_RAY -> ray(level, caster, power);
			case SevenArts.MENDING_RAIN -> rain(level, caster, power);
			case SevenArts.DAWN_WISP -> ArtSpirit.summon(level, caster, "restoration", spell, power);
			default -> false;
		};
	}

	/** {@code friend} mended by {@code caster}'s light. */
	private static void mend(ServerLevel level, Player caster, LivingEntity friend, float amount) {
		friend.clearFire();
		ElementArts.heal(level, caster, friend, amount, "restoration");
		level.sendParticles(Restoration.GOLD_MOTE, friend.getX(), friend.getY(0.6), friend.getZ(), 8, 0.3, 0.4, 0.3, 0.02);
	}

	/** One harmful effect washed off {@code e} (the first it has). */
	private static void washOne(LivingEntity e) {
		for (MobEffectInstance effect : new ArrayList<>(e.getActiveEffects())) {
			if (effect.getEffect().value().getCategory() == MobEffectCategory.HARMFUL) {
				Holder<MobEffect> bad = effect.getEffect();
				e.removeEffect(bad);
				return;
			}
		}
	}

	private static boolean wave(ServerLevel level, Player caster, float power) {
		ArtShapes.wave(level, caster, WAVE_REACH, WAVE_WIDTH, WAVE_TICKS, power, COLOUR, (l, c, e, p) -> {
			ArtShapes.sear(l, c, e, WAVE_SEAR * p);
			if (Restoration.undead(e)) {
				ArtShapes.knock(e, ArtShapes.away(c, e), WAVE_KNOCK);
			}
		}, (l, c, e, p) -> mend(l, c, e, WAVE_HEAL * p),
			front -> level.sendParticles(Restoration.GOLD_MOTE, front.x, front.y + 0.6, front.z, 16, WAVE_WIDTH * 0.5, 0.5, WAVE_WIDTH * 0.5, 0.02));
		// the caster's own share of the light
		mend(level, caster, caster, WAVE_HEAL * power * 0.5F);
		level.playSound(null, caster.getX(), caster.getY(), caster.getZ(), SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 1.4F, 1.2F);
		return true;
	}

	private static boolean ray(ServerLevel level, Player caster, float power) {
		level.playSound(null, caster.getX(), caster.getY(), caster.getZ(), SoundEvents.BEACON_POWER_SELECT, SoundSource.PLAYERS, 0.8F, 1.6F);
		return ArtShapes.hold(level, caster, SevenArts.DAWN_RAY, RAY_TICKS, power, caster.position(), (h, c, now) -> {
			ArtShapes.Ray ray = ArtShapes.ray(h.level, c, RAY_REACH, RAY_WIDTH, e -> ElementArts.foe(c, e) || ElementArts.friend(c, e));
			if (now % 2 == 0) {
				Fx.beam(h.level, ray.from(), ray.tip(), 0.14F, COLOUR, 3);
			}
			if (now % RAY_EVERY != 0 || ray.first() == null) {
				return;
			}
			LivingEntity on = ray.first();
			if (ElementArts.foe(c, on)) {
				on.setInvulnerableTime(0);
				ArtShapes.sear(h.level, c, on, RAY_SEAR * h.power);
			} else {
				mend(h.level, c, on, RAY_HEAL * h.power);
			}
		});
	}

	private static boolean rain(ServerLevel level, Player caster, float power) {
		Vec3 at = NewSpells.aim(level, caster, RAIN_REACH);
		Fx.sigil(level, at.add(0.0, 0.05, 0.0), (float) RAIN_RADIUS, COLOUR, 30);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.WEATHER_RAIN_ABOVE, SoundSource.PLAYERS, 1.0F, 1.4F);
		return ArtShapes.hold(level, caster, SevenArts.MENDING_RAIN, Math.round(RAIN_TICKS * Math.max(0.5F, power)), power, at, (h, c, now) -> {
			Vec3 sky = h.at.add(0.0, RAIN_HEIGHT, 0.0);
			if (h.age(now) % 10 == 0) {
				Fx.pool(h.level, sky, (float) RAIN_RADIUS, COLOUR, 12);
			}
			h.level.sendParticles(Fx.mote(COLOUR, 0.6F), sky.x, sky.y - 0.4, sky.z, 6, RAIN_RADIUS * 0.5, 0.1, RAIN_RADIUS * 0.5, 0.0);
			h.level.sendParticles(net.minecraft.core.particles.ParticleTypes.FALLING_WATER, sky.x, sky.y - 0.3, sky.z, 6, RAIN_RADIUS * 0.5, 0.1,
				RAIN_RADIUS * 0.5, 0.0);
			long age = h.age(now);
			if (age % RAIN_EVERY != 0) {
				return;
			}
			for (LivingEntity e : ArtShapes.inside(h.level, h.at, RAIN_RADIUS, RAIN_HEIGHT)) {
				if (ElementArts.foe(c, e)) {
					if (Restoration.undead(e)) {
						e.setInvulnerableTime(0);
						ArtShapes.sear(h.level, c, e, RAIN_SEAR * h.power);
					}
				} else if (ElementArts.friend(c, e)) {
					mend(h.level, c, e, RAIN_HEAL * h.power);
					if (age % RAIN_WASH == 0) {
						washOne(e);
					}
				}
			}
			WaterArts.douse(h.level, h.at, RAIN_RADIUS);
		});
	}

	/** The Dawn Wisp mends the most hurt friend near its caller, or sears an undead foe. */
	private static boolean wisp(ArtSpirit spirit, ServerLevel level, Player caller, @Nullable LivingEntity foe) {
		LivingEntity hurt = null;
		float least = 1.0F;
		List<LivingEntity> near = level.getEntitiesOfClass(LivingEntity.class, new AABB(caller.blockPosition()).inflate(WISP_REACH),
			e -> ElementArts.friend(caller, e) && !(e instanceof ArtSpirit));
		for (LivingEntity e : near) {
			float share = e.getHealth() / e.getMaxHealth();
			if (share < least) {
				least = share;
				hurt = e;
			}
		}
		Vec3 from = spirit.getBoundingBox().getCenter();
		if (hurt != null) {
			Fx.beam(level, from, hurt.getBoundingBox().getCenter(), 0.1F, COLOUR, 8);
			mend(level, caller, hurt, WISP_HEAL * spirit.power());
			level.playSound(null, hurt.getX(), hurt.getY(), hurt.getZ(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.NEUTRAL, 0.8F, 1.4F);
			return true;
		}
		if (foe != null && Restoration.undead(foe) && spirit.hasLineOfSight(foe) && spirit.distanceTo(foe) <= WISP_REACH) {
			Fx.beam(level, from, foe.getBoundingBox().getCenter(), 0.12F, COLOUR, 8);
			foe.setInvulnerableTime(0);
			ArtShapes.sear(level, caller, foe, WISP_SEAR * spirit.power());
			return true;
		}
		return false;
	}
}
