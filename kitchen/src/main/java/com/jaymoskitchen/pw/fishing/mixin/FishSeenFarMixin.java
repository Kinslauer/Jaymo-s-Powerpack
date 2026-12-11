package com.jaymoskitchen.pw.fishing.mixin;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.animal.fish.WaterAnimal;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/**
 * Andy (2026-12-09), of the bubbles and boils in the water: "they should be visible". The game draws a thing only within
 * 64 blocks times its box's size (times the entity distance setting), so a fish with a 0.2 block box (a perch, a
 * trout, a small one of any kind, shrunk further by its weight's scale) was drawn only within about 13 blocks, or 8 for
 * a small one, while its bubbles and a predator's boil showed much further. Fish, crabs and every other water animal
 * are drawn as far as a thing {@link #SEEN_SIZE} across is (about 48 blocks at the default setting), never less.
 */
@Mixin(WaterAnimal.class)
abstract class FishSeenFarMixin extends PathfinderMob {
	/** Drawn at least as far off as a thing this many blocks across. */
	@Unique
	private static final double SEEN_SIZE = 0.75;

	private FishSeenFarMixin(EntityType<? extends PathfinderMob> type, Level level) {
		super(type, level);
	}

	@Override
	public boolean shouldRenderAtSqrDistance(double distSqr) {
		double size = getBoundingBox().getSize();
		if (Double.isNaN(size)) {
			size = 1.0;
		}
		double far = Math.max(size, SEEN_SIZE) * 64.0 * Entity.getViewScale();
		return distSqr < far * far;
	}
}
