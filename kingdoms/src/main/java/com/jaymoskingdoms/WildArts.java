package com.jaymoskingdoms;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.BonemealSource;
import net.minecraft.world.level.block.BonemealableBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The wild bloodline's four arts ({@link SevenArts}, RPG classes patch 8, E19 and E20; the plan's "wild bloom"). A wild
 * Sorcerer's magic is every element by turns ({@link WildMagic}), so each touch of these is one element's at a whim
 * ({@link #pick}, {@link ArtShapes#touch}).
 * <ul>
 * <li><b>Wild Wave</b>: a wave of every colour rolls out ahead; each foe it meets is struck by an element of its own.</li>
 * <li><b>Wild Surge</b> (held): a cone from the hand for {@link #SURGE_TICKS} that changes element with every pulse.</li>
 * <li><b>Wild Bloom</b> (held): wild growth where you look: the grass there flowers (as bone meal makes it, only where you may
 * build), friends in it are given a boon at a whim and foes a bane.</li>
 * <li><b>Wild Sprite</b> (held): a sprite of shifting colour ({@link ArtSpirit}) throws a mote of a different element each
 * time.</li>
 * </ul>
 */
final class WildArts {
	/** The wild's own colour (its sprite and its bloom), and the bloom's green. */
	static final int COLOUR = 0xC77DFF, BLOOM_COLOUR = 0x6FCF4A;
	/** The elements a wild touch picks among. */
	static final List<String> ELEMENTS = Avatar.WILD;

	/** Wild Wave: how far it rolls, how wide each side, how long (ticks), and its blow. */
	static final double WAVE_REACH = 10.0, WAVE_WIDTH = 2.5;
	static final int WAVE_TICKS = 14;
	static final float WAVE_DAMAGE = 4.0F;

	/** Wild Surge: how long it is held, how often it pulses (ticks), its reach and width, and its blow. */
	static final int SURGE_TICKS = 20 * 4, SURGE_EVERY = 6;
	static final double SURGE_REACH = 6.0, SURGE_COS = 0.82;
	static final float SURGE_DAMAGE = 1.2F;

	/** Wild Bloom: how far it is set, how wide, how long it is held, how often it blesses and curses (ticks), how long a boon or bane lasts, and how many grass blocks it flowers. */
	static final double BLOOM_REACH = 16.0, BLOOM_RADIUS = 4.5;
	static final int BLOOM_TICKS = 20 * 12, BLOOM_EVERY = 30, BLOOM_EFFECT = 60, BLOOM_GROWTH = 4;

	/** Wild Sprite: how near it keeps, how often it throws (ticks), the mote's speed and flight, and its blow. */
	static final double SPRITE_KEEP = 5.0, MOTE_SPEED = 1.0;
	static final int SPRITE_EVERY = 20, MOTE_FLIGHT = 20;
	static final float MOTE_DAMAGE = 3.0F;

	/** Boons for a friend in the bloom, banes for a foe. */
	private static final List<Holder<MobEffect>> BOONS = List.of(MobEffects.REGENERATION, MobEffects.SPEED, MobEffects.STRENGTH, MobEffects.RESISTANCE,
		MobEffects.ABSORPTION);
	private static final List<Holder<MobEffect>> BANES = List.of(MobEffects.SLOWNESS, MobEffects.WEAKNESS, MobEffects.GLOWING, MobEffects.POISON,
		MobEffects.LEVITATION);

	private WildArts() {
	}

	static void register() {
		ArtSpirit.KINDS.put("wild", new ArtSpirit.Kind(COLOUR, SPRITE_KEEP, SPRITE_EVERY, WildArts::sprite));
	}

	static boolean cast(String spell, ServerLevel level, Player caster, float power) {
		return switch (spell) {
			case SevenArts.WILD_WAVE -> wave(level, caster, power);
			case SevenArts.WILD_SURGE -> surge(level, caster, power);
			case SevenArts.WILD_BLOOM -> bloom(level, caster, power);
			case SevenArts.WILD_SPRITE -> ArtSpirit.summon(level, caster, "wild", spell, power);
			default -> false;
		};
	}

	/** An element at a whim. */
	static String pick(RandomSource random) {
		return ELEMENTS.get(random.nextInt(ELEMENTS.size()));
	}

	private static boolean wave(ServerLevel level, Player caster, float power) {
		ArtShapes.wave(level, caster, WAVE_REACH, WAVE_WIDTH, WAVE_TICKS, power, COLOUR, (l, c, e, p) -> {
			String element = pick(l.getRandom());
			ArtShapes.touch(element, l, c, e, WAVE_DAMAGE * p);
			Fx.blast(l, e.getBoundingBox().getCenter(), 0.6F, ArtShapes.colour(element));
		}, null, front -> {
			String element = pick(level.getRandom());
			level.sendParticles(Fx.mote(ArtShapes.colour(element), 1.0F), front.x, front.y + 0.6, front.z, 16, WAVE_WIDTH * 0.5, 0.5, WAVE_WIDTH * 0.5, 0.02);
		});
		level.playSound(null, caster.getX(), caster.getY(), caster.getZ(), SoundEvents.ILLUSIONER_CAST_SPELL, SoundSource.PLAYERS, 1.2F, 1.2F);
		return true;
	}

	private static boolean surge(ServerLevel level, Player caster, float power) {
		level.playSound(null, caster.getX(), caster.getY(), caster.getZ(), SoundEvents.ILLUSIONER_PREPARE_MIRROR, SoundSource.PLAYERS, 1.0F, 1.2F);
		String[] now0 = {pick(level.getRandom())};
		return ArtShapes.hold(level, caster, SevenArts.WILD_SURGE, SURGE_TICKS, power, caster.position(), (h, c, now) -> {
			if (now % SURGE_EVERY == 0) {
				now0[0] = pick(h.level.getRandom());
				for (LivingEntity e : ArtShapes.cone(h.level, c, SURGE_REACH, SURGE_COS)) {
					if (ElementArts.foe(c, e)) {
						e.setInvulnerableTime(0);
						ArtShapes.touch(now0[0], h.level, c, e, SURGE_DAMAGE * h.power);
					}
				}
			}
			ArtShapes.drawCone(h.level, c, SURGE_REACH, 0.6, 6, ArtShapes.colour(now0[0]));
		});
	}

	private static boolean bloom(ServerLevel level, Player caster, float power) {
		Vec3 at = NewSpells.aim(level, caster, BLOOM_REACH);
		Fx.sigil(level, at.add(0.0, 0.05, 0.0), (float) BLOOM_RADIUS, BLOOM_COLOUR, 30);
		flower(level, caster, at);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.BONE_MEAL_USE, SoundSource.PLAYERS, 1.2F, 0.8F);
		return ArtShapes.hold(level, caster, SevenArts.WILD_BLOOM, Math.round(BLOOM_TICKS * Math.max(0.5F, power)), power, at, (h, c, now) -> {
			if (h.age(now) % 10 == 0) {
				Fx.pool(h.level, h.at.add(0.0, 0.05, 0.0), (float) BLOOM_RADIUS, BLOOM_COLOUR, 12);
			}
			if (now % 4 == 0) {
				h.level.sendParticles(ParticleTypes.SPORE_BLOSSOM_AIR, h.at.x, h.at.y + 1.0, h.at.z, 3, BLOOM_RADIUS * 0.5, 0.6, BLOOM_RADIUS * 0.5, 0.0);
			}
			if (h.age(now) % BLOOM_EVERY != BLOOM_EVERY - 1) {
				return;
			}
			RandomSource random = h.level.getRandom();
			for (LivingEntity e : ArtShapes.inside(h.level, h.at, BLOOM_RADIUS, 2.5)) {
				if (ElementArts.foe(c, e)) {
					Holder<MobEffect> bane = BANES.get(random.nextInt(BANES.size()));
					e.addEffect(new MobEffectInstance(bane, bane == MobEffects.LEVITATION ? 20 : BLOOM_EFFECT, bane == MobEffects.SLOWNESS ? 1 : 0), c);
					h.level.sendParticles(Fx.mote(COLOUR, 0.9F), e.getX(), e.getY(0.6), e.getZ(), 6, 0.3, 0.4, 0.3, 0.02);
				} else if (ElementArts.friend(c, e)) {
					e.addEffect(new MobEffectInstance(BOONS.get(random.nextInt(BOONS.size())), BLOOM_EFFECT, 0), c);
					h.level.sendParticles(ParticleTypes.HAPPY_VILLAGER, e.getX(), e.getY(0.6), e.getZ(), 6, 0.3, 0.4, 0.3, 0.02);
				}
			}
		});
	}

	/** Up to {@link #BLOOM_GROWTH} grass blocks in the bloom flower as under bone meal, only where {@code caster} may build. */
	private static void flower(ServerLevel level, Player caster, Vec3 at) {
		BlockPos centre = BlockPos.containing(at);
		int reach = (int) Math.ceil(BLOOM_RADIUS), grown = 0;
		RandomSource random = level.getRandom();
		for (int tries = 0; tries < 24 && grown < BLOOM_GROWTH; tries++) {
			BlockPos pos = centre.offset(random.nextInt(reach * 2 + 1) - reach, random.nextInt(3) - 2, random.nextInt(reach * 2 + 1) - reach);
			BlockState state = level.getBlockState(pos);
			if (!state.is(Blocks.GRASS_BLOCK) || !(state.getBlock() instanceof BonemealableBlock grass) || !ArtShapes.mayTouch(level, caster, pos)
				|| !grass.isValidBonemealTarget(level, pos, state, BonemealSource.INTERACTION)) {
				continue;
			}
			grass.performBonemeal(level, random, pos, state, BonemealSource.INTERACTION);
			level.sendParticles(ParticleTypes.HAPPY_VILLAGER, pos.getX() + 0.5, pos.getY() + 1.1, pos.getZ() + 0.5, 8, 0.4, 0.2, 0.4, 0.0);
			grown++;
		}
	}

	/** The Wild Sprite throws a mote of an element at a whim. */
	private static boolean sprite(ArtSpirit spirit, ServerLevel level, Player caller, @Nullable LivingEntity foe) {
		if (foe == null || !spirit.hasLineOfSight(foe)) {
			return false;
		}
		String element = pick(level.getRandom());
		int colour = ArtShapes.colour(element);
		Vec3 from = spirit.getEyePosition();
		Vec3 way = foe.getBoundingBox().getCenter().subtract(from).normalize().scale(MOTE_SPEED);
		float power = spirit.power();
		ArtFlights.fly(level, caller, from, way, 0.0, MOTE_FLIGHT,
			at -> Fx.orb(level, at, 0.16F, colour, 2),
			(target, at) -> {
				Fx.blast(level, at, 0.6F, colour);
				// (what it meets on the way may be no foe of a spirit's: a player, a villager)
				if (!ArtSpirit.mayStrike(caller, target)) {
					return;
				}
				target.setInvulnerableTime(0);
				ArtShapes.touch(element, level, caller, target, MOTE_DAMAGE * power);
			},
			at -> Fx.blast(level, at, 0.4F, colour));
		level.playSound(null, spirit.getX(), spirit.getY(), spirit.getZ(), SoundEvents.ILLUSIONER_CAST_SPELL, SoundSource.NEUTRAL, 0.5F, 1.6F);
		return true;
	}
}
