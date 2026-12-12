package com.jaymoskitchen.ragdoll;

import java.util.Locale;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Log lines for a grabbed mob that goes missing from the hands with nothing in the log (Andy's clip of a zombie gone in
 * one frame as the grab landed). Every line starts "[grab]" so a log can be searched for them. They come only at a
 * grab's few moments (it lands, the mob goes limp, the hold ends, the mob unloads) and when something looks wrong (a
 * held body jumping, a ragdoll drawn far from its mob), so they don't fill the log in ordinary play.
 */
public final class GrabDebug {
	public static final Logger LOG = LoggerFactory.getLogger("jaymoskitchen-grab");
	/** A held mob moved further than this in one tick (blocks) is logged. */
	public static final double JUMP = 1.5;
	/** A ragdoll's middle further than this from its mob (blocks) is logged on the client. */
	public static final double FAR = 3.0;

	private GrabDebug() {
	}

	/** The entity's type and id, as "minecraft:zombie #1234". */
	public static String who(Entity entity) {
		return BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()) + " #" + entity.getId();
	}

	public static String at(Vec3 v) {
		return at(v.x, v.y, v.z);
	}

	public static String at(double x, double y, double z) {
		return String.format(Locale.ROOT, "(%.2f, %.2f, %.2f)", x, y, z);
	}

	public static String blocks(double d) {
		return String.format(Locale.ROOT, "%.2f", d);
	}
}
