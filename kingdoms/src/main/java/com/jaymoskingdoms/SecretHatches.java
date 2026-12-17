package com.jaymoskingdoms;

import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Secret hatches part like a curtain (Andy's pick X4 from Nanotech Body: its nanite wall parting, on our secret doors): a
 * speakeasy den's hatch, and a hatch worked by a hidden switch beside it (a keep's panic room, {@link HiddenSwitches}). As
 * one opens, its shut look splits down the middle and slides apart to either side; as it shuts, it flows back together.
 * Drawn by Jaymo's Powers (its {@code SeedServer.curtain}); without Powers nothing shows and the hatch is a plain trapdoor.
 */
public final class SecretHatches {
	private SecretHatches() {
	}

	/** (from {@code mixin.locks.TrapDoorBlockMixin}, as a trapdoor's open or shut sound plays, and {@link Speakeasy#shutHatch}) */
	public static void moved(ServerLevel level, BlockPos pos, boolean open) {
		// (a den's rug comes off its hatch as it opens, and goes back once it's shut: DenWays)
		DenWays.hatchMoved(level, pos, open);
		BlockState state = level.getBlockState(pos);
		if (state.getBlock() instanceof TrapDoorBlock && secret(level, pos)) {
			PowersCompat.curtain(level, pos, state, open);
		}
	}

	/** Whether the hatch at {@code pos} is a secret one: a hidden switch beside it, or a realm's den hatch. */
	static boolean secret(ServerLevel level, BlockPos pos) {
		for (Direction side : Direction.Plane.HORIZONTAL) {
			BlockState there = level.getBlockState(pos.relative(side));
			if (there.is(HiddenSwitches.LOOSE_STONE) || there.is(HiddenSwitches.BOOKSHELF_LEVER)) {
				return true;
			}
		}
		if (level != Factions.level(level.getServer())) {
			return false;
		}
		for (Underworld.Den den : level.getAttachedOrElse(Underworld.DENS, Map.of()).values()) {
			if (den.built() && (den.door().equals(pos) && !den.stairs() || den.way().isPresent() && den.stairs() && DenWays.part(den.way().get(), pos))) {
				return true;
			}
		}
		return false;
	}
}
