package com.jaymoskingdoms.client.films;

import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.projectile.arrow.Arrow;
import net.minecraft.world.level.Level;

/**
 * An arrow in a film: the game's own arrow to look at, but it goes only where the film sets it (it has no flight of its
 * own, hits nothing and is never picked up), so one can hang in the air while a clock is stopped and fall when it starts.
 */
final class FilmArrow extends Arrow {
	FilmArrow(Level level) {
		super(EntityTypes.ARROW, level);
	}

	@Override
	public void tick() {
	}
}
