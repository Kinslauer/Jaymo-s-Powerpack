package com.jaymospowers.combat;

import java.util.Locale;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Log lines for the grapple ({@link Seize}), to find where a grabbed mob goes when it vanishes from the hands. Every
 * line starts "[grab] powers:" so a log can be searched for them, next to Kitchen's own "[grab]" lines for the ragdoll.
 * They come only at a grab's few moments (it lands or misses, how the mob is held, the hold ends) and when something
 * looks wrong (a held mob put far from where it was), so they don't fill the log in ordinary play.
 */
public final class GrabLog {
	public static final Logger LOG = LoggerFactory.getLogger("jaymospowers-grab");
	/** A held mob moved further than this in one tick (blocks) is logged. */
	static final double JUMP = 1.5;

	private GrabLog() {
	}

	/** The entity's type and id, as "minecraft:zombie #1234". */
	public static String who(Entity entity) {
		return BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()) + " #" + entity.getId();
	}

	public static String at(Vec3 v) {
		return String.format(Locale.ROOT, "(%.2f, %.2f, %.2f)", v.x, v.y, v.z);
	}

	public static String blocks(double d) {
		return String.format(Locale.ROOT, "%.2f", d);
	}
}
