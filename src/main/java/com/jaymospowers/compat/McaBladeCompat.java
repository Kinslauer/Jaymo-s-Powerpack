package com.jaymospowers.compat;

import com.jaymospowers.fight.anim.BodyRig;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/** Match the independent axes of MCA's villager renderer, including the blade beyond the hand. */
public final class McaBladeCompat {
	private static final boolean MCA = FabricLoader.getInstance().isModLoaded("mca");

	public static void blade(BodyRig rig, LivingEntity body, float from, float to, Vec3[] line) {
		if (MCA && Scales.apply(rig, body, from, to, line)) {
			return;
		}
		rig.blade(body.position(), body.yBodyRot, body.getScale(), from, to, line);
	}

	public static void landed(LivingEntity owner, LivingEntity target) {
		if (MCA) {
			Scales.landed(owner, target);
		}
	}

	private static final class Scales {
		static void landed(LivingEntity owner, LivingEntity target) {
			if (owner instanceof net.conczin.mca.entity.VillagerEntityMCA person) {
				// MCA forwards both its melee and ranged success to attackedEntity.
				person.onRangedAttackLanded(target);
			}
		}

		static boolean apply(BodyRig rig, LivingEntity body, float from, float to, Vec3[] line) {
			if (!(body instanceof net.conczin.mca.entity.VillagerLike<?> person)) {
				return false;
			}
			rig.blade(body.position(), body.yBodyRot, body.getScale(), from, to, line,
				person.getVisualHorizontalScaleFactor() / BodyRig.PLAYER_SCALE, person.getVisualVerticalScaleFactor() / BodyRig.PLAYER_SCALE);
			return true;
		}
	}
}
