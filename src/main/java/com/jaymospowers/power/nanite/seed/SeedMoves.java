package com.jaymospowers.power.nanite.seed;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import com.jaymospowers.power.nanite.NaniteBody;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.UUIDUtil;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.FallingBlockEntity;

/**
 * Seeded blocks that move by themselves keep their nanites: sand, gravel, concrete powder (anything that falls) carries
 * them down with it and has them where it lands (it turns to concrete with them in it, too), and a piston pushing or
 * pulling a seeded block takes them along. A block that breaks as it lands drops its nanites with it, the way a
 * seeded block broken by hand does.
 */
public final class SeedMoves {
	private SeedMoves() {
	}

	/** On a falling block: whose nanites are in it (they go back into the block where it lands). Kept with the world. */
	public static final AttachmentType<UUID> FALLING = AttachmentRegistry.create(
		Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "falling_seed"),
		builder -> builder.persistent(UUIDUtil.CODEC)
	);

	public static void init() {
		// Loading this class registers the attachment.
	}

	/** A seeded block has just started to fall: its nanites go with it. */
	public static void fell(final ServerLevel level, final BlockPos from, final FallingBlockEntity falling) {
		final SeedData seeds = SeedData.of(level);
		final SeedData.Seed seed = seeds.get(from.asLong());
		if (seed == null || seed.water() || seed.open().isPresent()) {
			return;
		}
		seeds.remove(level, from.asLong());
		falling.setAttached(FALLING, seed.owner());
	}

	/** A falling block has landed and become a block again: its nanites are in it again. */
	public static void landed(final ServerLevel level, final BlockPos at, final FallingBlockEntity falling) {
		final UUID owner = falling.getAttached(FALLING);
		if (owner == null) {
			return;
		}
		falling.removeAttached(FALLING);
		SeedData.of(level).put(level, at.asLong(), new SeedData.Seed(owner, false, Optional.empty()));
	}

	/** A falling block broke instead of landing (and dropped as an item): its nanites drop out with it. */
	public static void broke(final ServerLevel level, final FallingBlockEntity falling) {
		if (falling.getAttached(FALLING) != null) {
			falling.removeAttached(FALLING);
			falling.spawnAtLocation(level, com.jaymospowers.power.nanite.item.NanoItems.SEED_NANITES);
		}
	}

	/** A piston is moving these blocks one step this way: the nanites in any of them go along. */
	public static void pushed(final ServerLevel level, final List<BlockPos> moving, final Direction way) {
		final SeedData seeds = SeedData.of(level);
		if (seeds.isEmpty()) {
			return;
		}
		final List<BlockPos> from = new ArrayList<>();
		final List<SeedData.Seed> found = new ArrayList<>();
		for (BlockPos pos : moving) {
			final SeedData.Seed seed = seeds.get(pos.asLong());
			if (seed != null && !seed.water() && seed.open().isEmpty()) {
				from.add(pos);
				found.add(seed);
			}
		}
		// (all taken out first, then all put back one step on: a row of them moves as one)
		for (BlockPos pos : from) {
			seeds.remove(level, pos.asLong());
		}
		for (int i = 0; i < from.size(); i++) {
			seeds.put(level, from.get(i).relative(way).asLong(), found.get(i));
		}
	}
}
