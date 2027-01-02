package com.jaymoskingdoms.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;

/** A ringer's bell ({@code RingersBell}) as it's drawn: the small bell's own shape, much bigger, swinging slow from its yoke. */
public interface BigBell {
	/** How much bigger than a small bell, where it hangs from in its block, and how far it swings (radians). */
	float SCALE = 2.3F, HOOK = 13.0F / 16.0F, SWING = 0.55F;
	/** How long a stroke swings it (ticks, as vanilla's bell shakes) and how many times to and fro. */
	float LASTS = 50.0F, TIMES = 2.5F;

	boolean jaymoskingdoms$big();

	void jaymoskingdoms$big(boolean big);

	/** Turns and grows {@code poses} for it, {@code ticks} into a stroke from {@code from} (null: at rest). */
	static void pose(PoseStack poses, Direction from, float ticks) {
		poses.translate(0.5F, HOOK, 0.5F);
		if (from != null) {
			float left = Mth.clamp(1.0F - ticks / LASTS, 0.0F, 1.0F);
			float angle = SWING * left * Mth.sin(ticks / LASTS * TIMES * Mth.TWO_PI) * Mth.RAD_TO_DEG;
			poses.rotateDegrees(Axis.XP, from.getStepZ() * -angle);
			poses.rotateDegrees(Axis.ZP, from.getStepX() * angle);
		}
		poses.scale(SCALE, SCALE, SCALE);
		poses.translate(-0.5F, -HOOK, -0.5F);
	}
}
