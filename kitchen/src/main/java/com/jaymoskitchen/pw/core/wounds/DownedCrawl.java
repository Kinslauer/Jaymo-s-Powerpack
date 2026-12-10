package com.jaymoskitchen.pw.core.wounds;

import net.minecraft.world.entity.Entity;

/** Stand-in for Powers' DownedCrawl in Kitchen's port: Vanilla+ has none of it. */
public final class DownedCrawl {
	private DownedCrawl() {}

	public static boolean brainless(Entity entity) { return false; }
}
