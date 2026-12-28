package com.jaymospowers.combat;

import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.fight.FightModules;
import com.jaymospowers.mixin.MobGoalsAccessor;
import java.util.Comparator;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** The cue of a blow winding up. Kingdoms calls every public method here by name, by reflection ({@code PowersCompat}, {@code HunterLink}). */
public final class AttackTells {
	/** How long (ticks) a glint's star stands when its caller doesn't say. */
	private static final int WINDUP = 14;
	/** The striker's own sound: its pitch for a light blow, how far either way it's rolled, and its volume (least, most). */
	private static final float LIGHT_PITCH = 1.25F, PITCH_ROLL = 0.12F, VOLUME_LEAST = 0.75F, VOLUME_MOST = 1.0F;
	/** How far (blocks) round a glint with no owner given its striker is looked for, by the edge of its box. */
	private static final double STRIKER_REACH = 1.5;

	private AttackTells() {
	}

	public static void yellow(ServerLevel level, Vec3 at, int windup) {
		if (!FightModules.SWINGS || !FightModules.UNBLOCKABLE) {
			return;
		}
		// Steady violet, distinct from the gold parry window even with flashes switched off.
		star(level, at, 0xB57BFF, windup);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.NOTE_BLOCK_BELL.value(), SoundSource.HOSTILE, 0.9F, 1.45F);
		com.jaymospowers.fight.Coaching.sign(level, at, true);
	}

	/** A heavy blow winding up: the same star in red over a low drum. */
	public static void red(ServerLevel level, Vec3 at, int windup) {
		red(level, at, windup, true);
	}

	public static void red(ServerLevel level, Vec3 at, int windup, boolean heard) {
		if (!FightModules.SWINGS || !FightModules.HEAVIES) {
			return;
		}
		heavy(level, at, windup, heard);
	}

	private static void heavy(ServerLevel level, Vec3 at, int windup, boolean heard) {
		star(level, at, 0xE02020, windup);
		if (heard) {
			level.playSound(null, at.x, at.y, at.z, SoundEvents.NOTE_BLOCK_BASEDRUM.value(), SoundSource.HOSTILE, 0.9F, 0.6F);
			com.jaymospowers.fight.Coaching.sign(level, at, false);
		}
	}

	private static void star(ServerLevel level, Vec3 at, int color, int windup) {
		for (Vec3 axis : new Vec3[] {new Vec3(0, 0.33, 0), new Vec3(0.23, 0, 0), new Vec3(0, 0, 0.23)}) {
			MagicFx.stroke(level, at.subtract(axis), at.add(axis), null, 0.055F, color, Math.max(1, windup));
		}
	}

	/** {@link #glint(ServerLevel, Vec3, boolean, int, LivingEntity)} with the usual wind-up, from whoever stands there. */
	public static void glint(ServerLevel level, Vec3 at, boolean heavy) {
		glint(level, at, heavy, 0, null);
	}

	/** {@link #glint(ServerLevel, Vec3, boolean, int, LivingEntity)} from whoever stands there. */
	public static void glint(ServerLevel level, Vec3 at, boolean heavy, int windup) {
		glint(level, at, heavy, windup, null);
	}

	/**
	 * The cue of a creature's or a person's own blow (a troll's smash, a gun coming up, the Wither's beam), {@code windup}
	 * ticks before it lands (0: the usual). These blows aren't the fight core's, so its switches don't hush them. Andy
	 * (2026-12-16): "just the red star for heavy blows", and "no more bell, instead always a sound cue from the mob's sound
	 * palate": a heavy one shows the red star over its drum, a light one is only heard, in {@code owner}'s own voice.
	 */
	public static void glint(ServerLevel level, Vec3 at, boolean heavy, int windup, @Nullable LivingEntity owner) {
		if (heavy) {
			heavy(level, at, windup > 0 ? windup : WINDUP, true);
			return;
		}
		RandomSource random = level.getRandom();
		level.playSound(null, at.x, at.y, at.z, voice(owner != null ? owner : striker(level, at)), SoundSource.HOSTILE,
			Mth.lerp(random.nextFloat(), VOLUME_LEAST, VOLUME_MOST), LIGHT_PITCH + (random.nextFloat() * 2.0F - 1.0F) * PITCH_ROLL);
	}

	/** {@code striker}'s idle sound; a swing's whoosh for a player, or for one with no voice. */
	private static SoundEvent voice(@Nullable LivingEntity striker) {
		SoundEvent own = striker instanceof Mob mob ? ((MobGoalsAccessor) mob).jaymospowers$ambientSound() : null;
		return own != null ? own : SoundEvents.PLAYER_ATTACK_SWEEP;
	}

	/** The body nearest {@code at}, its box within {@link #STRIKER_REACH}; null if none. */
	private static @Nullable LivingEntity striker(ServerLevel level, Vec3 at) {
		return level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(STRIKER_REACH), LivingEntity::isAlive).stream()
			.min(Comparator.comparingDouble(near -> near.getBoundingBox().getCenter().distanceToSqr(at))).orElse(null);
	}
}
