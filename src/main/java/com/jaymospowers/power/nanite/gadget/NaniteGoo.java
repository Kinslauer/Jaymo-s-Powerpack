package com.jaymospowers.power.nanite.gadget;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.gamerules.GameRules;

/**
 * A blob of a nanite creeper's goo (see mob.NaniteMobTricks): its blast throws them up and out, they drift down slowly and
 * eat what they land on, the way a Naniteball does, without any fire. Blocks only if mobs may break things in this world.
 */
public class NaniteGoo extends Naniteball {
	/** Much lighter than a Naniteball: it floats up and comes down slowly. */
	private static final double GRAVITY = 0.015;

	public NaniteGoo(final EntityType<? extends NaniteGoo> type, final Level level) {
		super(type, level);
	}

	public NaniteGoo(final Level level, final double x, final double y, final double z) {
		super(Gadgets.NANITE_GOO_ENTITY, level, x, y, z, new ItemStack(Gadgets.NANITEBALL));
	}

	@Override
	protected double getDefaultGravity() {
		return GRAVITY;
	}

	@Override
	protected boolean eatsBlocks(final ServerLevel level) {
		return level.getGameRules().get(GameRules.MOB_GRIEFING);
	}
}
