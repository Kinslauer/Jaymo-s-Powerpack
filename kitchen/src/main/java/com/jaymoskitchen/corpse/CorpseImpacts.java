package com.jaymoskitchen.corpse;

import java.util.function.BiConsumer;
import net.minecraft.world.entity.Entity;
import org.jspecify.annotations.Nullable;

/**
 * A free-lying body that hits the ground or a wall hard (thrown, blown, dropped from a height, flung by a power) is told
 * to whoever listens (Jaymo's Powers smears its blood where it struck). Judged in {@link CorpseRagdoll}: the speed the
 * body lost in one step, past what gravity explains.
 */
public final class CorpseImpacts {
	/** A body must lose at least this much speed in one step (blocks a tick) to count as an impact. */
	static final double IMPACT = 0.4;
	/** No body counts two impacts within this many ticks. */
	static final int COOLDOWN = 8;

	/** (Jaymo's Powers) A body struck here: {x, y, z, speed lost}. */
	private static @Nullable BiConsumer<Entity, double[]> onImpact;
	/**
	 * (Jaymo's Powers) A body flung into a wall, sliding down it to sit at its foot: {x, top, z, nx, nz, floor}, where it
	 * struck (its middle, and the top of it), the wall's face (pointing out of it), and the floor it slides to.
	 */
	private static @Nullable BiConsumer<Entity, double[]> onSlump;
	/**
	 * (Jaymo's Powers) A part of the body (a limb, the head, the trunk) struck the ground: {x, y, z, speed (blocks a
	 * second), heavy (1: the trunk or a head)}. Andy's pick: each limb that lands leaves its own splat while the body has
	 * blood.
	 */
	private static @Nullable BiConsumer<Entity, double[]> onPart;
	/** A part must land at least this fast (blocks a second) to splat; at most this many parts of one body splat a tick. */
	static final double PART_SPEED = 3.0;
	static final int PARTS_PER_TICK = 3;

	private CorpseImpacts() {
	}

	public static void setOnImpact(BiConsumer<Entity, double[]> hook) {
		onImpact = hook;
	}

	public static void setOnSlump(BiConsumer<Entity, double[]> hook) {
		onSlump = hook;
	}

	public static void setOnPart(BiConsumer<Entity, double[]> hook) {
		onPart = hook;
	}

	/**
	 * The parts that struck the world this tick ({@code RagdollBody#impacts}): each landing hard enough splats where it
	 * landed. With Powers, Powers lays it (if the body still has blood); alone, Kitchen throws its own drops while the
	 * body hasn't bled white or rotted to the bone.
	 */
	static void parts(net.minecraft.server.level.ServerLevel level, CorpseEntity corpse, double[] impacts) {
		int told = 0;
		for (int o = 0; o + 5 < impacts.length && told < PARTS_PER_TICK; o += 6) {
			if (impacts[o] != 0.0 || impacts[o + 5] < PART_SPEED) {
				continue;
			}
			told++;
			double x = impacts[o + 2], y = impacts[o + 3], z = impacts[o + 4], speed = impacts[o + 5];
			BiConsumer<Entity, double[]> hook = onPart;
			if (hook != null) {
				try {
					hook.accept(corpse, new double[] {x, y, z, speed, impacts[o + 1]});
				} catch (RuntimeException e) {
					// a broken listener never stops the body
				}
			} else if (com.jaymoskitchen.blood.Splatter.ON && bloody(corpse)) {
				int color = com.jaymoskitchen.KitchenBlood.of(corpse);
				if (color != com.jaymoskitchen.KitchenBlood.NONE) {
					int count = (int) Math.min(6, 1 + speed / 3.0);
					com.jaymoskitchen.blood.Splatter.send(level, color, x, y + 0.1, z, count, 0.15, 0.02, 0.15, 0.12);
				}
			}
		}
	}

	/**
	 * Whether a body still has blood to leave where it lands: not bled white or rotted bare, not burning, and open somewhere
	 * (a part off it). Dege (2026-12-21): "There is also still bleeding from deaths that dont open any cuts".
	 */
	static boolean bloody(CorpseEntity corpse) {
		int wear = corpse.wear();
		return Wear.get(wear, Wear.GREY) < Wear.LEVELS && Wear.get(wear, Wear.BARE) == 0 && corpse.missing() != 0
			&& !com.jaymoskitchen.KitchenBlood.burning(corpse) && corpse.burnShrink() <= 0.0F;
	}

	static void slump(Entity corpse, double x, double top, double z, double nx, double nz, double floor) {
		BiConsumer<Entity, double[]> hook = onSlump;
		if (hook != null) {
			try {
				hook.accept(corpse, new double[] {x, top, z, nx, nz, floor});
			} catch (RuntimeException e) {
				// a broken listener never stops the body
			}
		}
	}

	static void impact(Entity corpse, double x, double y, double z, double lost) {
		BiConsumer<Entity, double[]> hook = onImpact;
		if (hook != null) {
			try {
				hook.accept(corpse, new double[] {x, y, z, lost});
			} catch (RuntimeException e) {
				// a broken listener never stops the body
			}
		}
	}
}
