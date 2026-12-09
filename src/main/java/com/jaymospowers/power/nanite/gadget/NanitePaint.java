package com.jaymospowers.power.nanite.gadget;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import com.jaymospowers.power.nanite.seed.SeedPayloads;
import com.jaymospowers.power.nanite.seed.SeedServer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/**
 * Nanite Paint (the Nanite Brush): the nanites take a block of wool, carpet, concrete (or its powder), terracotta (plain
 * or glazed), glass (or a pane of it), a candle, or a wool or concrete stair or slab apart and put it back together in another dye's color. A patch at a
 * time: the block you brush and the ones of the same kind round it on that face (three by three), the color spreading
 * out from the middle.
 */
public final class NanitePaint {
	private NanitePaint() {
	}

	/** A kind of block that comes in the dye colors: its name after the color, and its plain (undyed) one, if any. */
	private record Family(String suffix, @Nullable String plain) {
	}

	/** Longest names first, so "white_concrete_powder" isn't taken for concrete. */
	private static final Family[] FAMILIES = {
		new Family("stained_glass_pane", "glass_pane"),
		new Family("glazed_terracotta", null),
		new Family("concrete_powder", null),
		new Family("concrete_stairs", null),
		new Family("concrete_slab", null),
		new Family("wool_stairs", null),
		new Family("stained_glass", "glass"),
		new Family("terracotta", "terracotta"),
		new Family("concrete", null),
		new Family("carpet", null),
		new Family("candle", "candle"),
		new Family("wool_slab", null),
		new Family("wool", null),
	};

	/** Which family a block is in (null if none). */
	private static @Nullable Family family(final BlockState state) {
		final Identifier id = BuiltInRegistries.BLOCK.getKey(state.getBlock());
		if (!id.getNamespace().equals("minecraft")) {
			return null;
		}
		final String path = id.getPath();
		for (Family family : FAMILIES) {
			if (path.equals(family.plain)) {
				return family;
			}
			if (path.endsWith("_" + family.suffix)) {
				final String color = path.substring(0, path.length() - family.suffix.length() - 1);
				if (DyeColor.byName(color, null) != null) {
					return family;
				}
			}
		}
		return null;
	}

	/** Can the brush paint this block at all? */
	public static boolean paintable(final BlockState state) {
		return family(state) != null;
	}

	/** This block in that color (null if it can't be, or already is). */
	public static @Nullable BlockState painted(final BlockState state, final DyeColor dye) {
		final Family family = family(state);
		if (family == null) {
			return null;
		}
		final Block block = BuiltInRegistries.BLOCK.getValue(Identifier.withDefaultNamespace(dye.getName() + "_" + family.suffix));
		if (block == Blocks.AIR || state.is(block)) {
			return null;
		}
		return block.withPropertiesOf(state);
	}

	/** A block waiting for the color to spread to it. */
	private record Pending(ServerLevel level, BlockPos pos, BlockState from, BlockState to, int color, long at) {
	}

	private static final List<Pending> PENDING = new ArrayList<>();

	public static void init() {
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (PENDING.isEmpty()) {
				return;
			}
			for (Iterator<Pending> it = PENDING.iterator(); it.hasNext();) {
				final Pending pending = it.next();
				if (pending.level.getGameTime() < pending.at) {
					continue;
				}
				it.remove();
				// (only if nothing else changed it meanwhile)
				if (pending.level.getBlockState(pending.pos) == pending.from) {
					pending.level.setBlock(pending.pos, pending.to, Block.UPDATE_ALL);
					SeedServer.effect(pending.level, pending.pos, SeedPayloads.Effect.PAINTED, pending.color);
				}
			}
		});
	}

	/**
	 * Paints the patch round this block on this face: the block itself at once, the ones beside it a moment later, the
	 * corners after that. Returns how many blocks will change.
	 */
	public static int paint(final ServerLevel level, final BlockPos pos, final Direction face, final DyeColor dye,
		final java.util.function.Predicate<BlockPos> allowed) {
		final BlockState middle = level.getBlockState(pos);
		final Family family = family(middle);
		if (family == null) {
			return 0;
		}
		final Direction[] along = switch (face.getAxis()) {
			case X -> new Direction[] {Direction.UP, Direction.SOUTH};
			case Y -> new Direction[] {Direction.EAST, Direction.SOUTH};
			case Z -> new Direction[] {Direction.EAST, Direction.UP};
		};
		final long now = level.getGameTime();
		final int color = dye.getTextureDiffuseColor();
		int count = 0;
		for (int u = -1; u <= 1; u++) {
			for (int v = -1; v <= 1; v++) {
				final BlockPos at = pos.relative(along[0], u).relative(along[1], v);
				final BlockState state = level.getBlockState(at);
				if (family(state) != family || !allowed.test(at)) {
					continue;
				}
				final BlockState to = painted(state, dye);
				if (to == null) {
					continue;
				}
				PENDING.add(new Pending(level, at.immutable(), state, to, color, now + 2L * (Math.abs(u) + Math.abs(v))));
				count++;
			}
		}
		return count;
	}
}
