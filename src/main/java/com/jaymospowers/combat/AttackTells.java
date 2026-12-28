package com.jaymospowers.combat;

import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.fight.FightModules;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;

/** Kingdoms calls this name by reflection during the wind-up of an unblockable attack. */
public final class AttackTells {
	private AttackTells() {
	}

	public static void yellow(ServerLevel level, Vec3 at, int windup) {
		if (!FightModules.SWINGS || !FightModules.UNBLOCKABLE) {
			return;
		}
		// Steady violet, distinct from the gold parry window even with flashes switched off.
		for (Vec3 axis : new Vec3[] {new Vec3(0, 0.33, 0), new Vec3(0.23, 0, 0), new Vec3(0, 0, 0.23)}) {
			MagicFx.stroke(level, at.subtract(axis), at.add(axis), null, 0.055F, 0xB57BFF, Math.max(1, windup));
		}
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
		for (Vec3 axis : new Vec3[] {new Vec3(0, 0.33, 0), new Vec3(0.23, 0, 0), new Vec3(0, 0, 0.23)}) {
			MagicFx.stroke(level, at.subtract(axis), at.add(axis), null, 0.055F, 0xE02020, Math.max(1, windup));
		}
		if (!heard) {
			return;
		}
		level.playSound(null, at.x, at.y, at.z, SoundEvents.NOTE_BLOCK_BASEDRUM.value(), SoundSource.HOSTILE, 0.9F, 0.6F);
		com.jaymospowers.fight.Coaching.sign(level, at, false);
	}
}
