package com.jaymoskingdoms;

import com.jaymoskingdoms.bosses.Legendary;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Earth and wild arts from GlitchyTurtle's Avatar Addon (GPL-3.0: the ideas only), as Andy picked (2026-12-09: the barrage and
 * the spikes for Earth Sorcery too; the vines for Wild Sorcery). They are {@link SevenArts}' and {@link ElementArts}' arts in
 * every way (bar, scroll, mana); only their workings are here.
 * <ul>
 * <li><b>Pebble Barrage</b> (earth): {@link #BARRAGE_SHOTS} pebbles torn from the ground fly from the hands one after another
 * at what the caster aims at.</li>
 * <li><b>Earth Spike Line</b> (earth): stone spikes break out of the ground one after another along the aim, each hurting and
 * throwing up what stands on it.</li>
 * <li><b>Big Spike</b> (earth): one great spike under the foe in sight, thrown high; with none in sight, under the caster, who
 * rides it up.</li>
 * <li><b>Vine Grapple</b> (wild): a foe in sight yanked up into the air, the ground below hooked for a slam (in the air,
 * looking down) or a block hauled to ({@link VineArts#grapple}).</li>
 * <li><b>Vine Hook</b> (wild): poison vines drag in every foe in sight near ({@link VineArts#hook}).</li>
 * </ul>
 */
final class EarthAvatarArts {
	public static final String PEBBLE_BARRAGE = "pebble_barrage", EARTH_SPIKE_LINE = "earth_spike_line", BIG_SPIKE = "big_spike",
		VINE_GRAPPLE = "vine_grapple", VINE_HOOK = "vine_hook";
	static final int STONE = 0x8F867A, CRACK = 0x3A3128;

	/** Pebble Barrage: how many, how far apart (ticks), reach, each one's blow. */
	static final int BARRAGE_SHOTS = 12, BARRAGE_GAP = 2;
	static final double BARRAGE_REACH = 24.0;
	static final float BARRAGE_DAMAGE = 2.0F;
	/** Earth Spike Line: how many, how far apart (ticks, blocks), each one's blow and throw. */
	static final int LINE_SPIKES = 8, LINE_GAP = 2;
	static final double LINE_STEP = 1.2, LINE_LIFT = 0.55;
	static final float LINE_DAMAGE = 5.0F;
	/** Big Spike: reach, blow, the throw (a foe's, the caster's own). */
	static final double BIG_REACH = 20.0, BIG_LIFT = 1.2, BIG_SELF_LIFT = 1.35;
	static final float BIG_DAMAGE = 9.0F;

	/** The five, as the art tables take them: {element, level, wait, mana}. */
	static void into(java.util.Map<String, ElementArts.Art> arts) {
		arts.put(PEBBLE_BARRAGE, new ElementArts.Art("earth", 5, 20 * 8, 16.0F, Mana.HARM));
		arts.put(EARTH_SPIKE_LINE, new ElementArts.Art("earth", 8, 20 * 12, 20.0F, Mana.HARM));
		arts.put(BIG_SPIKE, new ElementArts.Art("earth", 13, 20 * 20, 28.0F, Mana.HARM));
		arts.put(VINE_GRAPPLE, new ElementArts.Art("wild", 5, 20 * 4, 10.0F, Mana.WILL));
		arts.put(VINE_HOOK, new ElementArts.Art("wild", 11, 20 * 20, 26.0F, Mana.HARM));
	}

	/** None of them is held. */
	static final Set<String> HELD = Set.of();

	private EarthAvatarArts() {
	}

	static boolean ours(String spell) {
		return switch (spell) {
			case PEBBLE_BARRAGE, EARTH_SPIKE_LINE, BIG_SPIKE, VINE_GRAPPLE, VINE_HOOK -> true;
			default -> false;
		};
	}

	static boolean cast(String spell, ServerLevel level, Player caster, float power) {
		return switch (spell) {
			case PEBBLE_BARRAGE -> barrage(level, caster, power);
			case EARTH_SPIKE_LINE -> line(level, caster, power);
			case BIG_SPIKE -> bigSpike(level, caster, power);
			case VINE_GRAPPLE -> VineArts.grapple(level, caster, power);
			case VINE_HOOK -> VineArts.hook(level, caster, power);
			default -> false;
		};
	}

	// ---- the spikes ----------------------------------------------------------------------------------------------------------

	/** A spike of stone breaking up out of the ground at {@code base}, {@code height} tall and {@code scale} thick. */
	static void spikeFx(ServerLevel level, Vec3 base, double height, float scale) {
		Fx.boulder(level, base.add(0.0, -0.6, 0.0), base.add(0.0, height * 0.7, 0.0), scale, STONE, 10);
		Fx.beam(level, base.add(0.0, -0.2, 0.0), base.add(0.0, height, 0.0), 0.22F * scale, STONE, 18);
		Fx.shardBurst(level, base.add(0.0, 0.3, 0.0), 4, 1.4F * scale, 0.7F, STONE, 10);
		Fx.scorch(level, base.add(0.0, 0.02, 0.0), null, 0.9F * scale, CRACK, CRACK, 60);
	}

	private static void spike(ServerLevel level, Player caster, Vec3 base, double height, float scale, float damage, double lift) {
		spikeFx(level, base, height, scale);
		level.playSound(null, base.x, base.y, base.z, SoundEvents.POINTED_DRIPSTONE_LAND, SoundSource.PLAYERS, 1.0F, 0.6F + level.getRandom().nextFloat() * 0.2F);
		double r = 0.9 * scale + 0.3;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(base, base).inflate(r, height, r), e -> ElementArts.foe(caster, e))) {
			e.damageCooldownTime = 0;
			ElementArts.harm(level, caster, e, damage);
			if (!Legendary.shrugs(e)) {
				e.setDeltaMovement(e.getDeltaMovement().x * 0.3, lift, e.getDeltaMovement().z * 0.3);
				e.syncVelocity = true;
			}
		}
	}

	/** The top of the ground at or a little under {@code at}, or null with none near. */
	static @Nullable Vec3 ground(ServerLevel level, Vec3 at) {
		BlockPos start = BlockPos.containing(at.x, at.y + 1.0, at.z);
		for (int dy = 0; dy <= 5; dy++) {
			BlockPos pos = start.below(dy);
			if (level.getBlockState(pos).getCollisionShape(level, pos).isEmpty() && level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP)) {
				return new Vec3(at.x, pos.getY(), at.z);
			}
		}
		return null;
	}

	private static boolean line(ServerLevel level, Player caster, float power) {
		Vec3 look = caster.getLookAngle();
		Vec3 flat = new Vec3(look.x, 0.0, look.z);
		Vec3 step = flat.lengthSqr() < 1.0E-4 ? new Vec3(0.0, 0.0, LINE_STEP) : flat.normalize().scale(LINE_STEP);
		Vec3 from = caster.position().add(step.scale(1.5));
		if (ground(level, from) == null) {
			return false;
		}
		for (int i = 0; i < LINE_SPIKES; i++) {
			Vec3 at = from.add(step.scale(i));
			ErrandScenes.later(level, i * LINE_GAP, () -> {
				Vec3 base = ground(level, at);
				if (base != null && caster.isAlive()) {
					spike(level, caster, base, 1.8, 0.8F, LINE_DAMAGE * power, LINE_LIFT);
				}
			});
		}
		level.playSound(null, caster.getX(), caster.getY(), caster.getZ(), SoundEvents.DRIPSTONE_BLOCK_BREAK, SoundSource.PLAYERS, 1.0F, 0.6F);
		return true;
	}

	private static boolean bigSpike(ServerLevel level, Player caster, float power) {
		LivingEntity target = Arcana.sighted(caster);
		if (target != null && (target.distanceTo(caster) > BIG_REACH || !ElementArts.foe(caster, target))) {
			target = null;
		}
		Vec3 base = ground(level, target != null ? target.position() : caster.position());
		if (base == null) {
			return false;
		}
		if (target == null) {
			spikeFx(level, base, 3.5, 1.6F);
			caster.setDeltaMovement(caster.getDeltaMovement().x, BIG_SELF_LIFT, caster.getDeltaMovement().z);
			caster.syncVelocity = true;
			caster.resetFallDistance();
		} else {
			spike(level, caster, base, 3.5, 1.6F, BIG_DAMAGE * power, BIG_LIFT);
		}
		Fx.ring(level, base.add(0.0, 0.05, 0.0), 2.5F, STONE);
		level.playSound(null, base.x, base.y, base.z, SoundEvents.MACE_SMASH_GROUND, SoundSource.PLAYERS, 1.0F, 0.6F);
		return true;
	}

	// ---- the barrage ---------------------------------------------------------------------------------------------------------

	private static boolean barrage(ServerLevel level, Player caster, float power) {
		for (int i = 0; i < BARRAGE_SHOTS; i++) {
			ErrandScenes.later(level, i * BARRAGE_GAP, () -> {
				if (caster.isAlive() && caster.level() == level) {
					pebble(level, caster, power);
				}
			});
		}
		Fx.shardBurst(level, caster.position().add(0.0, 0.2, 0.0), 6, 1.2F, 0.6F, STONE, 8);
		return true;
	}

	/** One pebble, from the hand to the first thing along the aim. */
	private static void pebble(ServerLevel level, Player caster, float power) {
		Vec3 eye = caster.getEyePosition();
		Vec3 aim = caster.getLookAngle().add((level.getRandom().nextDouble() - 0.5) * 0.06, (level.getRandom().nextDouble() - 0.5) * 0.06,
			(level.getRandom().nextDouble() - 0.5) * 0.06).normalize();
		Vec3 end = eye.add(aim.scale(BARRAGE_REACH));
		BlockHitResult block = level.clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, caster));
		if (block.getType() != HitResult.Type.MISS) {
			end = block.getLocation();
		}
		LivingEntity hit = null;
		double best = Double.MAX_VALUE;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(eye, end).inflate(1.0), e -> ElementArts.foe(caster, e))) {
			var clip = e.getBoundingBox().inflate(0.3).clip(eye, end);
			if (clip.isPresent() && eye.distanceToSqr(clip.get()) < best) {
				best = eye.distanceToSqr(clip.get());
				hit = e;
			}
		}
		Vec3 from = ArtShapes.hand(caster).add(caster.getLookAngle().scale(0.6));
		Vec3 to = hit != null ? eye.add(aim.scale(Math.sqrt(best))) : end;
		Fx.shard(level, from, to, 0.75F, STONE, Math.max(2, (int) Math.round(from.distanceTo(to) / 3.0)));
		if (hit != null) {
			hit.damageCooldownTime = 0;
			ElementArts.harm(level, caster, hit, BARRAGE_DAMAGE * power);
			level.playSound(null, to.x, to.y, to.z, SoundEvents.STONE_HIT, SoundSource.PLAYERS, 0.7F, 1.1F + level.getRandom().nextFloat() * 0.3F);
		}
		level.playSound(null, caster.getX(), caster.getEyeY(), caster.getZ(), SoundEvents.SNOWBALL_THROW, SoundSource.PLAYERS, 0.5F, 0.5F);
	}
}
