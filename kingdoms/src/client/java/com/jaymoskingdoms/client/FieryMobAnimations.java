package com.jaymoskingdoms.client;

import java.lang.reflect.Method;
import net.minecraft.world.entity.LivingEntity;
import org.jspecify.annotations.Nullable;

/** Kingdoms' side of Powers' Fiery clip chooser, reflected so Kingdoms keeps no compile-time Powers dependency. */
final class FieryMobAnimations {
	record Clip(String id, String group, long key, float speed, int fade, boolean mirror) {
		Clip kingdoms() {
			return new Clip(id.replaceFirst("^jaymospowers:", "jaymoskingdoms:"), group, key, speed, fade, mirror);
		}
	}

	private static boolean looked;
	private static @Nullable Method choose, id, group, key, speed, fade, mirror;

	private FieryMobAnimations() {
	}

	static @Nullable Clip clip(LivingEntity entity) {
		lookup();
		if (choose == null) {
			return null;
		}
		try {
			Object clip = choose.invoke(null, entity);
			if (clip == null) {
				return null;
			}
			return new Clip((String) id.invoke(clip), (String) group.invoke(clip), (long) key.invoke(clip),
				(float) speed.invoke(clip), (int) fade.invoke(clip), (boolean) mirror.invoke(clip)).kingdoms();
		} catch (ReflectiveOperationException | RuntimeException e) {
			return null;
		}
	}

	static boolean roll(net.minecraft.client.Minecraft minecraft, int entityId, int length, boolean mirror) {
		if (minecraft.level == null) {
			return false;
		}
		long key = minecraft.level.getGameTime();
		String id = "jaymoskingdoms:fiery_roll";
		if (minecraft.level.getEntity(entityId) instanceof LivingEntity entity) {
			double ahead = -entity.getDeltaMovement().x * net.minecraft.util.Mth.sin(entity.getYRot() * net.minecraft.util.Mth.DEG_TO_RAD)
				+ entity.getDeltaMovement().z * net.minecraft.util.Mth.cos(entity.getYRot() * net.minecraft.util.Mth.DEG_TO_RAD);
			if (ahead < -0.05) {
				id = "jaymoskingdoms:fiery_roll_backward";
			}
		}
		PalMobAnimator.fiery(entityId, new Clip(id, "roll", key, 0.0F, 0, mirror), length);
		return true;
	}

	private static void lookup() {
		if (looked) {
			return;
		}
		looked = true;
		try {
			Class<?> client = Class.forName("com.jaymospowers.client.combat.FieryCombatClient");
			choose = client.getMethod("clip", LivingEntity.class);
			Class<?> clip = Class.forName("com.jaymospowers.client.combat.FieryCombatClient$Clip");
			id = clip.getMethod("id");
			group = clip.getMethod("group");
			key = clip.getMethod("key");
			speed = clip.getMethod("speed");
			fade = clip.getMethod("fade");
			mirror = clip.getMethod("mirror");
		} catch (ReflectiveOperationException | LinkageError e) {
			choose = null;
		}
	}
}
